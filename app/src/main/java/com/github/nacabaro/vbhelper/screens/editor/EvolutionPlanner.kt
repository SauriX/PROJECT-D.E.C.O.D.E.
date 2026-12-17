package com.github.nacabaro.vbhelper.screens.editor

import com.github.nacabaro.vbhelper.dtos.CharacterDtos
import com.github.nacabaro.vbhelper.utils.DeviceType

enum class RequirementKind {
    VITALS,
    TROPHIES,
    BATTLES,
    WIN_RATE,
    COUNTDOWN,
    ADVENTURE,
}

enum class RequirementState {
    SATISFIED,
    UNMET,
    PREPARED,
    UNAVAILABLE,
    EXTERNAL,
}

data class RequirementLine(
    val kind: RequirementKind,
    val required: Int,
    val current: Int,
    val target: Int?,
    val state: RequirementState,
)

data class PreparedEvolution(
    val draft: DigimonProgressDraft,
    val lines: List<RequirementLine>,
)

object EvolutionPlanner {
    fun preparedCountdownMinutes(deviceType: DeviceType): Int {
        return if (deviceType == DeviceType.BEDevice) 0 else 1
    }

    fun matchesCard(evolution: CharacterDtos.OutgoingEvolution, card: CharacterDtos.CharacterCardContext): Boolean {
        return evolution.fromCharaId == card.speciesId &&
            evolution.cardId == card.cardId &&
            evolution.bemCard == card.bemCard
    }

    fun plan(
        current: DigimonProgressDraft,
        deviceType: DeviceType,
        evolution: CharacterDtos.OutgoingEvolution,
        sharedAdventureStage: Int?,
        applying: Boolean,
    ): PreparedEvolution {
        val vitals = raise(current.vitalPoints, evolution.requiredVitals)
        val trophies = raise(current.trophies, evolution.requiredTrophies)
        val battles = planBattles(
            phaseWins = current.phaseWins,
            phaseLosses = current.phaseLosses,
            totalWins = current.totalWins,
            totalLosses = current.totalLosses,
            requiredBattles = evolution.requiredBattles,
            requiredWinRate = evolution.requiredWinRate,
        )
        val countdownTarget = preparedCountdownMinutes(deviceType)
        val countdownState = when {
            current.countdownTotalMinutes == countdownTarget -> RequirementState.SATISFIED
            applying -> RequirementState.PREPARED
            else -> RequirementState.UNMET
        }
        val nextTrophies = if (trophies.state == RequirementState.UNAVAILABLE) current.trophies else trophies.value
        val totalTrophies = adjustedTotalTrophies(
            deviceType = deviceType,
            currentTotal = current.totalTrophies,
            phaseTrophies = nextTrophies,
            trophiesUnavailable = trophies.state == RequirementState.UNAVAILABLE,
        )

        val draft = if (!applying) {
            current
        } else {
            current.copy(
                vitalPoints = if (vitals.state == RequirementState.UNAVAILABLE) current.vitalPoints else vitals.value,
                trophies = nextTrophies,
                totalTrophies = totalTrophies,
                phaseWins = battles.phaseWins,
                phaseLosses = battles.phaseLosses,
                totalWins = battles.totalWins,
                totalLosses = battles.totalLosses,
                countdownHours = countdownTarget / 60,
                countdownMinutesPart = countdownTarget % 60,
            )
        }

        val lines = listOf(
            line(RequirementKind.VITALS, evolution.requiredVitals, current.vitalPoints, vitals, applying),
            line(RequirementKind.TROPHIES, evolution.requiredTrophies, current.trophies, trophies, applying),
            RequirementLine(
                kind = RequirementKind.BATTLES,
                required = evolution.requiredBattles,
                current = battleCount(current.phaseWins, current.phaseLosses),
                target = battles.battleTarget,
                state = displayState(battles.battleState, applying),
            ),
            RequirementLine(
                kind = RequirementKind.WIN_RATE,
                required = evolution.requiredWinRate,
                current = current.phaseWinPercent(),
                target = battles.winTarget,
                state = displayState(battles.winState, applying),
            ),
            RequirementLine(
                kind = RequirementKind.COUNTDOWN,
                required = countdownTarget,
                current = current.countdownTotalMinutes,
                target = countdownTarget,
                state = countdownState,
            ),
            RequirementLine(
                kind = RequirementKind.ADVENTURE,
                required = evolution.requiredAdventureLevelCompleted,
                current = sharedAdventureStage ?: -1,
                target = null,
                state = RequirementState.EXTERNAL,
            ),
        )
        return PreparedEvolution(draft = draft, lines = lines)
    }

