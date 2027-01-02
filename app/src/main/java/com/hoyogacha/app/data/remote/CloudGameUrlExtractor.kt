package com.hoyogacha.app.data.remote

import com.hoyogacha.app.model.GameType

enum class CloudGameTarget(
    val gameType: GameType,
    val title: String,
    val cloudUrl: String,
    val hintText: String
) {
    STAR_RAIL(
        gameType = GameType.STAR_RAIL,
        title = "云·星穹铁道",
        cloudUrl = "https://sr.mihoyo.com/cloud/#/",
        hintText = "进入游戏后打开「跃迁 → 查看详情 → 历史记录」，自动捕获后将立即同步"
    ),
    GENSHIN(
        gameType = GameType.GENSHIN,
        title = "云·原神",
        cloudUrl = "https://ys.mihoyo.com/cloud/#/",
        hintText = "进入游戏后打开「祈愿 → 历史记录」，自动捕获后将立即同步"
    )
}

object CloudGameUrlExtractor {

    private val OFFICIAL_GACHA_URL_REGEX = Regex(
        pattern = """https://(?:webstatic(?:-sea)?|hk4e-api(?:-os)?|api(?:-os)?-takumi|gs|public-operation-(?:hk4e|hkrpg|nap))\.(?:mihoyo|hoyoverse)\.com[/?#][^\s"'<>\\]*gacha[^\s"'<>\\]*authkey=[^\s"'<>\\]+""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ';', ')', ']', '}')

    fun extractFromWebRequestUrl(url: String?, expectedGame: GameType? = null): String? {
        if (url.isNullOrBlank()) return null
        if (!url.contains("authkey=", ignoreCase = true) || !url.contains("gacha", ignoreCase = true)) {
            return null
        }
        return extractValidGachaUrl(url, expectedGame)
    }

    fun extractValidGachaUrl(rawText: String, expectedGame: GameType? = null): String? {
        if (rawText.isBlank()) return null
        val normalized = normalizeEscapedText(rawText)
        val matches = OFFICIAL_GACHA_URL_REGEX.findAll(normalized).toList()
        for (idx in matches.lastIndex downTo 0) {
            val candidate = matches[idx].value.trimEnd(*TRAILING_PUNCTUATION)
            val parsed = GachaUrlParser.parse(candidate).getOrNull() ?: continue
            if (expectedGame == null || parsed.game == expectedGame) {
                return candidate
            }
        }
        return null
    }

    private val TRUSTED_OFFICIAL_DOMAINS = listOf(
        "mihoyo.com",
        "miyoushe.com",
        "hoyoverse.com",
        "hoyolab.com"
    )

    val ALLOWED_INTENT_PACKAGES: Set<String> = setOf(
        "com.tencent.mm",
        "com.eg.android.AlipayGphone"
    )

    fun isTrustedOfficialOriginHost(host: String?): Boolean {
        val normalized = host?.trim()?.lowercase()?.trimEnd('.') ?: return false
        if (normalized.isEmpty()) return false
        return TRUSTED_OFFICIAL_DOMAINS.any { domain ->
            normalized == domain || normalized.endsWith(".$domain")
        }
    }

    fun isAllowedCloudExternalScheme(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("weixin://") || lower.startsWith("alipays://")
    }

    private fun normalizeEscapedText(rawText: String): String {
        return rawText
            .replace("\\u0026", "&", ignoreCase = true)
            .replace("\\u003d", "=", ignoreCase = true)
            .replace("\\u002f", "/", ignoreCase = true)
            .replace("\\u002b", "+", ignoreCase = true)
            .replace("\\/", "/")
            .replace("&amp;", "&", ignoreCase = true)
    }
}
