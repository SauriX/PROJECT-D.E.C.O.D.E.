package com.github.nacabaro.vbhelper.source

import androidx.room.withTransaction
import com.github.nacabaro.vbhelper.database.AppDatabase
import com.github.nacabaro.vbhelper.domain.device_data.BECharacterData
import com.github.nacabaro.vbhelper.domain.device_data.TransformationHistory
import com.github.nacabaro.vbhelper.domain.device_data.SpecialMissions
import com.github.nacabaro.vbhelper.domain.device_data.VBCharacterData
import com.github.nacabaro.vbhelper.dtos.CharacterDtos
import com.github.nacabaro.vbhelper.dtos.ItemDtos
import com.github.nacabaro.vbhelper.screens.editor.DigimonProgressDraft
import com.github.nacabaro.vbhelper.screens.editor.DigimonProgressRules
import com.github.nacabaro.vbhelper.screens.editor.EditorSaveResult
import com.github.nacabaro.vbhelper.screens.editor.EvolutionPlanner
import com.github.nacabaro.vbhelper.screens.editor.RequirementState
import com.github.nacabaro.vbhelper.utils.DeviceType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class StorageRepository (
    private val db: AppDatabase
) {
    fun getAllCharacters(): Flow<List<CharacterDtos.CharacterWithSprites>> {
        return db.userCharacterDao().getAllCharacters()
    }

    suspend fun getSingleCharacter(id: Long): CharacterDtos.CharacterWithSprites {
        return db.userCharacterDao().getCharacterWithSprites(id)
    }

    suspend fun getSingleCharacterOrNull(id: Long): CharacterDtos.CharacterWithSprites? {
        return db.userCharacterDao().getCharacterWithSpritesOrNull(id)
    }

    suspend fun getBeSidecarOrNull(id: Long): BECharacterData? {
        return db.userCharacterDao().getBeDataOrNull(id)
    }

    suspend fun getCharacterCardContext(userCharacterId: Long): CharacterDtos.CharacterCardContext? {
        return db.characterDao().getCharacterCardContext(userCharacterId)
    }

    suspend fun getOutgoingEvolutions(speciesId: Long): List<CharacterDtos.OutgoingEvolution> {
        return db.characterDao().getOutgoingEvolutions(speciesId)
    }

    suspend fun getPreviousEvolutions(speciesId: Long): List<CharacterDtos.OutgoingEvolution> {
        return db.characterDao().getIncomingEvolutions(speciesId).distinctBy { it.fromCharaId }
    }

    suspend fun getSharedAdventureStage(cardId: Long): Int? {
        return db.cardProgressDao().getCardProgressOrNull(cardId)
    }

    fun getCharacterBeData(id: Long): Flow<BECharacterData> {
        return db.userCharacterDao().getBeData(id)
    }

    fun getTransformationHistory(characterId: Long): Flow<List<CharacterDtos.TransformationHistory>> {
        return db.userCharacterDao().getTransformationHistory(characterId)
    }

    fun getCharacterVbData(id: Long): Flow<VBCharacterData> {
        return db.userCharacterDao().getVbData(id)
    }

    fun getSpecialMissions(id: Long): Flow<List<SpecialMissions>> {
        return db.userCharacterDao().getSpecialMissions(id)
    }

    suspend fun getItem(id: Long): ItemDtos.ItemsWithQuantities {
        return db.itemDao().getItem(id)
    }

    fun getActiveCharacter(): Flow<CharacterDtos.CharacterWithSprites?> {
        return db.userCharacterDao().getActiveCharacter()
    }

    fun deleteCharacter(id: Long) {
        return db.userCharacterDao().deleteCharacterById(id)
    }

    fun getAdventureCharacters(): Flow<List<CharacterDtos.AdventureCharacterWithSprites>> {
        return db.adventureDao().getAdventureCharacters()
    }

    suspend fun getBECharacters(): List<CharacterDtos.CharacterWithSprites> {
        return db.userCharacterDao().getBECharacters()
    }

    suspend fun getVBCharacters(): List<CharacterDtos.CharacterWithSprites> {
        return db.userCharacterDao().getVBDimCharacters()
    }

    suspend fun getVbTotalTrophies(characterId: Long): Int? {
        return db.userCharacterDao().getVbDataOrNull(characterId)?.totalTrophies
    }

    suspend fun countTransformations(characterId: Long): Int {
        return db.userCharacterDao().getTransformationHistory(characterId).first().size
    }

    suspend fun countVitalHistory(characterId: Long): Int {
        return db.userCharacterDao().getVitalsHistory(characterId).size
    }

    /**
     * Updates progress fields on the selected character row.
     * Species, card data, history rows and the other sidecar columns stay as they are.
     * Accumulated VB trophies are updated only when that sidecar already exists.
     * Invalid values are refused and the row is left unchanged.
     * When a destination species is supplied, that species and the current one
     * are recorded in Dex inside this same transaction.
     */
    suspend fun saveEditedProgress(
        characterId: Long,
        vitalPoints: Int,
        trophies: Int,
        phaseWins: Int,
        phaseLosses: Int,
        totalWins: Int,
        totalLosses: Int,
        countdownMinutes: Int,
        totalTrophies: Int?,
        discoveredSpeciesId: Long? = null,
    ): EditorSaveResult {
        val dao = db.userCharacterDao()
        val current = dao.getCharacterOrNull(characterId) ?: return EditorSaveResult.MissingCharacter
        val draft = DigimonProgressDraft(
            vitalPoints = vitalPoints,
            trophies = trophies,
            totalTrophies = totalTrophies,
            phaseWins = phaseWins,
            phaseLosses = phaseLosses,
            totalWins = totalWins,
            totalLosses = totalLosses,
            countdownHours = countdownMinutes.floorDiv(60),
            countdownMinutesPart = countdownMinutes.mod(60),
        )
        if (DigimonProgressRules.validate(draft, current.characterType).isNotEmpty()) {
            return EditorSaveResult.Rejected
        }
        val vbUpdate = if (totalTrophies != null && current.characterType == DeviceType.VBDevice) {
            dao.getVbDataOrNull(characterId)?.copy(totalTrophies = totalTrophies)
        } else {
            null
        }
        current.vitalPoints = vitalPoints
        current.trophies = trophies
        current.currentPhaseBattlesWon = phaseWins
        current.currentPhaseBattlesLost = phaseLosses
        current.totalBattlesWon = totalWins
        current.totalBattlesLost = totalLosses
        current.transformationCountdown = countdownMinutes
        db.withTransaction {
            dao.updateCharacter(current)
            if (vbUpdate != null) {
                dao.updateVBCharacterData(vbUpdate)
            }
            if (discoveredSpeciesId != null) {
                discoverSpecies(current.charId)
                discoverSpecies(discoveredSpeciesId)
            }
        }
        return EditorSaveResult.Saved
    }

    /**
     * Points the owned Digimon at an imported parent species.
     * The countdown is left unchanged: no converter requires a new value for the species itself.
     * Phase trophies are cleared only for VBDevice. BE training PP stays.
     */
    suspend fun revertToPreviousSpecies(
        userCharacterId: Long,
        previousSpeciesId: Long,
    ): DeEvolutionResult {
        val userDao = db.userCharacterDao()
        val cardDao = db.characterDao()
        return db.withTransaction {
            val character = userDao.getCharacterOrNull(userCharacterId)
                ?: return@withTransaction DeEvolutionResult.MissingCharacter
            if (previousSpeciesId == character.charId) {
                return@withTransaction DeEvolutionResult.Rejected
            }
            val currentCardId = cardDao.getSpeciesCardId(character.charId)
            val previousCardId = cardDao.getSpeciesCardId(previousSpeciesId)
            if (currentCardId == null || previousCardId == null || currentCardId != previousCardId) {
                return@withTransaction DeEvolutionResult.Rejected
            }
            val incoming = cardDao.getIncomingEvolutions(character.charId)
            if (incoming.none { it.fromCharaId == previousSpeciesId && it.cardId == currentCardId }) {
                return@withTransaction DeEvolutionResult.Rejected
            }
            val sidecarReady = if (character.characterType == DeviceType.BEDevice) {
                userDao.getBeDataOrNull(userCharacterId) != null
            } else {
                userDao.getVbDataOrNull(userCharacterId) != null
            }
            if (!sidecarReady) {
                return@withTransaction DeEvolutionResult.MissingSidecar
            }
            if (userDao.countOtherCharactersWithSpecies(previousSpeciesId, userCharacterId) > 0) {
                return@withTransaction DeEvolutionResult.AmbiguousSpecies
            }

            val laterSpecies = laterSpeciesIds(
                edges = cardDao.getCardEvolutionEdges(currentCardId),
                destinationId = previousSpeciesId,
                currentSpeciesId = character.charId,
            )
            val history = userDao.getHistoryStages(userCharacterId)
            val keptDestination = history.any { it.stageId == previousSpeciesId && it.stageId !in laterSpecies }
            for (row in history) {
                if (row.stageId in laterSpecies) {
                    userDao.deleteHistoryRow(userCharacterId, row.historyId)
                }
            }
            if (!keptDestination) {
                val stamp = (history.maxOfOrNull { it.transformationDate } ?: System.currentTimeMillis()) + 1L
                userDao.insertTransformationHistory(
                    TransformationHistory(
                        monId = userCharacterId,
                        stageId = previousSpeciesId,
                        transformationDate = stamp,
                    )
                )
            }

            discoverSpecies(character.charId)
            discoverSpecies(previousSpeciesId)
            character.charId = previousSpeciesId
            character.currentPhaseBattlesWon = 0
            character.currentPhaseBattlesLost = 0
            if (character.characterType == DeviceType.VBDevice) {
                character.trophies = 0
            }
            userDao.updateCharacter(character)
            DeEvolutionResult.Saved
        }
    }

    private fun laterSpeciesIds(
        edges: List<CharacterDtos.EvolutionEdge>,
        destinationId: Long,
        currentSpeciesId: Long,
    ): Set<Long> {
        val children = edges.groupBy(keySelector = { it.fromId }, valueTransform = { it.toId })
        val later = mutableSetOf<Long>()
        val seen = mutableSetOf(destinationId)
        val pending = ArrayDeque<Long>()
        pending.add(destinationId)
        while (pending.isNotEmpty()) {
            val speciesId = pending.removeFirst()
            for (childId in children[speciesId].orEmpty()) {
                if (childId == destinationId || !seen.add(childId)) {
                    continue
                }
                later.add(childId)
                pending.add(childId)
            }
        }
        if (currentSpeciesId != destinationId) {
            later.add(currentSpeciesId)
        }
        later.remove(destinationId)
        return later
    }

    /**
     * Changes the selected Digimon to an imported next species and applies the
     * same requirement preparation used by EVO. Card rows, other Digimon, and
     * the shared adventure stage are not written.
     */
    suspend fun evolveToSpecies(
        userCharacterId: Long,
        destinationSpeciesId: Long,
    ): DirectEvolutionResult {
        val userDao = db.userCharacterDao()
        val cardDao = db.characterDao()
        return db.withTransaction {
            val character = userDao.getCharacterOrNull(userCharacterId)
                ?: return@withTransaction DirectEvolutionResult.MissingCharacter
            val card = cardDao.getCharacterCardContext(userCharacterId)
                ?: return@withTransaction DirectEvolutionResult.Rejected
            val evolution = cardDao.getOutgoingEvolutions(character.charId)
                .filter { EvolutionPlanner.matchesCard(it, card) }
                .firstOrNull { it.toCharaId == destinationSpeciesId }
                ?: return@withTransaction DirectEvolutionResult.Rejected
            if (cardDao.getSpeciesCardId(destinationSpeciesId) != card.cardId) {
                return@withTransaction DirectEvolutionResult.Rejected
            }
            val sidecarReady = if (character.characterType == DeviceType.BEDevice) {
                userDao.getBeDataOrNull(userCharacterId) != null
            } else {
                userDao.getVbDataOrNull(userCharacterId) != null
            }
            if (!sidecarReady) {
                return@withTransaction DirectEvolutionResult.MissingSidecar
            }
            if (userDao.countOtherCharactersWithSpecies(destinationSpeciesId, userCharacterId) > 0) {
                return@withTransaction DirectEvolutionResult.AmbiguousSpecies
            }

            val minutes = character.transformationCountdown.coerceAtLeast(0)
            val current = DigimonProgressDraft(
                vitalPoints = character.vitalPoints,
                trophies = character.trophies,
                totalTrophies = if (character.characterType == DeviceType.VBDevice) {
                    userDao.getVbDataOrNull(userCharacterId)?.totalTrophies
                } else {
                    null
                },
                phaseWins = character.currentPhaseBattlesWon,
                phaseLosses = character.currentPhaseBattlesLost,
                totalWins = character.totalBattlesWon,
                totalLosses = character.totalBattlesLost,
                countdownHours = minutes / 60,
                countdownMinutesPart = minutes % 60,
            )
            val prepared = EvolutionPlanner.plan(
                current = current,
                deviceType = character.characterType,
                evolution = evolution,
                sharedAdventureStage = db.cardProgressDao().getCardProgressOrNull(card.cardId),
                applying = true,
            )
            if (prepared.lines.any { it.state == RequirementState.UNAVAILABLE }) {
                return@withTransaction DirectEvolutionResult.Blocked
            }
            if (DigimonProgressRules.validate(prepared.draft, character.characterType).isNotEmpty()) {
                return@withTransaction DirectEvolutionResult.Rejected
            }

            val history = userDao.getHistoryStages(userCharacterId)
            if (history.lastOrNull()?.stageId != destinationSpeciesId) {
                val stamp = (history.maxOfOrNull { it.transformationDate } ?: System.currentTimeMillis()) + 1L
                userDao.insertTransformationHistory(
                    TransformationHistory(
                        monId = userCharacterId,
                        stageId = destinationSpeciesId,
                        transformationDate = stamp,
                    )
                )
            }

            discoverSpecies(character.charId)
            discoverSpecies(destinationSpeciesId)
            character.charId = destinationSpeciesId
            character.vitalPoints = prepared.draft.vitalPoints
            character.trophies = prepared.draft.trophies
            character.currentPhaseBattlesWon = prepared.draft.phaseWins
            character.currentPhaseBattlesLost = prepared.draft.phaseLosses
            character.totalBattlesWon = prepared.draft.totalWins
            character.totalBattlesLost = prepared.draft.totalLosses
            character.transformationCountdown = prepared.draft.countdownTotalMinutes
            userDao.updateCharacter(character)
            val nextTotal = prepared.draft.totalTrophies
            if (character.characterType == DeviceType.VBDevice && nextTotal != null) {
                val sidecar = userDao.getVbDataOrNull(userCharacterId)
                if (sidecar != null && sidecar.totalTrophies != nextTotal) {
                    userDao.updateVBCharacterData(sidecar.copy(totalTrophies = nextTotal))
                }
            }
            DirectEvolutionResult.Saved
        }
    }

    private fun discoverSpecies(speciesId: Long) {
        db.dexDao().insertDiscoveredSpecies(speciesId, System.currentTimeMillis())
    }
}

sealed interface DirectEvolutionResult {
    data object Saved : DirectEvolutionResult
    data object MissingCharacter : DirectEvolutionResult
    data object Rejected : DirectEvolutionResult
    data object MissingSidecar : DirectEvolutionResult
    data object AmbiguousSpecies : DirectEvolutionResult
    data object Blocked : DirectEvolutionResult
}

sealed interface DeEvolutionResult {
    data object Saved : DeEvolutionResult
    data object MissingCharacter : DeEvolutionResult
    data object Rejected : DeEvolutionResult
    data object MissingSidecar : DeEvolutionResult
    data object AmbiguousSpecies : DeEvolutionResult
}