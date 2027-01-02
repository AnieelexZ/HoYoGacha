package com.hoyogacha.app.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class RedeemCodeItem(
    val gameCode: String,
    val code: String,
    val reward: String = "",
    val source: String = "米游社前瞻",
    val expiresAtMillis: Long,
    val isOfficial: Boolean = true,
    val isDateOnly: Boolean = false
) {
    val gameType: GameType
        get() = GameType.fromCode(gameCode)

    val stableKey: String
        get() = "${gameCode}_${code.uppercase()}"

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expiresAtMillis <= nowMillis
}

@Immutable
data class RedeemCodeFeedState(
    val items: List<RedeemCodeItem> = emptyList(),
    val isLoading: Boolean = false,
    val lastFetchedAtMillis: Long = 0L,
    val errorMessage: String? = null
)
