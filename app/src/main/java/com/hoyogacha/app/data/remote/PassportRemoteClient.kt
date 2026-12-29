package com.hoyogacha.app.data.remote

import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.PassportRegion
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.ParsedGachaUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class QrLoginTicket(
    val region: PassportRegion,
    val url: String,
    val ticket: String,
    val deviceId: String,
    val usePandaFallback: Boolean = false
)

sealed interface QrPollState {
    data object Waiting : QrPollState
    data object Scanned : QrPollState
    data class Confirmed(val session: SavedPassportSession) : QrPollState
    data class ExpiredOrCancelled(val reason: String) : QrPollState
}

class PassportApiException(val retcode: Int, override val message: String) : Exception(message)

class PassportRemoteClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val secureRandom = SecureRandom()

    // =========================================================================
    // 1. 米游社 (CN) QR Code Login — createQRLogin / queryQRLoginStatus
    // =========================================================================

    suspend fun createCnQrLogin(deviceId: String): Result<QrLoginTicket> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://passport-api.miyoushe.com/account/ma-cn-passport/app/createQRLogin")
                .header("x-rpc-app_id", CN_PASSPORT_APP_ID)
                .header("x-rpc-client_type", "3")
                .header("x-rpc-device_id", deviceId)
                .header("x-rpc-game_biz", "hyp_cn")
                .header("User-Agent", CN_UA)
                .post("{}".toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw PassportApiException(resp.code, "创建米游社二维码失败 (HTTP ${resp.code})")
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
                if (retcode != 0) {
                    val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "未知错误"
                    throw PassportApiException(retcode, "创建二维码失败 ($retcode): $msg")
                }
                val data = root["data"]?.jsonObject
                    ?: throw PassportApiException(-1, "二维码响应数据为空")
                val url = data["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val ticket = data["ticket"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (url.isBlank() || ticket.isBlank()) {
                    throw PassportApiException(-1, "未获取到有效的二维码链接")
                }
                QrLoginTicket(
                    region = PassportRegion.CN_MIYOUSHE,
                    url = url,
                    ticket = ticket,
                    deviceId = deviceId,
                    usePandaFallback = false
                )
            }
        }
    }

    suspend fun pollCnQrStatus(qrTicket: QrLoginTicket): Result<QrPollState> = withContext(Dispatchers.IO) {
        runCatching {
            val bodyJson = buildJsonObject {
                put("ticket", qrTicket.ticket)
            }.toString()

            val req = Request.Builder()
                .url("https://passport-api.miyoushe.com/account/ma-cn-passport/app/queryQRLoginStatus")
                .header("x-rpc-app_id", CN_PASSPORT_APP_ID)
                .header("x-rpc-client_type", "3")
                .header("x-rpc-device_id", qrTicket.deviceId)
                .header("x-rpc-game_biz", "hyp_cn")
                .header("User-Agent", CN_UA)
                .post(bodyJson.toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw PassportApiException(resp.code, "查询扫码状态失败 (HTTP ${resp.code})")
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
                if (retcode == -3501) {
                    return@runCatching QrPollState.ExpiredOrCancelled("二维码已过期，请点击刷新重新生成")
                }
                if (retcode == -3505) {
                    return@runCatching QrPollState.ExpiredOrCancelled("你已在米游社取消本次扫码授权")
                }
                if (retcode != 0) {
                    val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "状态查询失败"
                    throw PassportApiException(retcode, "$msg ($retcode)")
                }

                val data = root["data"]?.jsonObject
                    ?: return@runCatching QrPollState.Waiting
                when (data["status"]?.jsonPrimitive?.contentOrNull) {
                    "Created" -> QrPollState.Waiting
                    "Scanned" -> QrPollState.Scanned
                    "Confirmed" -> {
                        val userInfo = data["user_info"]?.jsonObject
                        val setCookies = parseSetCookieHeaders(resp.headers("Set-Cookie"))
                        val aid = userInfo?.get("aid")?.jsonPrimitive?.contentOrNull
                            ?: setCookies["account_id_v2"]
                            ?: setCookies["stuid"]
                            ?: setCookies["ltuid_v2"]
                            ?: ""
                        val mid = userInfo?.get("mid")?.jsonPrimitive?.contentOrNull
                            ?: setCookies["account_mid_v2"]
                            ?: setCookies["mid"]
                            ?: setCookies["ltmid_v2"]
                            ?: ""
                        val nickname = userInfo?.get("account_name")?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotBlank() }
                            ?: userInfo?.get("mobile")?.jsonPrimitive?.contentOrNull
                            ?: ""

                        var stoken = setCookies["stoken"].orEmpty()
                        var ltoken = setCookies["ltoken_v2"] ?: setCookies["ltoken"].orEmpty()
                        val cookieToken = setCookies["cookie_token_v2"] ?: setCookies["cookie_token"].orEmpty()

                        val tokensArr = data["tokens"] as? JsonArray
                        tokensArr?.forEach { elem ->
                            val obj = elem.jsonObject
                            val type = obj["token_type"]?.jsonPrimitive?.intOrNull
                            val tok = obj["token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            if (tok.isNotBlank()) {
                                when (type) {
                                    1 -> stoken = tok
                                    2 -> ltoken = tok
                                }
                            }
                        }

                        if (aid.isBlank() || (stoken.isBlank() && ltoken.isBlank() && cookieToken.isBlank())) {
                            throw PassportApiException(-1, "扫码已确认，但未获取到有效的通行证凭证，请重试")
                        }

                        val baseSession = SavedPassportSession(
                            region = PassportRegion.CN_MIYOUSHE,
                            aid = aid,
                            mid = mid,
                            stoken = stoken,
                            ltoken = ltoken,
                            cookieToken = cookieToken,
                            nickname = nickname,
                            deviceId = qrTicket.deviceId
                        )
                        val roles = runCatching { fetchBoundRoles(baseSession).getOrDefault(emptyList()) }
                            .getOrDefault(emptyList())
                        val resolvedName = baseSession.nickname.ifBlank {
                            roles.firstOrNull()?.nickname.orEmpty()
                        }
                        QrPollState.Confirmed(
                            baseSession.copy(
                                nickname = resolvedName,
                                boundRoles = roles
                            )
                        )
                    }

                    else -> QrPollState.Waiting
                }
            }
        }
    }

    // =========================================================================
    // 2. HoYoLAB (Global / OS) Cookie Session Builder from WebView Login
    // =========================================================================

    suspend fun buildOsSessionFromCookies(
        rawCookieHeader: String,
        deviceId: String
    ): Result<SavedPassportSession> = withContext(Dispatchers.IO) {
        runCatching {
            val map = parseCookieString(rawCookieHeader)
            val aid = map["account_id_v2"]
                ?: map["ltuid_v2"]
                ?: map["account_id"]
                ?: map["ltuid"]
                ?: ""
            val mid = map["account_mid_v2"]
                ?: map["ltmid_v2"]
                ?: map["mid"]
                ?: ""
            val ltoken = map["ltoken_v2"] ?: map["ltoken"].orEmpty()
            val cookieToken = map["cookie_token_v2"] ?: map["cookie_token"].orEmpty()
            val stoken = map["stoken_v2"] ?: map["stoken"].orEmpty()

            if (aid.isBlank() || (cookieToken.isBlank() && ltoken.isBlank() && stoken.isBlank())) {
                throw PassportApiException(-1, "尚未检测到 HoYoLAB 登录凭证，请先完成登录")
            }

            val baseSession = SavedPassportSession(
                region = PassportRegion.OS_HOYOLAB,
                aid = aid,
                mid = mid,
                stoken = stoken,
                ltoken = ltoken,
                cookieToken = cookieToken,
                deviceId = deviceId
            )
            val roles = fetchBoundRoles(baseSession).getOrDefault(emptyList())
            val nickname = roles.firstOrNull()?.nickname.orEmpty()
            baseSession.copy(nickname = nickname, boundRoles = roles)
        }
    }

    // =========================================================================
    // 3. Fetch Bound Game Roles (Genshin / HSR / ZZZ) for CN & OS
    // =========================================================================

    suspend fun fetchBoundRoles(session: SavedPassportSession): Result<List<BoundGameRole>> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (session.region) {
                    PassportRegion.CN_MIYOUSHE -> fetchCnBoundRoles(session)
                    PassportRegion.OS_HOYOLAB -> fetchOsBoundRoles(session)
                }
            }
        }

    private fun fetchCnBoundRoles(session: SavedPassportSession): List<BoundGameRole> {
        val url = "https://api-takumi.miyoushe.com/binding/api/getUserGameRolesByStoken"
        val cookie = buildString {
            append("stuid=").append(session.aid).append(';')
            append("stoken=").append(session.stoken).append(';')
            if (session.mid.isNotBlank()) {
                append("mid=").append(session.mid).append(';')
            }
        }
        val req = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .header("x-rpc-app_id", CN_PASSPORT_APP_ID)
            .header("x-rpc-client_type", "2")
            .header("x-rpc-app_version", CN_ROLE_APP_VERSION)
            .header("x-rpc-device_id", session.deviceId)
            .header("DS", createDs1(CN_APP_SALT1))
            .header("Referer", "https://app.mihoyo.com/")
            .header("User-Agent", CN_ROLE_UA)
            .get()
            .build()

        return try {
            executeAndParseRoles(req)
        } catch (e: PassportApiException) {
            // 若 Stoken 角色接口返回 -100，自动换取临时 web ltoken 走网页角色接口兜底
            if (e.retcode == -100 && session.stoken.isNotBlank() && session.mid.isNotBlank()) {
                fetchCnBoundRolesViaWebFallback(session)
            } else {
                throw e
            }
        }
    }

    private fun fetchCnBoundRolesViaWebFallback(session: SavedPassportSession): List<BoundGameRole> {
        val exchangeBody = buildJsonObject {
            put("dst_token_type", 2)
            put("mid", session.mid)
            put("src_token", buildJsonObject {
                put("token_type", 1)
                put("token", session.stoken)
            })
        }.toString()

        val exchangeReq = Request.Builder()
            .url("https://passport-api.miyoushe.com/account/ma-cn-session/app/exchange")
            .header("x-rpc-app_id", CN_PASSPORT_APP_ID)
            .header("x-rpc-client_type", "3")
            .header("x-rpc-device_id", session.deviceId)
            .header("x-rpc-game_biz", "hyp_cn")
            .header("DS", createDs2(CN_PASSPORT_SALT, exchangeBody))
            .header("User-Agent", CN_ROLE_UA)
            .post(exchangeBody.toRequestBody(jsonMediaType))
            .build()

        val ltoken = httpClient.newCall(exchangeReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw PassportApiException(resp.code, "换取网页角色凭据失败 (HTTP ${resp.code})")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (retcode != 0) {
                val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "登录态可能已失效"
                throw PassportApiException(retcode, "换取网页角色凭据失败 ($retcode): $msg")
            }
            val tokenObj = root["data"]?.jsonObject?.get("token")?.jsonObject
            val tokenType = tokenObj?.get("token_type")?.jsonPrimitive?.intOrNull
            val tok = tokenObj?.get("token")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (tokenType != 2 || tok.isBlank()) {
                throw PassportApiException(-1, "未获取到有效的网页角色凭据，请重新扫码登录")
            }
            tok
        }

        val webCookie = buildString {
            append("ltuid=").append(session.aid).append(';')
            append("ltoken=").append(ltoken).append(';')
            append("ltuid_v2=").append(session.aid).append(';')
            append("ltmid_v2=").append(session.mid).append(';')
            append("ltoken_v2=").append(ltoken).append(';')
        }
        val webReq = Request.Builder()
            .url("https://api-takumi.mihoyo.com/binding/api/getUserGameRolesByCookie")
            .header("Cookie", webCookie)
            .header("x-rpc-app_version", CN_AUTHKEY_APP_VERSION)
            .header("x-rpc-client_type", "5")
            .header("x-rpc-device_id", session.deviceId)
            .header("DS", createDs2(CN_X4_SALT, "", ""))
            .header("Origin", "https://webstatic.mihoyo.com")
            .header("Referer", "https://webstatic.mihoyo.com/")
            .header("User-Agent", CN_AUTHKEY_UA)
            .get()
            .build()

        return executeAndParseRoles(webReq)
    }

    private fun fetchOsBoundRoles(session: SavedPassportSession): List<BoundGameRole> {
        val cookie = buildOsCookieHeader(session)
        val candidates = listOf(
            "https://api-account-os.hoyolab.com/binding/api/getUserGameRolesByCookieToken",
            "https://api-account-os.hoyolab.com/binding/api/getUserGameRolesByLtoken"
        )
        var lastError: Exception? = null
        for (url in candidates) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Cookie", cookie)
                    .header("x-rpc-app_id", OS_PASSPORT_APP_ID)
                    .header("x-rpc-client_type", "4")
                    .header("x-rpc-app_version", OS_APP_VERSION)
                    .header("x-rpc-language", "zh-cn")
                    .header("Origin", "https://www.hoyolab.com")
                    .header("Referer", "https://www.hoyolab.com/")
                    .header("User-Agent", OS_UA)
                    .get()
                    .build()
                val roles = executeAndParseRoles(req)
                if (roles.isNotEmpty()) return roles
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (lastError != null) throw lastError
        return emptyList()
    }

    private fun executeAndParseRoles(req: Request): List<BoundGameRole> {
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw PassportApiException(resp.code, "获取绑定角色失败 (HTTP ${resp.code})")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (retcode != 0) {
                val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "登录态可能已失效"
                throw PassportApiException(retcode, "获取角色列表失败 ($retcode): $msg")
            }
            val list = root["data"]?.jsonObject?.get("list")?.jsonArray ?: return emptyList()
            return list.mapNotNull { elem ->
                val obj = elem.jsonObject
                val gameBiz = obj["game_biz"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
                val gameType = mapGameBizToGameType(gameBiz) ?: return@mapNotNull null
                val uid = obj["game_uid"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (uid.isBlank()) return@mapNotNull null
                BoundGameRole(
                    gameCode = gameType.code,
                    gameBiz = gameBiz,
                    gameUid = uid,
                    nickname = obj["nickname"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    region = obj["region"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    regionName = obj["region_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    level = obj["level"]?.jsonPrimitive?.intOrNull ?: 0
                )
            }
        }
    }

    // =========================================================================
    // 4. Generate Gacha AuthKey -> ParsedGachaUrl for One-Tap Sync
    // =========================================================================

    suspend fun generateGachaUrl(
        session: SavedPassportSession,
        role: BoundGameRole
    ): Result<ParsedGachaUrl> = withContext(Dispatchers.IO) {
        runCatching {
            when (session.region) {
                PassportRegion.CN_MIYOUSHE -> generateCnGachaUrl(session, role)
                PassportRegion.OS_HOYOLAB -> generateOsGachaUrl(session, role)
            }
        }
    }

    private fun generateCnGachaUrl(
        session: SavedPassportSession,
        role: BoundGameRole
    ): ParsedGachaUrl {
        if (!role.supportsDirectPassportSync(PassportRegion.CN_MIYOUSHE)) {
            throw PassportApiException(
                -100,
                "${role.gameType.displayName}国服受米游社接口限制，暂不支持扫码直接签发抽卡凭证，请使用下方「云游戏」或「抽卡链接 URL」同步"
            )
        }
        if (session.stoken.isBlank()) {
            throw PassportApiException(-1, "本地缺少 SToken，请重新使用米游社扫码登录")
        }
        val bodyJson = buildJsonObject {
            put("auth_appid", "webview_gacha")
            put("game_biz", role.gameBiz)
            put("game_uid", role.gameUid)
            put("region", role.region)
        }.toString()

        val cookie = buildString {
            if (session.mid.isNotBlank()) {
                append("mid=").append(session.mid).append(';')
            }
            append("stuid=").append(session.aid).append(';')
            append("stoken=").append(session.stoken).append(';')
        }

        val req = Request.Builder()
            .url("https://api-takumi.mihoyo.com/binding/api/genAuthKey")
            .header("Cookie", cookie)
            .header("x-rpc-app_id", CN_PASSPORT_APP_ID)
            .header("x-rpc-client_type", "5")
            .header("x-rpc-app_version", CN_AUTHKEY_APP_VERSION)
            .header("x-rpc-device_id", session.deviceId)
            .header("DS", createDs1(CN_LK2_SALT))
            .header("Origin", "https://webstatic.mihoyo.com")
            .header("Referer", "https://webstatic.mihoyo.com/")
            .header("User-Agent", CN_AUTHKEY_UA)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        return parseAuthKeyResponse(req, role, isOverseas = false)
    }

    private fun generateOsGachaUrl(
        session: SavedPassportSession,
        role: BoundGameRole
    ): ParsedGachaUrl {
        val bodyJson = buildJsonObject {
            put("auth_appid", "webview_gacha")
            put("game_biz", role.gameBiz)
            put("game_uid", role.gameUid)
            put("region", role.region)
        }.toString()

        val req = Request.Builder()
            .url("https://api-account-os.hoyoverse.com/binding/api/genAuthKeyByCookieToken")
            .header("Cookie", buildOsCookieHeader(session))
            .header("x-rpc-app_id", OS_PASSPORT_APP_ID)
            .header("x-rpc-client_type", "4")
            .header("x-rpc-app_version", OS_APP_VERSION)
            .header("x-rpc-language", "zh-cn")
            .header("Origin", "https://act.hoyolab.com")
            .header("Referer", "https://act.hoyolab.com/")
            .header("User-Agent", OS_UA)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        return parseAuthKeyResponse(req, role, isOverseas = true)
    }

    private fun parseAuthKeyResponse(
        req: Request,
        role: BoundGameRole,
        isOverseas: Boolean
    ): ParsedGachaUrl {
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw PassportApiException(resp.code, "申请抽卡凭证失败 (HTTP ${resp.code})")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (retcode != 0) {
                val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "未知错误"
                val hint = when (retcode) {
                    -100, 10001 -> "登录态已失效，请重新扫码/登录"
                    1016 -> "该游戏角色未绑定当前通行证（B服账号请使用下方抽卡链接 URL 同步）"
                    else -> "申请 authkey 失败 ($retcode): $msg"
                }
                throw PassportApiException(retcode, hint)
            }
            val data = root["data"]?.jsonObject
                ?: throw PassportApiException(-1, "未返回有效的 authkey 数据")
            val authKey = data["authkey"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (authKey.isBlank()) {
                throw PassportApiException(-1, "返回的 authkey 为空")
            }
            val authKeyVer = data["authkey_ver"]?.jsonPrimitive?.contentOrNull ?: "1"
            val signType = data["sign_type"]?.jsonPrimitive?.contentOrNull ?: "2"
            val encodedAuthKey = URLEncoder.encode(authKey, StandardCharsets.UTF_8.name())
                .replace("+", "%20")

            return ParsedGachaUrl(
                game = role.gameType,
                isOverseas = isOverseas,
                rawAuthKey = encodedAuthKey,
                authKeyVer = authKeyVer,
                signType = signType,
                gameBiz = role.gameBiz,
                lang = "zh-cn",
                region = role.region,
                extraQueryParams = emptyMap(),
                originalUrl = ""
            )
        }
    }

    // =========================================================================
    // 5. CN Web Token Exchange (SToken -> LToken / CookieToken for Daily Note)
    // =========================================================================

    suspend fun ensureCnWebTokens(
        session: SavedPassportSession,
        forceRefresh: Boolean = false
    ): Result<SavedPassportSession> = withContext(Dispatchers.IO) {
        runCatching {
            if (session.region != PassportRegion.CN_MIYOUSHE) {
                return@runCatching session
            }
            val needLtoken = forceRefresh || session.ltoken.isBlank()
            val needCookieToken = forceRefresh || session.cookieToken.isBlank()
            if (!needLtoken && !needCookieToken) {
                return@runCatching session
            }
            if (session.stoken.isBlank() || session.mid.isBlank()) {
                throw PassportApiException(
                    -100,
                    "缺少通行证 SToken 或 mid，请前往「同步」页重新使用米游社扫码登录"
                )
            }
            val newLtoken = if (needLtoken) {
                exchangeCnToken(session, dstTokenType = 2)
            } else {
                session.ltoken
            }
            val newCookieToken = if (needCookieToken) {
                exchangeCnToken(session, dstTokenType = 4)
            } else {
                session.cookieToken
            }
            session.copy(ltoken = newLtoken, cookieToken = newCookieToken)
        }
    }

    private fun exchangeCnToken(session: SavedPassportSession, dstTokenType: Int): String {
        val exchangeBody = buildJsonObject {
            put("dst_token_type", dstTokenType)
            put("mid", session.mid)
            put("src_token", buildJsonObject {
                put("token_type", 1)
                put("token", session.stoken)
            })
        }.toString()

        val exchangeReq = Request.Builder()
            .url("https://passport-api.miyoushe.com/account/ma-cn-session/app/exchange")
            .header("x-rpc-app_id", CN_PASSPORT_APP_ID)
            .header("x-rpc-client_type", "3")
            .header("x-rpc-device_id", session.deviceId)
            .header("x-rpc-game_biz", "hyp_cn")
            .header("DS", createDs2(CN_PASSPORT_SALT, exchangeBody))
            .header("User-Agent", CN_ROLE_UA)
            .post(exchangeBody.toRequestBody(jsonMediaType))
            .build()

        return httpClient.newCall(exchangeReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw PassportApiException(resp.code, "换取米游社网页凭据失败 (HTTP ${resp.code})")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (retcode != 0) {
                val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "登录态可能已失效"
                throw PassportApiException(retcode, "换取米游社网页凭据失败 ($retcode): $msg")
            }
            val tokenObj = root["data"]?.jsonObject?.get("token")?.jsonObject
            val tok = tokenObj?.get("token")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (tok.isBlank()) {
                throw PassportApiException(-100, "未获取到有效的网页凭据，请重新扫码登录")
            }
            tok
        }
    }

    // =========================================================================
    // Helpers (DS1, DS2, Cookie Parsing, GameBiz Mapping)
    // =========================================================================

    internal fun buildCnStokenCookieHeader(session: SavedPassportSession): String = buildString {
        if (session.aid.isNotBlank()) {
            append("stuid=").append(session.aid).append(';')
        }
        if (session.stoken.isNotBlank()) {
            append("stoken=").append(session.stoken).append(';')
        }
        if (session.mid.isNotBlank()) {
            append("mid=").append(session.mid).append(';')
        }
    }

    internal fun buildCnWebCookieHeader(session: SavedPassportSession): String = buildString {
        if (session.aid.isNotBlank()) {
            if (session.ltoken.isNotBlank()) {
                append("ltuid=").append(session.aid).append(';')
                append("ltoken=").append(session.ltoken).append(';')
                append("ltuid_v2=").append(session.aid).append(';')
                if (session.mid.isNotBlank()) {
                    append("ltmid_v2=").append(session.mid).append(';')
                }
                append("ltoken_v2=").append(session.ltoken).append(';')
            }
            if (session.cookieToken.isNotBlank()) {
                append("account_id=").append(session.aid).append(';')
                append("cookie_token=").append(session.cookieToken).append(';')
                append("account_id_v2=").append(session.aid).append(';')
                if (session.mid.isNotBlank()) {
                    append("account_mid_v2=").append(session.mid).append(';')
                }
                append("cookie_token_v2=").append(session.cookieToken).append(';')
            }
        }
    }

    internal fun buildOsCookieHeader(session: SavedPassportSession): String = buildString {
        if (session.aid.isNotBlank()) {
            append("account_id_v2=").append(session.aid).append(';')
            append("ltuid_v2=").append(session.aid).append(';')
        }
        if (session.mid.isNotBlank()) {
            append("account_mid_v2=").append(session.mid).append(';')
            append("ltmid_v2=").append(session.mid).append(';')
        }
        if (session.cookieToken.isNotBlank()) {
            append("cookie_token_v2=").append(session.cookieToken).append(';')
        }
        if (session.ltoken.isNotBlank()) {
            append("ltoken_v2=").append(session.ltoken).append(';')
        }
        if (session.stoken.isNotBlank()) {
            append("stoken=").append(session.stoken).append(';')
        }
    }

    internal fun createDs1(salt: String): String {
        val t = System.currentTimeMillis() / 1000L
        val chars = "0123456789abcdefghijklmnopqrstuvwxyz"
        val r = buildString(6) {
            repeat(6) {
                append(chars[secureRandom.nextInt(chars.length)])
            }
        }
        val sign = md5Hex("salt=$salt&t=$t&r=$r")
        return "$t,$r,$sign"
    }

    internal fun createDs2(salt: String, body: String, query: String = ""): String {
        val t = System.currentTimeMillis() / 1000L
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val r = buildString(6) {
            repeat(6) {
                append(chars[secureRandom.nextInt(chars.length)])
            }
        }
        val sign = md5Hex("salt=$salt&t=$t&r=$r&b=$body&q=$query")
        return "$t,$r,$sign"
    }

    /**
     * DS2 signing used by miHoYo / HoYoverse Game Record & Daily Note endpoints.
     * Matches Scighost/Starward DynamicSecret.CreateDS2: numeric r in [100000, 200000]
     * and lexicographically sorted query parameters.
     */
    internal fun createGameRecordDs2(
        salt: String,
        url: String,
        timestampSeconds: Long = System.currentTimeMillis() / 1000L,
        randomInt: Int = 100000 + secureRandom.nextInt(100001)
    ): String {
        val queryIdx = url.indexOf('?')
        val sortedQuery = if (queryIdx >= 0 && url.length > queryIdx + 1) {
            url.substring(queryIdx + 1)
                .substringBefore('#')
                .split('&')
                .filter { it.isNotBlank() }
                .sorted()
                .joinToString("&")
        } else {
            ""
        }
        val sign = md5Hex("salt=$salt&t=$timestampSeconds&r=$randomInt&b=&q=$sortedQuery")
        return "$timestampSeconds,$randomInt,$sign"
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun parseSetCookieHeaders(headers: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (header in headers) {
            val firstPair = header.substringBefore(';').trim()
            val idx = firstPair.indexOf('=')
            if (idx > 0) {
                val key = firstPair.substring(0, idx).trim()
                val value = firstPair.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    out[key] = value
                }
            }
        }
        return out
    }

    private fun parseCookieString(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        raw.split(';').forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val key = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    out[key] = value
                }
            }
        }
        return out
    }

    private fun mapGameBizToGameType(gameBiz: String): GameType? = when {
        gameBiz.startsWith("hk4e") -> GameType.GENSHIN
        gameBiz.startsWith("hkrpg") -> GameType.STAR_RAIL
        gameBiz.startsWith("nap") -> GameType.ZZZ
        else -> null
    }

    companion object {
        private const val CN_PASSPORT_APP_ID = "ddxf5qt290cg"
        private const val OS_PASSPORT_APP_ID = "ddxf6vlr1reo"
        internal const val CN_ROLE_APP_VERSION = "2.119.2"
        private const val CN_AUTHKEY_APP_VERSION = "2.111.0"
        internal const val OS_APP_VERSION = "4.24.0"

        // Verified salts aligned to their matching Miyoushe / HoYoLAB client versions
        // Referenced from Scighost/Starward (MIT License)
        private const val CN_APP_SALT1 = "24cf11fb14a84f0683e7cadf7c788ba2"
        private const val CN_LK2_SALT = "ce8dd6509bf20296fceb94793c8c10bd"
        internal const val CN_X4_SALT = "xV8v4Qu54lUKrEYFZkJhB8cuOh9Asafs"
        internal const val CN_X6_SALT = "t0qEgfub6cvueAPgR5m9aQWWVciEer7v"
        internal const val OS_WEB_SALT2 = "h4c1d6ywfq5bsbnbhm1bzq7bxzzv6srt"
        private const val CN_PASSPORT_SALT = "JwYDpKvLj6MrMqqYU6jTKF17KNO2PXoS"
        // Referenced from seriaati/genshin.py (MIT) and Ljzd-PRO/nonebot-plugin-mystool (MIT)
        internal const val CN_SIGNIN_SALT = "LyD1rXqMv2GJhnwdvCBjFOKGiKuLY3aO"
        internal const val CN_BBS_VERIFY_SALT = "b0EofkfMKq2saWV9fwux18J5vzcFTlex"

        internal const val CN_UA =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 miHoYoBBS/$CN_ROLE_APP_VERSION"
        private const val CN_ROLE_UA = CN_UA
        private const val CN_AUTHKEY_UA =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 miHoYoBBS/$CN_AUTHKEY_APP_VERSION"
        internal const val OS_UA =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 miHoYoBBSOversea/$OS_APP_VERSION"
    }
}
