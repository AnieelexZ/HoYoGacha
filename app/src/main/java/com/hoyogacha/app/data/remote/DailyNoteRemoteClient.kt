package com.hoyogacha.app.data.remote

import android.os.Build
import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.PassportRegion
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.model.DailyNoteItemTone
import com.hoyogacha.app.model.DailyNoteMetricRow
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.GeetestProof
import com.hoyogacha.app.model.RoleDailyNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt
import kotlin.random.Random

data class DailyNoteFetchOutcome(
    val note: RoleDailyNote,
    val updatedSession: SavedPassportSession? = null
)

data class DailyNoteGeetestPrompt(
    val gt: String,
    val challenge: String,
    val challengeGame: String,
    val challengePage: String,
    val toolVersion: String,
    val origin: String,
    val referer: String,
    val challengeTrace: String,
    val fallbackWebUrl: String,
    val updatedSession: SavedPassportSession? = null
)

class DailyNoteNeedGeetestException(
    val prompt: DailyNoteGeetestPrompt,
    override val message: String
) : Exception(message)

/**
 * Fetches Real-Time Notes (实时便笺) for Genshin Impact, Honkai: Star Rail, and Zenless Zone Zero
 * using existing Miyoushe (CN) passport sessions.
 *
 * Endpoint routes, DS2 signing rules, device headers, risk-verify handling, and response schemas referenced from:
 * - Scighost/Starward (MIT License): https://github.com/Scighost/Starward
 * - UIGF-org/mihoyo-api-sdk (MIT License): https://github.com/UIGF-org/mihoyo-api-sdk
 * - seriaati/genshin.py (MIT License): https://github.com/seriaati/genshin.py (ZZZ 2.0 temple_running / auto_work fields)
 * - Ljzd-PRO/nonebot-plugin-mystool (MIT License): https://github.com/Ljzd-PRO/nonebot-plugin-mystool (CN widget endpoints)
 */
