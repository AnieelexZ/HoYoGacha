package com.hoyogacha.app

import com.hoyogacha.app.data.local.KeyValuePrefs
import com.hoyogacha.app.data.local.UserPreferencesStore
import com.hoyogacha.app.model.GameType
import org.junit.Assert.assertEquals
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
}
