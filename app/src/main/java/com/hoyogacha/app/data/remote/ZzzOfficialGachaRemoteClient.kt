package com.hoyogacha.app.data.remote

import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.PassportRegion
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.data.local.ZzzOfficialBannerSummaryEntity
import com.hoyogacha.app.data.local.ZzzOfficialSRankRecordEntity
import com.hoyogacha.app.model.FetchProgress
import com.hoyogacha.app.model.GameType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resumeWithException

class ZzzOfficialGachaApiException(
    val retcode: Int,
    override val message: String
) : Exception(message)

data class ZzzOfficialGachaFetchOutcome(
    val uid: String,
    val region: String,
    val summaries: List<ZzzOfficialBannerSummaryEntity>,
    val sRankRecords: List<ZzzOfficialSRankRecordEntity>,
    val updatedSession: SavedPassportSession? = null
)

/**
 * Fetches all-time ZZZ S-rank Signal Search statistics from Miyoushe's official
 * Signal Search Statistical Tool (`act-api-takumi.mihoyo.com/event/nap_gacha_record/api/zzz`).
 *
 * Endpoint paths, version chunking limit (`vers` <= 10), and response schema referenced from
 * `atian25/zzz-stats` (MIT License): https://github.com/atian25/zzz-stats
 */
class ZzzOfficialGachaRemoteClient(
    private val passportRemoteClient: PassportRemoteClient,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    internal data class ChannelSpec(
        val bannerCode: String,
        val enumName: String,
        val label: String
    )

    internal data class ParsedIndexBannerStat(
        val gachaTypeEnum: String,
        val totalCount: Int,
        val sCount: Int,
        val upCount: Int,
        val currentPity: Int,
        val maxPityRemaining: Int,
        val hasDataVers: List<String>
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchOfficialGachaData(
        session: SavedPassportSession,
        role: BoundGameRole,
        onProgress: (FetchProgress) -> Unit = {}
    ): Result<ZzzOfficialGachaFetchOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            if (session.region != PassportRegion.CN_MIYOUSHE) {
                throw ZzzOfficialGachaApiException(-1, "开服 S 级统计仅支持米游社国服通行证")
            }
            if (role.gameType != GameType.ZZZ) {
                throw ZzzOfficialGachaApiException(-1, "开服 S 级统计仅适用于绝区零角色")
            }
            val uid = role.gameUid.trim()
            val region = role.region.trim().ifBlank { DEFAULT_CN_REGION }
            if (uid.isBlank()) {
                throw ZzzOfficialGachaApiException(-1, "缺少绝区零角色 UID")
            }

            var activeSession = session
            var sessionUpdated = false

            val ensured = passportRemoteClient.ensureCnWebTokens(session).getOrThrow()
            if (ensured != session) {
                activeSession = ensured
                sessionUpdated = true
            }

            onProgress(
                FetchProgress(
                    game = GameType.ZZZ,
                    currentBannerName = "开服 S 级汇总",
                    currentBannerIndex = 0,
                    totalBanners = CHANNELS.size,
                    currentPage = 1,
                    totalFetched = 0,
                    statusText = "正在拉取绝区零米游社开服统计汇总..."
                )
            )

            // 1) Fetch /index with one automatic web-token refresh retry on -100
            val indexRoot = try {
                executeApiGet(activeSession, "/index", uid, region)
            } catch (e: ZzzOfficialGachaApiException) {
                if (e.retcode == -100 && activeSession.stoken.isNotBlank() && activeSession.mid.isNotBlank()) {
                    val refreshed = passportRemoteClient.ensureCnWebTokens(activeSession, forceRefresh = true).getOrThrow()
                    activeSession = refreshed
                    sessionUpdated = true
                    executeApiGet(activeSession, "/index", uid, region)
                } else {
                    throw e
                }
            }

            val indexStatsByEnum = parseIndexResponse(indexRoot)
            val nowMillis = System.currentTimeMillis()
            val summaries = ArrayList<ZzzOfficialBannerSummaryEntity>(CHANNELS.size)
            val allSRecords = ArrayList<ZzzOfficialSRankRecordEntity>()

            // 2) Fetch /cur_pool_stat + chunked /hist_pool_stat for each of the 6 official ZZZ channels
            CHANNELS.forEachIndexed { idx, channel ->
                coroutineContext.ensureActive()
                val indexStat = indexStatsByEnum[channel.enumName]
                if (indexStat != null) {
                    summaries.add(
                        ZzzOfficialBannerSummaryEntity(
                            uid = uid,
                            bannerCode = channel.bannerCode,
                            totalCount = indexStat.totalCount,
                            sCount = indexStat.sCount,
                            upCount = indexStat.upCount,
                            currentPity = indexStat.currentPity,
                            maxPityRemaining = indexStat.maxPityRemaining,
                            fetchedAt = nowMillis
                        )
                    )
                }

                onProgress(
                    FetchProgress(
                        game = GameType.ZZZ,
                        currentBannerName = "开服S级·${channel.label}",
                        currentBannerIndex = idx + 1,
                        totalBanners = CHANNELS.size,
                        currentPage = 1,
                        totalFetched = allSRecords.size,
                        statusText = "正在拉取开服 S 级：${channel.label}..."
                    )
                )

                val channelRecords = ArrayList<ZzzOfficialSRankRecordEntity>()

                // Current pool stat: ignore non-auth failures gracefully (empty rerun channels may error)
                delay(REQUEST_GAP_MS)
                val curRoot = try {
                    executeApiGet(
                        session = activeSession,
                        path = "/cur_pool_stat",
                        uid = uid,
                        region = region,
                        extraQuery = mapOf("gacha_type" to channel.bannerCode)
                    )
                } catch (e: ZzzOfficialGachaApiException) {
                    if (e.retcode == -100) throw e
                    null
                }
                if (curRoot != null) {
                    channelRecords.addAll(parsePoolStatRecords(curRoot, uid, channel.bannerCode))
                }

                // Historical pools: chunked by <= 10 versions per request to avoid retcode -400005
                val sortedVers = sortVersionsDesc(indexStat?.hasDataVers.orEmpty())
                val chunks = sortedVers.chunked(MAX_VERS_PER_REQUEST)
                chunks.forEachIndexed { chunkIdx, verSlice ->
                    coroutineContext.ensureActive()
                    delay(REQUEST_GAP_MS)
                    onProgress(
                        FetchProgress(
                            game = GameType.ZZZ,
                            currentBannerName = "开服S级·${channel.label}",
                            currentBannerIndex = idx + 1,
                            totalBanners = CHANNELS.size,
                            currentPage = chunkIdx + 1,
                            totalFetched = allSRecords.size + channelRecords.size,
                            statusText = "正在拉取开服 S 级：${channel.label}（历史版本 ${chunkIdx + 1}/${chunks.size}）..."
                        )
                    )
                    val histRoot = executeApiGet(
                        session = activeSession,
                        path = "/hist_pool_stat",
                        uid = uid,
                        region = region,
                        extraQuery = mapOf(
                            "gacha_type" to channel.bannerCode,
                            "vers" to verSlice.joinToString(",")
                        )
                    )
                    channelRecords.addAll(parsePoolStatRecords(histRoot, uid, channel.bannerCode))
                }

                allSRecords.addAll(deduplicateChannelRecords(channelRecords))
            }

            ZzzOfficialGachaFetchOutcome(
                uid = uid,
                region = region,
                summaries = summaries,
                sRankRecords = allSRecords,
                updatedSession = if (sessionUpdated) activeSession else null
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }
    }

    private suspend fun executeCancellable(request: Request): Response {
        val call = httpClient.newCall(request)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isCancelled) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isCancelled) {
                        response.close()
                        return
                    }
                    cont.resume(response) { _, res, _ -> res.close() }
                }
            })
        }
    }

    private suspend fun executeApiGet(
        session: SavedPassportSession,
        path: String,
        uid: String,
        region: String,
        extraQuery: Map<String, String> = emptyMap()
    ): JsonObject {
        val cookie = passportRemoteClient.buildCnWebCookieHeader(session)
        if (cookie.isBlank()) {
            throw ZzzOfficialGachaApiException(-100, "缺少米游社网页登录 Cookie，请重新扫码登录")
        }

        val urlBuilder = HttpUrl.Builder()
            .scheme("https")
            .host(CN_ACT_HOST)
            .addPathSegments("$CN_ACT_BASE_PATH/${path.trimStart('/')}")
            .addQueryParameter("uid", uid)
            .addQueryParameter("region", region)
        for ((k, v) in extraQuery) {
            urlBuilder.addQueryParameter(k, v)
        }
        val url = urlBuilder.build()

        var attempt = 0
        var backoffMs = 800L

        while (true) {
            coroutineContext.ensureActive()
            val req = Request.Builder()
                .url(url)
                .header("Cookie", cookie)
                .header("Referer", CN_TOOL_REFERER)
                .header("Origin", CN_TOOL_ORIGIN)
                .header("User-Agent", PassportRemoteClient.CN_UA)
                .get()
                .build()

            val body = try {
                executeCancellable(req).use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if ((resp.code == 429 || resp.code >= 500) && attempt < MAX_RETRIES) {
                            attempt++
                            delay(backoffMs)
                            backoffMs = (backoffMs * 1.6).toLong()
                            return@use null
                        }
                        throw ZzzOfficialGachaApiException(
                            resp.code,
                            "米游社绝区零统计接口返回 HTTP ${resp.code}"
                        )
                    }
                    raw
                }
            } catch (e: IOException) {
                coroutineContext.ensureActive()
                if (attempt < MAX_RETRIES) {
                    attempt++
                    delay(backoffMs)
                    backoffMs = (backoffMs * 1.6).toLong()
                    continue
                }
                throw ZzzOfficialGachaApiException(-1, "网络连接失败：${e.localizedMessage ?: "请稍后重试"}")
            }

            if (body == null) continue

            val root = try {
                json.parseToJsonElement(body).jsonObject
            } catch (_: Exception) {
                throw ZzzOfficialGachaApiException(-2, "米游社绝区零统计接口响应解析失败")
            }

            val retcode = root["retcode"]?.jsonPrimitive?.intOrNull ?: -1
            if (retcode == 0) {
                return root
            }
            if ((retcode == -110 || retcode == 10035) && attempt < MAX_RETRIES) {
                attempt++
                delay(backoffMs)
                backoffMs = (backoffMs * 1.7).toLong()
                continue
            }
            val msg = root["message"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "未知错误" }
            val hint = when (retcode) {
                -100, 10001 -> "米游社登录态已失效，请重新扫码登录"
                else -> "米游社绝区零统计接口错误 ($retcode): $msg"
            }
            throw ZzzOfficialGachaApiException(retcode, hint)
        }
    }

    companion object {
        private const val CN_ACT_HOST = "act-api-takumi.mihoyo.com"
        private const val CN_ACT_BASE_PATH = "event/nap_gacha_record/api/zzz"
        private const val CN_TOOL_ORIGIN = "https://act.mihoyo.com"
        private const val CN_TOOL_REFERER = "https://act.mihoyo.com/zzz/event/gacha-record/index.html"
        private const val DEFAULT_CN_REGION = "prod_gf_cn"
        private const val MAX_VERS_PER_REQUEST = 10
        private const val REQUEST_GAP_MS = 350L
        private const val MAX_RETRIES = 3

        private val UTC_PLUS_8 = ZoneOffset.ofHours(8)
        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        internal val CHANNELS: List<ChannelSpec> = listOf(
            ChannelSpec("2", "GACHA_TYPE_CHARACTER_UP", "独家频段"),
            ChannelSpec("3", "GACHA_TYPE_WEAPON_UP", "音擎频段"),
            ChannelSpec("102", "GACHA_TYPE_CHARACTER_RETURN", "独家重映"),
            ChannelSpec("103", "GACHA_TYPE_WEAPON_RETURN", "音擎回响"),
            ChannelSpec("1", "GACHA_TYPE_PERMANENT", "常驻频段"),
            ChannelSpec("5", "GACHA_TYPE_BANGBOO", "邦布频段")
        )

        internal fun parseIndexResponse(root: JsonObject): Map<String, ParsedIndexBannerStat> {
            val data = root["data"] as? JsonObject ?: return emptyMap()
            val statsArr = data["type_stats"] as? JsonArray ?: return emptyMap()
            val out = LinkedHashMap<String, ParsedIndexBannerStat>(statsArr.size)
            for (elem in statsArr) {
                val obj = elem as? JsonObject ?: continue
                val enumName = obj["gacha_type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (enumName.isBlank()) continue
                val vers = (obj["has_data_vers"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
                    ?.distinct()
                    .orEmpty()
                out[enumName] = ParsedIndexBannerStat(
                    gachaTypeEnum = enumName,
                    totalCount = obj["total_count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: obj["total_count"]?.jsonPrimitive?.intOrNull ?: 0,
                    sCount = obj["s_count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: obj["s_count"]?.jsonPrimitive?.intOrNull ?: 0,
                    upCount = obj["up_count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: obj["up_count"]?.jsonPrimitive?.intOrNull ?: 0,
                    currentPity = obj["next_s_cur_times"]?.jsonPrimitive?.intOrNull
                        ?: obj["next_s_cur_times"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    maxPityRemaining = obj["new_s_max_times"]?.jsonPrimitive?.intOrNull
                        ?: obj["new_s_max_times"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    hasDataVers = vers
                )
            }
            return out
        }

        internal fun parsePoolStatRecords(
            root: JsonObject,
            uid: String,
            bannerCode: String
        ): List<ZzzOfficialSRankRecordEntity> {
            val data = root["data"] as? JsonObject ?: return emptyList()
            val pools = data["list"] as? JsonArray ?: return emptyList()
            val out = ArrayList<ZzzOfficialSRankRecordEntity>()

            for (poolElem in pools) {
                val poolObj = poolElem as? JsonObject ?: continue
                val version = poolObj["version"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val curRecords = poolObj["cur_records"] as? JsonArray ?: continue
                for (recElem in curRecords) {
                    val recObj = recElem as? JsonObject ?: continue
                    val rarity = recObj["rarity"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (rarity.isNotBlank() && !rarity.equals("S", ignoreCase = true)) continue

                    val itemId = recObj["item_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val name = recObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (itemId.isBlank() && name.isBlank()) continue

                    val rawItemType = recObj["item_type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val mappedItemType = mapItemType(rawItemType, bannerCode)
                    val pityUsed = (recObj["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: recObj["count"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(1)
                    val recordTimeSec = recObj["record_time"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                        ?: recObj["record_time"]?.jsonPrimitive?.longOrNull ?: 0L
                    val sort = recObj["sort"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: recObj["sort"]?.jsonPrimitive?.intOrNull ?: 0
                    if (sort <= 0 && recordTimeSec <= 0L) continue

                    val isUp = recObj["is_up"]?.jsonPrimitive?.booleanOrNull ?: false
                    val upTag = recObj["up_tag"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val iconUrl = sanitizeTrustedIconUrl(
                        recObj["icon"]?.jsonPrimitive?.contentOrNull
                    )

                    out.add(
                        ZzzOfficialSRankRecordEntity(
                            uid = uid,
                            bannerCode = bannerCode,
                            sort = sort,
                            itemId = itemId,
                            name = name,
                            itemType = mappedItemType,
                            pityUsed = pityUsed,
                            recordTimeSec = recordTimeSec,
                            time = formatEpochSecondsUtc8(recordTimeSec),
                            isUp = isUp,
                            upTag = upTag,
                            version = version,
                            iconUrl = iconUrl
                        )
                    )
                }
            }
            return out
        }

        internal fun deduplicateChannelRecords(
            records: List<ZzzOfficialSRankRecordEntity>
        ): List<ZzzOfficialSRankRecordEntity> {
            if (records.size <= 1) return records
            val byKey = LinkedHashMap<String, ZzzOfficialSRankRecordEntity>(records.size)
            for (rec in records) {
                val key = if (rec.sort > 0) {
                    "s:${rec.bannerCode}:${rec.sort}"
                } else {
                    "t:${rec.bannerCode}:${rec.recordTimeSec}:${rec.itemId}:${rec.pityUsed}"
                }
                val existing = byKey[key]
                if (existing == null) {
                    byKey[key] = rec
                } else {
                    // Prefer the entry with richer version / icon metadata
                    byKey[key] = existing.copy(
                        version = existing.version.ifBlank { rec.version },
                        iconUrl = existing.iconUrl.ifBlank { rec.iconUrl },
                        upTag = existing.upTag.ifBlank { rec.upTag }
                    )
                }
            }
            return byKey.values.sortedWith(compareBy({ it.sort }, { it.recordTimeSec }, { it.itemId }))
        }

        internal fun sortVersionsDesc(versions: List<String>): List<String> =
            versions.distinct().sortedWith { a, b ->
                val pa = a.split('.').map { it.toIntOrNull() ?: 0 }
                val pb = b.split('.').map { it.toIntOrNull() ?: 0 }
                val maxLen = maxOf(pa.size, pb.size)
                var cmp = 0
                for (i in 0 until maxLen) {
                    val va = pa.getOrElse(i) { 0 }
                    val vb = pb.getOrElse(i) { 0 }
                    if (va != vb) {
                        cmp = vb.compareTo(va)
                        break
                    }
                }
                if (cmp != 0) cmp else b.compareTo(a)
            }

        internal fun mapItemType(rawType: String, bannerCode: String): String =
            when (rawType.trim().lowercase()) {
                "itemtype_avatar", "item_type_avatar", "avatar", "代理人" -> "代理人"
                "itemtype_weapon", "item_type_weapon", "weapon", "音擎" -> "音擎"
                "itemtype_bangboo", "item_type_bangboo", "bangboo", "邦布" -> "邦布"
                else -> when (bannerCode) {
                    "3", "103" -> "音擎"
                    "5" -> "邦布"
                    "2", "102" -> "代理人"
                    else -> ""
                }
            }

        internal fun formatEpochSecondsUtc8(epochSec: Long): String {
            if (epochSec <= 0L) return ""
            return Instant.ofEpochSecond(epochSec)
                .atOffset(UTC_PLUS_8)
                .format(TIME_FORMATTER)
        }

        internal fun sanitizeTrustedIconUrl(rawUrl: String?): String {
            val trimmed = rawUrl?.trim().orEmpty()
            if (trimmed.isBlank()) return ""
            val uri = try {
                URI(trimmed)
            } catch (_: Exception) {
                return ""
            }
            if (!uri.scheme.equals("https", ignoreCase = true)) return ""
            val host = uri.host?.lowercase().orEmpty()
            val trusted = host.endsWith(".mihoyo.com") ||
                host.endsWith(".miyoushe.com") ||
                host.endsWith(".hoyoverse.com")
            return if (trusted) trimmed else ""
        }
    }
}