    private fun line(
        kind: RequirementKind,
        required: Int,
        current: Int,
        raised: Raised,
        applying: Boolean,
    ): RequirementLine {
        return RequirementLine(
            kind = kind,
            required = required,
            current = current,
            target = if (raised.state == RequirementState.UNAVAILABLE) null else raised.value,
            state = displayState(raised.state, applying),
        )
    }

    private fun displayState(state: RequirementState, applying: Boolean): RequirementState {
        if (state == RequirementState.UNMET && applying) {
            return RequirementState.PREPARED
        }
        return state
    }

    private data class Raised(val value: Int, val state: RequirementState)

    private fun raise(current: Int, required: Int): Raised {
        if (required !in 0..DigimonProgressRules.PROTOCOL_MAX || current !in 0..DigimonProgressRules.PROTOCOL_MAX) {
            return Raised(current, RequirementState.UNAVAILABLE)
        }
        if (current >= required) {
            return Raised(current, RequirementState.SATISFIED)
        }
        return Raised(required, RequirementState.UNMET)
    }

    private fun adjustedTotalTrophies(
        deviceType: DeviceType,
        currentTotal: Int?,
        phaseTrophies: Int,
        trophiesUnavailable: Boolean,
    ): Int? {
        if (deviceType != DeviceType.VBDevice || currentTotal == null || trophiesUnavailable) {
            return currentTotal
        }
        if (phaseTrophies !in 0..DigimonProgressRules.PROTOCOL_MAX) {
            return currentTotal
        }
        return maxOf(currentTotal, phaseTrophies)
    }

    private data class BattlePlan(
        val phaseWins: Int,
        val phaseLosses: Int,
        val totalWins: Int,
        val totalLosses: Int,
        val winState: RequirementState,
        val battleState: RequirementState,
        val winTarget: Int?,
        val battleTarget: Int?,
    )

    private fun planBattles(
        phaseWins: Int,
        phaseLosses: Int,
        totalWins: Int,
        totalLosses: Int,
        requiredBattles: Int,
        requiredWinRate: Int,
    ): BattlePlan {
        val max = DigimonProgressRules.PROTOCOL_MAX
        if (
            phaseWins !in 0..max ||
            phaseLosses !in 0..max ||
            totalWins !in 0..max ||
            totalLosses !in 0..max
        ) {
            return BattlePlan(
                phaseWins, phaseLosses, totalWins, totalLosses,
                RequirementState.UNAVAILABLE, RequirementState.UNAVAILABLE, null, null,
            )
        }

        var wins = phaseWins
        var losses = phaseLosses
        var lifetimeWins = maxOf(totalWins, phaseWins)
        var lifetimeLosses = maxOf(totalLosses, phaseLosses)

        val winRateWins = minimumPhaseWins(losses, requiredWinRate)
        val winState: RequirementState
        val winTarget: Int?
        if (requiredWinRate !in 0..100 || winRateWins == null) {
            winState = RequirementState.UNAVAILABLE
            winTarget = null
        } else if (DigimonProgressRules.phaseWinPercent(wins, losses) >= requiredWinRate &&
            (requiredWinRate == 0 || wins + losses > 0)
        ) {
            winState = RequirementState.SATISFIED
            winTarget = DigimonProgressRules.phaseWinPercent(wins, losses)
        } else if (winRateWins < wins) {
            winState = RequirementState.SATISFIED
            winTarget = DigimonProgressRules.phaseWinPercent(wins, losses)
        } else if (lifetimeWins.toLong() + (winRateWins - wins) > max) {
            winState = RequirementState.UNAVAILABLE
            winTarget = null
        } else {
            lifetimeWins += winRateWins - wins
            wins = winRateWins
            winState = RequirementState.UNMET
            winTarget = DigimonProgressRules.phaseWinPercent(wins, losses)
        }

        val battleState: RequirementState
        val battleTarget: Int?
        val currentBattles = battleCount(wins, losses)
        if (requiredBattles !in 0..max) {
            battleState = RequirementState.UNAVAILABLE
            battleTarget = null
        } else if (currentBattles >= requiredBattles) {
            battleState = RequirementState.SATISFIED
            battleTarget = currentBattles
        } else {
            val added = addBattles(wins, losses, lifetimeWins, lifetimeLosses, requiredBattles, requiredWinRate, winState)
            if (added == null) {
                battleState = RequirementState.UNAVAILABLE
                battleTarget = null
            } else {
                wins = added.wins
                losses = added.losses
                lifetimeWins = added.lifetimeWins
                lifetimeLosses = added.lifetimeLosses
                battleState = RequirementState.UNMET
                battleTarget = battleCount(wins, losses)
            }
        }

        return BattlePlan(
            phaseWins = wins,
            phaseLosses = losses,
            totalWins = lifetimeWins,
            totalLosses = lifetimeLosses,
            winState = winState,
            battleState = battleState,
            winTarget = winTarget,
            battleTarget = battleTarget,
        )
    }

