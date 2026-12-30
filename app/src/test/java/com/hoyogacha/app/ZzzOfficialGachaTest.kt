package com.hoyogacha.app

import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.data.local.ZzzOfficialBannerSummaryEntity
import com.hoyogacha.app.data.local.ZzzOfficialSRankRecordEntity
import com.hoyogacha.app.data.remote.ZzzOfficialGachaRemoteClient
import com.hoyogacha.app.domain.GachaStatisticsCalculator
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.domain.UigfV4Codec
import com.hoyogacha.app.model.GameType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZzzOfficialGachaTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseIndexAndPoolStat_extractsSummaryAndDeduplicatesAndSanitizes() {
        val indexJson = json.parseToJsonElement(
            """
            {
              "retcode": 0,
              "message": "OK",
              "data": {
                "type_stats": [
                  {
                    "gacha_type": "GACHA_TYPE_CHARACTER_UP",
                    "total_count": "2612",
                    "up_count": "30",
                    "s_count": "46",
                    "new_s_max_times": 88,
                    "next_s_cur_times": 2,
                    "has_data_vers": ["1.0", "2.1", "3.4", "1.10", "3.1"]
                  }
                ]
              }
            }
            """.trimIndent()
        ).jsonObject

        val indexMap = ZzzOfficialGachaRemoteClient.parseIndexResponse(indexJson)
        val charStat = indexMap["GACHA_TYPE_CHARACTER_UP"]!!
        assertEquals(2612, charStat.totalCount)
        assertEquals(46, charStat.sCount)
        assertEquals(30, charStat.upCount)
        assertEquals(2, charStat.currentPity)
        assertEquals(88, charStat.maxPityRemaining)
        assertEquals(
            listOf("3.4", "3.1", "2.1", "1.10", "1.0"),
            ZzzOfficialGachaRemoteClient.sortVersionsDesc(charStat.hasDataVers)
        )

        val poolJson = json.parseToJsonElement(
            """
            {
              "retcode": 0,
              "message": "OK",
              "data": {
                "list": [
                  {
                    "version": "3.4",
                    "cur_records": [
                      {
                        "item_id": "1601",
                        "name": "挽昼",
                        "icon": "https://act-webstatic.mihoyo.com/game_record/zzzv2/role_square_avatar/role_square_avatar_1601.png",
                        "item_type": "ItemType_Avatar",
                        "rarity": "S",
                        "is_up": true,
                        "up_tag": "UP_TAG_NEW",
                        "count": "54",
                        "record_time": "1735689600",
                        "sort": "2610"
                      },
                      {
                        "item_id": "1071",
                        "name": "凯撒",
                        "icon": "https://evil.example.com/tracker.png",
                        "item_type": "ItemType_Avatar",
                        "rarity": "S",
                        "is_up": false,
                        "up_tag": "UP_TAG_NONE",
                        "count": "18",
                        "record_time": "1735689500",
                        "sort": "2556"
                      }
                    ]
                  }
                ]
              }
            }
            """.trimIndent()
        ).jsonObject

        val parsed = ZzzOfficialGachaRemoteClient.parsePoolStatRecords(poolJson, "10001234", "2")
        // Duplicate the same record with blank version/icon to verify deduplication merges richer metadata
        val dup = parsed.first().copy(version = "", iconUrl = "")
        val deduped = ZzzOfficialGachaRemoteClient.deduplicateChannelRecords(listOf(dup) + parsed)

        assertEquals(2, deduped.size)
        assertEquals(2556, deduped[0].sort)
        assertEquals("代理人", deduped[0].itemType)
        assertFalse(deduped[0].isUp)
        // Untrusted third-party icon host must be rejected
        assertEquals("", deduped[0].iconUrl)

        assertEquals(2610, deduped[1].sort)
        assertEquals("3.4", deduped[1].version)
        assertTrue(deduped[1].iconUrl.startsWith("https://act-webstatic.mihoyo.com/"))
        assertEquals("2025-01-01 08:00:00", deduped[1].time)
    }

    @Test
    fun mergedStats_deduplicatesOverlapFixesCutoffPityContinuesFiftyFiftyAndHandlesLag() {
        val uid = "20008888"
        // Official all-time S-rank history on banner "2":
        // Pull 1 (sort=70, count=70): Cat (off-banner, >6 months ago)
        // Pull 2 (sort=145, count=75): Miyabi (guaranteed UP, inside 6-month window, 6-month cutoff lost 60 pulls before it!)
        // Pull 3 & 4 (sort=147,148, same-second double S!): Grace (off-banner) + Ellen (guaranteed UP)
        // Official summary: totalCount=150, currentPity=2 (lagging by 5 pulls behind real-time detailed records!)
        val t1 = 1720000000L // 2024-07-03 17:46:40 UTC+8
        val t2 = 1760000000L // 2025-10-09 16:53:20 UTC+8
        val t3 = 1760003600L // 2025-10-09 17:53:20 UTC+8
        val t4 = 1760007200L // 2025-10-09 18:53:20 UTC+8 (real-time pull within ~1h official lag)

        val officialSummary = listOf(
            ZzzOfficialBannerSummaryEntity(
                uid = uid,
                bannerCode = "2",
                totalCount = 150,
                sCount = 4,
                upCount = 2,
                currentPity = 2,
                maxPityRemaining = 88,
                fetchedAt = (t3 + 1000L) * 1000L
            )
        )
        val officialSRecords = listOf(
            ZzzOfficialSRankRecordEntity(
                uid = uid, bannerCode = "2", sort = 70, itemId = "1021", name = "猫又",
                itemType = "代理人", pityUsed = 70, recordTimeSec = t1,
                time = ZzzOfficialGachaRemoteClient.formatEpochSecondsUtc8(t1),
                isUp = false, version = "1.0"
            ),
            ZzzOfficialSRankRecordEntity(
                uid = uid, bannerCode = "2", sort = 145, itemId = "1091", name = "星见雅",
                itemType = "代理人", pityUsed = 75, recordTimeSec = t2,
                time = ZzzOfficialGachaRemoteClient.formatEpochSecondsUtc8(t2),
                isUp = true, version = "1.4"
            ),
            ZzzOfficialSRankRecordEntity(
                uid = uid, bannerCode = "2", sort = 147, itemId = "1181", name = "格莉丝",
                itemType = "代理人", pityUsed = 2, recordTimeSec = t3,
                time = ZzzOfficialGachaRemoteClient.formatEpochSecondsUtc8(t3),
                isUp = false, version = "1.4"
            ),
            ZzzOfficialSRankRecordEntity(
                uid = uid, bannerCode = "2", sort = 148, itemId = "1191", name = "艾莲",
                itemType = "代理人", pityUsed = 1, recordTimeSec = t3,
                time = ZzzOfficialGachaRemoteClient.formatEpochSecondsUtc8(t3),
                isUp = true, version = "1.4"
            )
        )

        // Detailed 6-month records:
        // Only has 14 filler pulls before Miyabi (60 pulls truncated by 6-month cutoff!) -> detailed pity would be 15,
        // then 1 filler + same-second double S (Grace + Ellen),
        // then 7 real-time pulls (5 more than official's 2 due to ~1h lag!)
        val detailed = mutableListOf<GachaRecordEntity>()
        var seq = 1760000000000000000L
        fun addDetail(timeSec: Long, itemId: String, name: String, rank: String, itemType: String = "音擎") {
            seq += 1
            detailed.add(
                GachaRecordEntity(
                    id = seq.toString(),
                    gameCode = GameType.ZZZ.code,
                    uid = uid,
                    gachaType = "2",
                    uigfGachaType = "2",
                    itemId = itemId,
                    time = ZzzOfficialGachaRemoteClient.formatEpochSecondsUtc8(timeSec),
                    name = name,
                    itemType = itemType,
                    rankType = rank
                )
            )
        }

        // 14 fillers (2 A-rank + 12 B-rank) before Miyabi
        repeat(2) { addDetail(t2 - 100, "1131", "苍角", "3", "代理人") }
        repeat(12) { addDetail(t2 - 50, "12001", "B音擎", "2", "音擎") }
        addDetail(t2, "1091", "星见雅", "4", "代理人")
        addDetail(t3, "12001", "B音擎", "2", "音擎")
        addDetail(t3, "1181", "格莉丝", "4", "代理人")
        addDetail(t3, "1191", "艾莲", "4", "代理人")
        // 7 real-time pulls after Ellen (1 A-rank + 6 B-rank) -> 5 pulls ahead of official summary!
        addDetail(t4, "1031", "妮可", "3", "代理人")
        repeat(6) { addDetail(t4, "12001", "B音擎", "2", "音擎") }

        val merged = GachaStatisticsCalculator.calculateZzzMerged(
            detailedRecords = detailed,
            officialSummaries = officialSummary,
            officialSRecords = officialSRecords
        )
        val stats = merged.overviewStats
        val exclusive = stats.bannerStats.first { it.bannerCode == "2" }

        // Anchor (Ellen, sort=148) + 7 real-time detailed pulls = 155 total pulls!
        assertEquals(155, exclusive.totalPulls)
        assertEquals(7, exclusive.currentPity)
        assertEquals(4, exclusive.highRankCount)
        assertEquals(3, exclusive.midRankCount)
        assertEquals(19, exclusive.lowRankCount)
        assertEquals(155 - 4 - 3 - 19, exclusive.unknownNonHighCount)
        assertTrue(exclusive.hasOfficialHistorySupplement)
        assertTrue(exclusive.hasDetailedRecords)

        // Mathematical invariant: S + A + B + unknownNonHigh == totalPulls
        assertEquals(
            stats.totalPulls,
            stats.totalHighRank + stats.totalMidRank + stats.totalLowRank + stats.totalUnknownNonHigh
        )

        // Only 猫又 (older than 6 months) is supplementary for Details tab (zero duplication!)
        assertEquals(1, merged.supplementarySRankRecords.size)
        assertEquals("猫又", merged.supplementarySRankRecords.single().name)

        // Check history (newest-first): 艾莲(1,保) -> 格莉丝(2,歪) -> 星见雅(75,保!) -> 猫又(70,歪,官方历史)
        assertEquals(4, exclusive.highRankHistory.size)
        val ellen = exclusive.highRankHistory[0]
        val grace = exclusive.highRankHistory[1]
        val miyabi = exclusive.highRankHistory[2]
        val nekomata = exclusive.highRankHistory[3]

        assertEquals("艾莲", ellen.name)
        assertEquals(1, ellen.pityUsed)
        assertTrue(ellen.isGuaranteed)
        assertFalse(ellen.isOfficialHistoryOnly)

        assertEquals("格莉丝", grace.name)
        assertEquals(2, grace.pityUsed)
        assertTrue(grace.isOffBanner)
        assertFalse(grace.isOfficialHistoryOnly)

        // 6-month cutoff pity fixed from 15 -> 75, and 50/50 guaranteed chain continued from 猫又!
        assertEquals("星见雅", miyabi.name)
        assertEquals(75, miyabi.pityUsed)
        assertTrue(miyabi.isGuaranteed)
        assertFalse(miyabi.isOffBanner)
        assertFalse(miyabi.isOfficialHistoryOnly)

        assertEquals("猫又", nekomata.name)
        assertEquals(70, nekomata.pityUsed)
        assertTrue(nekomata.isOffBanner)
        assertTrue(nekomata.isOfficialHistoryOnly)

        // 0 wins, 2 losses (猫又 & 格莉丝), 2 guaranteed (星见雅 & 艾莲)
        assertEquals(0, exclusive.fiftyFiftyWins)
        assertEquals(2, exclusive.fiftyFiftyLosses)
        assertFalse(exclusive.nextIsGuaranteed)

        // Verify strict UIGF isolation: exporting detailed records produces ONLY the 25 detailed records
        val account = GachaAccountEntity(gameCode = GameType.ZZZ.code, uid = uid, region = "prod_gf_cn")
        val uigfJson = UigfV4Codec.exportToJson(listOf(account to detailed), UigfExportVersion.V4_2)
        val reimported = UigfV4Codec.importFromJson(uigfJson).getOrThrow().single()
        assertEquals(detailed.size, reimported.records.size)
        assertTrue(reimported.records.none { it.id.startsWith("zzz_official_") })
        assertTrue(reimported.records.none { it.name == "猫又" })
    }

    @Test
    fun mergedStats_officialHistoryOnlyWithZeroDetailedRecordsStillDisplaysOverview() {
        val uid = "20009999"
        val t1 = 1720500000L
        val summary = listOf(
            ZzzOfficialBannerSummaryEntity(
                uid = uid,
                bannerCode = "1",
                totalCount = 120,
                sCount = 1,
                upCount = 0,
                currentPity = 42,
                maxPityRemaining = 48,
                fetchedAt = System.currentTimeMillis()
            )
        )
        val sRecords = listOf(
            ZzzOfficialSRankRecordEntity(
                uid = uid,
                bannerCode = "1",
                sort = 78,
                itemId = "1141",
                name = "莱卡恩",
                itemType = "代理人",
                pityUsed = 78,
                recordTimeSec = t1,
                time = ZzzOfficialGachaRemoteClient.formatEpochSecondsUtc8(t1),
                isUp = false,
                version = "1.0"
            )
        )

        val merged = GachaStatisticsCalculator.calculateZzzMerged(
            detailedRecords = emptyList(),
            officialSummaries = summary,
            officialSRecords = sRecords
        )
        val stats = merged.overviewStats
        val perm = stats.bannerStats.first { it.bannerCode == "1" }

        assertEquals(120, stats.totalPulls)
        assertEquals(1, stats.totalHighRank)
        assertEquals(0, stats.totalMidRank)
        assertEquals(0, stats.totalLowRank)
        assertEquals(119, stats.totalUnknownNonHigh)
        assertEquals(0, stats.detailedRecordsCount)
        assertTrue(stats.hasOfficialHistorySupplement)

        assertEquals(42, perm.currentPity)
        assertFalse(perm.hasDetailedRecords)
        assertTrue(perm.hasOfficialHistorySupplement)
        assertEquals(78, perm.highRankHistory.single().pityUsed)
        assertEquals(1, merged.supplementarySRankRecords.size)
    }
}
