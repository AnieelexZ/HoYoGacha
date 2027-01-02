package com.hoyogacha.app

import com.hoyogacha.app.data.remote.IconCatalogSnapshot
import com.hoyogacha.app.data.remote.ItemIconRepository
import com.hoyogacha.app.data.repository.GachaRepository
import com.hoyogacha.app.model.GameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemIconRepositoryTest {

    @Test
    fun zzzBuiltinIcons_matchExpectedEnkaCircleIcons() {
        val empty = IconCatalogSnapshot()
        val expected = mapOf(
            "星见雅" to "https://enka.network/ui/zzz/IconRoleCircle13.png",
            "雅" to "https://enka.network/ui/zzz/IconRoleCircle13.png",
            "艾莲" to "https://enka.network/ui/zzz/IconRoleCircle21.png",
            "猫又" to "https://enka.network/ui/zzz/IconRoleCircle11.png",
            "苍角" to "https://enka.network/ui/zzz/IconRoleCircle17.png",
            "妮可" to "https://enka.network/ui/zzz/IconRoleCircle12.png",
            "露西" to "https://enka.network/ui/zzz/IconRoleCircle27.png",
            "安比" to "https://enka.network/ui/zzz/IconRoleCircle01.png",
            "霰落星殿" to "https://enka.network/ui/zzz/Weapon_S_1091.png"
        )

        for ((name, url) in expected) {
            val resolved = ItemIconRepository.resolveIconUrlFromSnapshot(
                game = GameType.ZZZ,
                itemId = "",
                itemName = name,
                itemType = if (name == "霰落星殿") "音擎" else "代理人",
                snapshot = empty
            )
            assertEquals("Wrong builtin URL for $name", url, resolved)
        }

        val miyabiUrl = ItemIconRepository.resolveIconUrlFromSnapshot(
            game = GameType.ZZZ,
            itemId = "",
            itemName = "星见雅",
            itemType = "代理人",
            snapshot = empty
        )
        assertNotEquals("https://enka.network/ui/zzz/IconRoleCircle09.png", miyabiUrl)
    }

    @Test
    fun zzzNameAliasAndBracketNormalization_resolvesCachedEnkaShortNames() {
        val snapshot = IconCatalogSnapshot(
            zzzByName = mapOf(
                "雅" to "https://enka.network/ui/zzz/IconRoleCircle13.png",
                "柳" to "https://enka.network/ui/zzz/IconRoleCircle31.png",
                "悠真" to "https://enka.network/ui/zzz/IconRoleCircle35.png",
                "「11号」" to "https://enka.network/ui/zzz/IconRoleCircle05.png",
                "「扳机」" to "https://enka.network/ui/zzz/IconRoleCircle39.png"
            )
        )
        val cases = mapOf(
            "星见雅" to "https://enka.network/ui/zzz/IconRoleCircle13.png",
            "月城柳" to "https://enka.network/ui/zzz/IconRoleCircle31.png",
            "浅羽悠真" to "https://enka.network/ui/zzz/IconRoleCircle35.png",
            "11号" to "https://enka.network/ui/zzz/IconRoleCircle05.png",
            "扳机" to "https://enka.network/ui/zzz/IconRoleCircle39.png"
        )

        for ((queryName, expectedUrl) in cases) {
            val resolved = ItemIconRepository.resolveIconUrlFromSnapshot(
                game = GameType.ZZZ,
                itemId = "",
                itemName = queryName,
                itemType = "代理人",
                snapshot = snapshot
            )
            assertEquals("Alias lookup failed for $queryName", expectedUrl, resolved)
        }
    }

    @Test
    fun zzzItemIdLookup_takesPriorityOverName() {
        val snapshot = IconCatalogSnapshot(
            zzzById = mapOf("1091" to "https://enka.network/ui/zzz/IconRoleCircle13.png"),
            zzzByName = emptyMap()
        )
        val resolved = ItemIconRepository.resolveIconUrlFromSnapshot(
            game = GameType.ZZZ,
            itemId = "1091",
            itemName = "未知名称",
            itemType = "代理人",
            snapshot = snapshot
        )
        assertEquals("https://enka.network/ui/zzz/IconRoleCircle13.png", resolved)
    }

    @Test
    fun zzzStandardOffBanner_matchesBracketedAndUnbracketedSoldier11() {
        assertTrue(
            com.hoyogacha.app.domain.OffBannerRules.isOffBanner(
                game = GameType.ZZZ,
                bannerCode = "2",
                itemId = "",
                itemName = "11号",
                pullTime = "2026-03-01 10:00:00"
            )
        )
        assertTrue(
            com.hoyogacha.app.domain.OffBannerRules.isOffBanner(
                game = GameType.ZZZ,
                bannerCode = "2",
                itemId = "",
                itemName = "「11号」",
                pullTime = "2026-03-01 10:00:00"
            )
        )
    }

    @Test
    fun demoRecords_haveValidItemIdsAndItemTypesForAllThreeGames() {
        val empty = IconCatalogSnapshot()

        val genshinRecords = GachaRepository.buildDemoRecordsForGame(GameType.GENSHIN, "100088888", 0L)
        assertTrue(genshinRecords.isNotEmpty())
        val genshinNonUgc = genshinRecords.filterNot { GameType.isGenshinUgcBanner(it.gachaType) }
        assertTrue(genshinNonUgc.all { it.itemId.isNotBlank() && it.itemId.all(Char::isDigit) })
        assertTrue(genshinRecords.filter { it.name == "西风剑" }.all { it.itemType == "武器" && it.itemId == "11401" })
        assertTrue(genshinRecords.filter { it.name == "祭礼残章" }.all { it.itemType == "武器" && it.itemId == "14403" })
        for (record in genshinNonUgc.filter { GameType.GENSHIN.isHighRank(it.rankType) }) {
            val url = ItemIconRepository.resolveIconUrlFromSnapshot(
                GameType.GENSHIN, record.itemId, record.name, record.itemType, empty
            )
            assertNotNull("Expected Genshin icon URL for ${record.name}", url)
        }

        val hsrRecords = GachaRepository.buildDemoRecordsForGame(GameType.STAR_RAIL, "100066666", 0L)
        assertTrue(hsrRecords.isNotEmpty())
        assertTrue(hsrRecords.all { it.itemId.isNotBlank() && it.itemId.all(Char::isDigit) })
        val ddd = hsrRecords.first { it.name == "舞！舞！舞！" }
        assertEquals("光锥", ddd.itemType)
        assertEquals("21018", ddd.itemId)
        assertEquals(
            "https://cdn.jsdelivr.net/gh/Mar-7th/StarRailRes@master/icon/light_cone/21018.png",
            ItemIconRepository.resolveIconUrlFromSnapshot(
                GameType.STAR_RAIL, ddd.itemId, ddd.name, ddd.itemType, empty
            )
        )
        for (record in hsrRecords) {
            val url = ItemIconRepository.resolveIconUrlFromSnapshot(
                GameType.STAR_RAIL, record.itemId, record.name, record.itemType, empty
            )
            assertNotNull("Expected HSR icon URL for ${record.name}", url)
        }

        val zzzRecords = GachaRepository.buildDemoRecordsForGame(GameType.ZZZ, "100099999", 0L)
        assertTrue(zzzRecords.isNotEmpty())
        assertTrue(zzzRecords.all { it.itemId.isNotBlank() && it.itemId.all(Char::isDigit) })
        val miyabi = zzzRecords.first { it.name == "星见雅" }
        assertEquals("1091", miyabi.itemId)
        assertEquals("代理人", miyabi.itemType)
        assertEquals(
            "https://enka.network/ui/zzz/IconRoleCircle13.png",
            ItemIconRepository.resolveIconUrlFromSnapshot(
                GameType.ZZZ, miyabi.itemId, miyabi.name, miyabi.itemType, empty
            )
        )
    }

    @Test
    fun zzzBangbooParsers_indexAndPrioritizeOfficialWikiWhilePreservingEnkaAgents() {
        val byId = LinkedHashMap<String, String>()
        val byName = LinkedHashMap<String, String>()

        // Existing Enka circular agent avatar must remain intact
        byId["1091"] = "https://enka.network/ui/zzz/IconRoleCircle13.png"
        byName["星见雅"] = "https://enka.network/ui/zzz/IconRoleCircle13.png"

        val hakushJson = """
            {
              "54001": {
                "icon": "UI/BangbooGarageRole01.png",
                "CHS": "管家",
                "EN": "Butler"
              },
              "53001": {
                "icon": "UI/BangbooGarageRole12.png",
                "CHS": "『企鹅布』",
                "EN": "Penguinboo"
              }
            }
        """.trimIndent()
        val hakushNameToIds = ItemIconRepository.parseZzzHakushBangboos(hakushJson, byId, byName)
        assertEquals("https://api.hakush.in/zzz/UI/BangbooGarageRole01.webp", byId["54001"])
        assertEquals("https://api.hakush.in/zzz/UI/BangbooGarageRole01.webp", byName["Butler"])
        assertEquals("https://api.hakush.in/zzz/UI/BangbooGarageRole01.webp", byName["butler"])
        assertEquals("https://api.hakush.in/zzz/UI/BangbooGarageRole12.webp", byName["企鹅布"])

        val wikiJson = """
            {
              "data": {
                "list": [
                  {
                    "list": [
                      {
                        "title": "「企鹅布」",
                        "alias_name": "企鹅邦布",
                        "icon": "https://upload-bbs.miyoushe.com/zzz/wiki/penguinboo.png"
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        ItemIconRepository.parseZzzOfficialWikiBangboos(wikiJson, byId, byName, hakushNameToIds)
        assertEquals("https://enka.network/ui/zzz/IconRoleCircle13.png", byId["1091"])
        assertEquals("https://enka.network/ui/zzz/IconRoleCircle13.png", byName["星见雅"])
        assertEquals("https://upload-bbs.miyoushe.com/zzz/wiki/penguinboo.png", byId["53001"])
        assertEquals("https://upload-bbs.miyoushe.com/zzz/wiki/penguinboo.png", byName["企鹅布"])
        assertEquals("https://upload-bbs.miyoushe.com/zzz/wiki/penguinboo.png", byName["「企鹅布」"])
        assertEquals("https://upload-bbs.miyoushe.com/zzz/wiki/penguinboo.png", byName["企鹅邦布"])

        val snapshot = IconCatalogSnapshot(catalogVersion = 2, zzzById = byId, zzzByName = byName)
        assertEquals(
            "https://api.hakush.in/zzz/UI/BangbooGarageRole01.webp",
            ItemIconRepository.resolveIconUrlFromSnapshot(GameType.ZZZ, "54001", "管家", "邦布", snapshot)
        )
        assertEquals(
            "https://upload-bbs.miyoushe.com/zzz/wiki/penguinboo.png",
            ItemIconRepository.resolveIconUrlFromSnapshot(GameType.ZZZ, "", "『企鹅布』", "邦布", snapshot)
        )
        assertEquals(
            "https://upload-bbs.miyoushe.com/zzz/wiki/penguinboo.png",
            ItemIconRepository.resolveIconUrlFromSnapshot(GameType.ZZZ, "", "企鹅布", "邦布", snapshot)
        )
    }
}
