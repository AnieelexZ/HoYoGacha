package com.hoyogacha.app.data.local

import android.content.Context
import com.hoyogacha.app.model.RedeemCodeItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class RedeemCodeCacheSnapshot(
    val version: Int = 1,
    val fetchedAtMillis: Long = 0L,
    val items: List<RedeemCodeItem> = emptyList(),
    val expiredHistory: Map<String, Long> = emptyMap()
)

data class CachedRedeemCodes(
    val items: List<RedeemCodeItem>,
    val fetchedAtMillis: Long
)

/**
 * Local cache for active livestream/timed redeem codes with a 30-day expired tombstone
 * history so slower community mirrors cannot resurrect already-expired codes.
 */
class RedeemCodeCacheStore(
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
    private var cachedSnapshot: RedeemCodeCacheSnapshot? = null

    fun loadActive(nowMillis: Long = System.currentTimeMillis()): CachedRedeemCodes = synchronized(lock) {
        val snap = ensureLoadedLocked()
        val active = snap.items
            .filter { !it.isExpired(nowMillis) && !isKnownExpiredLocked(snap, it, nowMillis) }
            .sortedWith(compareBy<RedeemCodeItem>({ it.expiresAtMillis }, { it.gameCode }, { it.code }))
        CachedRedeemCodes(
            items = active,
            fetchedAtMillis = snap.fetchedAtMillis
        )
    }

    fun isStale(nowMillis: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val snap = ensureLoadedLocked()
        snap.fetchedAtMillis <= 0L || (nowMillis - snap.fetchedAtMillis) >= AUTO_REFRESH_INTERVAL_MILLIS
    }

    fun saveFetched(
        fetchedItems: List<RedeemCodeItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): CachedRedeemCodes = synchronized(lock) {
        val current = ensureLoadedLocked()
        val cutoff = nowMillis - EXPIRED_HISTORY_RETENTION_MILLIS
        val updatedHistory = LinkedHashMap<String, Long>()

        current.expiredHistory.forEach { (key, expiredAt) ->
            if (expiredAt > cutoff) {
                updatedHistory[key] = expiredAt
            }
        }
        current.items.forEach { item ->
            if (item.isExpired(nowMillis) && item.expiresAtMillis > cutoff) {
                updatedHistory[item.stableKey] = minOf(
                    updatedHistory[item.stableKey] ?: Long.MAX_VALUE,
                    item.expiresAtMillis
                )
            }
        }
        fetchedItems.forEach { item ->
            if (item.isExpired(nowMillis) && item.expiresAtMillis > cutoff) {
                updatedHistory[item.stableKey] = minOf(
                    updatedHistory[item.stableKey] ?: Long.MAX_VALUE,
                    item.expiresAtMillis
                )
            }
        }

        // Trim oldest history entries if unusually large
        val trimmedHistory = if (updatedHistory.size > MAX_HISTORY_ENTRIES) {
            updatedHistory.entries
                .sortedByDescending { it.value }
                .take(MAX_HISTORY_ENTRIES)
                .associate { it.key to it.value }
        } else {
            updatedHistory
        }

        val filteredActive = fetchedItems
            .filter { item ->
                !item.isExpired(nowMillis) && (trimmedHistory[item.stableKey]?.let { it <= nowMillis } != true)
            }
            .sortedWith(compareBy<RedeemCodeItem>({ it.expiresAtMillis }, { it.gameCode }, { it.code }))

        val next = RedeemCodeCacheSnapshot(
            version = 1,
            fetchedAtMillis = nowMillis,
            items = filteredActive,
            expiredHistory = trimmedHistory
        )
        writeSnapshotLocked(next)
        CachedRedeemCodes(
            items = filteredActive,
            fetchedAtMillis = nowMillis
        )
    }

    private fun isKnownExpiredLocked(
        snap: RedeemCodeCacheSnapshot,
        item: RedeemCodeItem,
        nowMillis: Long
    ): Boolean {
        val expiredAt = snap.expiredHistory[item.stableKey] ?: return false
        return expiredAt <= nowMillis
    }

    private fun ensureLoadedLocked(): RedeemCodeCacheSnapshot {
        cachedSnapshot?.let { return it }
        val raw = storage.getString(KEY_CACHE_JSON)
        val parsed = if (raw.isNullOrBlank()) {
            RedeemCodeCacheSnapshot()
        } else {
            try {
                json.decodeFromString<RedeemCodeCacheSnapshot>(raw)
            } catch (_: Exception) {
                RedeemCodeCacheSnapshot()
            }
        }
        cachedSnapshot = parsed
        return parsed
    }

    private fun writeSnapshotLocked(snapshot: RedeemCodeCacheSnapshot) {
        cachedSnapshot = snapshot
        storage.putString(KEY_CACHE_JSON, json.encodeToString(snapshot))
    }

    companion object {
        private const val PREFS_NAME = "hoyogacha_redeem_code_cache_v1"
        private const val KEY_CACHE_JSON = "redeem_code_cache_json_v1"
        internal const val AUTO_REFRESH_INTERVAL_MILLIS = 15L * 60L * 1000L
        internal const val EXPIRED_HISTORY_RETENTION_MILLIS = 30L * 24L * 60L * 60L * 1000L
        private const val MAX_HISTORY_ENTRIES = 64
    }
}
