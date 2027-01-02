package com.hoyogacha.app

import com.hoyogacha.app.data.local.KeyValuePrefs
import com.hoyogacha.app.data.local.UserPreferencesStore
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPreferencesStoreTest {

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

    @Test
    fun emptyPrefs_defaultsToGenshinAndEmptyUidMap() {
        val store = UserPreferencesStore(InMemoryKeyValuePrefs())
        val selection = store.loadSelection()
        assertEquals(GameType.GENSHIN, selection.selectedGame)
        assertTrue(selection.selectedUidByGame.isEmpty())
    }

    @Test
    fun saveSelectedGameAndUids_persistsEachGameIndependently() {
        val backing = InMemoryKeyValuePrefs()
        val store = UserPreferencesStore(backing)

        store.saveSelectedGame(GameType.ZZZ)
        store.saveSelectedUid(GameType.GENSHIN, "10001")
        store.saveSelectedUid(GameType.STAR_RAIL, "20002")
        store.saveSelectedUid(GameType.ZZZ, "30003")

        val reloaded = UserPreferencesStore(backing).loadSelection()
        assertEquals(GameType.ZZZ, reloaded.selectedGame)
        assertEquals("10001", reloaded.selectedUidByGame[GameType.GENSHIN])
        assertEquals("20002", reloaded.selectedUidByGame[GameType.STAR_RAIL])
        assertEquals("30003", reloaded.selectedUidByGame[GameType.ZZZ])
    }

    @Test
    fun saveSelectedUidNull_clearsOnlyTargetGame() {
        val backing = InMemoryKeyValuePrefs()
        val store = UserPreferencesStore(backing)

        store.saveSelectedUid(GameType.GENSHIN, "10001")
        store.saveSelectedUid(GameType.STAR_RAIL, "20002")
        store.saveSelectedUid(GameType.GENSHIN, null)

        val reloaded = UserPreferencesStore(backing).loadSelection()
        assertNull(reloaded.selectedUidByGame[GameType.GENSHIN])
        assertEquals("20002", reloaded.selectedUidByGame[GameType.STAR_RAIL])
    }

    @Test
    fun invalidStoredGameCode_fallsBackToGenshin() {
        val backing = InMemoryKeyValuePrefs()
        backing.putString("last_selected_game", "unknown_game")
        val store = UserPreferencesStore(backing)

        assertEquals(GameType.GENSHIN, store.loadSelection().selectedGame)
    }

    @Test
    fun autoUpdatePrefs_persistsTimestampAndDismissedTag() {
        val backing = InMemoryKeyValuePrefs()
        val store = UserPreferencesStore(backing)

        assertEquals(0L, store.loadLastAutoUpdateCheckMillis())
        assertNull(store.loadDismissedUpdateTag())

        val checkedAt = 1_800_000_000_000L
        store.saveLastAutoUpdateCheckMillis(checkedAt)
        store.saveDismissedUpdateTag("  v2.4.0  ")

        val reloaded = UserPreferencesStore(backing)
        assertEquals(checkedAt, reloaded.loadLastAutoUpdateCheckMillis())
        assertEquals("v2.4.0", reloaded.loadDismissedUpdateTag())
        assertEquals(checkedAt.toString(), backing.getString("last_auto_update_check_millis"))
        assertEquals("v2.4.0", backing.getString("dismissed_update_tag"))

        reloaded.saveDismissedUpdateTag("   ")
        assertNull(UserPreferencesStore(backing).loadDismissedUpdateTag())

        reloaded.saveDismissedUpdateTag(null)
        assertNull(UserPreferencesStore(backing).loadDismissedUpdateTag())

        backing.putString("last_auto_update_check_millis", "not-a-number")
        assertEquals(0L, UserPreferencesStore(backing).loadLastAutoUpdateCheckMillis())
    }

    @Test
    fun autoUpdateSchedule_respects48HourInterval() {
        val interval = MainViewModel.AUTO_UPDATE_CHECK_INTERVAL_MILLIS
        assertEquals(48L * 60L * 60L * 1000L, interval)

        val baseTime = 1_800_000_000_000L
        assertTrue(MainViewModel.isAutoUpdateCheckDue(lastCheckMillis = 0L, nowMillis = baseTime))
        assertFalse(MainViewModel.isAutoUpdateCheckDue(lastCheckMillis = baseTime, nowMillis = baseTime))
        assertFalse(
            MainViewModel.isAutoUpdateCheckDue(
                lastCheckMillis = baseTime,
                nowMillis = baseTime + interval - 1L
            )
        )
        assertTrue(
            MainViewModel.isAutoUpdateCheckDue(
                lastCheckMillis = baseTime,
                nowMillis = baseTime + interval
            )
        )
        assertTrue(
            MainViewModel.isAutoUpdateCheckDue(
                lastCheckMillis = baseTime,
                nowMillis = baseTime + interval + 60_000L
            )
        )
    }

    @Test
    fun autoUpdatePrompt_suppressesDismissedVersionAndRestoresOnNewerVersion() {
        val backing = InMemoryKeyValuePrefs()
        val store = UserPreferencesStore(backing)

        assertTrue(
            MainViewModel.shouldAutoPromptUpdate(
                tagName = "v2.4.0",
                dismissedTag = store.loadDismissedUpdateTag()
            )
        )

        store.saveDismissedUpdateTag("v2.4.0")
        assertFalse(
            MainViewModel.shouldAutoPromptUpdate(
                tagName = "v2.4.0",
                dismissedTag = store.loadDismissedUpdateTag()
            )
        )
        assertTrue(
            MainViewModel.shouldAutoPromptUpdate(
                tagName = "v2.4.1",
                dismissedTag = store.loadDismissedUpdateTag()
            )
        )
        assertFalse(
            MainViewModel.shouldAutoPromptUpdate(
                tagName = "v2.4.1",
                dismissedTag = store.loadDismissedUpdateTag(),
                isSyncing = true
            )
        )
        assertFalse(
            MainViewModel.shouldAutoPromptUpdate(
                tagName = "v2.4.1",
                dismissedTag = store.loadDismissedUpdateTag(),
                hasPendingGeetest = true
            )
        )
    }
}
