package com.hoyogacha.app.data.remote

import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.GeetestProof
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class GameSignInfo(
    val isSigned: Boolean,
    val totalSignDays: Int,
    val todayAwardText: String = "",
    val updatedSession: SavedPassportSession? = null
)

sealed interface GameSignOutcome {
    data class Signed(
        val totalSignDays: Int = 0,
        val awardText: String = "",
        val updatedSession: SavedPassportSession? = null
    ) : GameSignOutcome

    data class AlreadySigned(
        val totalSignDays: Int = 0,
        val awardText: String = "",
        val updatedSession: SavedPassportSession? = null
    ) : GameSignOutcome

    data class NeedGeetest(
        val gt: String,
        val challenge: String,
        val fallbackWebUrl: String,
        val updatedSession: SavedPassportSession? = null
    ) : GameSignOutcome

    data class Failed(val message: String) : GameSignOutcome
}

internal data class GameSignEndpoint(
    val baseUrl: String,
    val actId: String,
    val signGame: String,
    val origin: String,
    val referer: String,
    val fallbackWebUrl: String
)

/**
 * Handles Miyoushe (CN) Game Benefit daily check-ins ONLY.
 * Intentionally excludes community forum tasks and any automated CAPTCHA-solving endpoints.
 *
 * Routes and signing salt referenced from:
 * - seriaati/genshin.py (MIT License): https://github.com/seriaati/genshin.py
 */
