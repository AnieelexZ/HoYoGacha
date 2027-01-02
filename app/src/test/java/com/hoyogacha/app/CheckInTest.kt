package com.hoyogacha.app

import com.hoyogacha.app.data.local.CheckInCacheStore
import com.hoyogacha.app.data.local.KeyValuePrefs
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
    fun gameSignEndpoints_matchCnGames() {
        val cnGi = CheckInRemoteClient.gameSignEndpoints(GameType.GENSHIN)
        val cnHsr = CheckInRemoteClient.gameSignEndpoints(GameType.STAR_RAIL)
        val cnZzz = CheckInRemoteClient.gameSignEndpoints(GameType.ZZZ)

        assertEquals("e202311201442471", cnGi.actId)
        assertEquals("e202304121516551", cnHsr.actId)
        assertEquals("e202406242138391", cnZzz.actId)
        assertTrue(cnZzz.baseUrl.contains("act-nap-api.mihoyo.com"))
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

    @Test
    fun checkInCacheStore_autoWindowRequires0005BeijingTime() {
        // 00:00:00 CST == previous day 16:00:00Z
        val cst0000 = Instant.parse("2026-12-29T16:00:00Z").toEpochMilli()
        val cst000459 = Instant.parse("2026-12-29T16:04:59Z").toEpochMilli()
        val cst000500 = Instant.parse("2026-12-29T16:05:00Z").toEpochMilli()
        val cst083000 = Instant.parse("2026-12-30T00:30:00Z").toEpochMilli()
        val cst235959 = Instant.parse("2026-12-30T15:59:59Z").toEpochMilli()

        org.junit.Assert.assertFalse(CheckInCacheStore.isAfterDailyAutoCheckInWindow(cst0000))
        org.junit.Assert.assertFalse(CheckInCacheStore.isAfterDailyAutoCheckInWindow(cst000459))
        assertTrue(CheckInCacheStore.isAfterDailyAutoCheckInWindow(cst000500))
        assertTrue(CheckInCacheStore.isAfterDailyAutoCheckInWindow(cst083000))
        assertTrue(CheckInCacheStore.isAfterDailyAutoCheckInWindow(cst235959))
    }

    @Test
    fun checkInCacheStore_shouldAutoCheckInRespectsWindowSignedCooldownAndPrefixRemoval() {
        val backing = InMemoryKeyValuePrefs()
        val store = CheckInCacheStore(backing)
        val roleA = "game::cn_1::hk4e_cn_1001"
        val roleB = "game::cn_10::hk4e_cn_2002"

        val before0005 = Instant.parse("2026-12-29T16:04:00Z").toEpochMilli()
        val at0005 = Instant.parse("2026-12-29T16:05:00Z").toEpochMilli()
        val day1Key = CheckInCacheStore.todayBeijingDateKey(at0005)
        assertEquals("2026-12-30", day1Key)

        // Blocked before 00:05 Beijing time
        org.junit.Assert.assertFalse(store.shouldAutoCheckInRole(roleA, day1Key, before0005))
        // Eligible at 00:05 Beijing time
        assertTrue(store.shouldAutoCheckInRole(roleA, day1Key, at0005))

        // After recording an auto attempt, blocked within 30 min cooldown
        store.recordAutoCheckInAttempt(listOf(roleA, roleB), day1Key, at0005)
        val after10Min = at0005 + 10L * 60L * 1000L
        val after31Min = at0005 + 31L * 60L * 1000L
        org.junit.Assert.assertFalse(store.shouldAutoCheckInRole(roleA, day1Key, after10Min))
        assertTrue(store.shouldAutoCheckInRole(roleA, day1Key, after31Min))

        // Once signed, never auto-checked again today
        store.markSigned(roleA, todayKey = day1Key, totalSignDays = 5, awardText = "原石 ×20", signedAtMillis = after31Min)
        store.markSigned(roleB, todayKey = day1Key, totalSignDays = 3, awardText = "原石 ×20", signedAtMillis = after31Min)
        org.junit.Assert.assertFalse(store.shouldAutoCheckInRole(roleA, day1Key, after31Min + 60_000L))

        // Removing session cn_1:: must NOT remove cn_10::
        store.removeBySessionPrefix("cn_1::")
        val remaining = CheckInCacheStore(backing).loadTodaySignedMap(day1Key)
        assertEquals(1, remaining.size)
        assertTrue(roleB in remaining)

        // Next Beijing day at 00:05 resets eligibility
        val nextDay0005 = Instant.parse("2026-12-30T16:05:00Z").toEpochMilli()
        val day2Key = CheckInCacheStore.todayBeijingDateKey(nextDay0005)
        assertEquals("2026-12-31", day2Key)
        assertTrue(store.shouldAutoCheckInRole(roleB, day2Key, nextDay0005))
    }
}
