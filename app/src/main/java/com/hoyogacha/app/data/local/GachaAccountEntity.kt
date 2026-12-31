package com.hoyogacha.app.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity

@Immutable
@Entity(
    tableName = "gacha_accounts",
    primaryKeys = ["gameCode", "uid"]
)
data class GachaAccountEntity(
    val gameCode: String,
    val uid: String,
    val region: String = "",
    val lang: String = "zh-cn",
    val nickname: String = "",
    val lastUrl: String = "",
    val lastSyncTime: Long = 0L,
    val timezoneOffset: Int = 8
) {
    val displayTitle: String
        get() = if (nickname.isNotBlank()) "$nickname ($uid)" else "UID $uid"

    val isDemoAccount: Boolean
        get() = uid in DEMO_UIDS && nickname.startsWith(DEMO_NICKNAME_PREFIX)

    companion object {
        const val DEMO_NICKNAME_PREFIX = "演示账号"
        const val DEMO_GENSHIN_UID = "100088888"
        const val DEMO_HSR_UID = "100066666"
        const val DEMO_ZZZ_UID = "100099999"
        val DEMO_UIDS: Set<String> = setOf(DEMO_GENSHIN_UID, DEMO_HSR_UID, DEMO_ZZZ_UID)
    }
}
