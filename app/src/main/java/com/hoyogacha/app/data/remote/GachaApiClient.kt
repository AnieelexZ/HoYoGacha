package com.hoyogacha.app.data.remote

import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.model.BannerConfig
import com.hoyogacha.app.model.FetchProgress
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.ParsedGachaUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class GachaApiException(
    val retcode: Int,
    override val message: String
) : Exception(message)

@Serializable
private data class GachaApiResponse(
    val retcode: Int = -1,
    val message: String = "",
    val data: GachaApiData? = null
)

@Serializable
private data class GachaApiData(
    val page: String = "1",
    val size: String = "20",
    val total: String = "0",
    val region: String = "",
    val list: List<GachaApiItem> = emptyList()
)

@Serializable
private data class GachaApiItem(
    val uid: String = "",
    @SerialName("gacha_type")
    val gachaType: String = "",
    @SerialName("op_gacha_type")
    val opGachaType: String = "",
    @SerialName("gacha_id")
    val gachaId: String = "",
    @SerialName("schedule_id")
    val scheduleId: String = "",
    @SerialName("item_id")
    val itemId: String = "",
    val count: String = "1",
    val time: String = "",
    val name: String = "",
    @SerialName("item_name")
    val itemName: String = "",
    val lang: String = "",
    @SerialName("item_type")
    val itemType: String = "",
    @SerialName("rank_type")
    val rankType: String = "",
    val id: String = ""
)

data class GachaFetchResult(
    val game: GameType,
    val uid: String,
    val region: String,
    val lang: String,
    val records: List<GachaRecordEntity>
)

class GachaApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    suspend fun fetchAllBanners(
        parsedUrl: ParsedGachaUrl,
        fullSync: Boolean,
        existingIdsProvider: suspend (gameCode: String, uid: String, bannerCode: String) -> Set<String>,
        onProgress: (FetchProgress) -> Unit
    ): GachaFetchResult = withContext(Dispatchers.IO) {
        val game = parsedUrl.game
        val banners = game.banners
        val collectedRecords = ArrayList<GachaRecordEntity>()
        var detectedUid = ""
        var detectedRegion = parsedUrl.region
        var detectedLang = parsedUrl.lang
        val cachedExistingIds = HashMap<String, Set<String>>()

        banners.forEachIndexed { index, banner ->
            coroutineContext.ensureActive()

            var page = 1
            var endId = "0"
            var shouldContinue = true

            while (shouldContinue) {
                coroutineContext.ensureActive()

                onProgress(
                    FetchProgress(
                        game = game,
                        currentBannerName = banner.name,
                        currentBannerIndex = index + 1,
                        totalBanners = banners.size,
                        currentPage = page,
                        totalFetched = collectedRecords.size,
                        statusText = "正在拉取 ${banner.name} 第 $page 页..."
                    )
                )

                val response = try {
                    requestPageWithRetry(parsedUrl, banner, page, endId)
                } catch (e: GachaApiException) {
                    // For optional collab/rerun endpoints (e.g. HSR getLdGachaLog, ZZZ 102/103),
                    // ignore non-auth errors gracefully so other banners still sync.
                    if ((banner.customApiPath != null || banner.isOptionalBanner) &&
                        e.retcode != -101 && e.retcode != -100 && !isAuthKeyTimeoutError(e)
                    ) {
                        shouldContinue = false
                        continue
                    }
                    throw e
                }

                val data = response.data
                val items = data?.list.orEmpty()
                if (data != null && data.region.isNotBlank()) {
                    detectedRegion = data.region
                }

                if (items.isEmpty()) {
                    shouldContinue = false
                    continue
                }

                if (detectedUid.isBlank()) {
                    detectedUid = items.firstOrNull { it.uid.isNotBlank() }?.uid.orEmpty()
                }
                if (detectedLang.isBlank()) {
                    detectedLang = items.firstOrNull { it.lang.isNotBlank() }?.lang ?: parsedUrl.lang
                }

                val existingIds: Set<String> = if (!fullSync && detectedUid.isNotBlank()) {
                    cachedExistingIds.getOrPut(banner.code) {
                        existingIdsProvider(game.code, detectedUid, banner.code)
                    }
                } else {
                    emptySet()
                }

                var hitExistingRecord = false
                for (item in items) {
                    if (item.id.isBlank()) continue
                    if (!fullSync && existingIds.contains(item.id)) {
                        hitExistingRecord = true
                        break
                    }
                    val rawGachaType = item.opGachaType
                        .ifBlank { item.gachaType }
                        .ifBlank { banner.code }
                    val normalizedUigfType = game.normalizeBannerType(rawGachaType)
                    val recordUid = item.uid.ifBlank { detectedUid }
                    if (recordUid.isBlank()) continue

                    collectedRecords.add(
                        GachaRecordEntity(
                            id = item.id,
                            gameCode = game.code,
                            uid = recordUid,
                            gachaType = rawGachaType,
                            uigfGachaType = normalizedUigfType,
                            gachaId = item.scheduleId.ifBlank { item.gachaId },
                            itemId = item.itemId,
                            count = item.count.ifBlank { "1" },
                            time = item.time,
                            name = item.itemName.ifBlank { item.name },
                            itemType = item.itemType,
                            rankType = item.rankType,
                            lang = item.lang.ifBlank { detectedLang }
                        )
                    )
                }

                val lastId = items.lastOrNull()?.id.orEmpty()
                if (hitExistingRecord || items.size < PAGE_SIZE || lastId.isBlank() || lastId == endId) {
                    shouldContinue = false
                } else {
                    endId = lastId
                    page += 1
                    delay(REQUEST_INTERVAL_MS)
                }
            }

            if (index < banners.lastIndex) {
                delay(BANNER_INTERVAL_MS)
            }
        }

        if (detectedUid.isBlank() && collectedRecords.isEmpty()) {
            throw GachaApiException(
                retcode = 0,
                message = "该链接未查询到任何抽卡记录（游戏内近期无抽卡记录或服务器不匹配）"
            )
        }

        GachaFetchResult(
            game = game,
            uid = detectedUid,
            region = detectedRegion,
            lang = detectedLang.ifBlank { "zh-cn" },
            records = collectedRecords
        )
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

    private suspend fun requestPageWithRetry(
        parsedUrl: ParsedGachaUrl,
        banner: BannerConfig,
        page: Int,
        endId: String
    ): GachaApiResponse {
        var attempt = 0
        var backoffMs = 1000L

        while (true) {
            coroutineContext.ensureActive()
            val url = buildRequestUrl(parsedUrl, banner, page, endId)
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                .get()
                .build()

            val responseBody = try {
                executeCancellable(request).use { resp ->
                    if (!resp.isSuccessful) {
                        throw GachaApiException(
                            retcode = resp.code,
                            message = "服务器返回 HTTP ${resp.code}，请检查网络或链接是否正确"
                        )
                    }
                    resp.body?.string().orEmpty()
                }
            } catch (e: IOException) {
                coroutineContext.ensureActive()
                if (attempt < MAX_RETRIES) {
                    attempt++
                    delay(backoffMs)
                    backoffMs = (backoffMs * 1.6).toLong()
                    continue
                }
                throw GachaApiException(
                    retcode = -1,
                    message = "网络连接失败：${e.localizedMessage ?: "请检查网络后重试"}"
                )
            }

            val parsed = try {
                json.decodeFromString<GachaApiResponse>(responseBody)
            } catch (e: Exception) {
                throw GachaApiException(
                    retcode = -2,
                    message = "接口响应解析失败，请确认链接未损坏"
                )
            }

            when (parsed.retcode) {
                0 -> return parsed
                -110 -> {
                    if (attempt < MAX_RETRIES) {
                        attempt++
                        delay(backoffMs)
                        backoffMs = (backoffMs * 1.7).toLong()
                        continue
                    }
                    throw GachaApiException(-110, "请求过于频繁，请稍等几秒后重试")
                }
                -101 -> throw GachaApiException(-101, "抽卡链接的 authkey 已过期，请在游戏内重新打开抽卡历史记录获取最新链接")
                -100 -> throw GachaApiException(-100, "authkey 无效，请确认复制了完整链接（未被截断）")
                -1 -> {
                    val lowerMsg = parsed.message.lowercase()
                    if (lowerMsg.contains("auth key") || lowerMsg.contains("authkey")) {
                        throw GachaApiException(-101, "抽卡链接的 authkey 已过期，请在游戏内重新打开抽卡历史记录获取最新链接")
                    }
                    throw GachaApiException(
                        parsed.retcode,
                        "米哈游接口返回错误 (${parsed.retcode}): ${parsed.message.ifBlank { "未知错误" }}"
                    )
                }
                else -> throw GachaApiException(
                    parsed.retcode,
                    "米哈游接口返回错误 (${parsed.retcode}): ${parsed.message.ifBlank { "未知错误" }}"
                )
            }
        }
    }

    internal fun buildRequestUrl(
        parsedUrl: ParsedGachaUrl,
        banner: BannerConfig,
        page: Int,
        endId: String
    ): HttpUrl {
        val path = (banner.customApiPath ?: parsedUrl.game.defaultApiPath).trimStart('/')
        val builder = HttpUrl.Builder()
            .scheme("https")
            .host(parsedUrl.apiHost)
            .addPathSegments(path)
            .addQueryParameter("authkey_ver", parsedUrl.authKeyVer)
            .addQueryParameter("sign_type", parsedUrl.signType)
            .addQueryParameter("auth_appid", "webview_gacha")
            .addQueryParameter("lang", parsedUrl.lang)
            .addQueryParameter("game_biz", parsedUrl.gameBiz)
            .addQueryParameter("page", page.toString())
            .addQueryParameter("size", PAGE_SIZE.toString())
            .addQueryParameter("end_id", endId)
            .addEncodedQueryParameter("authkey", parsedUrl.rawAuthKey)

        if (parsedUrl.region.isNotBlank()) {
            builder.addQueryParameter("region", parsedUrl.region)
        }
        if (parsedUrl.game.usesRealGachaType) {
            val internalGachaType = ZZZ_INTERNAL_GACHA_TYPES[banner.code]
            if (internalGachaType != null) {
                builder.addQueryParameter("gacha_type", internalGachaType)
                builder.addQueryParameter("init_log_gacha_type", internalGachaType)
                builder.addQueryParameter("init_log_gacha_base_type", banner.code)
                builder.addQueryParameter("real_gacha_type", banner.code)
            } else {
                // Rerun banners (102 / 103) omit gacha_type and query by real_gacha_type directly
                builder.addQueryParameter("init_log_gacha_base_type", "2")
                builder.addQueryParameter("real_gacha_type", banner.code)
            }
        } else {
            builder.addQueryParameter("gacha_type", banner.code)
        }
        return builder.build()
    }

    private fun isAuthKeyTimeoutError(e: GachaApiException): Boolean {
        if (e.retcode == -101) return true
        if (e.retcode == -1) {
            val msg = e.message.lowercase()
            return msg.contains("auth key") || msg.contains("authkey")
        }
        return false
    }

    companion object {
        private const val PAGE_SIZE = 20
        private const val REQUEST_INTERVAL_MS = 380L
        private const val BANNER_INTERVAL_MS = 450L
        private const val MAX_RETRIES = 4
        private val ZZZ_INTERNAL_GACHA_TYPES = mapOf(
            "1" to "1001",
            "2" to "2001",
            "3" to "3001",
            "5" to "5001"
        )
    }
}
