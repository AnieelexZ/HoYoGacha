package com.hoyogacha.app.domain

import com.hoyogacha.app.model.GameType

data class TimeWindow(
    val startInclusive: String,
    val endInclusive: String = OffBannerRules.MAX_TIME
) {
    fun contains(normalizedTime: String): Boolean =
        normalizedTime >= startInclusive && normalizedTime <= endInclusive
}

data class OffBannerEntry(
    val itemId: String,
    val names: Set<String>,
    val isPermanentStandard: Boolean,
    val offBannerWindows: List<TimeWindow>
)

/**
 * Time-windowed 50/50 off-banner rules aligned with official banner rules across all three games:
 * - Genshin: permanent standard 5 + 3.1/3.6/5.5 additions, excluding Keqing's 1.3 UP banner.
 * - Honkai: Star Rail: permanent 7 + Celestial Invitation (3.2 & 4.2), excluding Blade's 3.4 rerun on banner 11.
 * - Zenless Zone Zero: permanent 6 + Custom Search (3.1: Caesar / Yanagi / Zhu Yuan).
 *
 * Historical time-window schedules referenced from official announcements and
 * Scighost/Starward (MIT License): https://github.com/Scighost/Starward
 */
object OffBannerRules {

    const val MAX_TIME = "9999-12-31 23:59:59"

