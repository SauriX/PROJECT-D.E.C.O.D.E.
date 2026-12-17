package com.github.nacabaro.vbhelper.screens.editor

import com.github.nacabaro.vbhelper.utils.DeviceType

data class DigimonProgressDraft(
    val vitalPoints: Int,
    val trophies: Int,
    val totalTrophies: Int?,
    val phaseWins: Int,
    val phaseLosses: Int,
    val totalWins: Int,
    val totalLosses: Int,
    val countdownHours: Int,
    val countdownMinutesPart: Int,
) {
    val countdownTotalMinutes: Int
        get() = countdownHours * 60 + countdownMinutesPart

    fun phaseWinPercent(): Int = DigimonProgressRules.phaseWinPercent(phaseWins, phaseLosses)
}

sealed interface EditorSaveResult {
    data object Saved : EditorSaveResult
    data object MissingCharacter : EditorSaveResult
    data object Rejected : EditorSaveResult
}

enum class DigimonEditIssue {
    VITALS_RANGE,
    TROPHIES_RANGE,
    TOTAL_TROPHIES_RANGE,
    PHASE_WINS_RANGE,
    PHASE_LOSSES_RANGE,
    TOTAL_WINS_RANGE,
    TOTAL_LOSSES_RANGE,
    PHASE_WINS_ABOVE_TOTAL,
    PHASE_LOSSES_ABOVE_TOTAL,
    COUNTDOWN_MINUTES_PART,
    COUNTDOWN_RANGE,
    COUNTDOWN_MINIMUM,
}

object DigimonProgressRules {
    const val PROTOCOL_MAX = 65535
    const val VB_TRANSFORMATION_SLOTS = 9
    const val BE_TRANSFORMATION_SLOTS = 8
    const val VITAL_HISTORY_SLOTS = 7

    fun phaseWinPercent(wins: Int, losses: Int): Int {
        val battles = wins.toLong() + losses.toLong()
        if (battles == 0L) {
            return 0
        }
        return ((100L * wins.toLong()) / battles).toInt()
    }

    fun transformationSlots(deviceType: DeviceType): Int {
        return if (deviceType == DeviceType.BEDevice) {
            BE_TRANSFORMATION_SLOTS
        } else {
            VB_TRANSFORMATION_SLOTS
        }
    }

    fun requiresMinimumCountdown(deviceType: DeviceType): Boolean {
        return deviceType != DeviceType.BEDevice
    }

    fun validate(
        draft: DigimonProgressDraft,
        deviceType: DeviceType,
    ): List<DigimonEditIssue> {
        val issues = mutableListOf<DigimonEditIssue>()
        if (draft.vitalPoints !in 0..PROTOCOL_MAX) issues += DigimonEditIssue.VITALS_RANGE
        if (draft.trophies !in 0..PROTOCOL_MAX) issues += DigimonEditIssue.TROPHIES_RANGE
        if (draft.totalTrophies != null && draft.totalTrophies !in 0..PROTOCOL_MAX) {
            issues += DigimonEditIssue.TOTAL_TROPHIES_RANGE
        }
        if (draft.phaseWins !in 0..PROTOCOL_MAX) issues += DigimonEditIssue.PHASE_WINS_RANGE
        if (draft.phaseLosses !in 0..PROTOCOL_MAX) issues += DigimonEditIssue.PHASE_LOSSES_RANGE
        if (draft.totalWins !in 0..PROTOCOL_MAX) issues += DigimonEditIssue.TOTAL_WINS_RANGE
        if (draft.totalLosses !in 0..PROTOCOL_MAX) issues += DigimonEditIssue.TOTAL_LOSSES_RANGE
        if (draft.phaseWins > draft.totalWins) issues += DigimonEditIssue.PHASE_WINS_ABOVE_TOTAL
        if (draft.phaseLosses > draft.totalLosses) issues += DigimonEditIssue.PHASE_LOSSES_ABOVE_TOTAL
        if (draft.countdownMinutesPart !in 0..59) issues += DigimonEditIssue.COUNTDOWN_MINUTES_PART
        val totalMinutes = draft.countdownTotalMinutes
        if (draft.countdownHours < 0 || totalMinutes !in 0..PROTOCOL_MAX) {
            issues += DigimonEditIssue.COUNTDOWN_RANGE
        }
        if (requiresMinimumCountdown(deviceType) && totalMinutes < 1) {
            issues += DigimonEditIssue.COUNTDOWN_MINIMUM
        }
        return issues
    }
}
