package com.hoyogacha.app

import com.hoyogacha.app.data.local.DailyNoteCacheStore
import com.hoyogacha.app.data.local.KeyValuePrefs
import com.hoyogacha.app.model.DailyNoteItemTone
import com.hoyogacha.app.model.DailyNoteMetricRow
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.RoleDailyNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyNoteCacheStoreTest {

    private class InMemoryKeyValuePrefs : KeyValuePrefs {
        val data = mutableMapOf<String, String>()
        override fun getString(key: String): String? = data[key]
        override fun putString(key: String, value: String?) {
            if (value == null) {
                data.remove(key)
            } else {
                data[key] = value
            }
        }
    }

    private fun sampleNote(
        gameType: GameType = GameType.STAR_RAIL,
        uid: String = "100000002",
        fetchedAtMillis: Long = 1_767_000_000_000L
    ): RoleDailyNote = RoleDailyNote(
        gameType = gameType,
        uid = uid,
        staminaLabel = "开拓力",
        currentStamina = 120,
        maxStamina = 300,
        recoveryText = "明天 06:30 回满",
        isStaminaFull = false,
        secondaryStaminaLabel = "后备开拓力",
        secondaryStaminaValue = "1301",
        metrics = listOf(
            DailyNoteMetricRow(
                label = "每日实训",
                value = "500/500",
                subValue = "已完成",
                tone = DailyNoteItemTone.POSITIVE
            ),
            DailyNoteMetricRow(
                label = "历战余响剩余",
                value = "3/3",
                tone = DailyNoteItemTone.WARNING
            )
        ),
        fetchedAtMillis = fetchedAtMillis,
        fromWidgetFallback = true
    )

    @Test
    fun saveNote_roundTripsAllFieldsAcrossStoreInstances() {
        val backing = InMemoryKeyValuePrefs()
        val store = DailyNoteCacheStore(backing)
        val note = sampleNote()

        store.saveNote(key = "cn_1::hkrpg_cn_100000002", note = note, markAutoQueryTimestamp = true)

        val reloaded = DailyNoteCacheStore(backing).loadSnapshot()
        val loadedNote = reloaded.notesByKey["cn_1::hkrpg_cn_100000002"]
        assertNotNull(loadedNote)
        assertEquals(note, loadedNote)
        assertEquals(note.fetchedAtMillis, reloaded.lastAutoQueryAtByKey["cn_1::hkrpg_cn_100000002"])
    }

    @Test
    fun shouldAutoRefreshRole_respects30MinuteBoundary() {
        val fetchedAt = 1_767_000_000_000L
        val note = sampleNote(fetchedAtMillis = fetchedAt)

        assertFalse(
            DailyNoteCacheStore.shouldAutoRefreshRole(
                cachedNote = note,
                lastAutoQueryAtMillis = fetchedAt,
                nowMillis = fetchedAt + DailyNoteCacheStore.AUTO_REFRESH_INTERVAL_MS - 1_000L
            )
        )
        assertTrue(
            DailyNoteCacheStore.shouldAutoRefreshRole(
                cachedNote = note,
                lastAutoQueryAtMillis = fetchedAt,
                nowMillis = fetchedAt + DailyNoteCacheStore.AUTO_REFRESH_INTERVAL_MS
            )
        )
    }

    @Test
    fun shouldAutoRefreshRole_respectsFailedAutoQueryCooldown() {
        val now = 1_767_000_000_000L

        assertFalse(
            DailyNoteCacheStore.shouldAutoRefreshRole(
                cachedNote = null,
                lastAutoQueryAtMillis = now - 10L * 60L * 1000L,
                nowMillis = now
            )
        )
        assertTrue(
            DailyNoteCacheStore.shouldAutoRefreshRole(
                cachedNote = null,
                lastAutoQueryAtMillis = now - 31L * 60L * 1000L,
                nowMillis = now
            )
        )
    }

    @Test
    fun shouldAutoRefreshRole_handlesBackwardClockSkew() {
        val futureTime = 1_767_000_000_000L
        val note = sampleNote(fetchedAtMillis = futureTime)

        assertTrue(
            DailyNoteCacheStore.shouldAutoRefreshRole(
                cachedNote = note,
                lastAutoQueryAtMillis = futureTime,
                nowMillis = futureTime - 5_000L
            )
        )
    }

    @Test
    fun removeKeyAndRemoveBySessionPrefix_clearsNotesAndTimestamps() {
        val backing = InMemoryKeyValuePrefs()
        val store = DailyNoteCacheStore(backing)

        store.saveNote("cn_1::hk4e_cn_1", sampleNote(GameType.GENSHIN, "1", 1000L))
        store.saveNote("cn_1::hkrpg_cn_2", sampleNote(GameType.STAR_RAIL, "2", 2000L))
        store.saveNote("cn_2::nap_cn_3", sampleNote(GameType.ZZZ, "3", 3000L))
        store.recordAutoQueryAttempt(listOf("cn_1::nap_cn_4"), 4000L)

        store.removeKey("cn_1::hk4e_cn_1")
        var snapshot = DailyNoteCacheStore(backing).loadSnapshot()
        assertNull(snapshot.notesByKey["cn_1::hk4e_cn_1"])
        assertNull(snapshot.lastAutoQueryAtByKey["cn_1::hk4e_cn_1"])
        assertNotNull(snapshot.notesByKey["cn_1::hkrpg_cn_2"])
        assertNotNull(snapshot.notesByKey["cn_2::nap_cn_3"])

        store.removeBySessionPrefix("cn_1::")
        snapshot = DailyNoteCacheStore(backing).loadSnapshot()
        assertTrue(snapshot.notesByKey.keys.none { it.startsWith("cn_1::") })
        assertTrue(snapshot.lastAutoQueryAtByKey.keys.none { it.startsWith("cn_1::") })
        assertNotNull(snapshot.notesByKey["cn_2::nap_cn_3"])
    }

    @Test
    fun corruptJson_recoversToEmptySnapshot() {
        val backing = InMemoryKeyValuePrefs()
        backing.putString("daily_note_cache_json_v1", "{not-valid-json")

        val snapshot = DailyNoteCacheStore(backing).loadSnapshot()
        assertTrue(snapshot.notesByKey.isEmpty())
        assertTrue(snapshot.lastAutoQueryAtByKey.isEmpty())
    }
}
