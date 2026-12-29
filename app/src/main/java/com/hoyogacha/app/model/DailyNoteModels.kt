package com.hoyogacha.app.model

import androidx.compose.runtime.Immutable

enum class DailyNoteItemTone {
    NORMAL,
    POSITIVE,
    WARNING,
    ACCENT
}

@Immutable
data class DailyNoteMetricRow(
    val label: String,
    val value: String,
    val subValue: String = "",
    val tone: DailyNoteItemTone = DailyNoteItemTone.NORMAL
)

@Immutable
data class RoleDailyNote(
    val gameType: GameType,
    val uid: String,
    val staminaLabel: String,
    val currentStamina: Int,
    val maxStamina: Int,
    val recoveryText: String,
    val isStaminaFull: Boolean,
    val secondaryStaminaLabel: String? = null,
    val secondaryStaminaValue: String? = null,
    val metrics: List<DailyNoteMetricRow>,
    val fetchedAtMillis: Long,
    val fromWidgetFallback: Boolean = false
)

@Immutable
sealed interface RoleDailyNoteState {
    data object Idle : RoleDailyNoteState
    data class Loading(val previous: RoleDailyNote? = null) : RoleDailyNoteState
    data class Success(val note: RoleDailyNote) : RoleDailyNoteState
    data class Error(val message: String, val previous: RoleDailyNote? = null) : RoleDailyNoteState
}