class CheckInRemoteClient(
    private val passportRemoteClient: PassportRemoteClient,
    private val dailyNoteRemoteClient: DailyNoteRemoteClient,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val monthlyAwardsCache = ConcurrentHashMap<String, List<String>>()

    suspend fun fetchGameSignInfo(
        session: SavedPassportSession,
        role: BoundGameRole
    ): Result<GameSignInfo> = withContext(Dispatchers.IO) {
        try {
            var activeSession = session
            var sessionUpdated = false
            val ensured = passportRemoteClient.ensureCnWebTokens(session).getOrThrow()
            if (ensured != session) {
                activeSession = ensured
                sessionUpdated = true
            }

            val endpoint = gameSignEndpoints(role.gameType)
            val deviceFp = dailyNoteRemoteClient.getCachedDeviceFpOrEmpty(activeSession.region, activeSession.deviceId)

            val root = try {
                requestGameSignInfo(activeSession, role, endpoint, deviceFp)
            } catch (e: PassportApiException) {
                if (e.retcode == -100 && activeSession.stoken.isNotBlank() && activeSession.mid.isNotBlank()) {
                    val refreshed = passportRemoteClient.ensureCnWebTokens(activeSession, forceRefresh = true).getOrThrow()
                    activeSession = refreshed
                    sessionUpdated = true
                    requestGameSignInfo(activeSession, role, endpoint, deviceFp)
                } else {
                    throw e
                }
            }

            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (retcode != 0) {
                val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "查询签到状态失败"
                throw PassportApiException(retcode, "$msg ($retcode)")
            }
            val data = root["data"]?.jsonObject
                ?: throw PassportApiException(-1, "签到状态返回为空")
            val isSign = (data["is_sign"] as? JsonPrimitive)?.booleanOrNull ?: false
            val totalDays = data["total_sign_day"]?.jsonPrimitive?.intOrNull ?: 0
            val awardIndex = if (isSign) (totalDays - 1) else totalDays
            val awardText = lookupAwardTextOrEmpty(activeSession, endpoint, deviceFp, awardIndex)
            Result.success(
                GameSignInfo(
                    isSigned = isSign,
                    totalSignDays = totalDays,
                    todayAwardText = awardText,
                    updatedSession = if (sessionUpdated) activeSession else null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun performGameBenefitSign(
        session: SavedPassportSession,
        role: BoundGameRole,
        proof: GeetestProof? = null
    ): GameSignOutcome = withContext(Dispatchers.IO) {
        try {
            var activeSession = session
            var sessionUpdated = false
            val ensured = passportRemoteClient.ensureCnWebTokens(session).getOrThrow()
            if (ensured != session) {
                activeSession = ensured
                sessionUpdated = true
            }

            val endpoint = gameSignEndpoints(role.gameType)
            val deviceFp = dailyNoteRemoteClient.getCachedDeviceFpOrEmpty(activeSession.region, activeSession.deviceId)

            var root = executeGameSignPost(activeSession, role, endpoint, deviceFp, proof)
            val firstRetcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (firstRetcode == -100 && activeSession.stoken.isNotBlank() && activeSession.mid.isNotBlank()) {
                val refreshed = passportRemoteClient.ensureCnWebTokens(activeSession, forceRefresh = true).getOrThrow()
                activeSession = refreshed
                sessionUpdated = true
                root = executeGameSignPost(activeSession, role, endpoint, deviceFp, proof)
            }

            val parsed = parseGameSignResponse(root, endpoint.fallbackWebUrl)
            val savedSession = if (sessionUpdated) activeSession else null
            when (parsed) {
                is GameSignOutcome.Signed -> {
                    val info = runCatching { requestGameSignInfo(activeSession, role, endpoint, deviceFp) }.getOrNull()
                    val data = info?.get("data")?.jsonObject
                    val totalDays = data?.get("total_sign_day")?.jsonPrimitive?.intOrNull ?: 0
                    val awardText = if (totalDays > 0) {
                        lookupAwardTextOrEmpty(activeSession, endpoint, deviceFp, totalDays - 1)
                    } else {
                        ""
                    }
                    GameSignOutcome.Signed(
                        totalSignDays = totalDays,
                        awardText = awardText,
                        updatedSession = savedSession
                    )
                }

                is GameSignOutcome.AlreadySigned -> {
                    val info = runCatching { requestGameSignInfo(activeSession, role, endpoint, deviceFp) }.getOrNull()
                    val data = info?.get("data")?.jsonObject
                    val totalDays = data?.get("total_sign_day")?.jsonPrimitive?.intOrNull ?: 0
                    val awardText = if (totalDays > 0) {
                        lookupAwardTextOrEmpty(activeSession, endpoint, deviceFp, totalDays - 1)
                    } else {
                        ""
                    }
                    GameSignOutcome.AlreadySigned(
                        totalSignDays = totalDays,
                        awardText = awardText,
                        updatedSession = savedSession
                    )
                }

                is GameSignOutcome.NeedGeetest -> parsed.copy(updatedSession = savedSession)
                is GameSignOutcome.Failed -> parsed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            GameSignOutcome.Failed(e.message ?: "游戏签到请求失败")
        }
    }

    private fun requestGameSignInfo(
        session: SavedPassportSession,
        role: BoundGameRole,
        endpoint: GameSignEndpoint,
        deviceFp: String
    ): JsonObject {
        val url = buildString {
            append(endpoint.baseUrl)
            append("/info?lang=zh-cn&act_id=")
            append(URLEncoder.encode(endpoint.actId, StandardCharsets.UTF_8.name()))
            append("&region=").append(URLEncoder.encode(role.region, StandardCharsets.UTF_8.name()))
            append("&uid=").append(URLEncoder.encode(role.gameUid, StandardCharsets.UTF_8.name()))
        }
        val reqBuilder = buildGameSignHeaders(session, endpoint, deviceFp, proof = null)
            .url(url)
            .get()
        return executeJson(reqBuilder.build())
    }

    private fun executeGameSignPost(
        session: SavedPassportSession,
        role: BoundGameRole,
        endpoint: GameSignEndpoint,
        deviceFp: String,
        proof: GeetestProof?
    ): JsonObject {
        val url = "${endpoint.baseUrl}/sign"
        val bodyJson = buildJsonObject {
            put("act_id", endpoint.actId)
            put("region", role.region)
            put("uid", role.gameUid)
            put("lang", "zh-cn")
        }.toString()

        val reqBuilder = buildGameSignHeaders(session, endpoint, deviceFp, proof)
            .url(url)
            .post(bodyJson.toRequestBody(jsonMediaType))
        return executeJson(reqBuilder.build())
    }

    private fun buildGameSignHeaders(
        session: SavedPassportSession,
        endpoint: GameSignEndpoint,
        deviceFp: String,
        proof: GeetestProof?
    ): Request.Builder {
        val cookie = passportRemoteClient.buildCnWebCookieHeader(session)
        if (cookie.isBlank()) {
            throw PassportApiException(-100, "缺少可用登录凭证，请前往「同步」页重新扫码登录")
        }

        val reqBuilder = Request.Builder()
            .header("Accept", "application/json")
            .header("Cookie", cookie)
            .header("Origin", endpoint.origin)
            .header("Referer", endpoint.referer)
            .header("x-rpc-signgame", endpoint.signGame)
            .header("x-rpc-device_id", session.deviceId)

        if (deviceFp.isNotBlank()) {
            reqBuilder.header("x-rpc-device_fp", deviceFp)
        }
        dailyNoteRemoteClient.addAndroidDeviceHeaders(reqBuilder)

        reqBuilder
            .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
            .header("x-rpc-client_type", "5")
            .header("x-rpc-channel", "miyousheluodi")
            .header("x-rpc-platform", "android")
            .header("DS", passportRemoteClient.createDs1(PassportRemoteClient.CN_SIGNIN_SALT))
            .header("User-Agent", PassportRemoteClient.CN_UA)

        if (proof != null) {
            reqBuilder
                .header("x-rpc-challenge", proof.challenge)
                .header("x-rpc-validate", proof.validate)
                .header("x-rpc-seccode", proof.seccode)
        }
        return reqBuilder
    }

    private fun lookupAwardTextOrEmpty(
        session: SavedPassportSession,
        endpoint: GameSignEndpoint,
        deviceFp: String,
        index: Int
    ): String {
        if (index < 0) return ""
        val monthKey = com.hoyogacha.app.data.local.CheckInCacheStore.todayBeijingDateKey().take(7)
        val cacheKey = "${monthKey}_${session.region.code}_${endpoint.actId}"
        val awards = monthlyAwardsCache[cacheKey] ?: run {
            val fetched = runCatching {
                val url = "${endpoint.baseUrl}/home?lang=zh-cn&act_id=${URLEncoder.encode(endpoint.actId, StandardCharsets.UTF_8.name())}"
                val req = buildGameSignHeaders(session, endpoint, deviceFp, proof = null)
                    .url(url)
                    .get()
                    .build()
                val root = executeJson(req)
                val list = root["data"]?.jsonObject?.get("awards") as? JsonArray ?: return@runCatching emptyList()
                list.mapNotNull { elem ->
                    val obj = elem as? JsonObject ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val cnt = obj["cnt"]?.jsonPrimitive?.intOrNull ?: 0
                    if (name.isNotBlank() && cnt > 0) "$name ×$cnt" else name.takeIf { it.isNotBlank() }
                }
            }.getOrDefault(emptyList())
            if (fetched.isNotEmpty()) {
                monthlyAwardsCache[cacheKey] = fetched
            }
            fetched
        }
        return awards.getOrNull(index).orEmpty()
    }

    private fun executeJson(req: Request): JsonObject {
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw PassportApiException(resp.code, "签到请求失败 (HTTP ${resp.code})")
            }
            return json.parseToJsonElement(raw).jsonObject
        }
    }

    companion object {
        internal fun gameSignEndpoints(game: GameType): GameSignEndpoint = when (game) {
            GameType.GENSHIN -> GameSignEndpoint(
                baseUrl = "https://api-takumi.mihoyo.com/event/luna/hk4e",
                actId = "e202311201442471",
                signGame = "hk4e",
                origin = "https://act.mihoyo.com",
                referer = "https://act.mihoyo.com/",
                fallbackWebUrl = "https://act.mihoyo.com/bbs/event/signin/hk4e/index.html?act_id=e202311201442471"
            )

            GameType.STAR_RAIL -> GameSignEndpoint(
                baseUrl = "https://api-takumi.mihoyo.com/event/luna/hkrpg",
                actId = "e202304121516551",
                signGame = "hkrpg",
                origin = "https://act.mihoyo.com",
                referer = "https://act.mihoyo.com/",
                fallbackWebUrl = "https://act.mihoyo.com/bbs/event/signin/hkrpg/index.html?act_id=e202304121516551"
            )

            GameType.ZZZ -> GameSignEndpoint(
                baseUrl = "https://act-nap-api.mihoyo.com/event/luna/zzz",
                actId = "e202406242138391",
                signGame = "zzz",
                origin = "https://act.mihoyo.com",
                referer = "https://act.mihoyo.com/",
                fallbackWebUrl = "https://act.mihoyo.com/bbs/event/signin/zzz/e202406242138391.html?act_id=e202406242138391"
            )
        }

        internal fun parseGameSignResponse(
            root: JsonObject,
            fallbackWebUrl: String = ""
        ): GameSignOutcome {
            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            val message = root["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
            return when (retcode) {
                -5003 -> GameSignOutcome.AlreadySigned()
                -100, 10001 -> GameSignOutcome.Failed("通行证登录态已失效，请前往「同步」页重新登录")
                0 -> {
                    val data = root["data"] as? JsonObject
                    val isRisk = (data?.get("is_risk") as? JsonPrimitive)?.booleanOrNull == true
                    val riskCode = data?.get("risk_code")?.jsonPrimitive?.intOrNull ?: 0
                    val successField = data?.get("success")?.jsonPrimitive?.intOrNull
                    val flaggedRisk = isRisk || riskCode != 0 || (successField != null && successField != 0)
                    if (flaggedRisk) {
                        val gt = data?.get("gt")?.jsonPrimitive?.contentOrNull.orEmpty()
                        val challenge = data?.get("challenge")?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (gt.isNotBlank() && challenge.isNotBlank()) {
                            GameSignOutcome.NeedGeetest(
                                gt = gt,
                                challenge = challenge,
                                fallbackWebUrl = fallbackWebUrl
                            )
                        } else {
                            GameSignOutcome.Failed("触发安全风控，请打开官方签到页手动签到")
                        }
                    } else {
                        GameSignOutcome.Signed()
                    }
                }

                else -> GameSignOutcome.Failed(
                    if (message.isNotBlank()) "$message ($retcode)" else "签到失败 ($retcode)"
                )
            }
        }
    }
}
