package com.hoyogacha.app

import com.hoyogacha.app.data.local.CheckInCacheStore
import com.hoyogacha.app.data.local.KeyValuePrefs
import com.hoyogacha.app.data.local.PassportRegion
import com.hoyogacha.app.data.remote.CheckInRemoteClient
import com.hoyogacha.app.data.remote.GameSignOutcome
import com.hoyogacha.app.model.GameType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class CheckInTest {

    private val json = Json { ignoreUnknownKeys = true }

    private class InMemoryKeyValuePrefs : KeyValuePrefs {
        val data = mutableMapOf<String, String>()
        override fun getString(key: String): String? = data[key]
        override fun putString(key: String, value: String?) {
            if (value == null) data.remove(key) else data[key] = value
        }
    }

    @Test
    fun checkInCacheStore_persistsSameDayAndRollsOverAtBeijingMidnight() {
        val backing = InMemoryKeyValuePrefs()
        val store = CheckInCacheStore(backing)
        // 2026-12-29 23:30 +08:00 -> 2026-12-29T15:30:00Z
        val day1Key = CheckInCacheStore.todayBeijingDateKey(Instant.parse("2026-12-29T15:30:00Z").toEpochMilli())
        // 2026-12-30 00:10 +08:00 -> 2026-12-29T16:10:00Z
        val day2Key = CheckInCacheStore.todayBeijingDateKey(Instant.parse("2026-12-29T16:10:00Z").toEpochMilli())

        assertEquals("2026-12-29", day1Key)
        assertEquals("2026-12-30", day2Key)

        store.markSigned(
            key = "game::cn_1::hk4e_cn_1001",
            todayKey = day1Key,
            totalSignDays = 12,
            awardText = "原石 ×20"
        )
        store.markSigned(
            key = "game::cn_1::hkrpg_cn_2002",
            todayKey = day1Key,
            totalSignDays = 8,
            awardText = "星琼 ×20"
        )

        val reloadedSameDay = CheckInCacheStore(backing).loadTodaySignedMap(day1Key)
        assertEquals(2, reloadedSameDay.size)
        assertEquals(12, reloadedSameDay["game::cn_1::hk4e_cn_1001"]?.totalSignDays)
        assertEquals("原石 ×20", reloadedSameDay["game::cn_1::hk4e_cn_1001"]?.awardText)
        assertEquals(8, reloadedSameDay["game::cn_1::hkrpg_cn_2002"]?.totalSignDays)

        // Rollover clears yesterday's entries from view
        val reloadedNextDay = CheckInCacheStore(backing).loadTodaySignedMap(day2Key)
        assertTrue(reloadedNextDay.isEmpty())

        // Removal cleans individual key and remaining session keys
        store.removeKey("game::cn_1::hk4e_cn_1001")
        assertEquals(1, CheckInCacheStore(backing).loadTodaySignedMap(day1Key).size)
        store.removeBySessionPrefix("cn_1::")
        assertTrue(CheckInCacheStore(backing).loadTodaySignedMap(day1Key).isEmpty())
    }

    @Test
    fun gameSignEndpoints_matchAllRegionsAndGames() {
        val cnGi = CheckInRemoteClient.gameSignEndpoints(PassportRegion.CN_MIYOUSHE, GameType.GENSHIN)
        val cnHsr = CheckInRemoteClient.gameSignEndpoints(PassportRegion.CN_MIYOUSHE, GameType.STAR_RAIL)
        val cnZzz = CheckInRemoteClient.gameSignEndpoints(PassportRegion.CN_MIYOUSHE, GameType.ZZZ)
        val osGi = CheckInRemoteClient.gameSignEndpoints(PassportRegion.OS_HOYOLAB, GameType.GENSHIN)
        val osHsr = CheckInRemoteClient.gameSignEndpoints(PassportRegion.OS_HOYOLAB, GameType.STAR_RAIL)
        val osZzz = CheckInRemoteClient.gameSignEndpoints(PassportRegion.OS_HOYOLAB, GameType.ZZZ)

        assertEquals("e202311201442471", cnGi.actId)
        assertEquals("e202304121516551", cnHsr.actId)
        assertEquals("e202406242138391", cnZzz.actId)
        assertTrue(cnZzz.baseUrl.contains("act-nap-api.mihoyo.com"))
        assertEquals("e202102251931481", osGi.actId)
        assertEquals("e202303301540311", osHsr.actId)
        assertEquals("e202406031448091", osZzz.actId)
    }

    @Test
    fun parseGameSignResponse_handlesSuccessAlreadySignedRiskAndErrors() {
        val okJson = json.parseToJsonElement("""{"retcode":0,"message":"OK","data":{"code":"ok","risk_code":0,"is_risk":false,"success":0}}""").jsonObject
        assertTrue(CheckInRemoteClient.parseGameSignResponse(okJson) is GameSignOutcome.Signed)

        val alreadyJson = json.parseToJsonElement("""{"retcode":-5003,"message":"旅行者，你已经签到过了"}""").jsonObject
        assertTrue(CheckInRemoteClient.parseGameSignResponse(alreadyJson) is GameSignOutcome.AlreadySigned)

        val riskJson = json.parseToJsonElement(
            """{"retcode":0,"message":"OK","data":{"is_risk":true,"risk_code":375,"gt":"abcdef1234567890","challenge":"0123456789abcdef","success":1}}"""
        ).jsonObject
        val riskOutcome = CheckInRemoteClient.parseGameSignResponse(riskJson, "https://act.mihoyo.com/test")
        assertTrue(riskOutcome is GameSignOutcome.NeedGeetest)
        riskOutcome as GameSignOutcome.NeedGeetest
        assertEquals("abcdef1234567890", riskOutcome.gt)
        assertEquals("0123456789abcdef", riskOutcome.challenge)
        assertEquals("https://act.mihoyo.com/test", riskOutcome.fallbackWebUrl)

        val expiredJson = json.parseToJsonElement("""{"retcode":-100,"message":"Not logged in"}""").jsonObject
        val expiredOutcome = CheckInRemoteClient.parseGameSignResponse(expiredJson)
        assertTrue(expiredOutcome is GameSignOutcome.Failed)
    }

    @Test
    fun parseGameSignResponse_handlesRiskCodeWithoutBooleanAndMissingChallenge() {
        val riskCodeOnlyJson = json.parseToJsonElement(
            """{"retcode":0,"message":"OK","data":{"risk_code":375,"gt":"12345678abcdef90","challenge":"fedcba9876543210","success":0}}"""
        ).jsonObject
        val riskOutcome = CheckInRemoteClient.parseGameSignResponse(riskCodeOnlyJson, "https://act.mihoyo.com/fallback")
        assertTrue(riskOutcome is GameSignOutcome.NeedGeetest)
        riskOutcome as GameSignOutcome.NeedGeetest
        assertEquals("12345678abcdef90", riskOutcome.gt)
        assertEquals("fedcba9876543210", riskOutcome.challenge)
        assertEquals("https://act.mihoyo.com/fallback", riskOutcome.fallbackWebUrl)

        val missingChallengeJson = json.parseToJsonElement(
            """{"retcode":0,"message":"OK","data":{"is_risk":true,"risk_code":375}}"""
        ).jsonObject
        val failedOutcome = CheckInRemoteClient.parseGameSignResponse(missingChallengeJson)
        assertTrue(failedOutcome is GameSignOutcome.Failed)
    }
}
