package com.hoyogacha.app.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
    val signedByKey: Map<String, CachedSignedItem> = emptyMap(),
    val lastAutoAttemptAtByKey: Map<String, Long> = emptyMap()
)

/**
 * Natural-day (Beijing time, UTC+8) local cache of completed Game Benefit
 * check-ins so the app avoids redundant network calls on the same day.
 */
class CheckInCacheStore(
    private val storage: KeyValuePrefs
) {
    constructor(context: Context) : this(
        SharedPreferencesKeyValuePrefs(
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

    fun shouldAutoCheckInRole(
        key: String,
        todayKey: String = todayBeijingDateKey(),
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isAfterDailyAutoCheckInWindow(nowMillis)) return false
        return synchronized(lock) {
            val snap = ensureSnapshotLoadedLocked()
            if (snap.dateKey != todayKey) return@synchronized true
            if (key in snap.signedByKey) return@synchronized false
            val lastAttempt = snap.lastAutoAttemptAtByKey[key]
            if (lastAttempt != null) {
                val elapsed = nowMillis - lastAttempt
                if (elapsed in 0L until AUTO_ATTEMPT_COOLDOWN_MILLIS) {
                    return@synchronized false
                }
            }
            true
        }
    }

    fun recordAutoCheckInAttempt(
        keys: Collection<String>,
        todayKey: String = todayBeijingDateKey(),
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (keys.isEmpty()) return
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val baseSigned = if (current.dateKey == todayKey) current.signedByKey else emptyMap()
            val baseAttempts = if (current.dateKey == todayKey) {
                current.lastAutoAttemptAtByKey
            } else {
                emptyMap()
            }
            val updatedAttempts = LinkedHashMap(baseAttempts)
            for (key in keys) {
                updatedAttempts[key] = nowMillis
            }
            writeSnapshotLocked(
                CheckInCacheSnapshot(
                    version = 1,
                    dateKey = todayKey,
                    signedByKey = baseSigned,
                    lastAutoAttemptAtByKey = updatedAttempts
                )
            )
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
            val baseAttempts = if (current.dateKey == todayKey) {
                current.lastAutoAttemptAtByKey
            } else {
                emptyMap()
            }
            val updated = CheckInCacheSnapshot(
                version = 1,
                dateKey = todayKey,
                signedByKey = baseMap + (
                    key to CachedSignedItem(
                        totalSignDays = totalSignDays,
                        awardText = awardText,
                        signedAtMillis = signedAtMillis
                    )
                    ),
                lastAutoAttemptAtByKey = baseAttempts
            )
            writeSnapshotLocked(updated)
        }
    }

    fun removeKey(key: String) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            if (key !in current.signedByKey && key !in current.lastAutoAttemptAtByKey) return
            writeSnapshotLocked(
                current.copy(
                    signedByKey = current.signedByKey - key,
                    lastAutoAttemptAtByKey = current.lastAutoAttemptAtByKey - key
                )
            )
        }
    }

    fun removeBySessionPrefix(prefix: String) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val matchesPrefix: (String) -> Boolean = { key ->
                key.startsWith(prefix) || key.contains("::$prefix")
            }
            val filteredSigned = current.signedByKey.filterKeys { !matchesPrefix(it) }
            val filteredAttempts = current.lastAutoAttemptAtByKey.filterKeys { !matchesPrefix(it) }
            if (filteredSigned.size == current.signedByKey.size &&
                filteredAttempts.size == current.lastAutoAttemptAtByKey.size
            ) {
                return
            }
            writeSnapshotLocked(
                current.copy(
                    signedByKey = filteredSigned,
                    lastAutoAttemptAtByKey = filteredAttempts
                )
            )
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
        internal const val AUTO_CHECKIN_START_MINUTE = 5
        internal const val AUTO_ATTEMPT_COOLDOWN_MILLIS = 30L * 60L * 1000L
        private val BEIJING_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
        private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

        fun todayBeijingDateKey(nowMillis: Long = System.currentTimeMillis()): String {
            return Instant.ofEpochMilli(nowMillis).atZone(BEIJING_ZONE).format(DATE_FORMAT)
        }

        /**
         * Returns true once Beijing time (UTC+8) has reached or passed 00:05 for the day,
         * avoiding midnight Miyoushe check-in API congestion right at 00:00-00:04.
         */
        fun isAfterDailyAutoCheckInWindow(nowMillis: Long = System.currentTimeMillis()): Boolean {
            val beijingTime = Instant.ofEpochMilli(nowMillis).atZone(BEIJING_ZONE)
            return beijingTime.hour > 0 || beijingTime.minute >= AUTO_CHECKIN_START_MINUTE
        }
    }
}
