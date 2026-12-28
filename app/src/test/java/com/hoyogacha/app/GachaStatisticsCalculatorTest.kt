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
}
