package com.hoyogacha.app.data.remote

import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.RedeemCodeItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class RedeemCodeFetchResult(
    val items: List<RedeemCodeItem>,
    val succeededGames: Set<GameType>,
    val failedGames: Set<GameType>
)

/**
 * Fetches active CN livestream / timed redeem codes across Genshin, HSR, and ZZZ using
 * public Miyoushe livestream APIs (zero login / zero cookies) supplemented by BetterGI
 * (Genshin) and March7thAssistant (HSR) timed-code mirrors.
 *
 * Permanent undated codes (e.g. yuanshen / SR8888 / ZZZ888) are intentionally excluded so
 * the Profile screen only surfaces time-limited livestream/event codes when active.
 */
class RedeemCodeRemoteClient(
    private val httpClient: OkHttpClient,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchAllActiveCodes(): Result<RedeemCodeFetchResult> = withContext(Dispatchers.IO) {
        val nowMillis = clockMillis()
        try {
            val perGame = coroutineScope {
                GameType.entries.map { game ->
                    async { game to fetchForGame(game, nowMillis) }
                }.awaitAll()
            }

            val succeeded = LinkedHashSet<GameType>()
            val failed = LinkedHashSet<GameType>()
            val collected = ArrayList<RedeemCodeItem>()

            for ((game, result) in perGame) {
                if (result.isSuccess) {
                    succeeded.add(game)
                    collected.addAll(result.getOrDefault(emptyList()))
                } else {
                    failed.add(game)
                }
            }

            if (succeeded.isEmpty()) {
                return@withContext Result.failure(IOException("前瞻兑换码拉取失败，请检查网络后重试"))
            }

            val merged = mergeAndDeduplicate(collected, nowMillis)
            Result.success(
                RedeemCodeFetchResult(
                    items = merged,
                    succeededGames = succeeded,
                    failedGames = failed
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun fetchForGame(game: GameType, nowMillis: Long): Result<List<RedeemCodeItem>> =
        coroutineScope {
            val liveDeferred = async {
                runCatchingNonCancellation { fetchMiyousheLivestream(game, nowMillis) }
            }
            val communityDeferred = async {
                runCatchingNonCancellation { fetchCommunityMirror(game, nowMillis) }
            }
            val liveResult = liveDeferred.await()
            val communityResult = communityDeferred.await()

            if (liveResult.isFailure && communityResult.isFailure) {
                return@coroutineScope Result.failure(liveResult.exceptionOrNull() ?: IOException("拉取失败"))
            }

            val combined = buildList {
                liveResult.getOrNull()?.let { addAll(it) }
                communityResult.getOrNull()?.let { addAll(it) }
            }
            Result.success(mergeAndDeduplicate(combined, nowMillis))
        }

    private suspend fun fetchMiyousheLivestream(
        game: GameType,
        nowMillis: Long
    ): List<RedeemCodeItem> {
        val meta = GAME_META[game] ?: return emptyList()
        val homeJson = getJsonObject(
            url = "https://bbs-api.miyoushe.com/apihub/api/home/new?gids=${meta.gids}&parts=1%2C3%2C4"
        )
        val homeData = requireRetcodeZeroData(homeJson)
        val actIds = LinkedHashSet<String>()

        homeData["navigator"]?.asJsonArrayOrNull()?.forEach { navEl ->
            val nav = navEl.asJsonObjectOrNull() ?: return@forEach
            val name = nav.stringValue("name")
            if (!isRelevantLivestreamText(name)) return@forEach
            for (field in NAV_LINK_FIELDS) {
                extractLiveActId(nav.stringValue(field), game)?.let { actIds.add(it) }
            }
        }

        var cachedPosts: JsonArray? = null
        suspend fun loadOfficialPosts(): JsonArray {
            cachedPosts?.let { return it }
            val postResp = getJsonObject(
                url = "https://bbs-api.mihoyo.com/post/wapi/userPost?uid=${meta.officialUid}&size=20"
            )
            val posts = requireRetcodeZeroData(postResp)["list"]?.asJsonArrayOrNull() ?: JsonArray(emptyList())
            cachedPosts = posts
            return posts
        }

        if (actIds.isEmpty()) {
            val posts = loadOfficialPosts()
            val newestAnnouncement = posts.mapNotNull { it.asJsonObjectOrNull()?.get("post")?.asJsonObjectOrNull() }
                .filter { post ->
                    post.stringValue("uid") == meta.officialUid &&
                        post.stringValue("game_id") == meta.gids.toString() &&
                        post.intValue("is_deleted").let { it == null || it == 0 } &&
                        isRelevantLivestreamText(post.stringValue("subject")) &&
                        ANNOUNCEMENT_HINT_REGEX.containsMatchIn(post.stringValue("subject"))
                }
                .maxByOrNull { it.longValue("created_at") ?: 0L }

            val structured = newestAnnouncement?.stringValue("structured_content").orEmpty()
            if (structured.isNotBlank() && structured.length <= MAX_STRUCTURED_CONTENT_CHARS) {
                runCatching { json.parseToJsonElement(structured).jsonArray }.getOrNull()?.forEach { part ->
                    val link = part.asJsonObjectOrNull()
                        ?.get("attributes")?.asJsonObjectOrNull()
                        ?.stringValue("link").orEmpty()
                    extractLiveActId(link, game)?.let { actIds.add(it) }
                }
            }

            if (actIds.isEmpty() && game == GameType.STAR_RAIL) {
                return parseHsrRecapFallbackCodes(posts, meta.officialUid, nowMillis)
            }
            if (actIds.isEmpty()) {
                return emptyList()
            }
        }

        var latestActId: String? = null
        var latestIndexData: JsonObject? = null
        var latestStartMillis = Long.MIN_VALUE

        for (actId in actIds.take(3)) {
            val indexResp = runCatchingNonCancellation {
                getJsonObject(
                    url = "https://api-takumi.mihoyo.com/event/miyolive/index",
                    actId = actId
                )
            }.getOrNull() ?: continue
            val data = runCatching { requireRetcodeZeroData(indexResp) }.getOrNull() ?: continue
            val live = data["live"]?.asJsonObjectOrNull() ?: continue
            val streamerAid = data["streamer"]?.asJsonObjectOrNull()?.stringValue("aid").orEmpty()
            val title = live.stringValue("title")
            if (streamerAid.isNotBlank() && streamerAid != meta.officialUid) continue
            if (!matchesGameTitle(title, game)) continue
            val startMillis = parseChinaDateTimeMillis(live.stringValue("start")) ?: continue
            if (startMillis > latestStartMillis) {
                latestStartMillis = startMillis
                latestActId = actId
                latestIndexData = data
            }
        }

        val activeActId = latestActId ?: return emptyList()
        val indexData = latestIndexData ?: return emptyList()
        val live = indexData["live"]?.asJsonObjectOrNull() ?: return emptyList()

        // Broadcast hasn't started yet
        if (latestStartMillis > nowMillis || (live.longValue("remain") ?: 0L) > 0L) {
            return emptyList()
        }

        val parsedDeadline = parseTemplateDeadline(indexData["template"], latestStartMillis)
            ?: parseRecapPostDeadline(
                posts = runCatchingNonCancellation { loadOfficialPosts() }.getOrNull() ?: JsonArray(emptyList()),
                game = game,
                officialUid = meta.officialUid,
                liveTitle = live.stringValue("title"),
                startMillis = latestStartMillis
            )
            ?: ParsedDeadline(
                expiresAtMillis = latestStartMillis + DEFAULT_LIVESTREAM_WINDOW_MILLIS,
                isDateOnly = false
            )

        if (parsedDeadline.expiresAtMillis <= nowMillis) {
            return emptyList()
        }

        val codeVer = live.stringValue("code_ver")
        if (!CODE_VER_REGEX.matches(codeVer)) return emptyList()

        val refreshResp = getJsonObject(
            url = "https://api-takumi-static.mihoyo.com/event/miyolive/refreshCode?version=$codeVer&time=${nowMillis / 1000L}",
            actId = activeActId
        )
        val refreshData = requireRetcodeZeroData(refreshResp)
        return parseRefreshCodeList(
            game = game,
            refreshData = refreshData,
            startMillis = latestStartMillis,
            deadline = parsedDeadline,
            nowMillis = nowMillis
        )
    }

    private suspend fun fetchCommunityMirror(
        game: GameType,
        nowMillis: Long
    ): List<RedeemCodeItem> {
        val urls = when (game) {
            GameType.GENSHIN -> listOf(
                "https://cnb.cool/bettergi/genshin-redeem-code/-/git/raw/main/codes.json",
                "https://raw.githubusercontent.com/babalae/genshin-redeem-code/main/codes.json"
            )
            GameType.STAR_RAIL -> listOf(
                "https://m7a.top/assets/config/redemption_codes.json",
                "https://raw.githubusercontent.com/moesnow/March7thAssistant/main/assets/config/redemption_codes.json"
            )
            GameType.ZZZ -> return emptyList()
        }

        var lastError: Throwable? = null
        for (url in urls) {
            val result = runCatchingNonCancellation {
                val body = getBoundedText(url)
                when (game) {
                    GameType.GENSHIN -> parseBetterGiJson(body, nowMillis)
                    GameType.STAR_RAIL -> parseMarch7thJson(body, nowMillis)
                    GameType.ZZZ -> emptyList()
                }
            }
            if (result.isSuccess) {
                return result.getOrDefault(emptyList())
            }
            lastError = result.exceptionOrNull()
        }
        throw lastError ?: IOException("社区镜像拉取失败")
    }

    private suspend fun getJsonObject(url: String, actId: String? = null): JsonObject {
        val body = getBoundedText(url, actId)
        return json.parseToJsonElement(body).jsonObject
    }

    private suspend fun getBoundedText(url: String, actId: String? = null): String {
        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("User-Agent", USER_AGENT)
        if (!actId.isNullOrBlank()) {
            requestBuilder.header("x-rpc-act_id", actId)
        }
        val response = httpClient.executeCancellable(requestBuilder.build())
        response.use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code}")
            }
            val body = resp.body ?: throw IOException("Empty response body")
            val contentLength = body.contentLength()
            if (contentLength > MAX_RESPONSE_BYTES) {
                throw IOException("Response exceeds size limit")
            }
            val bytes = body.byteStream().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_RESPONSE_BYTES) {
                        throw IOException("Response exceeds size limit")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            return String(bytes, StandardCharsets.UTF_8)
        }
    }

    private fun requireRetcodeZeroData(root: JsonObject): JsonObject {
        val retcode = root.intValue("retcode")
        if (retcode != 0) {
            throw IOException("retcode=$retcode")
        }
        return root["data"]?.asJsonObjectOrNull() ?: throw IOException("Missing data object")
    }

    internal data class ParsedDeadline(
        val expiresAtMillis: Long,
        val isDateOnly: Boolean
    )

    private data class GameLivestreamMeta(
        val gids: Int,
        val officialUid: String,
        val gameBiz: String
    )

    companion object {
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val MAX_STRUCTURED_CONTENT_CHARS = 128 * 1024
        private const val DEFAULT_LIVESTREAM_WINDOW_MILLIS = 40L * 60L * 60L * 1000L
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Mobile Safari/537.36"
        private val JSON: Json = Json { ignoreUnknownKeys = true }
        private val CHINA_OFFSET: ZoneOffset = ZoneOffset.ofHours(8)
        private val CHINA_DATE_TIME_SEC: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val CHINA_DATE_TIME_MIN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        private val MARCH7TH_PLACEHOLDER_MILLIS: Long =
            LocalDateTime.of(2099, 12, 31, 23, 59, 59).toInstant(CHINA_OFFSET).toEpochMilli()

        private val NAV_LINK_FIELDS = listOf("app_path", "web_path", "link")

        private val GAME_META: Map<GameType, GameLivestreamMeta> = mapOf(
            GameType.GENSHIN to GameLivestreamMeta(gids = 2, officialUid = "75276539", gameBiz = "hk4e_cn"),
            GameType.STAR_RAIL to GameLivestreamMeta(gids = 6, officialUid = "288909600", gameBiz = "hkrpg_cn"),
            GameType.ZZZ to GameLivestreamMeta(gids = 8, officialUid = "152039148", gameBiz = "nap_cn")
        )

        private val LIVESTREAM_KEYWORD_REGEX = Regex("前瞻|特别节目|直播兑换码")
        private val ANNOUNCEMENT_HINT_REGEX = Regex("预告|直播兑换码|前瞻")
        private val RESTRICTED_REGION_REGEX = Regex(
            """国际|國際|海外|外服|台服|港澳|日服|韩服|美服|欧服|亚服|东南亚|全球服|非国服|渠道服|测试服|体验服|先行服|内测|保密|global|overseas|beta|\b(?:OS|US|EU|JP|KR|TW|SEA|Asia)\b""",
            RegexOption.IGNORE_CASE
        )
        private val ACT_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,80}$")
        private val CODE_VER_REGEX = Regex("^[A-Za-z0-9._-]{1,80}$")
        private val VERSION_REGEX = Regex("(?<![0-9.])([0-9]{1,2}\\.[0-9]{1,2})\\s*(?:版本|前瞻)")
        private val HTML_TAG_REGEX = Regex("<[^>]*>")
        private val PARAGRAPH_BREAK_REGEX = Regex("</p>\\s*<p\\b", RegexOption.IGNORE_CASE)
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val WRITTEN_DEADLINE_REGEX = Regex(
            """(?:将于|有效期至|截止至?|至)\s*(?:(?<year>20\d{2})\s*[年/\-.]\s*)?(?<month>\d{1,2})\s*[月/\-.]\s*(?<day>\d{1,2})\s*日?(?:\s*(?<hour>\d{1,2})\s*[:：时点]\s*(?<minute>\d{2})(?:\s*[:：分]\s*(?<second>\d{2}))?)?"""
        )
        private val HSR_RECAP_CODES_REGEX = Regex(
            """本次前瞻特别节目兑换码(?:（星琼[*×]300）)?[：:][ \t]*\n(?<one>[A-Za-z0-9]{12})\n(?<two>[A-Za-z0-9]{12})\n(?<three>[A-Za-z0-9]{12})\n[*]?兑换码将于"""
        )

        internal fun isValidRedeemCode(code: String): Boolean {
            if (code.length !in 3..64) return false
            var hasAlnumOrHan = false
            for (ch in code) {
                val isAsciiAlnum = ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9'
                val isHan = ch in '\u3400'..'\u4DBF' || ch in '\u4E00'..'\u9FFF'
                val isAllowedPunct = ch == '-' || ch == '_'
                if (!isAsciiAlnum && !isHan && !isAllowedPunct) return false
                if (isAsciiAlnum || isHan) hasAlnumOrHan = true
            }
            return hasAlnumOrHan
        }

        internal fun extractLiveActId(rawUrl: String, game: GameType): String? {
            if (rawUrl.isBlank() || rawUrl.length > 2048) return null
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            val host = uri.host?.lowercase() ?: return null
            val path = uri.path ?: ""
            val allowedPage = (host == "webstatic.mihoyo.com" && path == "/bbs/event/live/index.html") ||
                (host == "act.mihoyo.com" && path.contains("/live/"))
            if (!allowedPage) return null

            val params = parseQueryParams(uri.rawQuery.orEmpty())
            val gameBiz = params["game_biz"]
            val expectedBiz = GAME_META[game]?.gameBiz
            if (gameBiz != null && expectedBiz != null && gameBiz != game.code && gameBiz != expectedBiz) {
                return null
            }
            val server = params["server"]
            if (server != null && server != "cn") return null
            val region = params["region"]
            if (region != null && region != "cn") return null

            val actId = params["act_id"]?.trim() ?: return null
            return actId.takeIf { ACT_ID_REGEX.matches(it) }
        }

        internal fun parseRefreshCodeList(
            game: GameType,
            refreshData: JsonObject,
            startMillis: Long,
            deadline: ParsedDeadline,
            nowMillis: Long
        ): List<RedeemCodeItem> {
            val codeList = refreshData["code_list"]?.asJsonArrayOrNull() ?: return emptyList()
            val results = ArrayList<RedeemCodeItem>()
            val seen = HashSet<String>()
            val startSec = startMillis / 1000L
            val endSec = deadline.expiresAtMillis / 1000L
            val nowSec = nowMillis / 1000L

            for (entry in codeList.take(32)) {
                val obj = entry.asJsonObjectOrNull() ?: continue
                val code = obj.stringValue("code").trim()
                if (code.isBlank() || !isValidRedeemCode(code)) continue
                val releaseSec = obj.longValue("to_get_time") ?: 0L
                if (releaseSec > 0L) {
                    if (releaseSec < startSec || releaseSec >= endSec || releaseSec > nowSec) continue
                }
                val reward = cleanRewardHtml(obj.stringValue("title"))
                if (seen.add(code.uppercase())) {
                    results.add(
                        RedeemCodeItem(
                            gameCode = game.code,
                            code = code,
                            reward = reward,
                            source = "米游社前瞻",
                            expiresAtMillis = deadline.expiresAtMillis,
                            isOfficial = true,
                            isDateOnly = deadline.isDateOnly
                        )
                    )
                }
            }
            return results
        }

        internal fun parseBetterGiJson(body: String, nowMillis: Long): List<RedeemCodeItem> {
            val root = JSON.parseToJsonElement(body).jsonArray
            val results = ArrayList<RedeemCodeItem>()
            for (el in root.take(512)) {
                val obj = el.asJsonObjectOrNull() ?: continue
                val title = obj.stringValue("title")
                val server = obj.stringValue("server")
                val region = obj.stringValue("region")
                val tag = obj.stringValue("tag")
                if (server.isNotBlank() && server != "cn") continue
                if (region.isNotBlank() && region != "cn") continue
                if (RESTRICTED_REGION_REGEX.containsMatchIn(title) || RESTRICTED_REGION_REGEX.containsMatchIn(tag)) {
                    continue
                }
                val published = obj.stringValue("time")
                if (published.isNotBlank()) {
                    val pubMillis = parseChinaDateTimeMillis(published)
                    if (pubMillis != null && pubMillis > nowMillis) continue
                }

                // Exclude permanent undated codes (valid blank) so non-livestream days stay clean
                val validStr = obj.stringValue("valid")
                val deadline = parseFlexibleDeadline(validStr, assumeChinaClock = true) ?: continue
                if (deadline.expiresAtMillis <= nowMillis) continue

                val codesArray = obj["codes"]?.asJsonArrayOrNull() ?: continue
                val rawReward = cleanRewardText(obj.stringValue("content").replace('*', '×'))
                val reward = if (rawReward.isNotBlank() && codesArray.size > 1) {
                    "整组共 $rawReward"
                } else {
                    rawReward
                }

                for (codeEl in codesArray.take(32)) {
                    val code = (codeEl as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (!isValidRedeemCode(code)) continue
                    results.add(
                        RedeemCodeItem(
                            gameCode = GameType.GENSHIN.code,
                            code = code,
                            reward = reward,
                            source = "BetterGI",
                            expiresAtMillis = deadline.expiresAtMillis,
                            isOfficial = false,
                            isDateOnly = deadline.isDateOnly
                        )
                    )
                }
            }
            return results
        }

        internal fun parseMarch7thJson(body: String, nowMillis: Long): List<RedeemCodeItem> {
            val root = JSON.parseToJsonElement(body).jsonArray
            val results = ArrayList<RedeemCodeItem>()
            for (el in root.take(512)) {
                val obj = el.asJsonObjectOrNull() ?: continue
                if (obj.stringValue("server") != "cn") continue
                val code = obj.stringValue("code").trim()
                if (!isValidRedeemCode(code)) continue

                val expiresRaw = obj.stringValue("expires_at")
                val deadline = parseFlexibleDeadline(expiresRaw, assumeChinaClock = false) ?: continue
                // Skip March7th's 2099-12-31 permanent placeholder & expired codes
                if (deadline.expiresAtMillis >= MARCH7TH_PLACEHOLDER_MILLIS) continue
                if (deadline.expiresAtMillis <= nowMillis) continue

                results.add(
                    RedeemCodeItem(
                        gameCode = GameType.STAR_RAIL.code,
                        code = code,
                        reward = "",
                        source = "三月七助手",
                        expiresAtMillis = deadline.expiresAtMillis,
                        isOfficial = false,
                        isDateOnly = deadline.isDateOnly
                    )
                )
            }
            return results
        }

        internal fun parseWrittenDeadline(text: String, anchorMillis: Long): ParsedDeadline? {
            val match = WRITTEN_DEADLINE_REGEX.find(text) ?: return null
            val anchorDate = Instant.ofEpochMilli(anchorMillis).atOffset(CHINA_OFFSET).toLocalDate()
            val explicitYear = match.groups["year"]?.value?.toIntOrNull()
            val month = match.groups["month"]?.value?.toIntOrNull() ?: return null
            val day = match.groups["day"]?.value?.toIntOrNull() ?: return null
            val hour = match.groups["hour"]?.value?.toIntOrNull()
            val minute = match.groups["minute"]?.value?.toIntOrNull()
            val second = match.groups["second"]?.value?.toIntOrNull() ?: 0

            val candidateYear = explicitYear ?: run {
                val sameYear = runCatching { LocalDate.of(anchorDate.year, month, day) }.getOrNull()
                if (sameYear != null && sameYear.isBefore(anchorDate.minusDays(2))) {
                    anchorDate.year + 1
                } else {
                    anchorDate.year
                }
            }
            val date = runCatching { LocalDate.of(candidateYear, month, day) }.getOrNull() ?: return null

            return if (hour != null && minute != null) {
                val adjustedDateTime = if (hour == 24 && minute == 0 && second == 0) {
                    date.plusDays(1).atStartOfDay()
                } else if (hour in 0..23 && minute in 0..59 && second in 0..59) {
                    date.atTime(hour, minute, second)
                } else {
                    return null
                }
                ParsedDeadline(
                    expiresAtMillis = adjustedDateTime.toInstant(CHINA_OFFSET).toEpochMilli(),
                    isDateOnly = false
                )
            } else {
                ParsedDeadline(
                    expiresAtMillis = date.atTime(23, 59, 59).toInstant(CHINA_OFFSET).toEpochMilli(),
                    isDateOnly = true
                )
            }
        }

        internal fun mergeAndDeduplicate(
            items: List<RedeemCodeItem>,
            nowMillis: Long
        ): List<RedeemCodeItem> {
            return items
                .filter { !it.isExpired(nowMillis) && isValidRedeemCode(it.code) }
                .groupBy { it.stableKey }
                .values
                .map { group ->
                    val best = group.sortedWith(
                        compareByDescending<RedeemCodeItem> { !it.isDateOnly }
                            .thenByDescending { it.isOfficial }
                            .thenBy { it.expiresAtMillis }
                    ).first()
                    val bestReward = best.reward.ifBlank {
                        group.firstOrNull { it.reward.isNotBlank() }?.reward.orEmpty()
                    }
                    best.copy(reward = bestReward)
                }
                .sortedWith(compareBy<RedeemCodeItem>({ it.expiresAtMillis }, { it.gameCode }, { it.code }))
        }

        private fun parseTemplateDeadline(templateEl: JsonElement?, startMillis: Long): ParsedDeadline? {
            val templateObj = when (templateEl) {
                is JsonObject -> templateEl
                is JsonPrimitive -> {
                    val raw = templateEl.contentOrNull.orEmpty()
                    if (raw.isBlank()) null else runCatching {
                        JSON.parseToJsonElement(raw).jsonObject
                    }.getOrNull()
                }
                else -> null
            } ?: return null

            val tip = cleanPlainHtml(templateObj.stringValue("codeTipText"))
            if (tip.isBlank() || !tip.contains("兑换码")) return null
            val parsed = parseWrittenDeadline(tip, startMillis) ?: return null
            return parsed.takeIf { it.expiresAtMillis > startMillis }
        }

        private fun parseRecapPostDeadline(
            posts: JsonArray,
            game: GameType,
            officialUid: String,
            liveTitle: String,
            startMillis: Long
        ): ParsedDeadline? {
            val version = VERSION_REGEX.find(liveTitle)?.groupValues?.getOrNull(1) ?: return null
            val earliestSec = (startMillis / 1000L) - 86_400L
            val latestSec = (startMillis / 1000L) + 86_400L

            for (el in posts) {
                val item = el.asJsonObjectOrNull() ?: continue
                val post = item["post"]?.asJsonObjectOrNull() ?: continue
                if (post.stringValue("uid") != officialUid) continue
                val subject = post.stringValue("subject")
                if (!matchesGameTitle(subject, game, recap = true) || subject.contains("预告")) continue
                val created = post.longValue("created_at") ?: continue
                if (created !in earliestSec..latestSec) continue
                val postVersion = VERSION_REGEX.find(subject)?.groupValues?.getOrNull(1) ?: continue
                if (postVersion != version) continue

                val body = extractStructuredPostText(post.stringValue("structured_content"))
                if (body.isBlank() || !body.contains("兑换码")) continue
                val deadline = parseWrittenDeadline(body, startMillis)
                if (deadline != null && deadline.expiresAtMillis > startMillis) {
                    return deadline
                }
            }
            return null
        }

        private fun parseHsrRecapFallbackCodes(
            posts: JsonArray,
            officialUid: String,
            nowMillis: Long
        ): List<RedeemCodeItem> {
            val results = ArrayList<RedeemCodeItem>()
            for (el in posts) {
                val post = el.asJsonObjectOrNull()?.get("post")?.asJsonObjectOrNull() ?: continue
                if (post.stringValue("uid") != officialUid) continue
                val subject = post.stringValue("subject")
                if (!subject.contains("前瞻节目速览")) continue
                val createdSec = post.longValue("created_at") ?: continue
                val anchorMillis = createdSec * 1000L
                val body = extractStructuredPostText(post.stringValue("structured_content"))
                val deadline = parseWrittenDeadline(body, anchorMillis) ?: continue
                if (deadline.expiresAtMillis <= nowMillis) continue
                val match = HSR_RECAP_CODES_REGEX.find(body) ?: continue
                for (name in listOf("one", "two", "three")) {
                    val code = match.groups[name]?.value?.trim().orEmpty()
                    if (isValidRedeemCode(code)) {
                        results.add(
                            RedeemCodeItem(
                                gameCode = GameType.STAR_RAIL.code,
                                code = code,
                                reward = "",
                                source = "米游社前瞻",
                                expiresAtMillis = deadline.expiresAtMillis,
                                isOfficial = true,
                                isDateOnly = deadline.isDateOnly
                            )
                        )
                    }
                }
            }
            return results
        }

        private fun extractStructuredPostText(raw: String): String {
            if (raw.isBlank() || raw.length > MAX_STRUCTURED_CONTENT_CHARS) return ""
            val arr = runCatching { JSON.parseToJsonElement(raw).jsonArray }
                .getOrNull() ?: return ""
            val sb = StringBuilder()
            for (part in arr) {
                val insert = part.asJsonObjectOrNull()?.get("insert") as? JsonPrimitive ?: continue
                if (insert.isString) {
                    sb.append(insert.content)
                }
            }
            return sb.toString()
        }

        private fun isRelevantLivestreamText(text: String, recap: Boolean = false): Boolean {
            if (text.isBlank() || text.length > 256) return false
            val matchesTopic = LIVESTREAM_KEYWORD_REGEX.containsMatchIn(text) ||
                (recap && text.contains("情报总览"))
            return matchesTopic && !RESTRICTED_REGION_REGEX.containsMatchIn(text)
        }

        private fun matchesGameTitle(title: String, game: GameType, recap: Boolean = false): Boolean {
            if (!isRelevantLivestreamText(title, recap)) return false
            return when {
                title.contains("原神") -> game == GameType.GENSHIN
                title.contains("星穹铁道") || title.contains("星铁") || title.contains("崩铁") -> game == GameType.STAR_RAIL
                title.contains("绝区零") -> game == GameType.ZZZ
                else -> true
            }
        }

        private fun parseChinaDateTimeMillis(raw: String): Long? {
            val cleaned = raw.trim()
            if (cleaned.isBlank()) return null
            val ldt = runCatching { LocalDateTime.parse(cleaned, CHINA_DATE_TIME_SEC) }.getOrNull()
                ?: runCatching { LocalDateTime.parse(cleaned, CHINA_DATE_TIME_MIN) }.getOrNull()
                ?: return null
            return ldt.toInstant(CHINA_OFFSET).toEpochMilli()
        }

        internal fun parseFlexibleDeadline(raw: String, assumeChinaClock: Boolean): ParsedDeadline? {
            val text = raw.trim()
            if (text.isBlank()) return null

            // Date-only: yyyy-MM-dd
            runCatching { LocalDate.parse(text) }.getOrNull()?.let { date ->
                return ParsedDeadline(
                    expiresAtMillis = date.atTime(23, 59, 59).toInstant(CHINA_OFFSET).toEpochMilli(),
                    isDateOnly = true
                )
            }

            // China local datetime: yyyy-MM-dd HH:mm[:ss]
            if (assumeChinaClock) {
                parseChinaDateTimeMillis(text)?.let { millis ->
                    return ParsedDeadline(expiresAtMillis = millis, isDateOnly = false)
                }
            }

            // ISO-8601 with explicit offset / Z
            runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()?.let { millis ->
                return ParsedDeadline(expiresAtMillis = millis, isDateOnly = false)
            }

            return null
        }

        private fun parseQueryParams(rawQuery: String): Map<String, String> {
            if (rawQuery.isBlank()) return emptyMap()
            val map = LinkedHashMap<String, String>()
            for (pair in rawQuery.split('&')) {
                if (pair.isBlank()) continue
                val idx = pair.indexOf('=')
                val key = if (idx >= 0) pair.substring(0, idx) else pair
                val value = if (idx >= 0) pair.substring(idx + 1) else ""
                val decodedKey = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrDefault(key)
                val decodedVal = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
                map[decodedKey] = decodedVal
            }
            return map
        }

        private fun cleanRewardHtml(html: String): String {
            if (html.isBlank() || html.length > 2048) return ""
            val joined = PARAGRAPH_BREAK_REGEX.replace(html, "、<p")
            return cleanRewardText(cleanPlainHtml(joined).replace('*', '×'))
        }

        private fun cleanPlainHtml(html: String): String {
            val decoded = html
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&nbsp;", " ")
            return WHITESPACE_REGEX.replace(HTML_TAG_REGEX.replace(decoded, ""), " ").trim()
        }

        private fun cleanRewardText(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.length > 160 || trimmed.any { it.isISOControl() || it == '<' || it == '>' }) {
                return ""
            }
            return trimmed
        }

        private inline fun <T> runCatchingNonCancellation(block: () -> T): Result<T> {
            return try {
                Result.success(block())
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

        private fun JsonElement.asJsonObjectOrNull(): JsonObject? = this as? JsonObject
        private fun JsonElement.asJsonArrayOrNull(): JsonArray? = this as? JsonArray
        private fun JsonObject.stringValue(key: String): String =
            (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        private fun JsonObject.intValue(key: String): Int? =
            (this[key] as? JsonPrimitive)?.intOrNull
        private fun JsonObject.longValue(key: String): Long? =
            (this[key] as? JsonPrimitive)?.longOrNull
    }
}
