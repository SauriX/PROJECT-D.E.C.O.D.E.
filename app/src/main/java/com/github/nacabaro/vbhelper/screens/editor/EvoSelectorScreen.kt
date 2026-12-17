package com.github.nacabaro.vbhelper.screens.editor

import android.database.SQLException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.github.nacabaro.vbhelper.R
import com.github.nacabaro.vbhelper.components.TopBanner
import com.github.nacabaro.vbhelper.di.VBHelper
import com.github.nacabaro.vbhelper.dtos.CharacterDtos
import com.github.nacabaro.vbhelper.navigation.NavigationItems
import com.github.nacabaro.vbhelper.source.StorageRepository
import com.github.nacabaro.vbhelper.utils.BitmapData
import com.github.nacabaro.vbhelper.utils.DeviceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun EvoSelectorScreen(
    navController: NavController,
    characterId: Long? = null,
) {
    val appContext = LocalContext.current.applicationContext
    val application = appContext as VBHelper
    val repository = StorageRepository(application.container.db)
    val scope = rememberCoroutineScope()

    var character by remember { mutableStateOf<CharacterDtos.CharacterWithSprites?>(null) }
    var card by remember { mutableStateOf<CharacterDtos.CharacterCardContext?>(null) }
    var evolutions by remember { mutableStateOf<List<CharacterDtos.OutgoingEvolution>>(emptyList()) }
    var pictures by remember { mutableStateOf<Map<Long, EvolutionPictures>>(emptyMap()) }
    var currentPictures by remember { mutableStateOf<EvolutionPictures?>(null) }
    var sharedStage by remember { mutableStateOf<Int?>(null) }
    var original by remember { mutableStateOf<DigimonProgressDraft?>(null) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var missingActive by remember { mutableStateOf(false) }
    var databaseError by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveInProgress by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            val active = if (characterId != null) {
                repository.getSingleCharacterOrNull(characterId)
            } else {
                repository.getActiveCharacter().first()
            }
            if (active == null) {
                missingActive = true
                return@LaunchedEffect
            }
            val cardContext = repository.getCharacterCardContext(active.id)
            if (cardContext == null) {
                missingActive = true
                return@LaunchedEffect
            }
            val vbTrophies = repository.getVbTotalTrophies(active.id)
            val stage = repository.getSharedAdventureStage(cardContext.cardId)
            val paths = repository.getOutgoingEvolutions(cardContext.speciesId)
                .filter { EvolutionPlanner.matchesCard(it, cardContext) }
            val deviceType = active.characterType.name
            character = active
            card = cardContext
            evolutions = paths
            sharedStage = stage
            original = active.toDraft(
                totalTrophies = if (active.characterType == DeviceType.VBDevice) vbTrophies else null,
            )
            currentPictures = EvolutionPictures(
                idle = decodeSprite(
                    appContext,
                    active.id,
                    deviceType,
                    "current-idle",
                    BitmapData(active.spriteIdle, active.spriteWidth, active.spriteHeight),
                ),
                name = decodeSprite(
                    appContext,
                    active.id,
                    deviceType,
                    "current-name",
                    BitmapData(active.nameSprite, active.nameSpriteWidth, active.nameSpriteHeight),
                ),
            )
            pictures = paths.associate { evolution ->
                evolution.evolutionId to EvolutionPictures(
                    idle = decodeSprite(
                        appContext,
                        active.id,
                        deviceType,
                        "destination-idle",
                        BitmapData(evolution.spriteIdle, evolution.spriteWidth, evolution.spriteHeight),
                    ),
                    name = decodeSprite(
                        appContext,
                        active.id,
                        deviceType,
                        "destination-name",
                        BitmapData(evolution.nameSprite, evolution.nameWidth, evolution.nameHeight),
                    ),
                )
            }
            if (paths.size == 1) {
                selectedId = paths.first().evolutionId
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SQLException) {
            databaseError = true
        }
    }

    val currentCharacter = character
    val currentOriginal = original
    val selected = evolutions.firstOrNull { it.evolutionId == selectedId }
    val canConfirm = selected != null && currentCharacter != null && currentOriginal != null && !saveInProgress

    fun returnHome() {
        navController.navigate(NavigationItems.Home.route) {
            popUpTo(0) { inclusive = false }
            launchSingleTop = true
        }
    }

    Scaffold(
        topBar = {
            TopBanner(
                text = stringResource(R.string.evolution_title),
                onBackClick = {
                    if (!saveInProgress) {
                        navController.popBackStack()
                    }
                },
            )
        },
        bottomBar = {
            Button(
                onClick = {
                    val evolution = selected ?: return@Button
                    val draftSource = currentOriginal ?: return@Button
                    val deviceType = currentCharacter?.characterType ?: return@Button
                    val characterId = currentCharacter.id
                    val prepared = EvolutionPlanner.plan(
                        current = draftSource,
                        deviceType = deviceType,
                        evolution = evolution,
                        sharedAdventureStage = sharedStage,
                        applying = true,
                    )
                    if (DigimonProgressRules.validate(prepared.draft, deviceType).isNotEmpty()) {
                        saveError = "rejected"
                        return@Button
                    }
                    saveError = null
                    saveInProgress = true
                    scope.launch {
                        var saveFailed = false
                        try {
                            val completed = application.container.customItemInventory.runCharged {
                                when (
                                    repository.saveEditedProgress(
                                        characterId = characterId,
                                        vitalPoints = prepared.draft.vitalPoints,
                                        trophies = prepared.draft.trophies,
                                        phaseWins = prepared.draft.phaseWins,
                                        phaseLosses = prepared.draft.phaseLosses,
                                        totalWins = prepared.draft.totalWins,
                                        totalLosses = prepared.draft.totalLosses,
                                        countdownMinutes = prepared.draft.countdownTotalMinutes,
                                        totalTrophies = prepared.draft.totalTrophies,
                                        discoveredSpeciesId = evolution.toCharaId,
                                    )
                                ) {
                                    EditorSaveResult.Saved -> true
                                    EditorSaveResult.MissingCharacter -> {
                                        saveFailed = true
                                        saveError = "missing"
                                        false
                                    }
                                    EditorSaveResult.Rejected -> {
                                        saveFailed = true
                                        saveError = "rejected"
                                        false
                                    }
                                }
                            }
                            if (completed) {
                                returnHome()
                            } else if (!saveFailed) {
                                saveError = "no_item"
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: SQLException) {
                            saveError = "database"
                        } finally {
                            saveInProgress = false
                        }
                    }
                },
                enabled = canConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(stringResource(R.string.evolution_confirm_action))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                missingActive -> Text(stringResource(R.string.evolution_no_active))
                databaseError -> Text(
                    text = stringResource(R.string.editor_database_error),
                    color = MaterialTheme.colorScheme.error,
                )
                currentCharacter != null && card != null -> {
                    Text(stringResource(R.string.evolution_current))
                    CharacterIdentity(
                        pictures = currentPictures,
                        idleWidth = currentCharacter.spriteWidth,
                        idleHeight = currentCharacter.spriteHeight,
                        nameWidth = currentCharacter.nameSpriteWidth,
                        nameHeight = currentCharacter.nameSpriteHeight,
                        stage = currentCharacter.stage,
                        attribute = currentCharacter.attribute.name,
                        cardName = card!!.cardName,
                        bemCard = card!!.bemCard,
                    )
                    if (evolutions.isEmpty()) {
                        Text(stringResource(R.string.evolution_empty))
                    } else {
                        evolutions.forEach { evolution ->
                            val isSelected = evolution.evolutionId == selectedId
                            EvolutionOption(
                                evolution = evolution,
                                pictures = pictures[evolution.evolutionId],
                                selected = isSelected,
                                timerMinutes = if (isSelected) {
                                    EvolutionPlanner.preparedCountdownMinutes(currentCharacter.characterType)
                                } else {
                                    null
                                },
                                onSelect = {
                                    if (!saveInProgress) {
                                        selectedId = evolution.evolutionId
                                        saveError = null
                                    }
                                },
                            )
                        }
                    }
                    if (saveError == "missing") {
                        Text(stringResource(R.string.editor_missing_character), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "rejected") {
                        Text(stringResource(R.string.editor_save_rejected), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "database") {
                        Text(stringResource(R.string.editor_database_error), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "no_item") {
                        Text(stringResource(R.string.evolution_no_item), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun CharacterIdentity(
    pictures: EvolutionPictures?,
    idleWidth: Int,
    idleHeight: Int,
    nameWidth: Int,
    nameHeight: Int,
    stage: Int,
    attribute: String,
    cardName: String,
    bemCard: Boolean,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SpriteImage(pictures?.idle, idleWidth, idleHeight)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SpriteImage(pictures?.name, nameWidth, nameHeight)
                Text(stringResource(R.string.evolution_destination_stage, stage))
                Text(attribute)
                Text(
                    stringResource(
                        R.string.evolution_card_line,
                        cardName,
                        if (bemCard) "BEM" else "DIM",
                    )
                )
            }
        }
    }
}

@Composable
private fun EvolutionOption(
    evolution: CharacterDtos.OutgoingEvolution,
    pictures: EvolutionPictures?,
    selected: Boolean,
    timerMinutes: Int?,
    onSelect: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SpriteImage(pictures?.idle, evolution.spriteWidth, evolution.spriteHeight)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SpriteImage(pictures?.name, evolution.nameWidth, evolution.nameHeight)
                Text(stringResource(R.string.evolution_destination_stage, evolution.stage))
                Text(evolution.attribute.name)
                Text(
                    stringResource(
                        R.string.evolution_summary,
                        evolution.requiredVitals,
                        evolution.requiredTrophies,
                        evolution.requiredBattles,
                        evolution.requiredWinRate,
                    )
                )
                if (selected) {
                    Text(stringResource(R.string.evolution_selected))
                }
                if (timerMinutes != null) {
                    Text(stringResource(R.string.evolution_timer_result, timerMinutes))
                }
            }
        }
    }
}
