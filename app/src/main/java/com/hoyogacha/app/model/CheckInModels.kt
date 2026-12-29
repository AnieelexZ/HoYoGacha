package com.hoyogacha.app.model

import androidx.compose.runtime.Immutable

enum class CheckInKind {
    GAME_BENEFIT,
    BBS_FORUM
}

enum class CheckInStatus {
    UNKNOWN,
    NOT_SIGNED,
    SIGNED,
    NEED_VERIFY,
    ERROR
}

@Immutable
data class CheckInRecordState(
    val key: String,
    val kind: CheckInKind,
    val gameType: GameType,
    val status: CheckInStatus = CheckInStatus.UNKNOWN,
    val isRunning: Boolean = false,
    val totalSignDays: Int = 0,
    val todayAwardText: String = "",
    val message: String = "",
    val dateKey: String = ""
)

@Immutable
data class GeetestProof(
    val challenge: String,
    val validate: String,
    val seccode: String
)

@Immutable
data class GeetestChallengeRequest(
    val targetKey: String,
    val title: String,
    val subtitle: String,
    val gt: String,
    val challenge: String,
    val isBbsVerification: Boolean,
    val fallbackWebUrl: String?,
    val sessionKey: String,
    val gameType: GameType,
    val roleKey: String? = null
)
