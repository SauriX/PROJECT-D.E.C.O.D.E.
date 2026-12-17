package com.github.nacabaro.vbhelper.source

import androidx.room.withTransaction
import com.github.nacabaro.vbhelper.database.AppDatabase
import com.github.nacabaro.vbhelper.domain.device_data.BECharacterData
import com.github.nacabaro.vbhelper.domain.device_data.SpecialMissions
import com.github.nacabaro.vbhelper.domain.device_data.VBCharacterData
import com.github.nacabaro.vbhelper.dtos.CharacterDtos
import com.github.nacabaro.vbhelper.dtos.ItemDtos
import com.github.nacabaro.vbhelper.screens.editor.DigimonProgressDraft
import com.github.nacabaro.vbhelper.screens.editor.DigimonProgressRules
import com.github.nacabaro.vbhelper.screens.editor.EditorSaveResult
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
        }
        return EditorSaveResult.Saved
    }
}