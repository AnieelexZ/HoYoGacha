package com.hoyogacha.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.hoyogacha.app.model.DailyNoteItemTone
import com.hoyogacha.app.model.DailyNoteMetricRow
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.RoleDailyNote
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private class DailyNoteSharedPrefsAdapter(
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

data class LoadedDailyNoteCache(
    val notesByKey: Map<String, RoleDailyNote> = emptyMap(),
    val lastAutoQueryAtByKey: Map<String, Long> = emptyMap()
)

@Serializable
private data class CachedMetricRow(
    val label: String = "",
    val value: String = "",
    val subValue: String = "",
    val tone: String = DailyNoteItemTone.NORMAL.name
)

@Serializable
private data class CachedRoleDailyNote(
    val gameCode: String = GameType.GENSHIN.code,
    val uid: String = "",
    val staminaLabel: String = "",
    val currentStamina: Int = 0,
    val maxStamina: Int = 0,
    val recoveryText: String = "",
    val isStaminaFull: Boolean = false,
    val secondaryStaminaLabel: String? = null,
    val secondaryStaminaValue: String? = null,
    val metrics: List<CachedMetricRow> = emptyList(),
    val fetchedAtMillis: Long = 0L,
    val fromWidgetFallback: Boolean = false
)

@Serializable
private data class DailyNoteCacheSnapshot(
    val version: Int = 1,
    val notesByKey: Map<String, CachedRoleDailyNote> = emptyMap(),
    val lastAutoQueryAtByKey: Map<String, Long> = emptyMap()
)

/**
 * Persists Real-Time Notes (实时便笺) and per-role automatic query timestamps
 * so cold restarts within 30 minutes display saved notes instead of hammering
 * Miyoushe / HoYoLAB endpoints.
 */
class DailyNoteCacheStore(
    private val storage: KeyValuePrefs
) {
    constructor(context: Context) : this(
        DailyNoteSharedPrefsAdapter(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var cachedSnapshot: DailyNoteCacheSnapshot? = null

    fun loadSnapshot(): LoadedDailyNoteCache = synchronized(lock) {
        val snap = ensureSnapshotLoadedLocked()
        LoadedDailyNoteCache(
            notesByKey = snap.notesByKey.mapValues { (_, dto) -> dto.toModel() },
            lastAutoQueryAtByKey = snap.lastAutoQueryAtByKey.toMap()
        )
    }

    fun saveNote(
        key: String,
        note: RoleDailyNote,
        markAutoQueryTimestamp: Boolean = true
    ) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val updatedNotes = current.notesByKey + (key to note.toDto())
            val updatedTimestamps = if (markAutoQueryTimestamp) {
                current.lastAutoQueryAtByKey + (key to note.fetchedAtMillis)
            } else {
                current.lastAutoQueryAtByKey
            }
            writeSnapshotLocked(
                current.copy(
                    notesByKey = updatedNotes,
                    lastAutoQueryAtByKey = updatedTimestamps
                )
            )
        }
    }

    fun recordAutoQueryAttempt(
        keys: Collection<String>,
        timestampMillis: Long
    ) {
        if (keys.isEmpty()) return
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val updatedTimestamps = LinkedHashMap(current.lastAutoQueryAtByKey)
            var changed = false
            for (key in keys) {
                if (updatedTimestamps[key] != timestampMillis) {
                    updatedTimestamps[key] = timestampMillis
                    changed = true
                }
            }
            if (changed) {
                writeSnapshotLocked(current.copy(lastAutoQueryAtByKey = updatedTimestamps))
            }
        }
    }

    fun persistCurrentState(notesByKey: Map<String, RoleDailyNote>) {
        if (notesByKey.isEmpty()) return
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val mergedNotes = LinkedHashMap(current.notesByKey)
            val mergedTimestamps = LinkedHashMap(current.lastAutoQueryAtByKey)
            var changed = false
            for ((key, note) in notesByKey) {
                val existing = mergedNotes[key]
                if (existing == null || note.fetchedAtMillis > existing.fetchedAtMillis) {
                    mergedNotes[key] = note.toDto()
                    changed = true
                }
                val prevTs = mergedTimestamps[key] ?: 0L
                if (note.fetchedAtMillis > prevTs) {
                    mergedTimestamps[key] = note.fetchedAtMillis
                    changed = true
                }
            }
            if (changed) {
                writeSnapshotLocked(
                    current.copy(
                        notesByKey = mergedNotes,
                        lastAutoQueryAtByKey = mergedTimestamps
                    )
                )
            }
        }
    }

    fun removeKey(key: String) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            if (key !in current.notesByKey && key !in current.lastAutoQueryAtByKey) return
            writeSnapshotLocked(
                current.copy(
                    notesByKey = current.notesByKey - key,
                    lastAutoQueryAtByKey = current.lastAutoQueryAtByKey - key
                )
            )
        }
    }

    fun removeBySessionPrefix(prefix: String) {
        synchronized(lock) {
            val current = ensureSnapshotLoadedLocked()
            val filteredNotes = current.notesByKey.filterKeys { !it.startsWith(prefix) }
            val filteredTimestamps = current.lastAutoQueryAtByKey.filterKeys { !it.startsWith(prefix) }
            if (filteredNotes.size == current.notesByKey.size &&
                filteredTimestamps.size == current.lastAutoQueryAtByKey.size
            ) {
                return
            }
            writeSnapshotLocked(
                current.copy(
                    notesByKey = filteredNotes,
                    lastAutoQueryAtByKey = filteredTimestamps
                )
            )
        }
    }

    private fun ensureSnapshotLoadedLocked(): DailyNoteCacheSnapshot {
        cachedSnapshot?.let { return it }
        val raw = storage.getString(KEY_CACHE_JSON)
        val parsed = if (raw.isNullOrBlank()) {
            DailyNoteCacheSnapshot()
        } else {
            try {
                json.decodeFromString<DailyNoteCacheSnapshot>(raw)
            } catch (_: Exception) {
                DailyNoteCacheSnapshot()
            }
        }
        cachedSnapshot = parsed
        return parsed
    }

    private fun writeSnapshotLocked(snapshot: DailyNoteCacheSnapshot) {
        cachedSnapshot = snapshot
        storage.putString(KEY_CACHE_JSON, json.encodeToString(snapshot))
    }

    private fun RoleDailyNote.toDto(): CachedRoleDailyNote = CachedRoleDailyNote(
        gameCode = gameType.code,
        uid = uid,
        staminaLabel = staminaLabel,
        currentStamina = currentStamina,
        maxStamina = maxStamina,
        recoveryText = recoveryText,
        isStaminaFull = isStaminaFull,
        secondaryStaminaLabel = secondaryStaminaLabel,
        secondaryStaminaValue = secondaryStaminaValue,
        metrics = metrics.map { row ->
            CachedMetricRow(
                label = row.label,
                value = row.value,
                subValue = row.subValue,
                tone = row.tone.name
            )
        },
        fetchedAtMillis = fetchedAtMillis,
        fromWidgetFallback = fromWidgetFallback
    )

    private fun CachedRoleDailyNote.toModel(): RoleDailyNote = RoleDailyNote(
        gameType = GameType.fromCode(gameCode),
        uid = uid,
        staminaLabel = staminaLabel,
        currentStamina = currentStamina,
        maxStamina = maxStamina,
        recoveryText = recoveryText,
        isStaminaFull = isStaminaFull,
        secondaryStaminaLabel = secondaryStaminaLabel,
        secondaryStaminaValue = secondaryStaminaValue,
        metrics = metrics.map { row ->
            val tone = DailyNoteItemTone.entries.firstOrNull { it.name == row.tone }
                ?: DailyNoteItemTone.NORMAL
            DailyNoteMetricRow(
                label = row.label,
                value = row.value,
                subValue = row.subValue,
                tone = tone
            )
        },
        fetchedAtMillis = fetchedAtMillis,
        fromWidgetFallback = fromWidgetFallback
    )

    companion object {
        const val AUTO_REFRESH_INTERVAL_MS: Long = 30L * 60L * 1000L
        private const val PREFS_NAME = "hoyogacha_daily_note_cache_v1"
        private const val KEY_CACHE_JSON = "daily_note_cache_json_v1"

        fun shouldAutoRefreshRole(
            cachedNote: RoleDailyNote?,
            lastAutoQueryAtMillis: Long?,
            nowMillis: Long,
            minIntervalMs: Long = AUTO_REFRESH_INTERVAL_MS
        ): Boolean {
            if (cachedNote != null) {
                val noteAge = nowMillis - cachedNote.fetchedAtMillis
                if (noteAge in 0L until minIntervalMs) return false
            }
            if (lastAutoQueryAtMillis != null && lastAutoQueryAtMillis > 0L) {
                val queryAge = nowMillis - lastAutoQueryAtMillis
                if (queryAge in 0L until minIntervalMs) return false
            }
            return true
        }
    }
}
