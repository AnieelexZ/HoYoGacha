package com.hoyogacha.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.hoyogacha.app.model.GameType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
    CN_MIYOUSHE("cn", "米游社（国服）", "米游社"),
    OS_HOYOLAB("os", "HoYoLAB（国际服）", "HoYoLAB")
}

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

    fun supportsDirectPassportSync(region: PassportRegion): Boolean = when (region) {
        // 米游社 SToken 签发的 authkey 仅国服原神 (hk4e) 被记录网关放行；
        // 星铁 (hkrpg_cn) 与绝区零 (nap_cn) 会被新版 common/gacha_record 网关拒绝 (-100)
        PassportRegion.CN_MIYOUSHE -> gameType == GameType.GENSHIN
        PassportRegion.OS_HOYOLAB -> true
    }
}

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

    fun upsertSession(session: SavedPassportSession, preserveHiddenRoles: Boolean = true) {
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
        _sessions.value = updated
        persistSessionsInternal(updated)
    }

    fun removeRoleFromSession(sessionKey: String, roleKey: String) {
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
        _sessions.value = updated
        persistSessionsInternal(updated)
    }

    fun clearHiddenRoles(sessionKey: String) {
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
        _sessions.value = updated
        persistSessionsInternal(updated)
    }

    fun removeSession(sessionKey: String) {
        ensureLoaded()
        val updated = _sessions.value.filterNot { it.sessionKey == sessionKey }
        _sessions.value = updated
        persistSessionsInternal(updated)
    }

    private fun readSessionsInternal(): List<SavedPassportSession> {
        val stored = prefs.getString(KEY_SESSIONS_ENC, null) ?: return emptyList()
        return try {
            val plaintext = if (stored.startsWith(ENC_PREFIX)) {
                decrypt(stored.removePrefix(ENC_PREFIX))
            } else {
                stored
            }
            json.decodeFromString<List<SavedPassportSession>>(plaintext)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistSessionsInternal(list: List<SavedPassportSession>) {
        val rawJson = json.encodeToString(list)
        val encoded = try {
            ENC_PREFIX + encrypt(rawJson)
        } catch (_: Exception) {
            rawJson
        }
        prefs.edit().putString(KEY_SESSIONS_ENC, encoded).apply()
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
    }
}