    private data class AddedBattles(
        val wins: Int,
        val losses: Int,
        val lifetimeWins: Int,
        val lifetimeLosses: Int,
    )

    private fun addBattles(
        wins: Int,
        losses: Int,
        lifetimeWins: Int,
        lifetimeLosses: Int,
        requiredBattles: Int,
        requiredWinRate: Int,
        winState: RequirementState,
    ): AddedBattles? {
        val max = DigimonProgressRules.PROTOCOL_MAX
        val needed = requiredBattles - battleCount(wins, losses)
        if (needed <= 0) {
            return AddedBattles(wins, losses, lifetimeWins, lifetimeLosses)
        }
        val winRoom = minOf(max - wins, max - lifetimeWins)
        val addWins = minOf(needed, winRoom)
        var nextWins = wins + addWins
        var nextLifetimeWins = lifetimeWins + addWins
        val still = requiredBattles - battleCount(nextWins, losses)
        if (still == 0) {
            return AddedBattles(nextWins, losses, nextLifetimeWins, lifetimeLosses)
        }
        val lossRoom = minOf(max - losses, max - lifetimeLosses)
        if (still > lossRoom) {
            return null
        }
        val nextLosses = losses + still
        if (winState != RequirementState.UNAVAILABLE &&
            requiredWinRate in 1..100 &&
            DigimonProgressRules.phaseWinPercent(nextWins, nextLosses) < requiredWinRate
        ) {
            return null
        }
        return AddedBattles(nextWins, nextLosses, nextLifetimeWins, lifetimeLosses + still)
    }

    private fun battleCount(wins: Int, losses: Int): Int {
        val sum = wins.toLong() + losses.toLong()
        return if (sum > Int.MAX_VALUE) Int.MAX_VALUE else sum.toInt()
    }

    private fun minimumPhaseWins(losses: Int, rate: Int): Int? {
        if (rate !in 0..100) {
            return null
        }
        if (rate == 0) {
            return 0
        }
        if (losses == 0) {
            return 1
        }
        if (rate == 100) {
            return null
        }
        val denom = 100 - rate
        val raw = (rate.toLong() * losses.toLong() + denom - 1) / denom
        var wins = raw.coerceAtMost(DigimonProgressRules.PROTOCOL_MAX.toLong()).toInt()
        while (
            wins < DigimonProgressRules.PROTOCOL_MAX &&
            DigimonProgressRules.phaseWinPercent(wins, losses) < rate
        ) {
            wins++
        }
        return if (DigimonProgressRules.phaseWinPercent(wins, losses) >= rate) wins else null
    }
}
