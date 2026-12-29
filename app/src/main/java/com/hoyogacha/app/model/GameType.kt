package com.hoyogacha.app.model

import androidx.compose.runtime.Immutable

@Immutable
data class BannerConfig(
    val code: String,
    val name: String,
    val maxPity: Int,
    val softPity: Int,
    val tracksFiftyFifty: Boolean = false,
    val isEventBanner: Boolean = false,
    val customApiPath: String? = null,
    val isUgcBanner: Boolean = false,
    val isOptionalBanner: Boolean = false
)

enum class GameType(
    val code: String,
    val displayName: String,
    val shortName: String,
    val highRankCode: String,
    val midRankCode: String,
    val lowRankCode: String,
    val highRankLabel: String,
    val midRankLabel: String,
    val lowRankLabel: String,
    val cnApiHost: String,
    val osApiHost: String,
    val defaultApiPath: String,
    val usesRealGachaType: Boolean,
    val primaryCharacterLabel: String,
    val recordsSearchPlaceholder: String,
    val banners: List<BannerConfig>,
    val standardHighRankCharacters: Set<String>
) {
    GENSHIN(
        code = "hk4e",
        displayName = "原神",
        shortName = "原神",
        highRankCode = "5",
        midRankCode = "4",
        lowRankCode = "3",
        highRankLabel = "5★",
        midRankLabel = "4★",
        lowRankLabel = "3★",
        cnApiHost = "public-operation-hk4e.mihoyo.com",
        osApiHost = "public-operation-hk4e-sg.hoyoverse.com",
        defaultApiPath = "/gacha_info/api/getGachaLog",
        usesRealGachaType = false,
        primaryCharacterLabel = "角色",
        recordsSearchPlaceholder = "搜索角色、武器或日期",
        banners = listOf(
            BannerConfig("301", "角色活动祈愿", maxPity = 90, softPity = 74, tracksFiftyFifty = true, isEventBanner = true),
            BannerConfig("302", "武器活动祈愿", maxPity = 80, softPity = 63, tracksFiftyFifty = false, isEventBanner = true),
            BannerConfig("500", "集录祈愿", maxPity = 90, softPity = 74, tracksFiftyFifty = false, isEventBanner = true),
            BannerConfig("200", "常驻祈愿", maxPity = 90, softPity = 74, tracksFiftyFifty = false, isEventBanner = false),
            BannerConfig("100", "新手祈愿", maxPity = 20, softPity = 20, tracksFiftyFifty = false, isEventBanner = false),
            // 原神·千星奇域 (UIGF v4.2 hk4e_ugc) 并入原神栏
            BannerConfig(
                code = "2000",
                name = "千星奇域·活动颂愿",
                maxPity = 70,
                softPity = 56,
                isEventBanner = true,
                customApiPath = "/gacha_info/api/getBeyondGachaLog",
                isUgcBanner = true
            ),
            BannerConfig(
                code = "20011",
                name = "千星奇域·男装 I",
                maxPity = 70,
                softPity = 56,
                isEventBanner = true,
                customApiPath = "/gacha_info/api/getBeyondGachaLog",
                isUgcBanner = true
            ),
            BannerConfig(
                code = "20012",
                name = "千星奇域·女装 I",
                maxPity = 70,
                softPity = 56,
                isEventBanner = true,
                customApiPath = "/gacha_info/api/getBeyondGachaLog",
                isUgcBanner = true
            ),
            BannerConfig(
                code = "20021",
                name = "千星奇域·男装 II",
                maxPity = 70,
                softPity = 56,
                isEventBanner = true,
                customApiPath = "/gacha_info/api/getBeyondGachaLog",
                isUgcBanner = true
            ),
            BannerConfig(
                code = "20022",
                name = "千星奇域·女装 II",
                maxPity = 70,
                softPity = 56,
                isEventBanner = true,
                customApiPath = "/gacha_info/api/getBeyondGachaLog",
                isUgcBanner = true
            ),
            BannerConfig(
                code = "1000",
                name = "千星奇域·常驻颂愿",
                maxPity = 70,
                softPity = 56,
                isEventBanner = false,
                customApiPath = "/gacha_info/api/getBeyondGachaLog",
                isUgcBanner = true
            )
        ),
        standardHighRankCharacters = setOf(
            "刻晴", "莫娜", "七七", "迪卢克", "琴", "提纳里", "迪希雅", "梦见月瑞希",
            "keqing", "mona", "qiqi", "diluc", "jean", "tighnari", "dehya", "yumemizuki mizuki"
        )
    ),
    STAR_RAIL(
        code = "hkrpg",
        displayName = "崩坏：星穹铁道",
        shortName = "星铁",
        highRankCode = "5",
        midRankCode = "4",
        lowRankCode = "3",
        highRankLabel = "5★",
        midRankLabel = "4★",
        lowRankLabel = "3★",
        cnApiHost = "public-operation-hkrpg.mihoyo.com",
        osApiHost = "public-operation-hkrpg-sg.hoyoverse.com",
        defaultApiPath = "/common/hkrpg_gacha_record/api/getGachaLog",
        usesRealGachaType = false,
        primaryCharacterLabel = "角色",
        recordsSearchPlaceholder = "搜索角色、光锥或日期",
        banners = listOf(
            BannerConfig("11", "角色活动跃迁", maxPity = 90, softPity = 74, tracksFiftyFifty = true, isEventBanner = true),
            BannerConfig("12", "光锥活动跃迁", maxPity = 80, softPity = 66, tracksFiftyFifty = false, isEventBanner = true),
            BannerConfig(
                code = "21",
                name = "角色联动跃迁",
                maxPity = 90,
                softPity = 74,
                tracksFiftyFifty = true,
                isEventBanner = true,
                customApiPath = "/common/hkrpg_gacha_record/api/getLdGachaLog"
            ),
            BannerConfig(
                code = "22",
                name = "光锥联动跃迁",
                maxPity = 80,
                softPity = 66,
                tracksFiftyFifty = false,
                isEventBanner = true,
                customApiPath = "/common/hkrpg_gacha_record/api/getLdGachaLog"
            ),
            BannerConfig("1", "群星跃迁", maxPity = 90, softPity = 74, tracksFiftyFifty = false, isEventBanner = false),
            BannerConfig("2", "始发跃迁", maxPity = 50, softPity = 50, tracksFiftyFifty = false, isEventBanner = false)
        ),
        standardHighRankCharacters = setOf(
            "姬子", "瓦尔特", "布洛妮娅", "杰帕德", "克拉拉", "彦卿", "白露",
            "himeko", "welt", "bronya", "gepard", "clara", "yanqing", "bailu"
        )
    ),
    ZZZ(
        code = "nap",
        displayName = "绝区零",
        shortName = "绝区零",
        highRankCode = "4",
        midRankCode = "3",
        lowRankCode = "2",
        highRankLabel = "S级",
        midRankLabel = "A级",
        lowRankLabel = "B级",
        cnApiHost = "public-operation-nap.mihoyo.com",
        osApiHost = "public-operation-nap-sg.hoyoverse.com",
        defaultApiPath = "/common/gacha_record/api/getGachaLog",
        usesRealGachaType = true,
        primaryCharacterLabel = "代理人",
        recordsSearchPlaceholder = "搜索代理人、音擎、邦布或日期",
        banners = listOf(
            BannerConfig("2", "独家频段", maxPity = 90, softPity = 74, tracksFiftyFifty = true, isEventBanner = true),
            BannerConfig("3", "音擎频段", maxPity = 80, softPity = 65, tracksFiftyFifty = false, isEventBanner = true),
            BannerConfig("1", "常驻频段", maxPity = 90, softPity = 74, tracksFiftyFifty = false, isEventBanner = false),
            BannerConfig("5", "邦布频段", maxPity = 80, softPity = 65, tracksFiftyFifty = false, isEventBanner = false),
            BannerConfig("102", "独家重映", maxPity = 90, softPity = 74, tracksFiftyFifty = true, isEventBanner = true, isOptionalBanner = true),
            BannerConfig("103", "音擎回响", maxPity = 80, softPity = 65, tracksFiftyFifty = false, isEventBanner = true, isOptionalBanner = true)
        ),
        standardHighRankCharacters = setOf(
            "猫又", "11号", "「11号」", "珂蕾妲", "莱卡恩", "格莉丝", "丽娜",
            "nekomata", "soldier 11", "koleda", "lycaon", "grace", "rina"
        )
    );

    fun normalizeBannerType(rawGachaType: String): String {
        return when (this) {
            GENSHIN -> if (rawGachaType == "400") "301" else rawGachaType
            STAR_RAIL -> rawGachaType
            ZZZ -> rawGachaType
        }
    }

    fun bannerByCode(code: String): BannerConfig? {
        val normalized = normalizeBannerType(code)
        return banners.firstOrNull { it.code == normalized }
    }

    fun isHighRank(rankType: String): Boolean = rankType == highRankCode

    fun isMidRank(rankType: String): Boolean = rankType == midRankCode

    fun isLowRank(rankType: String): Boolean = when (this) {
        GENSHIN -> rankType == "3" || rankType == "2"
        else -> rankType == lowRankCode
    }

    fun isStandardOffBanner(itemName: String): Boolean {
        val trimmed = itemName.trim()
        val stripped = trimmed.replace("「", "").replace("」", "").trim()
        return standardHighRankCharacters.contains(trimmed) ||
            standardHighRankCharacters.contains(trimmed.lowercase()) ||
            standardHighRankCharacters.contains(stripped) ||
            standardHighRankCharacters.contains(stripped.lowercase())
    }

    fun rarityLabel(rankType: String): String = when (rankType) {
        highRankCode -> highRankLabel
        midRankCode -> midRankLabel
        lowRankCode -> lowRankLabel
        else -> "${rankType}★"
    }

    fun itemTypeSortRank(itemType: String): Int {
        val normalized = itemType.trim().lowercase()
        return when (this) {
            GENSHIN -> when (normalized) {
                "角色", "character" -> 0
                "武器", "weapon" -> 1
                else -> Int.MAX_VALUE
            }

            STAR_RAIL -> when (normalized) {
                "角色", "character" -> 0
                "光锥", "light cone", "lightcone" -> 1
                else -> Int.MAX_VALUE
            }

            ZZZ -> when (normalized) {
                "代理人", "agent", "agents", "character" -> 0
                "音擎", "w-engine", "w-engines", "weapon" -> 1
                "邦布", "bangboo" -> 2
                else -> Int.MAX_VALUE
            }
        }
    }

    fun sortItemTypes(types: Iterable<String>): List<String> = types
        .filter { it.isNotBlank() }
        .distinct()
        .sortedWith(compareBy<String>({ itemTypeSortRank(it) }, { it }))

    companion object {
        val GENSHIN_UGC_BANNER_CODES: Set<String> = setOf(
            "1000", "2000", "20011", "20012", "20021", "20022"
        )

        fun isGenshinUgcBanner(bannerCode: String): Boolean =
            bannerCode in GENSHIN_UGC_BANNER_CODES

        fun fromCode(code: String): GameType {
            if (code.equals("hk4e_ugc", ignoreCase = true)) return GENSHIN
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: GENSHIN
        }
    }
}
