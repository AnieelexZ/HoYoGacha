package com.hoyogacha.app.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private class CheckInSharedPrefsAdapter(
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

@Serializable
data class CachedSignedItem(
    val totalSignDays: Int = 0,
    val awardText: String = "",
    val signedAtMillis: Long = 0L
)

@Serializable
private data class CheckInCacheSnapshot(
    val version: Int = 1,
    val dateKey: String = "",
    val signedByKey: Map<String, CachedSignedItem> = emptyMap()
)

/**
 * Natural-day (Beijing time, UTC+8) local cache of completed Game Benefit
 * and Miyoushe BBS Forum check-ins so the app avoids redundant network calls
 * on the same day.
 */
class CheckInCacheStore(
    private val storage: KeyValuePrefs
) {
    constructor(context: Context) : this(
        CheckInSharedPrefsAdapter(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var cachedSnapshot: CheckInCacheSnapshot? = null

    fun loadTodaySignedMap(
        todayKey: String = todayBeijingDateKey()
    ): Map<String, CachedSignedItem> = synchronized(lock) {
        val snap = ensureSnapshotLoadedLocked()
        if (snap.dateKey != todayKey) {
            emptyMap()
        } else {
            snap.signedByKey.toMap()
        }
    }

    fun markSigned(
        key: String,
        todayKey: String = todayBeijingDateKey(),
        totalSignDays: Int = 0,
        awardText: String = "",
        signedAtMillis: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val baseMap = if (current.dateKey == todayKey) current.signedByKey else emptyMap()
            val updated = CheckInCacheSnapshot(
                version = 1,
                dateKey = todayKey,
                signedByKey = baseMap + (
                    key to CachedSignedItem(
                        totalSignDays = totalSignDays,
                        awardText = awardText,
                        signedAtMillis = signedAtMillis
                    )
                    )
            )
            writeSnapshotLocked(updated)
        }
    }

    fun removeKey(key: String) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            if (key !in current.signedByKey) return
            writeSnapshotLocked(current.copy(signedByKey = current.signedByKey - key))
        }
    }

    fun removeBySessionPrefix(prefix: String) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val filtered = current.signedByKey.filterKeys { !it.contains(prefix) }
            if (filtered.size == current.signedByKey.size) return
            writeSnapshotLocked(current.copy(signedByKey = filtered))
        }
    }

    private fun ensureSnapshotLoadedLocked(): CheckInCacheSnapshot {
        cachedSnapshot?.let { return it }
        val raw = storage.getString(KEY_CACHE_JSON)
        val parsed = if (raw.isNullOrBlank()) {
            CheckInCacheSnapshot()
        } else {
            try {
                json.decodeFromString<CheckInCacheSnapshot>(raw)
            } catch (_: Exception) {
                CheckInCacheSnapshot()
            }
        }
        cachedSnapshot = parsed
        return parsed
    }

    private fun writeSnapshotLocked(snapshot: CheckInCacheSnapshot) {
        cachedSnapshot = snapshot
        storage.putString(KEY_CACHE_JSON, json.encodeToString(snapshot))
    }

    companion object {
        private const val PREFS_NAME = "hoyogacha_checkin_cache_v1"
        private const val KEY_CACHE_JSON = "checkin_cache_json_v1"
        private val BEIJING_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
        private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

        fun todayBeijingDateKey(nowMillis: Long = System.currentTimeMillis()): String {
            return Instant.ofEpochMilli(nowMillis).atZone(BEIJING_ZONE).format(DATE_FORMAT)
        }
    }
}
