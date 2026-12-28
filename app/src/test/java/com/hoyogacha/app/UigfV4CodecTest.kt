package com.hoyogacha.app

import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.domain.UigfV4Codec
import com.hoyogacha.app.model.GameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UigfV4CodecTest {

    @Test
    fun exportAndImportV4_2_splitsGenshinAndHk4eUgcAndMergesBackIntoGenshin() {
        val genshinAcc = GachaAccountEntity("hk4e", "10001", timezoneOffset = 8, lang = "zh-cn")
        val genshinRecs = listOf(
            GachaRecordEntity("101", "hk4e", "10001", "400", "301", itemId = "10000089", time = "2026-03-01 10:00:00", name = "芙宁娜", itemType = "角色", rankType = "5"),
            GachaRecordEntity("401", "hk4e", "10001", "20011", "20011", gachaId = "9001", itemId = "50012", time = "2026-11-20 15:00:00", name = "星辉织梦套装", itemType = "套装", rankType = "5")
        )

        val hsrAcc = GachaAccountEntity("hkrpg", "20002", timezoneOffset = 8, lang = "zh-cn")
        val hsrRecs = listOf(
            GachaRecordEntity("201", "hkrpg", "20002", "11", "11", gachaId = "2024", itemId = "1308", time = "2026-03-02 10:00:00", name = "黄泉", itemType = "角色", rankType = "5"),
            GachaRecordEntity("202", "hkrpg", "20002", "21", "21", gachaId = "3401", itemId = "1409", time = "2026-07-15 12:00:00", name = "联动角色", itemType = "角色", rankType = "5"),
            GachaRecordEntity("203", "hkrpg", "20002", "22", "22", gachaId = "3402", itemId = "23045", time = "2026-07-15 12:05:00", name = "联动光锥", itemType = "光锥", rankType = "5")
        )

        val zzzAcc = GachaAccountEntity("nap", "30003", timezoneOffset = 8, lang = "zh-cn")
        val zzzRecs = listOf(
            GachaRecordEntity("301", "nap", "30003", "2", "2", gachaId = "3001", itemId = "1091", time = "2026-03-03 10:00:00", name = "星见雅", itemType = "代理人", rankType = "4")
        )

        val exportedV42 = UigfV4Codec.exportToJson(
            bundles = listOf(
                genshinAcc to genshinRecs,
                hsrAcc to hsrRecs,
                zzzAcc to zzzRecs
            ),
            version = UigfExportVersion.V4_2,
            exportTimestampSeconds = 1770000000L
        )

        assertTrue(exportedV42.contains("\"version\": \"v4.2\""))
        assertTrue(exportedV42.contains("\"hk4e\""))
        assertTrue(exportedV42.contains("\"hk4e_ugc\""))
        assertTrue(exportedV42.contains("\"schedule_id\": \"9001\""))
        assertTrue(exportedV42.contains("\"item_name\": \"星辉织梦套装\""))
        assertTrue(exportedV42.contains("\"op_gacha_type\": \"20011\""))
        assertTrue(exportedV42.contains("\"gacha_type\": \"21\""))
        assertTrue(exportedV42.contains("\"gacha_type\": \"22\""))

        val imported = UigfV4Codec.importFromJson(exportedV42).getOrThrow()
        val importedGenshinRecords = imported
            .filter { it.account.gameCode == GameType.GENSHIN.code }
            .flatMap { it.records }
        assertEquals(2, importedGenshinRecords.size)
        assertTrue(importedGenshinRecords.any { it.name == "芙宁娜" && it.uigfGachaType == "301" })
        assertTrue(importedGenshinRecords.any { it.name == "星辉织梦套装" && it.gachaType == "20011" && it.gachaId == "9001" })
    }

    @Test
    fun exportV4_1_omitsHk4eUgcButPreservesHsrCollabPools() {
        val genshinAcc = GachaAccountEntity("hk4e", "10001", timezoneOffset = 8, lang = "zh-cn")
        val genshinRecs = listOf(
            GachaRecordEntity("101", "hk4e", "10001", "301", "301", itemId = "10000089", time = "2026-03-01 10:00:00", name = "芙宁娜", itemType = "角色", rankType = "5"),
            GachaRecordEntity("401", "hk4e", "10001", "1000", "1000", gachaId = "9001", itemId = "50012", time = "2026-11-20 15:00:00", name = "套装", itemType = "套装", rankType = "5")
        )
        val hsrAcc = GachaAccountEntity("hkrpg", "20002", timezoneOffset = 8, lang = "zh-cn")
        val hsrRecs = listOf(
            GachaRecordEntity("201", "hkrpg", "20002", "11", "11", gachaId = "2024", itemId = "1308", time = "2026-03-02 10:00:00", name = "黄泉", itemType = "角色", rankType = "5"),
            GachaRecordEntity("202", "hkrpg", "20002", "21", "21", gachaId = "3401", itemId = "1409", time = "2026-07-15 12:00:00", name = "联动角色", itemType = "角色", rankType = "5")
        )

        val exportedV41 = UigfV4Codec.exportToJson(
            bundles = listOf(genshinAcc to genshinRecs, hsrAcc to hsrRecs),
            version = UigfExportVersion.V4_1,
            exportTimestampSeconds = 1770000000L
        )

        assertTrue(exportedV41.contains("\"version\": \"v4.1\""))
        assertFalse(exportedV41.contains("\"hk4e_ugc\""))
        assertTrue(exportedV41.contains("\"gacha_type\": \"21\""))
    }

    @Test
    fun exportStrictV4_0_filtersHsrCollabPools21And22() {
        val hsrAcc = GachaAccountEntity("hkrpg", "20002", timezoneOffset = 8, lang = "zh-cn")
        val hsrRecs = listOf(
            GachaRecordEntity("201", "hkrpg", "20002", "11", "11", gachaId = "2024", itemId = "1308", time = "2026-03-02 10:00:00", name = "黄泉", itemType = "角色", rankType = "5"),
            GachaRecordEntity("202", "hkrpg", "20002", "21", "21", gachaId = "3401", itemId = "1409", time = "2026-07-15 12:00:00", name = "联动角色", itemType = "角色", rankType = "5")
        )

        val exportedV40 = UigfV4Codec.exportToJson(
            bundles = listOf(hsrAcc to hsrRecs),
            version = UigfExportVersion.V4_0,
            exportTimestampSeconds = 1770000000L
        )

        assertTrue(exportedV40.contains("\"version\": \"v4.0\""))
        assertFalse(exportedV40.contains("\"gacha_type\": \"21\""))

        val imported = UigfV4Codec.importFromJson(exportedV40).getOrThrow()
        assertEquals(1, imported.first().records.size)
        assertEquals("11", imported.first().records.first().gachaType)
    }

    @Test
    fun importV4_2WithIntegerUidAndStringTimestamp_mapsHk4eUgcIntoGenshin() {
        val rawV42 = """
            {
              "info": {
                "export_timestamp": "1798000000",
                "export_app": "TestTool",
                "export_app_version": "1.0.0",
                "version": "v4.2"
              },
              "hk4e_ugc": [
                {
                  "uid": 100088888,
                  "timezone": 8,
                  "lang": "zh-cn",
                  "list": [
                    {
                      "id": "1798000000000000001",
                      "schedule_id": "202601",
                      "item_type": "套装",
                      "item_id": "99001",
                      "item_name": "幻月晨星套装",
                      "rank_type": "5",
                      "time": "2026-12-20 18:00:00",
                      "op_gacha_type": "2000"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val imported = UigfV4Codec.importFromJson(rawV42).getOrThrow()
        assertEquals(1, imported.size)
        assertEquals(GameType.GENSHIN.code, imported.first().account.gameCode)
        assertEquals("100088888", imported.first().account.uid)
        assertEquals("幻月晨星套装", imported.first().records.first().name)
        assertEquals("2000", imported.first().records.first().gachaType)
    }

    @Test
    fun importLegacyUigfV3GenshinJson_succeeds() {
        val legacyJson = """
            {
              "info": {
                "uid": "100088888",
                "lang": "zh-cn",
                "region_time_zone": 8,
                "uigf_version": "v3.0"
              },
              "list": [
                {
                  "uigf_gacha_type": "301",
                  "gacha_type": "400",
                  "item_id": "10000089",
                  "count": "1",
                  "time": "2026-04-01 12:00:00",
                  "name": "芙宁娜",
                  "item_type": "角色",
                  "rank_type": "5",
                  "id": "1711111111111111111"
                }
              ]
            }
        """.trimIndent()

        val imported = UigfV4Codec.importFromJson(legacyJson).getOrThrow()
        assertEquals(1, imported.size)
        assertEquals(GameType.GENSHIN.code, imported.first().account.gameCode)
        assertEquals("100088888", imported.first().account.uid)
        assertEquals(1, imported.first().records.size)
        assertEquals("301", imported.first().records.first().uigfGachaType)
    }
}
