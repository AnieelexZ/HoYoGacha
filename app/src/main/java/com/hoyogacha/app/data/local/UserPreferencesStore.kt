package com.hoyogacha.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.hoyogacha.app.model.GameType

interface KeyValuePrefs {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

internal class SharedPreferencesKeyValuePrefs(
    private val prefs: SharedPreferences
) : KeyValuePrefs {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String?) {
        val editor = prefs.edit()
        if (value == null) {
            editor.remove(key)
        } else {
            editor.putString(key, value)
        }
        editor.apply()
    }
}

data class PersistedUserSelection(
    val selectedGame: GameType = GameType.GENSHIN,
    val selectedUidByGame: Map<GameType, String> = emptyMap()
)

class UserPreferencesStore(
    private val storage: KeyValuePrefs
) {
    constructor(context: Context) : this(
        SharedPreferencesKeyValuePrefs(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    fun loadSelection(): PersistedUserSelection {
        val storedGameCode = storage.getString(KEY_SELECTED_GAME)
        val game = GameType.entries.firstOrNull {
            it.code.equals(storedGameCode, ignoreCase = true)
        } ?: GameType.GENSHIN

        val uidMap = LinkedHashMap<GameType, String>()
        for (entry in GameType.entries) {
            val uid = storage.getString(uidKeyFor(entry))?.trim().orEmpty()
            if (uid.isNotEmpty()) {
                uidMap[entry] = uid
            }
        }
        return PersistedUserSelection(
            selectedGame = game,
            selectedUidByGame = uidMap
        )
    }

    fun saveSelectedGame(game: GameType) {
        storage.putString(KEY_SELECTED_GAME, game.code)
    }

    fun saveSelectedUid(game: GameType, uid: String?) {
        val cleaned = uid?.trim()?.takeIf { it.isNotEmpty() }
        storage.putString(uidKeyFor(game), cleaned)
    }

    fun saveSelection(game: GameType, uid: String?) {
        saveSelectedGame(game)
        if (uid != null) {
            saveSelectedUid(game, uid)
        }
    }

    private fun uidKeyFor(game: GameType): String = "$KEY_SELECTED_UID_PREFIX${game.code}"

    companion object {
        private const val PREFS_NAME = "hoyogacha_user_prefs_v1"
        private const val KEY_SELECTED_GAME = "last_selected_game"
        private const val KEY_SELECTED_UID_PREFIX = "last_selected_uid_"
    }
}