    private val GENSHIN_301 = listOf(
        OffBannerEntry(
            itemId = "10000003",
            names = namesOf("琴", "jean"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2020-09-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "10000016",
            names = namesOf("迪卢克", "diluc"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2020-09-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "10000035",
            names = namesOf("七七", "qiqi"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2020-09-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "10000041",
            names = namesOf("莫娜", "mona"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2020-09-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "10000042",
            names = namesOf("刻晴", "keqing"),
            isPermanentStandard = true,
            offBannerWindows = listOf(
                TimeWindow("2020-09-01 00:00:00", "2021-02-17 17:59:59"),
                TimeWindow("2021-03-02 16:00:00")
            )
        ),
        OffBannerEntry(
            itemId = "10000069",
            names = namesOf("提纳里", "tighnari"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2022-09-27 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "10000079",
            names = namesOf("迪希雅", "dehya"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2023-04-11 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "10000109",
            names = namesOf("梦见月瑞希", "yumemizuki mizuki"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2025-03-25 18:00:00"))
        )
    )

    private val HSR_PERMANENT_STANDARD = listOf(
        OffBannerEntry(
            itemId = "1003",
            names = namesOf("姬子", "himeko"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2023-04-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1004",
            names = namesOf("瓦尔特", "welt"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2023-04-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1101",
            names = namesOf("布洛妮娅", "bronya"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2023-04-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1104",
            names = namesOf("杰帕德", "gepard"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2023-04-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1107",
            names = namesOf("克拉拉", "clara"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2023-04-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1209",
            names = namesOf("彦卿", "yanqing"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2023-04-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1211",
            names = namesOf("白露", "bailu"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2023-04-01 00:00:00"))
        )
    )

    private val HSR_11 = HSR_PERMANENT_STANDARD + listOf(
        // Celestial Invitation (3.2)
        OffBannerEntry(
            itemId = "1102",
            names = namesOf("希儿", "seele"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2025-04-08 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "1205",
            names = namesOf("刃", "blade"),
            isPermanentStandard = false,
            offBannerWindows = listOf(
                TimeWindow("2025-04-08 18:00:00", "2025-07-23 11:59:59"),
                TimeWindow("2025-08-12 15:00:00")
            )
        ),
        OffBannerEntry(
            itemId = "1208",
            names = namesOf("符玄", "fu xuan"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2025-04-08 18:00:00"))
        ),
        // Celestial Invitation (4.2) — exact match prevents colliding with "银狼 LV.999"
        OffBannerEntry(
            itemId = "1006",
            names = namesOf("银狼", "silver wolf"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-04-21 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "1221",
            names = namesOf("云璃", "yunli"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-04-21 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "1302",
            names = namesOf("银枝", "argenti"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-04-21 18:00:00"))
        )
    )

    private val HSR_21 = HSR_PERMANENT_STANDARD + listOf(
        // Collab banners never feature Blade as UP, even during his 3.4 standard rerun
        OffBannerEntry(
            itemId = "1102",
            names = namesOf("希儿", "seele"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2025-07-11 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1205",
            names = namesOf("刃", "blade"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2025-07-11 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1208",
            names = namesOf("符玄", "fu xuan"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2025-07-11 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1006",
            names = namesOf("银狼", "silver wolf"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-04-21 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "1221",
            names = namesOf("云璃", "yunli"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-04-21 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "1302",
            names = namesOf("银枝", "argenti"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-04-21 18:00:00"))
        )
    )

    private val ZZZ_EXCLUSIVE = listOf(
        OffBannerEntry(
            itemId = "1021",
            names = namesOf("猫又", "猫宫又奈", "nekomata"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2024-07-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1041",
            names = namesOf("11号", "soldier 11"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2024-07-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1101",
            names = namesOf("珂蕾妲", "珂蕾妲·贝洛伯格", "koleda"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2024-07-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1141",
            names = namesOf("莱卡恩", "冯·莱卡恩", "lycaon"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2024-07-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1181",
            names = namesOf("格莉丝", "格莉丝·霍华德", "grace"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2024-07-01 00:00:00"))
        ),
        OffBannerEntry(
            itemId = "1211",
            names = namesOf("丽娜", "亚历山德丽娜·莎芭丝提安", "rina"),
            isPermanentStandard = true,
            offBannerWindows = listOf(TimeWindow("2024-07-01 00:00:00"))
        ),
        // Custom Search (3.1+)
        OffBannerEntry(
            itemId = "1071",
            names = namesOf("凯撒", "凯撒·金", "caesar", "caesar king"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-07-28 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "1221",
            names = namesOf("柳", "月城柳", "yanagi", "tsukishiro yanagi"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-07-28 18:00:00"))
        ),
        OffBannerEntry(
            itemId = "1241",
            names = namesOf("朱鸢", "zhu yuan"),
            isPermanentStandard = false,
            offBannerWindows = listOf(TimeWindow("2026-07-28 18:00:00"))
        )
    )

    private val RULES_BY_BANNER: Map<Pair<GameType, String>, List<OffBannerEntry>> = mapOf(
        (GameType.GENSHIN to "301") to GENSHIN_301,
        (GameType.STAR_RAIL to "11") to HSR_11,
        (GameType.STAR_RAIL to "21") to HSR_21,
        (GameType.ZZZ to "2") to ZZZ_EXCLUSIVE,
        (GameType.ZZZ to "102") to ZZZ_EXCLUSIVE
    )

    private val BY_ID_INDEX: Map<Pair<GameType, String>, Map<String, OffBannerEntry>> =
        RULES_BY_BANNER.mapValues { (_, entries) -> entries.associateBy { it.itemId } }

    fun isOffBanner(
        game: GameType,
        bannerCode: String,
        itemId: String,
        itemName: String,
        pullTime: String
    ): Boolean {
        val key = game to game.normalizeBannerType(bannerCode)
        val entries = RULES_BY_BANNER[key] ?: return false
        val trimmedId = itemId.trim()
        val byId = if (trimmedId.isNotBlank() && trimmedId != "0") {
            BY_ID_INDEX[key]?.get(trimmedId)
        } else {
            null
        }
        val entry = byId ?: run {
            val normalizedName = stripBracketsAndLower(itemName)
            if (normalizedName.isBlank()) null else entries.firstOrNull { normalizedName in it.names }
        } ?: return false

        val normalizedTime = normalizeTimestamp(pullTime)
        return if (normalizedTime == null) {
            entry.isPermanentStandard
        } else {
            entry.offBannerWindows.any { it.contains(normalizedTime) }
        }
    }

    private val FULL_TIMESTAMP_REGEX = Regex("""^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$""")
    private val DATE_ONLY_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

    private fun normalizeTimestamp(rawTime: String): String? {
        val cleaned = rawTime.trim()
            .replace('T', ' ')
            .replace('/', '-')
        val candidate = when {
            cleaned.length == 10 && DATE_ONLY_REGEX.matches(cleaned) -> "$cleaned 00:00:00"
            cleaned.length >= 19 -> cleaned.substring(0, 19)
            else -> return null
        }
        return candidate.takeIf { FULL_TIMESTAMP_REGEX.matches(it) }
    }

    private fun stripBracketsAndLower(raw: String): String = raw
        .replace("「", "")
        .replace("」", "")
        .replace("『", "")
        .replace("』", "")
        .trim()
        .lowercase()

    private fun namesOf(vararg values: String): Set<String> =
        values.mapTo(HashSet()) { stripBracketsAndLower(it) }
}
