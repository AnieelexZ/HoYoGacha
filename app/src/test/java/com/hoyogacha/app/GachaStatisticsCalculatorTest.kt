package com.hoyogacha.app

import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.domain.GachaStatisticsCalculator
import com.hoyogacha.app.model.GameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GachaStatisticsCalculatorTest {

    @Test
    fun genshinDualBanner400_mergesInto301AndTracksFiftyFifty() {
        val records = mutableListOf<GachaRecordEntity>()
        var seq = 1L

        fun add(gachaType: String, name: String, rank: String) {
            records.add(
                GachaRecordEntity(
                    id = (1700000000000000000L + seq++).toString(),
                    gameCode = GameType.GENSHIN.code,
                    uid = "10001",
                    gachaType = gachaType,
                    uigfGachaType = GameType.GENSHIN.normalizeBannerType(gachaType),
                    time = "2026-01-01 12:00:00",
                    name = name,
                    itemType = if (rank == "3") "武器" else "角色",
                    rankType = rank
                )
            )
        }

        // 9 filler pulls on 301, then off-banner Keqing on 400 (10th pull)
        repeat(9) { add("301", "冷刃", "3") }
        add("400", "刻晴", "5")

        // 4 filler pulls on 400, then guaranteed Furina on 301 (5th pull)
        repeat(4) { add("400", "黎明神剑", "3") }
        add("301", "芙宁娜", "5")

        // 3 filler pulls after Furina
        repeat(3) { add("301", "班尼特", "4") }

        val stats = GachaStatisticsCalculator.calculate(GameType.GENSHIN, records)
        val charBanner = stats.bannerStats.first { it.bannerCode == "301" }

        assertEquals(18, charBanner.totalPulls)
        assertEquals(3, charBanner.currentPity)
        assertEquals(2, charBanner.highRankCount)
        assertEquals(7.5f, charBanner.averageHighRankPulls, 0.01f)
        assertEquals(0, charBanner.fiftyFiftyWins)
        assertEquals(1, charBanner.fiftyFiftyLosses)
        assertFalse(charBanner.nextIsGuaranteed)

        // Newest first in highRankHistory
        assertEquals("芙宁娜", charBanner.highRankHistory[0].name)
        assertEquals(5, charBanner.highRankHistory[0].pityUsed)
        assertTrue(charBanner.highRankHistory[0].isGuaranteed)
        assertFalse(charBanner.highRankHistory[0].isOffBanner)

        assertEquals("刻晴", charBanner.highRankHistory[1].name)
        assertEquals(10, charBanner.highRankHistory[1].pityUsed)
        assertTrue(charBanner.highRankHistory[1].isOffBanner)
    }

    @Test
    fun zzzRankType4_isTreatedAsSRank() {
        val records = listOf(
            GachaRecordEntity("1001", "nap", "20001", "2", "2", time = "2026-02-01 10:00:00", name = "B音擎", itemType = "音擎", rankType = "2"),
            GachaRecordEntity("1002", "nap", "20001", "2", "2", time = "2026-02-01 10:00:00", name = "苍角", itemType = "代理人", rankType = "3"),
            GachaRecordEntity("1003", "nap", "20001", "2", "2", time = "2026-02-01 10:00:00", name = "星见雅", itemType = "代理人", rankType = "4")
        )

        val stats = GachaStatisticsCalculator.calculate(GameType.ZZZ, records)
        val exclusive = stats.bannerStats.first { it.bannerCode == "2" }

        assertEquals(3, exclusive.totalPulls)
        assertEquals(1, exclusive.highRankCount)
        assertEquals(1, exclusive.midRankCount)
        assertEquals(1, exclusive.lowRankCount)
        assertEquals(0, exclusive.currentPity)
        assertEquals(3, exclusive.highRankHistory.first().pityUsed)
        assertEquals(1, exclusive.fiftyFiftyWins)
    }

    @Test
    fun hsrCelestialInvitation_respectsTimeWindowsAndBladeRerunAndCollab() {
        fun pull(id: String, banner: String, time: String, itemId: String, name: String) =
            GachaRecordEntity(
                id = id,
                gameCode = GameType.STAR_RAIL.code,
                uid = "10002",
                gachaType = banner,
                uigfGachaType = banner,
                itemId = itemId,
                time = time,
                name = name,
                itemType = "角色",
                rankType = "5"
            )

        val records11 = listOf(
            // Seele before 3.2 -> UP win
            pull("1", "11", "2023-05-01 12:00:00", "1102", "希儿"),
            // Seele after 3.2 -> Celestial Invitation loss
            pull("2", "11", "2025-05-01 12:00:00", "1102", "希儿"),
            // Next 5-star after Seele loss -> guaranteed
            pull("3", "11", "2025-05-02 12:00:00", "1407", "遐蝶"),
            // Blade during 3.4 Phase 2 rerun on banner 11 -> UP win
            pull("4", "11", "2025-07-25 12:00:00", "1205", "刃"),
            // Blade after rerun ends -> loss
            pull("5", "11", "2025-08-15 12:00:00", "1205", "刃"),
            // Guaranteed pull consuming Blade loss
            pull("6", "11", "2025-08-20 12:00:00", "1410", "海瑟音"),
            // Yunli & Argenti before 4.2 -> wins
            pull("7", "11", "2024-08-01 12:00:00", "1221", "云璃"),
            pull("8", "11", "2024-07-10 12:00:00", "1302", "银枝"),
            // Silver Wolf LV.999 after 4.2 -> NOT off-banner
            pull("9", "11", "2026-04-25 12:00:00", "1501", "银狼 LV.999"),
            // Old Silver Wolf after 4.2 -> loss
            pull("10", "11", "2026-05-01 12:00:00", "1006", "银狼"),
            // Guaranteed pull consuming Silver Wolf loss
            pull("11", "11", "2026-05-05 12:00:00", "1502", "新角色")
        )

        val stats11 = GachaStatisticsCalculator.calculate(GameType.STAR_RAIL, records11)
        val banner11 = stats11.bannerStats.first { it.bannerCode == "11" }
        val byId11 = banner11.highRankHistory.associateBy { it.recordId }

        assertFalse(byId11["1"]!!.isOffBanner)
        assertTrue(byId11["2"]!!.isOffBanner)
        assertTrue(byId11["3"]!!.isGuaranteed)
        assertFalse(byId11["4"]!!.isOffBanner)
        assertTrue(byId11["5"]!!.isOffBanner)
        assertTrue(byId11["6"]!!.isGuaranteed)
        assertFalse(byId11["7"]!!.isOffBanner)
        assertFalse(byId11["8"]!!.isOffBanner)
        assertFalse(byId11["9"]!!.isOffBanner)
        assertTrue(byId11["10"]!!.isOffBanner)
        assertTrue(byId11["11"]!!.isGuaranteed)
        assertEquals(3, banner11.fiftyFiftyLosses)
        assertEquals(5, banner11.fiftyFiftyWins)

        // Blade on collab banner 21 during 3.4 standard rerun is still a loss
        val records21 = listOf(
            pull("20", "21", "2025-07-25 12:00:00", "1205", "刃"),
            pull("21", "21", "2025-07-26 12:00:00", "1014", "Saber"),
            pull("22", "21", "2026-05-01 12:00:00", "1221", "云璃"),
            pull("23", "21", "2026-05-02 12:00:00", "1302", "银枝")
        )
        val stats21 = GachaStatisticsCalculator.calculate(GameType.STAR_RAIL, records21)
        val banner21 = stats21.bannerStats.first { it.bannerCode == "21" }
        val byId21 = banner21.highRankHistory.associateBy { it.recordId }
        assertTrue(byId21["20"]!!.isOffBanner)
        assertTrue(byId21["21"]!!.isGuaranteed)
        assertTrue(byId21["22"]!!.isOffBanner)
        // Guaranteed pity invariant: even if a character is in OffBannerRules, guaranteed wins over offBanner
        assertTrue(byId21["23"]!!.isGuaranteed)
        assertFalse(byId21["23"]!!.isOffBanner)
    }

    @Test
    fun zzzCustomSearch31_andLegacyEmptyItemId_andGuaranteedInvariant() {
        fun zzzPull(id: String, time: String, itemId: String, name: String) =
            GachaRecordEntity(
                id = id,
                gameCode = GameType.ZZZ.code,
                uid = "20002",
                gachaType = "2",
                uigfGachaType = "2",
                itemId = itemId,
                time = time,
                name = name,
                itemType = "代理人",
                rankType = "4"
            )

        val records = listOf(
            // Before 3.1 (2026-07-28 18:00:00) -> UP wins
            zzzPull("1", "2024-11-10 12:00:00", "1221", "月城柳"),
            zzzPull("2", "2024-09-26 12:00:00", "1071", "凯撒"),
            zzzPull("3", "2025-04-10 12:00:00", "1241", "朱鸢"),
            // After 3.1 -> Custom Search losses
            zzzPull("4", "2026-08-10 12:00:00", "1221", "柳"),
            // Guaranteed pull consuming Yanagi loss -> guaranteed, NOT offBanner even if Caesar is in pool
            zzzPull("5", "2026-08-11 12:00:00", "1071", "凯撒"),
            // Legacy UIGF record missing itemId still falls back to exact alias name
            zzzPull("6", "2026-08-15 12:00:00", "", "月城柳"),
            zzzPull("7", "2026-08-16 12:00:00", "1461", "蕾米埃尔"),
            zzzPull("8", "2026-08-20 12:00:00", "1241", "朱鸢")
        )

        val stats = GachaStatisticsCalculator.calculate(GameType.ZZZ, records)
        val exclusive = stats.bannerStats.first { it.bannerCode == "2" }
        val byId = exclusive.highRankHistory.associateBy { it.recordId }

        assertFalse(byId["1"]!!.isOffBanner)
        assertFalse(byId["2"]!!.isOffBanner)
        assertFalse(byId["3"]!!.isOffBanner)
        assertTrue(byId["4"]!!.isOffBanner)
        assertTrue(byId["5"]!!.isGuaranteed)
        assertFalse(byId["5"]!!.isOffBanner)
        assertTrue(byId["6"]!!.isOffBanner)
        assertTrue(byId["7"]!!.isGuaranteed)
        assertTrue(byId["8"]!!.isOffBanner)
        assertTrue(exclusive.nextIsGuaranteed)
        assertEquals(3, exclusive.fiftyFiftyLosses)
        assertEquals(3, exclusive.fiftyFiftyWins)
    }

    @Test
    fun genshinHistoricalStandardTransitions_respectTimeWindows() {
        fun giPull(id: String, time: String, itemId: String, name: String) =
            GachaRecordEntity(
                id = id,
                gameCode = GameType.GENSHIN.code,
                uid = "30003",
                gachaType = "301",
                uigfGachaType = "301",
                itemId = itemId,
                time = time,
                name = name,
                itemType = "角色",
                rankType = "5"
            )

        val records = listOf(
            // Keqing during 1.3 UP banner -> UP win
            giPull("1", "2021-02-20 12:00:00", "10000042", "刻晴"),
            // Tighnari on 3.0 debut -> UP win
            giPull("2", "2022-08-25 12:00:00", "10000069", "提纳里"),
            // Tighnari after 3.1 -> loss
            giPull("3", "2022-10-05 12:00:00", "10000069", "提纳里"),
            giPull("4", "2022-10-06 12:00:00", "10000070", "妮露")
        )

        val stats = GachaStatisticsCalculator.calculate(GameType.GENSHIN, records)
        val charBanner = stats.bannerStats.first { it.bannerCode == "301" }
        val byId = charBanner.highRankHistory.associateBy { it.recordId }

        assertFalse(byId["1"]!!.isOffBanner)
        assertFalse(byId["2"]!!.isOffBanner)
        assertTrue(byId["3"]!!.isOffBanner)
        assertTrue(byId["4"]!!.isGuaranteed)
    }

    @Test
    fun genshinCapturingRadiance_initialCounter1TriggersAfterTwo5050LossesAndResetsTo1() {
        fun giPull(
            id: String,
            time: String,
            itemId: String,
            name: String,
            rawBanner: String = "301"
        ) = GachaRecordEntity(
            id = id,
            gameCode = GameType.GENSHIN.code,
            uid = "100000002",
            gachaType = rawBanner,
            uigfGachaType = "301",
            itemId = itemId,
            time = time,
            name = name,
            itemType = "角色",
            rankType = "5"
        )

        val records = listOf(
            // Pre-5.0 losses must not advance the counter (counter stays at initial 1)
            giPull("1", "2024-08-01 12:00:00", "10000016", "迪卢克"),
            giPull("2", "2024-08-02 12:00:00", "10000098", "克洛琳德"),
            giPull("3", "2024-08-27 23:59:59", "10000035", "七七"),
            // Post-5.0 guaranteed UP consumes pre-5.0 guarantee without changing counter (stays 1)
            giPull("4", "2024-08-28 06:00:00", "10000102", "玛拉妮"),
            // 1st 5.0 50/50 loss (banner 400 shared): counter 1 -> 2
            giPull("5", "2024-09-01 12:00:00", "10000041", "莫娜", rawBanner = "400"),
            // Guaranteed UP: counter stays 2
            giPull("6", "2024-09-02 12:00:00", "10000101", "基尼奇"),
            // 2nd 5.0 50/50 loss: counter 2 -> 3
            giPull("7", "2024-10-01 12:00:00", "10000003", "琴"),
            // Guaranteed UP: counter stays 3
            giPull("8", "2024-10-02 12:00:00", "10000103", "希诺宁"),
            // Next 50/50 UP at counter == 3 -> Capturing Radiance! Counter resets to 1
            giPull("9", "2024-11-01 12:00:00", "10000104", "恰斯卡"),
            // Verify counter reset to 1 (not 0): two more losses (1->2->3) trigger radiance again
            giPull("10", "2024-12-01 12:00:00", "10000016", "迪卢克"),
            giPull("11", "2024-12-02 12:00:00", "10000106", "玛薇卡"),
            giPull("12", "2025-01-01 12:00:00", "10000035", "七七"),
            giPull("13", "2025-01-02 12:00:00", "10000107", "茜特菈莉"),
            giPull("14", "2025-02-01 12:00:00", "10000108", "瓦雷莎")
        )

        val stats = GachaStatisticsCalculator.calculate(GameType.GENSHIN, records)
        val charBanner = stats.bannerStats.first { it.bannerCode == "301" }
        val byId = charBanner.highRankHistory.associateBy { it.recordId }

        assertEquals(2, charBanner.capturingRadianceCount)
        assertFalse(byId["4"]!!.isCapturingRadiance)
        assertTrue(byId["9"]!!.isCapturingRadiance)
        assertTrue(byId["14"]!!.isCapturingRadiance)
        // Non-triggering pulls remain false
        assertFalse(byId["6"]!!.isCapturingRadiance)
        assertFalse(byId["8"]!!.isCapturingRadiance)
    }

    @Test
    fun genshinCapturingRadiance_winDecrementsCounterToZeroRequiringThreeLosses() {
        fun giPull(id: String, time: String, itemId: String, name: String) = GachaRecordEntity(
            id = id,
            gameCode = GameType.GENSHIN.code,
            uid = "100000003",
            gachaType = "301",
            uigfGachaType = "301",
            itemId = itemId,
            time = time,
            name = name,
            itemType = "角色",
            rankType = "5"
        )

        val records = listOf(
            // Initial 1 -> 50/50 win drops counter to 0
            giPull("1", "2024-09-01 10:00:00", "10000102", "玛拉妮"),
            // Loss 1 (0 -> 1) + Guaranteed
            giPull("2", "2024-09-05 10:00:00", "10000016", "迪卢克"),
            giPull("3", "2024-09-06 10:00:00", "10000101", "基尼奇"),
            // Loss 2 (1 -> 2) + Guaranteed
            giPull("4", "2024-10-05 10:00:00", "10000041", "莫娜"),
            giPull("5", "2024-10-06 10:00:00", "10000103", "希诺宁"),
            // Loss 3 (2 -> 3) + Guaranteed
            giPull("6", "2024-11-05 10:00:00", "10000003", "琴"),
            giPull("7", "2024-11-06 10:00:00", "10000104", "恰斯卡"),
            // Next 50/50 UP at counter == 3 -> Capturing Radiance!
            giPull("8", "2024-12-05 10:00:00", "10000106", "玛薇卡")
        )

        val stats = GachaStatisticsCalculator.calculate(GameType.GENSHIN, records)
        val charBanner = stats.bannerStats.first { it.bannerCode == "301" }
        val byId = charBanner.highRankHistory.associateBy { it.recordId }

        assertEquals(1, charBanner.capturingRadianceCount)
        assertFalse(byId["1"]!!.isCapturingRadiance)
        assertFalse(byId["7"]!!.isCapturingRadiance)
        assertTrue(byId["8"]!!.isCapturingRadiance)
    }
}
