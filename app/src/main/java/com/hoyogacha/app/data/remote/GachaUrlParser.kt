package com.hoyogacha.app.data.remote

import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.ParsedGachaUrl
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class GachaUrlParseException(message: String) : IllegalArgumentException(message)

object GachaUrlParser {

    private val URL_REGEX = Regex("""https?://[^\s"'<>]+""")

    private val IGNORED_PASSTHROUGH_KEYS = setOf(
        "authkey",
        "authkey_ver",
        "sign_type",
        "gacha_type",
        "real_gacha_type",
        "page",
        "size",
        "end_id",
        "lang",
        "game_biz",
        "init_type",
        "init_log_gacha_type",
        "init_log_gacha_base_type",
        "gacha_id",
        "timestamp"
    )

    fun parse(rawInput: String): Result<ParsedGachaUrl> = runCatching {
        val cleanedInput = rawInput.trim()
        if (cleanedInput.isEmpty()) {
            throw GachaUrlParseException("请先粘贴抽卡记录链接")
        }

        val extractedUrl = URL_REGEX.find(cleanedInput)?.value
            ?: throw GachaUrlParseException("未检测到有效的 http/https 链接，请检查粘贴内容")

        val uri = try {
            URI(extractedUrl)
        } catch (e: Exception) {
            throw GachaUrlParseException("链接格式无效：${e.localizedMessage ?: "无法解析 URI"}")
        }

        val host = (uri.host ?: "").lowercase()
        val path = (uri.path ?: "").lowercase()
        val rawParams = extractRawQueryParams(uri)

        val rawAuthKey = rawParams["authkey"]?.takeIf { it.isNotBlank() }
            ?: throw GachaUrlParseException("链接中缺少 authkey 参数，请确认复制的是完整的抽卡历史链接")

        val normalizedAuthKey = normalizeEncodedAuthKey(rawAuthKey)
        val gameBiz = decodeParam(rawParams["game_biz"]).lowercase()
        val region = decodeParam(rawParams["region"])
        val lang = decodeParam(rawParams["lang"]).ifBlank { "zh-cn" }
        val authKeyVer = decodeParam(rawParams["authkey_ver"]).ifBlank { "1" }
        val signType = decodeParam(rawParams["sign_type"]).ifBlank { "2" }

        val game = detectGame(host, path, gameBiz, rawParams)
            ?: throw GachaUrlParseException(
                "无法识别链接所属游戏，请确认链接来自原神、崩坏：星穹铁道或绝区零的抽卡记录页面"
            )

        val isOverseas = detectOverseas(host, gameBiz, region)

        val effectiveGameBiz = gameBiz.ifBlank {
            when (game) {
                GameType.GENSHIN -> if (isOverseas) "hk4e_global" else "hk4e_cn"
                GameType.STAR_RAIL -> if (isOverseas) "hkrpg_global" else "hkrpg_cn"
                GameType.ZZZ -> if (isOverseas) "nap_global" else "nap_cn"
            }
        }

        val extraParams = rawParams
            .filterKeys { key -> key.isNotBlank() && key !in IGNORED_PASSTHROUGH_KEYS }
            .mapValues { (_, value) -> decodeParam(value) }
            .filterValues { it.isNotBlank() }

        ParsedGachaUrl(
            game = game,
            isOverseas = isOverseas,
            rawAuthKey = normalizedAuthKey,
            authKeyVer = authKeyVer,
            signType = signType,
            gameBiz = effectiveGameBiz,
            lang = lang,
            region = region,
            extraQueryParams = extraParams,
            originalUrl = extractedUrl
        )
    }

    private fun extractRawQueryParams(uri: URI): Map<String, String> {
        val result = LinkedHashMap<String, String>()

        fun parseSegment(querySegment: String?) {
            if (querySegment.isNullOrBlank()) return
            querySegment.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val key = pair.substring(0, idx).trim()
                    val value = pair.substring(idx + 1).trim()
                    if (key.isNotEmpty()) {
                        result[key] = value
                    }
                }
            }
        }

        parseSegment(uri.rawQuery)

        val rawFragment = uri.rawFragment
        if (!rawFragment.isNullOrBlank()) {
            val queryIdx = rawFragment.indexOf('?')
            if (queryIdx >= 0 && queryIdx + 1 < rawFragment.length) {
                parseSegment(rawFragment.substring(queryIdx + 1))
            }
        }

        return result
    }

    private fun normalizeEncodedAuthKey(rawValue: String): String {
        val trimmed = rawValue.trim()
        val hasPercentEncoding = trimmed.contains("%2B", ignoreCase = true) ||
            trimmed.contains("%2F", ignoreCase = true) ||
            trimmed.contains("%3D", ignoreCase = true) ||
            trimmed.contains("%")

        return if (hasPercentEncoding) {
            trimmed.replace(" ", "%2B").replace("+", "%2B")
        } else {
            URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
                .replace("+", "%20")
        }
    }

    private fun detectGame(
        host: String,
        path: String,
        gameBiz: String,
        rawParams: Map<String, String>
    ): GameType? {
        return when {
            path.contains("getbeyondgachalog") ||
                path.contains("beyond") ||
                path.contains("hk4e_ugc") ||
                rawParams.containsKey("op_gacha_type") -> GameType.GENSHIN
            gameBiz.startsWith("hk4e") -> GameType.GENSHIN
            gameBiz.startsWith("hkrpg") -> GameType.STAR_RAIL
            gameBiz.startsWith("nap") || gameBiz.startsWith("zzz") -> GameType.ZZZ
            host.contains("hk4e") || host.contains("genshin") || path.contains("hk4e") || path.contains("genshin") -> GameType.GENSHIN
            host.contains("hkrpg") || host.contains("starrail") || path.contains("hkrpg") || path.contains("e20211215gacha") -> GameType.STAR_RAIL
            host.contains("nap") || host.contains("zzz") || path.contains("/nap/") || path.contains("e20230424gacha") -> GameType.ZZZ
            rawParams.containsKey("real_gacha_type") -> GameType.ZZZ
            path.contains("gacha_info/api/getgachalog") -> GameType.GENSHIN
            else -> null
        }
    }

    private fun detectOverseas(host: String, gameBiz: String, region: String): Boolean {
        val regionLower = region.lowercase()
        return when {
            gameBiz.contains("global") || gameBiz.contains("os") -> true
            gameBiz.contains("cn") -> false
            host.contains("hoyoverse.com") || host.contains("-sg.") || host.contains("-os.") -> true
            host.contains("mihoyo.com") -> false
            regionLower.startsWith("os_") || regionLower.startsWith("prod_official_") -> true
            regionLower.startsWith("cn_") || regionLower.startsWith("prod_gf_cn") || regionLower.startsWith("prod_qd_cn") -> false
            else -> false
        }
    }

    private fun decodeParam(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return try {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            value
        }
    }

    fun inferTimezoneOffset(region: String, isOverseas: Boolean): Int {
        val lower = region.lowercase()
        return when {
            lower.contains("usa") || lower.contains("america") -> -5
            lower.contains("eur") -> 1
            lower.contains("asia") || lower.contains("cht") || lower.contains("tw") || lower.contains("hk") -> 8
            lower.contains("cn") -> 8
            isOverseas -> 8
            else -> 8
        }
    }
}