class DailyNoteRemoteClient(
    private val passportRemoteClient: PassportRemoteClient,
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
    private val deviceFpCache = ConcurrentHashMap<String, CachedDeviceFp>()
    private val deviceFpLock = Any()
    private val verifiedChallengeBySession = ConcurrentHashMap<String, CachedVerifiedChallenge>()

    private data class CachedDeviceFp(
        val fp: String,
        val fetchedAtMillis: Long
    )

    private data class CachedVerifiedChallenge(
        val challenge: String,
        val verifiedAtMillis: Long
    )

    private data class ApiCallResult(
        val data: JsonObject,
        val traceId: String
    )

    private class DailyNoteApiException(
        val retcode: Int,
        val traceId: String,
        override val message: String
    ) : Exception(message)

    internal data class AndroidDeviceMeta(
        val board: String,
        val brand: String,
        val hardware: String,
        val deviceType: String,
        val display: String,
        val hostname: String,
        val manufacturer: String,
        val productName: String,
        val model: String,
        val buildId: String,
        val fingerprint: String,
        val buildUser: String,
        val buildTimeMillis: String,
        val osVersion: String,
        val sdkVersion: String
    )

    internal fun resolveDeviceMeta(): AndroidDeviceMeta {
        val brand = safeBuildField { Build.BRAND } ?: "Xiaomi"
        val model = safeBuildField { Build.MODEL } ?: "2409BPN61C"
        val manufacturer = safeBuildField { Build.MANUFACTURER } ?: brand
        val board = safeBuildField { Build.BOARD } ?: "sun"
        val hardware = safeBuildField { Build.HARDWARE } ?: "qcom"
        val deviceType = safeBuildField { Build.DEVICE } ?: "dada"
        val buildId = safeBuildField { Build.ID } ?: "AQ3A.240812.002"
        val display = safeBuildField { Build.DISPLAY } ?: "OS2.0.105.0.VOCCNXM"
        val hostname = safeBuildField { Build.HOST } ?: "c5-miui-ota-bd118.bj"
        val productName = safeBuildField { Build.PRODUCT } ?: deviceType
        val osVersion = safeBuildField { Build.VERSION.RELEASE } ?: "15"
        val sdkVersion = try {
            Build.VERSION.SDK_INT.takeIf { it > 0 }?.toString()
        } catch (_: Throwable) {
            null
        } ?: "35"
        val fingerprint = safeBuildField { Build.FINGERPRINT }
            ?: "$brand/$productName/$deviceType:$osVersion/$buildId/$display:user/release-keys"
        val buildUser = safeBuildField { Build.USER } ?: "builder"
        val buildTimeMillis = try {
            Build.TIME.takeIf { it > 0L }?.toString()
        } catch (_: Throwable) {
            null
        } ?: "1730246400000"
        return AndroidDeviceMeta(
            board = board,
            brand = brand,
            hardware = hardware,
            deviceType = deviceType,
            display = display,
            hostname = hostname,
            manufacturer = manufacturer,
            productName = productName,
            model = model,
            buildId = buildId,
            fingerprint = fingerprint,
            buildUser = buildUser,
            buildTimeMillis = buildTimeMillis,
            osVersion = osVersion,
            sdkVersion = sdkVersion
        )
    }

    internal fun buildConsistentUserAgent(meta: AndroidDeviceMeta = resolveDeviceMeta()): String =
        "Mozilla/5.0 (Linux; Android ${meta.osVersion}; ${meta.model} Build/${meta.buildId}) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 " +
            "miHoYoBBS/${PassportRemoteClient.CN_ROLE_APP_VERSION}"

    internal fun addAndroidDeviceHeaders(reqBuilder: Request.Builder) {
        val meta = resolveDeviceMeta()
        val rawName = if (meta.model.startsWith(meta.manufacturer, ignoreCase = false)) {
            meta.model
        } else {
            "${meta.manufacturer} ${meta.model}".trim()
        }
        val displayName = if (rawName.isNotEmpty()) {
            rawName.substring(0, 1).uppercase() + rawName.substring(1)
        } else {
            rawName
        }
        if (displayName.isNotBlank()) {
            val encodedName = URLEncoder.encode(displayName, StandardCharsets.UTF_8.name())
            reqBuilder.header("x-rpc-device_name", encodedName)
        }
        if (meta.model.isNotBlank()) {
            reqBuilder.header("x-rpc-device_model", meta.model)
        }
        if (meta.osVersion.isNotBlank()) {
            reqBuilder.header("x-rpc-sys_version", meta.osVersion)
        }
    }

    suspend fun fetchRoleDailyNote(
        session: SavedPassportSession,
        role: BoundGameRole,
        allowWidgetFallback: Boolean = false,
        allowInteractiveVerify: Boolean = false,
        geetestProof: GeetestProof? = null,
        geetestPrompt: DailyNoteGeetestPrompt? = null
    ): Result<DailyNoteFetchOutcome> = withContext(Dispatchers.IO) {
        try {
            var activeSession = session
            var sessionUpdated = false

            val ensured = passportRemoteClient.ensureCnWebTokens(session).getOrThrow()
            if (ensured != session) {
                activeSession = ensured
                sessionUpdated = true
            }

            val deviceFp = getCachedDeviceFpOrEmpty(activeSession.region, activeSession.deviceId)

            if (geetestProof != null && geetestPrompt != null) {
                val verifiedChallenge = try {
                    verifyGameRecordGeetest(
                        session = activeSession,
                        deviceFp = deviceFp,
                        prompt = geetestPrompt,
                        proof = geetestProof
                    )
                } catch (verifyErr: Exception) {
                    if (allowWidgetFallback && activeSession.stoken.isNotBlank()) {
                        val widgetData = tryFetchCnWidgetFallback(activeSession, role, deviceFp)
                        if (widgetData != null) {
                            val note = parseDailyNote(
                                gameType = role.gameType,
                                data = widgetData,
                                uid = role.gameUid,
                                nowMillis = System.currentTimeMillis(),
                                fromWidgetFallback = true
                            )
                            return@withContext Result.success(
                                DailyNoteFetchOutcome(
                                    note = note,
                                    updatedSession = if (sessionUpdated) activeSession else null
                                )
                            )
                        }
                    }
                    throw verifyErr
                }
                if (verifiedChallenge.isNotBlank()) {
                    verifiedChallengeBySession[activeSession.sessionKey] = CachedVerifiedChallenge(
                        challenge = verifiedChallenge,
                        verifiedAtMillis = System.currentTimeMillis()
                    )
                }
            }

            val activeChallenge = getFreshVerifiedChallengeOrNull(activeSession.sessionKey)

            val data = try {
                requestDailyNoteData(activeSession, role, deviceFp, activeChallenge)
            } catch (e: DailyNoteApiException) {
                if (e.retcode == -100 && activeSession.stoken.isNotBlank() && activeSession.mid.isNotBlank()) {
                    val refreshed = passportRemoteClient
                        .ensureCnWebTokens(activeSession, forceRefresh = true)
                        .getOrThrow()
                    activeSession = refreshed
                    sessionUpdated = true
                    requestDailyNoteData(activeSession, role, deviceFp, activeChallenge)
                } else if (isRiskVerifyRetcode(e.retcode) || (geetestProof != null && e.retcode == -1)) {
                    verifiedChallengeBySession.remove(activeSession.sessionKey)
                    if (allowWidgetFallback && activeSession.stoken.isNotBlank()) {
                        val widgetData = tryFetchCnWidgetFallback(activeSession, role, deviceFp)
                        if (widgetData != null) {
                            val note = parseDailyNote(
                                gameType = role.gameType,
                                data = widgetData,
                                uid = role.gameUid,
                                nowMillis = System.currentTimeMillis(),
                                fromWidgetFallback = true
                            )
                            return@withContext Result.success(
                                DailyNoteFetchOutcome(
                                    note = note,
                                    updatedSession = if (sessionUpdated) activeSession else null
                                )
                            )
                        }
                    }

                    // Refresh validated DeviceFp once and retry for any risk-verify retcode (including ZZZ 10041)
                    invalidateDeviceFp(activeSession.region, activeSession.deviceId)
                    delay(600L)
                    val freshFp = getCachedDeviceFpOrEmpty(activeSession.region, activeSession.deviceId)
                    try {
                        requestDailyNoteData(activeSession, role, freshFp, challengeHeader = null)
                    } catch (retryErr: DailyNoteApiException) {
                        if (allowInteractiveVerify && isRiskVerifyRetcode(retryErr.retcode)) {
                            val prompt = tryCreateGameRecordVerification(
                                session = activeSession,
                                role = role,
                                deviceFp = freshFp,
                                traceId = retryErr.traceId.ifBlank { e.traceId },
                                updatedSession = if (sessionUpdated) activeSession else null
                            )
                            if (prompt != null) {
                                throw DailyNoteNeedGeetestException(
                                    prompt = prompt,
                                    message = retryErr.message
                                )
                            }
                        }
                        throw retryErr
                    }
                } else {
                    throw e
                }
            }

            val note = parseDailyNote(
                gameType = role.gameType,
                data = data,
                uid = role.gameUid,
                nowMillis = System.currentTimeMillis(),
                fromWidgetFallback = false
            )
            Result.success(
                DailyNoteFetchOutcome(
                    note = note,
                    updatedSession = if (sessionUpdated) activeSession else null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun getFreshVerifiedChallengeOrNull(sessionKey: String): String? {
        val cached = verifiedChallengeBySession[sessionKey] ?: return null
        if (System.currentTimeMillis() - cached.verifiedAtMillis > VERIFIED_CHALLENGE_TTL_MILLIS) {
            verifiedChallengeBySession.remove(sessionKey)
            return null
        }
        return cached.challenge.takeIf { it.isNotBlank() }
    }

    internal fun buildDailyNoteRequest(
        session: SavedPassportSession,
        role: BoundGameRole,
        deviceFp: String,
        challengeHeader: String? = null
    ): Request {
        val encodedRegion = URLEncoder.encode(role.region, StandardCharsets.UTF_8.name())
        val encodedUid = URLEncoder.encode(role.gameUid, StandardCharsets.UTF_8.name())

        val cookie = passportRemoteClient.buildCnWebCookieHeader(session)
        if (cookie.isBlank()) {
            throw DailyNoteApiException(-100, "", mapErrorMessage(-100, "缺少可用登录凭证"))
        }

        val ua = buildConsistentUserAgent()
        val reqBuilder = Request.Builder()
            .header("Accept", "application/json")
            .header("Cookie", cookie)
            .header("x-rpc-device_id", session.deviceId)
            .header("x-rpc-platform", "2")
            .header("User-Agent", ua)

        if (deviceFp.isNotBlank()) {
            reqBuilder.header("x-rpc-device_fp", deviceFp)
        }
        val meta = challengeRouteMetaFor(role.gameType)
        if (!challengeHeader.isNullOrBlank()) {
            reqBuilder
                .header("x-rpc-challenge", challengeHeader)
                .header("x-rpc-challenge_game", meta.game)
                .header("x-rpc-page", meta.page)
                .header("x-rpc-tool-verison", meta.toolVersion)
        }
        addAndroidDeviceHeaders(reqBuilder)

        when (role.gameType) {
            GameType.GENSHIN -> {
                val url = "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/dailyNote?role_id=$encodedUid&server=$encodedRegion"
                reqBuilder.url(url)
                    .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X4_SALT, url))
                    .header("Origin", "https://webstatic.mihoyo.com")
                    .header("Referer", "https://webstatic.mihoyo.com/")
                    .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
                    .header("x-rpc-client_type", "5")
                    .header("x-rpc-channel", "miyousheluodi")
                    .header("X-Requested-With", "com.mihoyo.hyperion")
            }

            GameType.STAR_RAIL -> {
                val url = "https://api-takumi-record.mihoyo.com/game_record/app/hkrpg/api/note?role_id=$encodedUid&server=$encodedRegion"
                reqBuilder.url(url)
                    .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X4_SALT, url))
                    .header("Origin", "https://webstatic.mihoyo.com")
                    .header("Referer", "https://webstatic.mihoyo.com/")
                    .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
                    .header("x-rpc-client_type", "5")
                    .header("x-rpc-channel", "miyousheluodi")
                    .header("X-Requested-With", "com.mihoyo.hyperion")
            }

            GameType.ZZZ -> {
                val url = "https://api-takumi-record.mihoyo.com/event/game_record_zzz/api/zzz/note?role_id=$encodedUid&server=$encodedRegion"
                reqBuilder.url(url)
                    .header("Origin", "https://act.mihoyo.com")
                    .header("Referer", "https://act.mihoyo.com/")
                    .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
                    .header("x-rpc-channel", "miyousheluodi")
                    .header("x-rpc-lang", "zh-cn")
                    .header("x-rpc-language", "zh-cn")
                    .header("X-Requested-With", "com.mihoyo.hyperion")
                if (challengeHeader.isNullOrBlank()) {
                    reqBuilder
                        .header("x-rpc-page", meta.page)
                        .header("x-rpc-tool-verison", meta.toolVersion)
                } else {
                    reqBuilder
                        .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X4_SALT, url))
                        .header("x-rpc-client_type", "5")
                }
            }
        }

        return reqBuilder.get().build()
    }

    private fun requestDailyNoteData(
        session: SavedPassportSession,
        role: BoundGameRole,
        deviceFp: String,
        challengeHeader: String? = null
    ): JsonObject = executeApiCall(
        buildDailyNoteRequest(session, role, deviceFp, challengeHeader)
    ).data

    private fun challengeRouteMetaFor(gameType: GameType): ChallengeRouteMeta = when (gameType) {
        GameType.GENSHIN -> ChallengeRouteMeta(
            game = "2",
            page = "v4.1.5-ys_#ys",
            toolVersion = "v4.1.5-ys",
            origin = "https://webstatic.mihoyo.com",
            referer = "https://webstatic.mihoyo.com/",
            fallbackWebUrl = "https://webstatic.mihoyo.com/app/community-game-records/index.html"
        )

        GameType.STAR_RAIL -> ChallengeRouteMeta(
            game = "6",
            page = "v1.4.1-rpg_#/rpg",
            toolVersion = "v1.4.1-rpg",
            origin = "https://webstatic.mihoyo.com",
            referer = "https://webstatic.mihoyo.com/",
            fallbackWebUrl = "https://webstatic.mihoyo.com/app/community-game-records/rpg/index.html"
        )

        GameType.ZZZ -> ChallengeRouteMeta(
            game = "8",
            page = "v1.0.14_#/zzz",
            toolVersion = "v1.0.14-zzz",
            origin = "https://act.mihoyo.com",
            referer = "https://act.mihoyo.com/",
            fallbackWebUrl = "https://act.mihoyo.com/app/zzz-game-record/index.html"
        )
    }

    internal fun buildCreateVerificationRequest(
        session: SavedPassportSession,
        role: BoundGameRole,
        deviceFp: String,
        traceId: String
    ): Request? {
        val cookie = passportRemoteClient.buildCnWebCookieHeader(session)
        if (cookie.isBlank()) return null

        val meta = challengeRouteMetaFor(role.gameType)
        val url = "https://api-takumi-record.mihoyo.com/game_record/app/card/wapi/createVerification?is_high=false"
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cookie", cookie)
            .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X4_SALT, url))
            .header("Origin", meta.origin)
            .header("Referer", meta.referer)
            .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
            .header("x-rpc-client_type", "5")
            .header("x-rpc-channel", "miyousheluodi")
            .header("x-rpc-platform", "2")
            .header("x-rpc-device_id", session.deviceId)
            .header("x-rpc-challenge_game", meta.game)
            .header("x-rpc-page", meta.page)
            .header("x-rpc-tool-verison", meta.toolVersion)
            .header("X-Requested-With", "com.mihoyo.hyperion")
            .header("User-Agent", buildConsistentUserAgent())

        if (deviceFp.isNotBlank()) {
            reqBuilder.header("x-rpc-device_fp", deviceFp)
        }
        if (traceId.isNotBlank()) {
            reqBuilder.header("x-rpc-challenge_trace", traceId)
        }
        addAndroidDeviceHeaders(reqBuilder)
        return reqBuilder.get().build()
    }

    private fun tryCreateGameRecordVerification(
        session: SavedPassportSession,
        role: BoundGameRole,
        deviceFp: String,
        traceId: String,
        updatedSession: SavedPassportSession?
    ): DailyNoteGeetestPrompt? {
        return try {
            val req = buildCreateVerificationRequest(session, role, deviceFp, traceId) ?: return null
            val meta = challengeRouteMetaFor(role.gameType)
            val data = executeApiCall(req).data
            val gt = data.str("gt")
            val challenge = data.str("challenge")
            if (gt.isBlank() || challenge.isBlank()) return null

            DailyNoteGeetestPrompt(
                gt = gt,
                challenge = challenge,
                challengeGame = meta.game,
                challengePage = meta.page,
                toolVersion = meta.toolVersion,
                origin = meta.origin,
                referer = meta.referer,
                challengeTrace = traceId,
                fallbackWebUrl = meta.fallbackWebUrl,
                updatedSession = updatedSession
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun buildVerifyVerificationRequest(
        session: SavedPassportSession,
        deviceFp: String,
        prompt: DailyNoteGeetestPrompt,
        proof: GeetestProof
    ): Request {
        val cookie = passportRemoteClient.buildCnWebCookieHeader(session)
        if (cookie.isBlank()) {
            throw DailyNoteApiException(-100, "", mapErrorMessage(-100, "缺少可用登录凭证"))
        }
        val url = "https://api-takumi-record.mihoyo.com/game_record/app/card/wapi/verifyVerification"
        val seccode = proof.seccode.ifBlank { "${proof.validate}|jordan" }
        val body = buildJsonObject {
            put("geetest_challenge", proof.challenge)
            put("geetest_validate", proof.validate)
            put("geetest_seccode", seccode)
        }.toString()

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cookie", cookie)
            .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X4_SALT, url, body = body))
            .header("Origin", prompt.origin)
            .header("Referer", prompt.referer)
            .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
            .header("x-rpc-client_type", "5")
            .header("x-rpc-channel", "miyousheluodi")
            .header("x-rpc-platform", "2")
            .header("x-rpc-device_id", session.deviceId)
            .header("x-rpc-challenge_game", prompt.challengeGame)
            .header("x-rpc-page", prompt.challengePage)
            .header("x-rpc-tool-verison", prompt.toolVersion)
            .header("X-Requested-With", "com.mihoyo.hyperion")
            .header("User-Agent", buildConsistentUserAgent())
            .post(body.toRequestBody(jsonMediaType))

        if (deviceFp.isNotBlank()) {
            reqBuilder.header("x-rpc-device_fp", deviceFp)
        }
        if (prompt.challengeTrace.isNotBlank()) {
            reqBuilder.header("x-rpc-challenge_trace", prompt.challengeTrace)
        }
        addAndroidDeviceHeaders(reqBuilder)
        return reqBuilder.build()
    }

    private fun verifyGameRecordGeetest(
        session: SavedPassportSession,
        deviceFp: String,
        prompt: DailyNoteGeetestPrompt,
        proof: GeetestProof
    ): String {
        val req = buildVerifyVerificationRequest(session, deviceFp, prompt, proof)
        val data = executeApiCall(req, stageLabel = "安全验证校验").data
        return data.str("challenge").ifBlank { proof.challenge }
    }

    private data class ChallengeRouteMeta(
        val game: String,
        val page: String,
        val toolVersion: String,
        val origin: String,
        val referer: String,
        val fallbackWebUrl: String
    )

    internal fun buildZzzWidgetRequest(
        session: SavedPassportSession,
        deviceFp: String,
        useAppWidgetStyle: Boolean = true
    ): Request? {
        val cookie = passportRemoteClient.buildCnStokenCookieHeader(session)
        if (cookie.isBlank()) return null
        val url = "https://api-takumi-record.mihoyo.com/event/game_record_zzz/api/zzz/widget"
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cookie", cookie)
            .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
            .header("x-rpc-channel", "miyousheluodi")
            .header("x-rpc-device_id", session.deviceId)
            .header("X-Requested-With", "com.mihoyo.hyperion")
            .header("User-Agent", buildConsistentUserAgent())

        if (deviceFp.isNotBlank()) {
            reqBuilder.header("x-rpc-device_fp", deviceFp)
        }
        addAndroidDeviceHeaders(reqBuilder)

        if (useAppWidgetStyle) {
            reqBuilder
                .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X6_SALT, url))
                .header("Origin", "https://app.mihoyo.com")
                .header("Referer", "https://app.mihoyo.com/")
                .header("x-rpc-client_type", "2")
                .header("x-rpc-verify_key", "bll8iq97cem8")
                .header("x-rpc-app_id", "bll8iq97cem8")
        } else {
            reqBuilder
                .header("Origin", "https://act.mihoyo.com")
                .header("Referer", "https://act.mihoyo.com/")
                .header("x-rpc-platform", "2")
                .header("x-rpc-page", "v1.0.14_#/zzz")
                .header("x-rpc-lang", "zh-cn")
                .header("x-rpc-language", "zh-cn")
        }
        return reqBuilder.get().build()
    }

    private fun tryFetchCnWidgetFallback(
        session: SavedPassportSession,
        role: BoundGameRole,
        deviceFp: String
    ): JsonObject? {
        val cookie = passportRemoteClient.buildCnStokenCookieHeader(session)
        if (cookie.isBlank()) return null

        if (role.gameType == GameType.ZZZ) {
            val primaryReq = buildZzzWidgetRequest(session, deviceFp, useAppWidgetStyle = true)
            if (primaryReq != null) {
                val primaryData = try {
                    executeApiCall(primaryReq).data
                } catch (_: Exception) {
                    null
                }
                if (primaryData != null) return primaryData
            }
            val secondaryReq = buildZzzWidgetRequest(session, deviceFp, useAppWidgetStyle = false)
            if (secondaryReq != null) {
                return try {
                    executeApiCall(secondaryReq).data
                } catch (_: Exception) {
                    null
                }
            }
            return null
        }

        val reqBuilder = when (role.gameType) {
            GameType.GENSHIN -> {
                val url = "https://api-takumi-record.mihoyo.com/game_record/genshin/aapi/widget/v2"
                Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("Cookie", cookie)
                    .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X6_SALT, url))
                    .header("Referer", "https://app.mihoyo.com/")
                    .header("x-rpc-app_version", PassportRemoteClient.CN_ROLE_APP_VERSION)
                    .header("x-rpc-client_type", "2")
                    .header("x-rpc-channel", "miyousheluodi")
                    .header("x-rpc-device_id", session.deviceId)
                    .header("User-Agent", PassportRemoteClient.CN_UA)
                    .also { builder ->
                        if (deviceFp.isNotBlank()) {
                            builder.header("x-rpc-device_fp", deviceFp)
                        }
                    }
            }

            GameType.STAR_RAIL -> {
                val url = "https://api-takumi-record.mihoyo.com/game_record/app/hkrpg/aapi/widget"
                Request.Builder()
                    .url(url)
                    .header("Accept", "*/*")
                    .header("Cookie", cookie)
                    .header("DS", passportRemoteClient.createGameRecordDs2(PassportRemoteClient.CN_X6_SALT, url))
                    .header("Referer", "https://app.mihoyo.com")
                    .header("x-rpc-app_version", "2.63.1")
                    .header("x-rpc-channel", "appstore")
                    .header("x-rpc-client_type", "2")
                    .header("x-rpc-device_model", "iPhone10,2")
                    .header("x-rpc-device_name", "iPhone")
                    .header("x-rpc-sys_version", "16.2")
                    .header("User-Agent", "WidgetExtension/231 CFNetwork/1390 Darwin/22.0.0")
            }

            GameType.ZZZ -> return null
        }

        return try {
            executeApiCall(reqBuilder.get().build()).data
        } catch (_: Exception) {
            null
        }
    }

    private fun executeApiCall(req: Request, stageLabel: String = "获取实时便笺"): ApiCallResult {
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val traceId = resp.header("x-trace-id").orEmpty()
            if (!resp.isSuccessful) {
                throw DailyNoteApiException(resp.code, traceId, "${stageLabel}失败 (HTTP ${resp.code})")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (retcode != 0) {
                val msg = root["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "${stageLabel}失败"
                throw DailyNoteApiException(retcode, traceId, mapErrorMessage(retcode, msg))
            }
            val data = root["data"]?.jsonObject
                ?: throw DailyNoteApiException(-1, traceId, "${stageLabel}返回数据为空")
            return ApiCallResult(data = data, traceId = traceId)
        }
    }

    private fun deviceFpCacheKey(region: PassportRegion, deviceId: String): String =
        "${region.code}::$deviceId"

    private fun invalidateDeviceFp(region: PassportRegion, deviceId: String) {
        deviceFpCache.remove(deviceFpCacheKey(region, deviceId))
    }

    internal fun getCachedDeviceFpOrEmpty(region: PassportRegion, deviceId: String): String {
        val key = deviceFpCacheKey(region, deviceId)
        val now = System.currentTimeMillis()
        val existing = deviceFpCache[key]
        if (existing != null && isValidDeviceFp(existing.fp) && (now - existing.fetchedAtMillis) < DEVICE_FP_TTL_MILLIS) {
            return existing.fp
        }
        return synchronized(deviceFpLock) {
            val recheck = deviceFpCache[key]
            val currentNow = System.currentTimeMillis()
            if (recheck != null && isValidDeviceFp(recheck.fp) && (currentNow - recheck.fetchedAtMillis) < DEVICE_FP_TTL_MILLIS) {
                return@synchronized recheck.fp
            }
            val fp = fetchDeviceFpOrEmpty(region, deviceId)
            if (isValidDeviceFp(fp)) {
                deviceFpCache[key] = CachedDeviceFp(fp = fp, fetchedAtMillis = currentNow)
                fp
            } else {
                ""
            }
        }
    }

    internal fun buildDeviceFpRequestBody(
        deviceId: String,
        meta: AndroidDeviceMeta = resolveDeviceMeta(),
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val androidId = deriveAndroidId(deviceId)
        val oaid = UUID.nameUUIDFromBytes("oaid:$deviceId".toByteArray(StandardCharsets.UTF_8)).toString()
        val vaid = passportRemoteClient.md5Hex("vaid:$deviceId")
        val sdCapacity = 469679
        val sdRemain = (sdCapacity * Random.nextDouble(0.35, 0.65)).toInt()
        val batteryStatus = Random.nextInt(35, 96)
        val chargeStatus = if (batteryStatus < 50) 1 else 0
        val installTimeDiff = nowMillis - Random.nextLong(14L * 24 * 3600 * 1000, 120L * 24 * 3600 * 1000)

        val ax = Random.nextDouble(-0.8, 0.8)
        val ay = Random.nextDouble(-0.8, 0.8)
        val az = Random.nextDouble(0.4, 1.0)
        val aLen = sqrt(ax * ax + ay * ay + az * az).coerceAtLeast(1e-6)
        val gMag = Random.nextDouble(9.65, 9.85)
        val accelerometer = String.format(
            Locale.US,
            "%.9fx%.9fx%.9f",
            ax / aLen * gMag,
            ay / aLen * gMag,
            az / aLen * gMag
        )

        val mx = Random.nextDouble(-1.0, 1.0)
        val my = Random.nextDouble(-1.0, 1.0)
        val mz = Random.nextDouble(-1.0, 1.0)
        val mLen = sqrt(mx * mx + my * my + mz * mz).coerceAtLeast(1e-6)
        val mMag = Random.nextDouble(40.0, 58.0)
        val magnetometer = String.format(
            Locale.US,
            "%.4fx%.4fx%.4f",
            mx / mLen * mMag,
            my / mLen * mMag,
            mz / mLen * mMag
        )

        val gyroscope = String.format(
            Locale.US,
            "%.6fx%.6fx%.6f",
            Random.nextDouble(-0.015, 0.015),
            Random.nextDouble(-0.015, 0.015),
            Random.nextDouble(-0.015, 0.015)
        )

        val extFields = buildJsonObject {
            put("androidId", androidId)
            put("serialNumber", "unknown")
            put("board", meta.board)
            put("brand", meta.brand)
            put("hardware", meta.hardware)
            put("cpuType", "arm64-v8a")
            put("deviceType", meta.deviceType)
            put("display", meta.display)
            put("hostname", meta.hostname)
            put("manufacturer", meta.manufacturer)
            put("productName", meta.productName)
            put("model", meta.model)
            put("deviceInfo", meta.fingerprint)
            put("sdkVersion", meta.sdkVersion)
            put("osVersion", meta.osVersion)
            put("devId", "REL")
            put("buildTags", "release-keys")
            put("buildType", "user")
            put("buildUser", meta.buildUser)
            put("buildTime", meta.buildTimeMillis)
            put("screenSize", "1200x2670")
            put("vendor", "中国移动")
            put("romCapacity", "512")
            put("ramCapacity", sdCapacity.toString())
            put("appMemory", "512")
            put("isTablet", 0)
            put("simState", 5)
            put("ui_mode", "UI_MODE_TYPE_NORMAL")
            put("sdCapacity", sdCapacity)
            put("hasKeyboard", 0)
            put("appInstallTimeDiff", installTimeDiff)
            put("appUpdateTimeDiff", installTimeDiff)
            put("deviceName", "${meta.manufacturer} ${meta.model}".trim())
            put("oaid", oaid)
            put("vaid", vaid)
            put("aaid", "")
            put("packageName", "com.mihoyo.hyperion")
            put("packageVersion", "2.44.0")
            put("networkType", "WiFi")
            put("romRemain", Random.nextInt(96, 320).toString())
            put("ramRemain", sdRemain.toString())
            put("accelerometer", accelerometer)
            put("magnetometer", magnetometer)
            put("gyroscope", gyroscope)
            put("sdRemain", sdRemain)
            put("ringMode", 2)
            put("isAirMode", 0)
            put("batteryStatus", batteryStatus)
            put("chargeStatus", chargeStatus)
            put("isRoot", 0)
            put("debugStatus", 0)
            put("proxyStatus", 0)
            put("emulatorStatus", 0)
            put("isMockLocation", 0)
        }.toString()

        return buildJsonObject {
            put("device_id", androidId)
            put("seed_id", UUID.randomUUID().toString())
            put("seed_time", nowMillis.toString())
            put("platform", "2")
            put("device_fp", Random.nextLong(1_000_000_000L, 9_999_999_999L).toString())
            put("app_name", "bbs_cn")
            put("ext_fields", extFields)
            put("bbs_device_id", deviceId)
        }.toString()
    }

    private fun deriveAndroidId(deviceId: String): String =
        passportRemoteClient.md5Hex("androidId:$deviceId").take(16)

    private fun fetchDeviceFpOrEmpty(
        @Suppress("UNUSED_PARAMETER") region: PassportRegion,
        deviceId: String
    ): String {
        return try {
            val endpoint = "https://public-data-api.mihoyo.com/device-fp/api/getFp"
            val body = buildDeviceFpRequestBody(deviceId = deviceId)

            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .header("User-Agent", buildConsistentUserAgent())
                .post(body.toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val raw = resp.body?.string().orEmpty()
                parseValidatedDeviceFp(raw).orEmpty()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun safeBuildField(getter: () -> String?): String? {
        return try {
            getter()?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val DEVICE_FP_TTL_MILLIS = 12L * 3600L * 1000L
        private const val VERIFIED_CHALLENGE_TTL_MILLIS = 10L * 60L * 1000L
        private val VALID_DEVICE_FP_REGEX = Regex("^[A-Za-z0-9]{6,64}$")
        private val DEVICE_FP_JSON = Json { ignoreUnknownKeys = true; isLenient = true }
        private val RISK_VERIFY_RETCODES = setOf(1034, 5003, 10035, 10041)
        private val TIME_HH_MM = DateTimeFormatter.ofPattern("HH:mm")
        private val DATE_M_D = DateTimeFormatter.ofPattern("M月d日")

        internal fun isRiskVerifyRetcode(retcode: Int): Boolean = retcode in RISK_VERIFY_RETCODES

        internal fun isValidDeviceFp(fp: String): Boolean {
            val trimmed = fp.trim()
            return VALID_DEVICE_FP_REGEX.matches(trimmed) && !trimmed.all { it == '0' }
        }

        internal fun parseValidatedDeviceFp(rawBody: String): String? = try {
            val root = DEVICE_FP_JSON.parseToJsonElement(rawBody).jsonObject
            if (root["retcode"]?.jsonPrimitive?.intOrNull != 0) return null
            val data = root["data"]?.jsonObject ?: return null
            val dataCode = data["code"]?.jsonPrimitive?.intOrNull
            if (dataCode != null && dataCode != 200) return null
            val fp = data["device_fp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            fp.takeIf { isValidDeviceFp(it) }
        } catch (_: Exception) {
            null
        }

        internal fun mapErrorMessage(retcode: Int, rawMessage: String): String = when (retcode) {
            10102 -> "该角色未在米游社开启实时便笺权限，请在米游社 App 战绩页开启实时便笺开关"
            1034, 5003, 10035, 10041 -> "触发米游社安全验证 ($retcode)，请稍后点击右上角刷新，或打开米游社 App 查看一次实时便笺后再刷新"
            -100, 10001 -> "通行证登录态已失效，请前往「同步」页重新扫码登录"
            10104 -> "角色信息不存在或尚未开启战绩数据"
            else -> "$rawMessage ($retcode)"
        }

        internal fun parseDailyNote(
            gameType: GameType,
            data: JsonObject,
            uid: String,
            nowMillis: Long,
            fromWidgetFallback: Boolean = false
        ): RoleDailyNote = when (gameType) {
            GameType.GENSHIN -> parseGenshinDailyNote(data, uid, nowMillis, fromWidgetFallback)
            GameType.STAR_RAIL -> parseStarRailDailyNote(data, uid, nowMillis, fromWidgetFallback)
            GameType.ZZZ -> parseZzzDailyNote(data, uid, nowMillis, fromWidgetFallback)
        }

        internal fun parseGenshinDailyNote(
            data: JsonObject,
            uid: String,
            nowMillis: Long,
            fromWidgetFallback: Boolean = false,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): RoleDailyNote {
            val currentResin = data.int("current_resin")
            val maxResin = data.int("max_resin", 200)
            val recoverySeconds = data.long("resin_recovery_time")
            val isFull = currentResin >= maxResin || recoverySeconds <= 0L

            val metrics = ArrayList<DailyNoteMetricRow>(6)

            // 1. 探索派遣
            val expList = data["expeditions"] as? JsonArray
            val currentExp = data.int("current_expedition_num", expList?.size ?: 0)
            val maxExp = data.int("max_expedition_num", currentExp)
            if (maxExp > 0 || !expList.isNullOrEmpty()) {
                val finishedExp = expList?.count { elem ->
                    (elem as? JsonObject)?.str("status").equals("Finished", ignoreCase = true)
                } ?: 0
                val totalDisplay = if (currentExp > 0) currentExp else maxExp
                val allFinished = totalDisplay > 0 && finishedExp >= totalDisplay
                metrics.add(
                    DailyNoteMetricRow(
                        label = "探索派遣",
                        value = "$finishedExp/$totalDisplay",
                        subValue = when {
                            allFinished -> "可领取"
                            currentExp in 1 until maxExp -> "空位 ${maxExp - currentExp}"
                            totalDisplay > 0 -> "进行中"
                            else -> ""
                        },
                        tone = when {
                            allFinished -> DailyNoteItemTone.POSITIVE
                            currentExp < maxExp -> DailyNoteItemTone.WARNING
                            else -> DailyNoteItemTone.NORMAL
                        }
                    )
                )
            }

            // 2. 洞天财瓮
            val curCoin = data.int("current_home_coin")
            val maxCoin = data.int("max_home_coin")
            if (maxCoin > 0) {
                val coinFull = curCoin >= maxCoin
                metrics.add(
                    DailyNoteMetricRow(
                        label = "洞天财瓮",
                        value = "$curCoin/$maxCoin",
                        subValue = if (coinFull) "已满" else "",
                        tone = if (coinFull) DailyNoteItemTone.WARNING else DailyNoteItemTone.NORMAL
                    )
                )
            }

            // 3. 每日委托奖励
            val finishedTask = data.int("finished_task_num")
            val totalTask = data.int("total_task_num", 4)
            val extraRewardReceived = data.bool("is_extra_task_reward_received")
            val taskDone = finishedTask >= totalTask && totalTask > 0
            metrics.add(
                DailyNoteMetricRow(
                    label = "每日委托",
                    value = "$finishedTask/$totalTask",
                    subValue = when {
                        extraRewardReceived -> "已领奖"
                        taskDone -> "待领奖"
                        else -> ""
                    },
                    tone = when {
                        extraRewardReceived -> DailyNoteItemTone.POSITIVE
                        taskDone -> DailyNoteItemTone.WARNING
                        else -> DailyNoteItemTone.NORMAL
                    }
                )
            )

            // 4. 周本减半次数
            val remainDiscount = data.int("remain_resin_discount_num")
            val discountLimit = data.int("resin_discount_num_limit")
            if (discountLimit > 0) {
                metrics.add(
                    DailyNoteMetricRow(
                        label = "周本减半",
                        value = "$remainDiscount/$discountLimit",
                        tone = if (remainDiscount == 0) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.WARNING
                    )
                )
            }

            // 5. 砺行修远
            val weekActive = data["week_active_progress"] as? JsonObject
            if (weekActive != null && weekActive.bool("unlock") && weekActive.bool("is_active_period")) {
                val periodCur = weekActive.int("period_progress_current")
                val periodTotal = weekActive.int("period_progress_total")
                val weekCur = weekActive.int("progress_current")
                val weekTotal = weekActive.int("progress_total")
                metrics.add(
                    DailyNoteMetricRow(
                        label = "砺行修远",
                        value = "本期 $periodCur/$periodTotal",
                        subValue = if (weekTotal > 0) "本周 $weekCur/$weekTotal" else "",
                        tone = if (weekTotal > 0 && weekCur >= weekTotal) {
                            DailyNoteItemTone.POSITIVE
                        } else {
                            DailyNoteItemTone.ACCENT
                        }
                    )
                )
            }

            return RoleDailyNote(
                gameType = GameType.GENSHIN,
                uid = uid,
                staminaLabel = "原粹树脂",
                currentStamina = currentResin,
                maxStamina = maxResin,
                recoveryText = if (isFull) {
                    "已全部恢复"
                } else {
                    formatRecoverySummary(
                        remainSeconds = recoverySeconds,
                        nowMillis = nowMillis,
                        zoneId = zoneId
                    )
                },
                isStaminaFull = isFull,
                metrics = metrics,
                fetchedAtMillis = nowMillis,
                fromWidgetFallback = fromWidgetFallback
            )
        }

        internal fun parseStarRailDailyNote(
            data: JsonObject,
            uid: String,
            nowMillis: Long,
            fromWidgetFallback: Boolean = false,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): RoleDailyNote {
            val currentStamina = data.int("current_stamina")
            val maxStamina = data.int("max_stamina", 300)
            val recoverSeconds = data.long("stamina_recover_time")
            val fullTs = data.long("stamina_full_ts").takeIf { it > 0L }
            val isFull = currentStamina >= maxStamina || recoverSeconds <= 0L
            val reserveStamina = data.int("current_reserve_stamina")

            val metrics = ArrayList<DailyNoteMetricRow>(4)

            // 1. 每日实训
            val curTrain = data.int("current_train_score")
            val maxTrain = data.int("max_train_score", 500)
            metrics.add(
                DailyNoteMetricRow(
                    label = "每日实训",
                    value = "$curTrain/$maxTrain",
                    tone = if (maxTrain > 0 && curTrain >= maxTrain) {
                        DailyNoteItemTone.POSITIVE
                    } else {
                        DailyNoteItemTone.WARNING
                    }
                )
            )

            // 2. 历战余响剩余
            val cocoonCnt = data.int("weekly_cocoon_cnt")
            val cocoonLimit = data.int("weekly_cocoon_limit")
            if (cocoonLimit > 0) {
                metrics.add(
                    DailyNoteMetricRow(
                        label = "历战余响剩余",
                        value = "$cocoonCnt/$cocoonLimit",
                        tone = if (cocoonCnt == 0) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.WARNING
                    )
                )
            }

            // 3. 周期积分 (优先 period_score，其次差分宇宙)
            val periodMax = data.int("period_max_score")
            val periodCur = data.int("period_score")
            val rogueMax = data.int("rogue_tourn_weekly_max")
            val rogueCur = data.int("rogue_tourn_weekly_cur")
            when {
                periodMax > 0 -> {
                    metrics.add(
                        DailyNoteMetricRow(
                            label = "周期积分",
                            value = "$periodCur/$periodMax",
                            tone = if (periodCur >= periodMax) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.WARNING
                        )
                    )
                }

                rogueMax > 0 -> {
                    metrics.add(
                        DailyNoteMetricRow(
                            label = "周期积分",
                            value = "$rogueCur/$rogueMax",
                            tone = if (rogueCur >= rogueMax) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.WARNING
                        )
                    )
                }
            }

            // 4. 委托派遣 (兼容官方拼写 accepted_epedition_num)
            val totalExp = data.int("total_expedition_num")
            val acceptedExp = if (data.containsKey("accepted_epedition_num")) {
                data.int("accepted_epedition_num")
            } else {
                data.int("accepted_expedition_num")
            }
            val expList = data["expeditions"] as? JsonArray
            if (totalExp > 0) {
                val finishedExp = expList?.count { elem ->
                    (elem as? JsonObject)?.str("status").equals("Finished", ignoreCase = true)
                } ?: 0
                val allFinished = acceptedExp > 0 && finishedExp >= acceptedExp
                metrics.add(
                    DailyNoteMetricRow(
                        label = "委托派遣",
                        value = "$finishedExp/$totalExp",
                        subValue = when {
                            allFinished -> "可领取"
                            acceptedExp > 0 -> "进行中"
                            else -> "未派遣"
                        },
                        tone = when {
                            allFinished -> DailyNoteItemTone.POSITIVE
                            acceptedExp < totalExp -> DailyNoteItemTone.WARNING
                            else -> DailyNoteItemTone.NORMAL
                        }
                    )
                )
            }

            return RoleDailyNote(
                gameType = GameType.STAR_RAIL,
                uid = uid,
                staminaLabel = "开拓力",
                currentStamina = currentStamina,
                maxStamina = maxStamina,
                recoveryText = if (isFull) {
                    "已全部恢复"
                } else {
                    formatRecoverySummary(
                        remainSeconds = recoverSeconds,
                        nowMillis = nowMillis,
                        fullTsSeconds = fullTs,
                        zoneId = zoneId
                    )
                },
                isStaminaFull = isFull,
                secondaryStaminaLabel = "后备开拓力",
                secondaryStaminaValue = reserveStamina.toString(),
                metrics = metrics,
                fetchedAtMillis = nowMillis,
                fromWidgetFallback = fromWidgetFallback
            )
        }

        internal fun parseZzzDailyNote(
            data: JsonObject,
            uid: String,
            nowMillis: Long,
            fromWidgetFallback: Boolean = false,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): RoleDailyNote {
            val energy = data["energy"] as? JsonObject
            val progress = energy?.get("progress") as? JsonObject
            val currentEnergy = progress?.int("current") ?: 0
            val maxEnergy = progress?.int("max", 240) ?: 240
            val restoreSeconds = energy?.long("restore") ?: 0L
            val dayType = energy?.int("day_type")
            val hour = energy?.int("hour")
            val minute = energy?.int("minute")
            val isFull = currentEnergy >= maxEnergy || restoreSeconds <= 0L

            val metrics = ArrayList<DailyNoteMetricRow>(6)

            // 1. 今日活跃度
            val vitality = data["vitality"] as? JsonObject
            if (vitality != null) {
                val cur = vitality.int("current")
                val max = vitality.int("max", 400)
                metrics.add(
                    DailyNoteMetricRow(
                        label = "今日活跃度",
                        value = "$cur/$max",
                        tone = if (max > 0 && cur >= max) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.WARNING
                    )
                )
            }

            // 2. 刮刮卡 / 占卜
            val cardSign = data.str("card_sign")
            if (cardSign.isNotBlank()) {
                val done = cardSign == "CardSignDone"
                metrics.add(
                    DailyNoteMetricRow(
                        label = "刮刮卡 / 占卜",
                        value = if (done) "已完成" else "未完成",
                        tone = if (done) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.WARNING
                    )
                )
            }

            // 3. 录像店经营
            val saleState = (data["vhs_sale"] as? JsonObject)?.str("sale_state").orEmpty()
            if (saleState.isNotBlank()) {
                val (labelText, tone) = when (saleState) {
                    "SaleStateDoing" -> "营业中" to DailyNoteItemTone.POSITIVE
                    "SaleStateDone" -> "待结算" to DailyNoteItemTone.WARNING
                    "SaleStateNo" -> "等待营业" to DailyNoteItemTone.WARNING
                    else -> saleState to DailyNoteItemTone.NORMAL
                }
                metrics.add(
                    DailyNoteMetricRow(
                        label = "录像店经营",
                        value = labelText,
                        tone = tone
                    )
                )
            }

            // 4. 零号空洞悬赏委托（兼容小组件 s2_bounty_commission）
            val primaryBounty = data["bounty_commission"] as? JsonObject
            val s2Bounty = data["s2_bounty_commission"] as? JsonObject
            val bounty = when {
                primaryBounty != null && primaryBounty.int("total") > 0 -> primaryBounty
                s2Bounty != null && s2Bounty.int("total") > 0 -> s2Bounty
                else -> primaryBounty ?: s2Bounty
            }
            if (bounty != null) {
                val num = bounty.int("num")
                val total = bounty.int("total")
                if (total > 0) {
                    metrics.add(
                        DailyNoteMetricRow(
                            label = "悬赏委托",
                            value = "$num/$total",
                            tone = if (num >= total) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.NORMAL
                        )
                    )
                }
            }

            // 5. 丽都周纪积分
            val weekly = data["weekly_task"] as? JsonObject
            if (weekly != null) {
                val curPoint = weekly.int("cur_point")
                val maxPoint = weekly.int("max_point")
                if (maxPoint > 0) {
                    metrics.add(
                        DailyNoteMetricRow(
                            label = "丽都周纪",
                            value = "$curPoint/$maxPoint",
                            tone = if (curPoint >= maxPoint) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.NORMAL
                        )
                    )
                }
            }

            // 6. 百通宝 / 随便观自动托管
            val temple = data["temple_running"] as? JsonObject
            if (temple != null) {
                val curCurrency = temple.int("current_currency")
                val maxCurrency = temple.int("weekly_currency_max")
                if (maxCurrency > 0) {
                    metrics.add(
                        DailyNoteMetricRow(
                            label = "百通宝",
                            value = "$curCurrency/$maxCurrency",
                            tone = if (curCurrency >= maxCurrency) DailyNoteItemTone.POSITIVE else DailyNoteItemTone.WARNING
                        )
                    )
                }
                val autoWork = temple["auto_work"] as? JsonObject
                if (autoWork != null) {
                    val ended = autoWork.bool("auto_work_ended")
                    val running = autoWork.bool("is_auto_work_running")
                    val (statusText, tone) = when {
                        ended -> "待结算" to DailyNoteItemTone.WARNING
                        running -> "托管中" to DailyNoteItemTone.POSITIVE
                        else -> "空闲" to DailyNoteItemTone.NORMAL
                    }
                    metrics.add(
                        DailyNoteMetricRow(
                            label = "随便观托管",
                            value = statusText,
                            tone = tone
                        )
                    )
                }
            }

            return RoleDailyNote(
                gameType = GameType.ZZZ,
                uid = uid,
                staminaLabel = "电量",
                currentStamina = currentEnergy,
                maxStamina = maxEnergy,
                recoveryText = if (isFull) {
                    "已全部恢复"
                } else {
                    formatRecoverySummary(
                        remainSeconds = restoreSeconds,
                        nowMillis = nowMillis,
                        dayType = dayType,
                        hour = hour,
                        minute = minute,
                        zoneId = zoneId
                    )
                },
                isStaminaFull = isFull,
                metrics = metrics,
                fetchedAtMillis = nowMillis,
                fromWidgetFallback = fromWidgetFallback
            )
        }

        internal fun formatRecoverySummary(
            remainSeconds: Long,
            nowMillis: Long,
            fullTsSeconds: Long? = null,
            dayType: Int? = null,
            hour: Int? = null,
            minute: Int? = null,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): String {
            if (remainSeconds <= 0L && dayType != 2) {
                return "已全部恢复"
            }
            val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
            if (dayType != null && (dayType == 1 || dayType == 2) &&
                hour != null && minute != null && hour in 0..23 && minute in 0..59
            ) {
                val dayLabel = if (dayType == 2) "明天" else "今天"
                val timeStr = LocalTime.of(hour, minute).format(TIME_HH_MM)
                return "$dayLabel $timeStr 回满"
            }
            val targetInstant = if (fullTsSeconds != null && fullTsSeconds > 0L) {
                Instant.ofEpochSecond(fullTsSeconds)
            } else {
                Instant.ofEpochMilli(nowMillis).plusSeconds(remainSeconds.coerceAtLeast(0L))
            }
            val targetZoned = targetInstant.atZone(zoneId)
            val daysDiff = ChronoUnit.DAYS.between(
                LocalDate.from(nowZoned),
                LocalDate.from(targetZoned)
            )
            val timeStr = targetZoned.format(TIME_HH_MM)
            return when {
                daysDiff <= 0L -> "今天 $timeStr 回满"
                daysDiff == 1L -> "明天 $timeStr 回满"
                daysDiff == 2L -> "后天 $timeStr 回满"
                else -> "${targetZoned.format(DATE_M_D)} $timeStr 回满"
            }
        }

        private fun JsonObject.int(key: String, default: Int = 0): Int =
            this[key].asIntOrNull() ?: default

        private fun JsonObject.long(key: String, default: Long = 0L): Long =
            this[key].asLongOrNull() ?: default

        private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
            (this[key] as? JsonPrimitive)?.booleanOrNull ?: default

        private fun JsonObject.str(key: String): String =
            (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

        private fun JsonElement?.asIntOrNull(): Int? {
            val prim = this as? JsonPrimitive ?: return null
            return prim.intOrNull ?: prim.contentOrNull?.toIntOrNull()
        }

        private fun JsonElement?.asLongOrNull(): Long? {
            val prim = this as? JsonPrimitive ?: return null
            return prim.longOrNull ?: prim.contentOrNull?.toLongOrNull()
        }
    }
}
