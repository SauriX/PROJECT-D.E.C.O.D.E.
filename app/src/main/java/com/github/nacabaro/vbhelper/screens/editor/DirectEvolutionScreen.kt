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
import com.github.nacabaro.vbhelper.source.DirectEvolutionResult
import com.github.nacabaro.vbhelper.source.StorageRepository
import com.github.nacabaro.vbhelper.utils.BitmapData
import com.github.nacabaro.vbhelper.utils.DeviceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun DirectEvolutionScreen(
    navController: NavController,
    characterId: Long? = null,
) {
    val appContext = LocalContext.current.applicationContext
    val application = appContext as VBHelper
    val repository = StorageRepository(application.container.db)
    val scope = rememberCoroutineScope()

    var roster by remember { mutableStateOf<List<CharacterDtos.CharacterWithSprites>>(emptyList()) }
    var rosterPictures by remember { mutableStateOf<Map<Long, EvolutionPictures>>(emptyMap()) }
    var selectedCharacterId by remember { mutableStateOf(characterId) }
    var character by remember { mutableStateOf<CharacterDtos.CharacterWithSprites?>(null) }
    var card by remember { mutableStateOf<CharacterDtos.CharacterCardContext?>(null) }
    var original by remember { mutableStateOf<DigimonProgressDraft?>(null) }
    var sharedStage by remember { mutableStateOf<Int?>(null) }
    var options by remember { mutableStateOf<List<CharacterDtos.OutgoingEvolution>>(emptyList()) }
    var optionPictures by remember { mutableStateOf<Map<Long, EvolutionPictures>>(emptyMap()) }
    var selectedDestinationId by remember { mutableStateOf<Long?>(null) }
    var databaseError by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveInProgress by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            val characters = repository.getAllCharacters().first()
            roster = characters
            rosterPictures = characters.associate { owned ->
                owned.id to picturesFor(appContext, owned.id, owned.characterType.name, owned)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SQLException) {
            databaseError = true
        }
    }

    LaunchedEffect(selectedCharacterId) {
        val characterId = selectedCharacterId ?: return@LaunchedEffect
        try {
            val loaded = repository.getSingleCharacterOrNull(characterId)
            val cardContext = repository.getCharacterCardContext(characterId)
            if (loaded == null || cardContext == null) {
                character = null
                options = emptyList()
                saveError = "missing"
                return@LaunchedEffect
            }
            val paths = repository.getOutgoingEvolutions(cardContext.speciesId)
                .filter { EvolutionPlanner.matchesCard(it, cardContext) }
                .distinctBy { it.toCharaId }
            val vbTrophies = repository.getVbTotalTrophies(characterId)
            character = loaded
            card = cardContext
            sharedStage = repository.getSharedAdventureStage(cardContext.cardId)
            original = loaded.toDraft(
                totalTrophies = if (loaded.characterType == DeviceType.VBDevice) vbTrophies else null,
            )
            options = paths
            optionPictures = paths.associate { evolution ->
                evolution.toCharaId to EvolutionPictures(
                    idle = decodeSprite(
                        appContext,
                        characterId,
                        loaded.characterType.name,
                        "destination-idle",
                        BitmapData(evolution.spriteIdle, evolution.spriteWidth, evolution.spriteHeight),
                    ),
                    name = decodeSprite(
                        appContext,
                        characterId,
                        loaded.characterType.name,
                        "destination-name",
                        BitmapData(evolution.nameSprite, evolution.nameWidth, evolution.nameHeight),
                    ),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SQLException) {
            databaseError = true
        }
    }

    val currentCharacter = character
    val currentOriginal = original
    val selected = options.firstOrNull { it.toCharaId == selectedDestinationId }
    val prepared = if (currentOriginal != null && currentCharacter != null && selected != null) {
        EvolutionPlanner.plan(
            current = currentOriginal,
            deviceType = currentCharacter.characterType,
            evolution = selected,
            sharedAdventureStage = sharedStage,
            applying = true,
        )
    } else {
        null
    }
    val blocked = prepared?.lines?.any { it.state == RequirementState.UNAVAILABLE } == true
    val canConfirm = prepared != null && !blocked && !saveInProgress

    Scaffold(
        topBar = {
            TopBanner(
                text = stringResource(R.string.direct_evolve_title),
                onBackClick = {
                    if (saveInProgress) {
                        return@TopBanner
                    }
                    when {
                        selectedDestinationId != null -> selectedDestinationId = null
                        selectedCharacterId != null && characterId == null -> {
                            selectedCharacterId = null
                            character = null
                            options = emptyList()
                            saveError = null
                        }
                        else -> navController.popBackStack()
                    }
                },
            )
        },
        bottomBar = {
            if (selectedCharacterId != null) {
                Button(
                    onClick = {
                        val characterId = currentCharacter?.id ?: return@Button
                        val destinationId = selected?.toCharaId ?: return@Button
                        saveError = null
                        saveInProgress = true
                        scope.launch {
                            try {
                                when (repository.evolveToSpecies(characterId, destinationId)) {
                                    DirectEvolutionResult.Saved -> {
                                        if (!navController.popBackStack()) {
                                            navController.navigate(NavigationItems.Home.route) {
                                                popUpTo(0) { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        }
                                    }
                                    DirectEvolutionResult.MissingCharacter -> saveError = "missing"
                                    DirectEvolutionResult.Rejected -> saveError = "rejected"
                                    DirectEvolutionResult.MissingSidecar -> saveError = "sidecar"
                                    DirectEvolutionResult.AmbiguousSpecies -> saveError = "ambiguous"
                                    DirectEvolutionResult.Blocked -> saveError = "blocked"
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
                databaseError -> Text(
                    stringResource(R.string.editor_database_error),
                    color = MaterialTheme.colorScheme.error,
                )
                selectedCharacterId == null -> {
                    Text(stringResource(R.string.direct_evolve_pick))
                    if (roster.isEmpty()) {
                        Text(stringResource(R.string.direct_evolve_empty))
                    }
                    roster.forEach { owned ->
                        SpeciesCard(
                            pictures = rosterPictures[owned.id],
                            idleWidth = owned.spriteWidth,
                            idleHeight = owned.spriteHeight,
                            nameWidth = owned.nameSpriteWidth,
                            nameHeight = owned.nameSpriteHeight,
                            stage = owned.stage,
                            attribute = owned.attribute.name,
                            selected = false,
                            onClick = {
                                selectedCharacterId = owned.id
                                selectedDestinationId = null
                                saveError = null
                            },
                        )
                    }
                }
                currentCharacter != null && card != null -> {
                    Text(stringResource(R.string.evolution_current))
                    SpeciesCard(
                        pictures = rosterPictures[currentCharacter.id],
                        idleWidth = currentCharacter.spriteWidth,
                        idleHeight = currentCharacter.spriteHeight,
                        nameWidth = currentCharacter.nameSpriteWidth,
                        nameHeight = currentCharacter.nameSpriteHeight,
                        stage = currentCharacter.stage,
                        attribute = currentCharacter.attribute.name,
                        selected = false,
                        onClick = {},
                    )
                    Text(
                        stringResource(
                            R.string.evolution_card_line,
                            card!!.cardName,
                            if (card!!.bemCard) "BEM" else "DIM",
                        )
                    )
                    if (deviceMismatchesCard(currentCharacter.characterType, card!!.bemCard)) {
                        Text(stringResource(R.string.evolution_device_mismatch))
                    }
                    if (options.isEmpty()) {
                        Text(stringResource(R.string.direct_evolve_no_paths))
                    }
                    options.forEach { evolution ->
                        val isSelected = evolution.toCharaId == selectedDestinationId
                        SpeciesCard(
                            pictures = optionPictures[evolution.toCharaId],
                            idleWidth = evolution.spriteWidth,
                            idleHeight = evolution.spriteHeight,
                            nameWidth = evolution.nameWidth,
                            nameHeight = evolution.nameHeight,
                            stage = evolution.stage,
                            attribute = evolution.attribute.name,
                            selected = isSelected,
                            onClick = {
                                if (!saveInProgress) {
                                    selectedDestinationId = evolution.toCharaId
                                    saveError = null
                                }
                            },
                        )
                    }
                    if (prepared != null) {
                        Text(stringResource(R.string.direct_evolve_summary))
                        Text(
                            stringResource(
                                R.string.evolution_timer_result,
                                EvolutionPlanner.preparedCountdownMinutes(currentCharacter.characterType),
                            )
                        )
                        prepared.lines.filter { it.state == RequirementState.PREPARED }.forEach { line ->
                            val target = line.target ?: return@forEach
                            Text(
                                stringResource(
                                    R.string.evolution_diff,
                                    requirementName(line.kind, currentCharacter.characterType),
                                    line.current,
                                    target,
                                )
                            )
                        }
                        Text(stringResource(R.string.direct_evolve_adventure))
                        if (blocked) {
                            Text(
                                stringResource(R.string.direct_evolve_blocked),
                                color = MaterialTheme.colorScheme.error,
                            )
                            prepared.lines.filter { it.state == RequirementState.UNAVAILABLE }.forEach { line ->
                                Text(
                                    requirementName(line.kind, currentCharacter.characterType) +
                                        ". " + stringResource(R.string.evolution_state_unavailable),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    if (saveError == "missing") {
                        Text(stringResource(R.string.editor_missing_character), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "rejected") {
                        Text(stringResource(R.string.direct_evolve_rejected), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "sidecar") {
                        Text(stringResource(R.string.direct_evolve_sidecar), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "ambiguous") {
                        Text(stringResource(R.string.direct_evolve_ambiguous), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "blocked") {
                        Text(stringResource(R.string.direct_evolve_blocked), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "database") {
                        Text(stringResource(R.string.editor_database_error), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeciesCard(
    pictures: EvolutionPictures?,
    idleWidth: Int,
    idleHeight: Int,
    nameWidth: Int,
    nameHeight: Int,
    stage: Int,
    attribute: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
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
            SpriteImage(pictures?.idle, idleWidth, idleHeight)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SpriteImage(pictures?.name, nameWidth, nameHeight)
                Text(stringResource(R.string.evolution_destination_stage, stage))
                Text(attribute)
                if (selected) {
                    Text(stringResource(R.string.evolution_selected))
                }
            }
        }
    }
}

@Composable
private fun requirementName(kind: RequirementKind, deviceType: DeviceType): String {
    return when (kind) {
        RequirementKind.VITALS -> stringResource(R.string.editor_vital_points)
        RequirementKind.TROPHIES -> when (deviceType) {
            DeviceType.BEDevice -> stringResource(R.string.editor_training_pp)
            DeviceType.VBDevice -> stringResource(R.string.editor_phase_trophies)
            DeviceType.VitalWear -> stringResource(R.string.editor_vitalwear_trophies)
        }
        RequirementKind.BATTLES -> stringResource(R.string.evolution_battles)
        RequirementKind.WIN_RATE -> stringResource(R.string.editor_win_percent)
        RequirementKind.COUNTDOWN -> stringResource(R.string.evolution_countdown)
        RequirementKind.ADVENTURE -> stringResource(R.string.evolution_adventure)
    }
}

private fun picturesFor(
    context: android.content.Context,
    characterId: Long,
    deviceType: String,
    character: CharacterDtos.CharacterWithSprites,
): EvolutionPictures {
    return EvolutionPictures(
        idle = decodeSprite(
            context,
            characterId,
            deviceType,
            "roster-idle",
            BitmapData(character.spriteIdle, character.spriteWidth, character.spriteHeight),
        ),
        name = decodeSprite(
            context,
            characterId,
            deviceType,
            "roster-name",
            BitmapData(character.nameSprite, character.nameSpriteWidth, character.nameSpriteHeight),
        ),
    )
}

private fun deviceMismatchesCard(deviceType: DeviceType, bemCard: Boolean): Boolean {
    return (deviceType == DeviceType.BEDevice) != bemCard
}
