package com.hoyogacha.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.Immutable
import com.hoyogacha.app.model.GameType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
enum class PassportRegion(
    val code: String,
    val displayName: String,
    val badgeLabel: String
) {
    CN_MIYOUSHE("cn", "米游社（国服）", "米游社")
}

@Immutable
@Serializable
data class BoundGameRole(
    val gameCode: String,
    val gameBiz: String,
    val gameUid: String,
    val nickname: String = "",
    val region: String = "",
    val regionName: String = "",
    val level: Int = 0
) {
    val gameType: GameType
        get() = GameType.fromCode(gameCode)

    val roleKey: String
        get() = "${gameBiz.lowercase()}_$gameUid"

    val displayName: String
        get() = if (nickname.isNotBlank()) "$nickname (UID $gameUid)" else "UID $gameUid"

    fun supportsDirectPassportSync(
        @Suppress("UNUSED_PARAMETER") region: PassportRegion = PassportRegion.CN_MIYOUSHE
    ): Boolean = gameType == GameType.GENSHIN || gameType == GameType.ZZZ
}

@Immutable
@Serializable
data class SavedPassportSession(
    val region: PassportRegion,
    val aid: String,
    val mid: String = "",
    val stoken: String = "",
    val ltoken: String = "",
    val cookieToken: String = "",
    val nickname: String = "",
    val deviceId: String = UUID.randomUUID().toString(),
    val boundRoles: List<BoundGameRole> = emptyList(),
    val hiddenRoleKeys: Set<String> = emptySet(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val sessionKey: String
        get() = "${region.code}_$aid"

    val displayTitle: String
        get() = when {
            nickname.isNotBlank() -> "$nickname (ID $aid)"
            aid.isNotBlank() -> "通行证 ID $aid"
            else -> region.displayName
        }
}

class PassportSessionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _sessions = MutableStateFlow<List<SavedPassportSession>>(emptyList())
    val sessions: StateFlow<List<SavedPassportSession>> = _sessions.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            _sessions.value = readSessionsInternal()
            loaded = true
        }
    }

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun upsertSession(session: SavedPassportSession, preserveHiddenRoles: Boolean = true): Result<Unit> {
        ensureLoaded()
        val existing = _sessions.value.firstOrNull { it.sessionKey == session.sessionKey }
        val mergedHidden = if (preserveHiddenRoles && existing != null) {
            existing.hiddenRoleKeys + session.hiddenRoleKeys
        } else {
            session.hiddenRoleKeys
        }
        val filteredRoles = session.boundRoles.filterNot { it.roleKey in mergedHidden }
        val finalSession = session.copy(
            boundRoles = filteredRoles,
            hiddenRoleKeys = mergedHidden,
            updatedAt = System.currentTimeMillis()
        )
        val updated = _sessions.value
            .filterNot { it.sessionKey == session.sessionKey }
            .plus(finalSession)
            .sortedByDescending { it.updatedAt }
        return persistSessionsInternal(updated).onSuccess {
            _sessions.value = updated
        }
    }

    fun removeRoleFromSession(sessionKey: String, roleKey: String): Result<Unit> {
        ensureLoaded()
        val updated = _sessions.value.map { session ->
            if (session.sessionKey == sessionKey) {
                session.copy(
                    boundRoles = session.boundRoles.filterNot { it.roleKey == roleKey },
                    hiddenRoleKeys = session.hiddenRoleKeys + roleKey,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                session
            }
        }
        return persistSessionsInternal(updated).onSuccess {
            _sessions.value = updated
        }
    }

    fun clearHiddenRoles(sessionKey: String): Result<Unit> {
        ensureLoaded()
        val updated = _sessions.value.map { session ->
            if (session.sessionKey == sessionKey) {
                session.copy(
                    hiddenRoleKeys = emptySet(),
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                session
            }
        }
        return persistSessionsInternal(updated).onSuccess {
            _sessions.value = updated
        }
    }

    fun removeSession(sessionKey: String): Result<Unit> {
        ensureLoaded()
        val updated = _sessions.value.filterNot { it.sessionKey == sessionKey }
        return persistSessionsInternal(updated).onSuccess {
            _sessions.value = updated
        }
    }

    private fun readSessionsInternal(): List<SavedPassportSession> {
        val stored = prefs.getString(KEY_SESSIONS_ENC, null) ?: return emptyList()
        return try {
            if (stored.startsWith(ENC_PREFIX)) {
                val plaintext = decrypt(stored.removePrefix(ENC_PREFIX))
                val (supported, droppedLegacy) = decodeSupportedSessions(plaintext, json)
                if (droppedLegacy) {
                    persistSessionsInternal(supported)
                }
                supported
            } else {
                // Migrate legacy plaintext storage to AES-GCM immediately; drop if encryption fails
                val (migrated, _) = decodeSupportedSessions(stored, json)
                if (migrated.isEmpty()) {
                    prefs.edit().remove(KEY_SESSIONS_ENC).apply()
                    emptyList()
                } else {
                    persistSessionsInternal(migrated)
                        .map { migrated }
                        .getOrElse {
                            prefs.edit().remove(KEY_SESSIONS_ENC).apply()
                            emptyList()
                        }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistSessionsInternal(list: List<SavedPassportSession>): Result<Unit> {
        if (list.isEmpty()) {
            prefs.edit().remove(KEY_SESSIONS_ENC).apply()
            return Result.success(Unit)
        }
        return try {
            val rawJson = json.encodeToString(list)
            val encrypted = ENC_PREFIX + encryptWithRetry(rawJson)
            prefs.edit().putString(KEY_SESSIONS_ENC, encrypted).apply()
            Result.success(Unit)
        } catch (_: Exception) {
            Result.failure(
                IllegalStateException("本地安全加密存储不可用，已拒绝明文保存账号凭证")
            )
        }
    }

    private fun encryptWithRetry(rawJson: String): String {
        return try {
            encrypt(rawJson)
        } catch (_: Exception) {
            deleteKeySilently()
            encrypt(rawJson)
        }
    }

    private fun deleteKeySilently() {
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) {
                ks.deleteEntry(KEY_ALIAS)
            }
        } catch (_: Exception) {
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(payload: String): String {
        val combined = Base64.decode(payload, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "hoyogacha_passport_sessions_v1"
        private const val KEY_SESSIONS_ENC = "sessions_enc"
        private const val KEY_DEVICE_ID = "device_id"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "hoyogacha_passport_aes_key"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val ENC_PREFIX = "v1_gcm:"

        internal fun decodeSupportedSessions(
            rawJson: String,
            json: Json = Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }
        ): Pair<List<SavedPassportSession>, Boolean> {
            val array = json.parseToJsonElement(rawJson) as? JsonArray
                ?: return emptyList<SavedPassportSession>() to false
            var droppedLegacy = false
            val supported = ArrayList<SavedPassportSession>(array.size)
            for (element in array) {
                val obj = element as? JsonObject
                val regionName = obj?.get("region")?.jsonPrimitive?.contentOrNull
                if (regionName == PassportRegion.CN_MIYOUSHE.name) {
                    supported.add(json.decodeFromJsonElement(SavedPassportSession.serializer(), element))
                } else {
                    droppedLegacy = true
                }
            }
            return supported to droppedLegacy
        }
    }
}
