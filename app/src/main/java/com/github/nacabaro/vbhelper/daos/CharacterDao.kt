package com.github.nacabaro.vbhelper.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.github.nacabaro.vbhelper.domain.card.CardCharacter
import com.github.nacabaro.vbhelper.domain.characters.Sprite
import com.github.nacabaro.vbhelper.dtos.CharacterDtos
import kotlinx.coroutines.flow.Flow

@Dao
interface CharacterDao {
    @Insert
    suspend fun insertCharacter(vararg characterData: CardCharacter)

    @Query("SELECT * FROM CardCharacter WHERE charaIndex = :monIndex AND cardId = :dimId LIMIT 1")
    fun getCharacterByMonIndex(monIndex: Int, dimId: Long): CardCharacter

    @Insert
    suspend fun insertSprite(vararg sprite: Sprite)

    @Query(
        """
        SELECT 
            d.cardId as cardId,
            c.charaIndex as charId,
            c.stage as stage,
            c.attribute as attribute,
            cp.currentStage as currentStage
        FROM CardCharacter c
        JOIN UserCharacter uc ON c.id = uc.charId
        JOIN Card d ON c.cardId = d.id
        JOIN CardProgress cp ON d.id = cp.cardId
        WHERE c.id = :charId
    """
    )
    suspend fun getCharacterInfo(charId: Long): CharacterDtos.CardCharacterInfo

    @Query(
        """
        INSERT INTO PossibleTransformations (charaId, requiredVitals, requiredTrophies, requiredBattles, requiredWinRate, changeTimerHours, requiredAdventureLevelCompleted, toCharaId)
        SELECT
            (SELECT id FROM CardCharacter WHERE charaIndex = :fromChraraIndex AND cardId = :cardId),
            :requiredVitals,
            :requiredTrophies,
            :requiredBattles,
            :requiredWinRate,
            :changeTimerHours,
            :requiredAdventureLevelCompleted,
            (SELECT id FROM CardCharacter WHERE charaIndex = :toChraraIndex AND cardId = :cardId)
    """
    )
    suspend fun insertPossibleTransformation(
        fromChraraIndex: Int,
        toChraraIndex: Int,
        cardId: Long,
        requiredVitals: Int,
        requiredTrophies: Int,
        requiredBattles: Int,
        changeTimerHours: Int,
        requiredWinRate: Int,
        requiredAdventureLevelCompleted: Int
    )

    @Query(
        """
        SELECT 
            pt.charaId as fromCharaId,
            pt.toCharaId as charaId,
            s.spriteIdle1 as spriteIdle,
            s.width as spriteWidth,
            s.height as spriteHeight,
            d.discoveredOn as discoveredOn,
            pt.requiredTrophies as requiredTrophies,
            pt.requiredVitals as requiredVitals,
            pt.requiredBattles as requiredBattles,
            pt.requiredWinRate as requiredWinRate,
            pt.changeTimerHours as changeTimerHours,
            pt.requiredAdventureLevelCompleted as requiredAdventureLevelCompleted
        FROM
            PossibleTransformations pt
        JOIN CardCharacter c on pt.toCharaId = c.id
        JOIN Sprite s ON s.id = c.spriteId
        LEFT JOIN Dex d ON d.id = pt.toCharaId
        WHERE
            pt.charaId = :characterId
    """
    )
    fun getEvolutionRequirementsForCard(characterId: Long): Flow<List<CharacterDtos.EvolutionRequirementsWithSpritesAndObtained>>

    @Query(
        """
        SELECT
            d.id AS cardId,
            d.name AS cardName,
            d.isBEm AS bemCard,
            uc.charId AS speciesId
        FROM UserCharacter uc
        JOIN CardCharacter c ON c.id = uc.charId
        JOIN Card d ON d.id = c.cardId
        WHERE uc.id = :userCharacterId
        """
    )
    suspend fun getCharacterCardContext(userCharacterId: Long): CharacterDtos.CharacterCardContext?

    @Query(
        """
        SELECT
            pt.id AS evolutionId,
            pt.charaId AS fromCharaId,
            pt.toCharaId AS toCharaId,
            dest.cardId AS cardId,
            dest.stage AS stage,
            dest.attribute AS attribute,
            dest.charaIndex AS charaIndex,
            s.spriteIdle1 AS spriteIdle,
            s.width AS spriteWidth,
            s.height AS spriteHeight,
            dest.nameSprite AS nameSprite,
            dest.nameWidth AS nameWidth,
            dest.nameHeight AS nameHeight,
            pt.requiredVitals AS requiredVitals,
            pt.requiredTrophies AS requiredTrophies,
            pt.requiredBattles AS requiredBattles,
            pt.requiredWinRate AS requiredWinRate,
            pt.changeTimerHours AS changeTimerHours,
            pt.requiredAdventureLevelCompleted AS requiredAdventureLevelCompleted,
            card.isBEm AS bemCard
        FROM PossibleTransformations pt
        JOIN CardCharacter source ON source.id = pt.charaId
        JOIN CardCharacter dest ON dest.id = pt.toCharaId
        JOIN Card card ON card.id = dest.cardId
        JOIN Sprite s ON s.id = dest.spriteId
        WHERE pt.charaId = :speciesId
          AND dest.cardId = source.cardId
          AND pt.toCharaId IS NOT NULL
        ORDER BY dest.stage ASC, dest.charaIndex ASC, pt.id ASC
        """
    )
    suspend fun getOutgoingEvolutions(speciesId: Long): List<CharacterDtos.OutgoingEvolution>

    @Query(
        """
        SELECT
            pt.id AS evolutionId,
            pt.charaId AS fromCharaId,
            pt.toCharaId AS toCharaId,
            source.cardId AS cardId,
            source.stage AS stage,
            source.attribute AS attribute,
            source.charaIndex AS charaIndex,
            s.spriteIdle1 AS spriteIdle,
            s.width AS spriteWidth,
            s.height AS spriteHeight,
            source.nameSprite AS nameSprite,
            source.nameWidth AS nameWidth,
            source.nameHeight AS nameHeight,
            pt.requiredVitals AS requiredVitals,
            pt.requiredTrophies AS requiredTrophies,
            pt.requiredBattles AS requiredBattles,
            pt.requiredWinRate AS requiredWinRate,
            pt.changeTimerHours AS changeTimerHours,
            pt.requiredAdventureLevelCompleted AS requiredAdventureLevelCompleted,
            card.isBEm AS bemCard
        FROM PossibleTransformations pt
        JOIN CardCharacter source ON source.id = pt.charaId
        JOIN CardCharacter dest ON dest.id = pt.toCharaId
        JOIN Card card ON card.id = source.cardId
        JOIN Sprite s ON s.id = source.spriteId
        WHERE pt.toCharaId = :speciesId
          AND source.cardId = dest.cardId
          AND pt.charaId != pt.toCharaId
        ORDER BY source.stage ASC, source.charaIndex ASC, pt.id ASC
        """
    )
    suspend fun getIncomingEvolutions(speciesId: Long): List<CharacterDtos.OutgoingEvolution>

    @Query(
        """
        SELECT pt.charaId AS fromId, pt.toCharaId AS toId
        FROM PossibleTransformations pt
        JOIN CardCharacter source ON source.id = pt.charaId
        JOIN CardCharacter dest ON dest.id = pt.toCharaId
        WHERE source.cardId = :cardId
          AND dest.cardId = :cardId
          AND pt.toCharaId IS NOT NULL
        """
    )
    suspend fun getCardEvolutionEdges(cardId: Long): List<CharacterDtos.EvolutionEdge>

    @Query("SELECT cardId FROM CardCharacter WHERE id = :speciesId")
    suspend fun getSpeciesCardId(speciesId: Long): Long?
}