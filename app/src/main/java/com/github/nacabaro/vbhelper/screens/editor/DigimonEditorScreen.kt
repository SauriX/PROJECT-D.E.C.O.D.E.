package com.github.nacabaro.vbhelper.screens.editor

import android.database.SQLException
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.github.nacabaro.vbhelper.R
import com.github.nacabaro.vbhelper.components.TopBanner
import com.github.nacabaro.vbhelper.diagnostics.CrashDebugLog
import com.github.nacabaro.vbhelper.di.VBHelper
import com.github.nacabaro.vbhelper.dtos.CharacterDtos
import com.github.nacabaro.vbhelper.navigation.NavigationItems
import com.github.nacabaro.vbhelper.source.StorageRepository
import com.github.nacabaro.vbhelper.utils.BitmapData
import com.github.nacabaro.vbhelper.utils.DeviceType
import com.github.nacabaro.vbhelper.utils.getBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class EvolutionPictures(
    val idle: ImageBitmap?,
    val name: ImageBitmap?,
)

@Composable
fun DigimonEditorUnavailable(
    navController: NavController,
    detail: String,
) {
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(detail) {
        CrashDebugLog.operation(
            context = appContext,
            event = "Operation failed",
            phase = "opening",
            characterId = null,
            deviceType = null,
            detail = detail,
        )
    }
    Scaffold(
        topBar = {
            TopBanner(
                text = stringResource(R.string.evolution_title),
                onBackClick = { navController.popBackStack() },
            )
        },
    ) { padding ->
        Text(
            text = stringResource(R.string.editor_invalid_reference),
            modifier = Modifier.padding(padding).padding(16.dp),
        )
    }
}

@Composable
fun DigimonEditorScreen(
    navController: NavController,
    characterId: Long,
    consumeEvoOnSave: Boolean = false,
) {
    val appContext = LocalContext.current.applicationContext
    val application = appContext as VBHelper
    val repository = StorageRepository(application.container.db)
    val scope = rememberCoroutineScope()

    var character by remember { mutableStateOf<CharacterDtos.CharacterWithSprites?>(null) }
    var card by remember { mutableStateOf<CharacterDtos.CharacterCardContext?>(null) }
    var evolutions by remember { mutableStateOf<List<CharacterDtos.OutgoingEvolution>>(emptyList()) }
    var pictures by remember { mutableStateOf<Map<Long, EvolutionPictures>>(emptyMap()) }
    var sharedStage by remember { mutableStateOf<Int?>(null) }
    var original by remember { mutableStateOf<DigimonProgressDraft?>(null) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var proposal by remember { mutableStateOf<PreparedEvolution?>(null) }
    var missing by remember { mutableStateOf(false) }
    var databaseError by remember { mutableStateOf(false) }
    var savedMessage by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveInProgress by remember { mutableStateOf(false) }

    LaunchedEffect(characterId) {
        CrashDebugLog.operation(
            context = appContext,
            event = "Character lookup started",
            phase = "opening",
            characterId = characterId,
            deviceType = null,
        )
        try {
            val loaded = repository.getSingleCharacterOrNull(characterId)
            val cardContext = repository.getCharacterCardContext(characterId)
            if (loaded == null || cardContext == null) {
                CrashDebugLog.operation(
                    context = appContext,
                    event = "Operation failed",
                    phase = "opening",
                    characterId = characterId,
                    deviceType = loaded?.characterType?.name,
                    detail = "Character or imported card was missing",
                )
                missing = true
                return@LaunchedEffect
            }
            val deviceType = loaded.characterType.name
            CrashDebugLog.operation(
                context = appContext,
                event = "Character lookup completed",
                phase = "opening",
                characterId = characterId,
                deviceType = deviceType,
                detail = "speciesId=${cardContext.speciesId} cardId=${cardContext.cardId} bem=${cardContext.bemCard}",
            )
            val vbTrophies = repository.getVbTotalTrophies(characterId)
            val beSidecar = repository.getBeSidecarOrNull(characterId)
            val stage = repository.getSharedAdventureStage(cardContext.cardId)
            val paths = repository.getOutgoingEvolutions(cardContext.speciesId)
                .filter { EvolutionPlanner.matchesCard(it, cardContext) }
            CrashDebugLog.operation(
                context = appContext,
                event = "Device-specific data loaded",
                phase = "opening",
                characterId = characterId,
                deviceType = deviceType,
                detail = "vbSidecar=${vbTrophies != null} beSidecar=${beSidecar != null} paths=${paths.size}",
            )
            character = loaded
            card = cardContext
            evolutions = paths
            sharedStage = stage
            original = loaded.toDraft(
                totalTrophies = if (loaded.characterType == DeviceType.VBDevice) vbTrophies else null,
            )
            pictures = paths.associate { evolution ->
                evolution.evolutionId to EvolutionPictures(
                    idle = decodeSprite(appContext, characterId, deviceType, "destination-idle", BitmapData(evolution.spriteIdle, evolution.spriteWidth, evolution.spriteHeight)),
                    name = decodeSprite(appContext, characterId, deviceType, "destination-name", BitmapData(evolution.nameSprite, evolution.nameWidth, evolution.nameHeight)),
                )
            }
            if (paths.size == 1) {
                selectedId = paths.first().evolutionId
            }
            CrashDebugLog.operation(
                context = appContext,
                event = "Editor state initialized",
                phase = "opening",
                characterId = characterId,
                deviceType = deviceType,
                detail = "evolutions=${paths.size}",
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SQLException) {
            CrashDebugLog.failure(
                context = appContext,
                event = "Operation failed",
                phase = "opening",
                characterId = characterId,
                deviceType = character?.characterType?.name,
                throwable = error,
            )
            databaseError = true
        } catch (error: Throwable) {
            CrashDebugLog.failure(
                context = appContext,
                event = "Operation failed",
                phase = "opening",
                characterId = characterId,
                deviceType = character?.characterType?.name,
                throwable = error,
            )
            throw error
        }
    }

    val currentCharacter = character
    val currentCard = card
    val currentOriginal = original
    val selected = evolutions.firstOrNull { it.evolutionId == selectedId }
    val preview = if (currentOriginal != null && currentCharacter != null && selected != null) {
        EvolutionPlanner.plan(
            current = currentOriginal,
            deviceType = currentCharacter.characterType,
            evolution = selected,
            sharedAdventureStage = sharedStage,
            applying = false,
        )
    } else {
        null
    }
    val pendingProposal = proposal
    val proposalIssues = if (pendingProposal != null && currentCharacter != null) {
        DigimonProgressRules.validate(pendingProposal.draft, currentCharacter.characterType)
    } else {
        emptyList()
    }
    val canSave = pendingProposal != null &&
        currentOriginal != null &&
        pendingProposal.draft != currentOriginal &&
        proposalIssues.isEmpty() &&
        !saveInProgress

    Scaffold(
        topBar = {
            TopBanner(
                text = stringResource(R.string.evolution_title),
                onBackClick = { navController.popBackStack() },
            )
        },
        bottomBar = {
            if (currentCharacter != null && currentOriginal != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { navController.popBackStack() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.editor_cancel))
                        }
                        Button(
                            onClick = {
                                val evolution = selected ?: return@Button
                                val prepared = EvolutionPlanner.plan(
                                    current = currentOriginal,
                                    deviceType = currentCharacter.characterType,
                                    evolution = evolution,
                                    sharedAdventureStage = sharedStage,
                                    applying = true,
                                )
                                proposal = prepared
                                savedMessage = false
                                saveError = null
                                CrashDebugLog.operation(
                                    context = appContext,
                                    event = "Prepare Evolution",
                                    phase = "editing",
                                    characterId = characterId,
                                    deviceType = currentCharacter.characterType.name,
                                    detail = "destination=${evolution.toCharaId} ${prepared.draft.describe()}",
                                )
                            },
                            enabled = selected != null,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.evolution_prepare))
                        }
                    }
                    Button(
                        onClick = {
                            val prepared = proposal ?: return@Button
                            val deviceType = currentCharacter.characterType
                            if (DigimonProgressRules.validate(prepared.draft, deviceType).isNotEmpty()) {
                                saveError = "rejected"
                                return@Button
                            }
                            CrashDebugLog.operation(
                                context = appContext,
                                event = "Save requested",
                                phase = "saving",
                                characterId = characterId,
                                deviceType = deviceType.name,
                                detail = prepared.draft.describe(),
                            )
                            saveInProgress = true
                            scope.launch {
                                var saveFailed = false
                                try {
                                    val saved: suspend () -> Boolean = {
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
                                                discoveredSpeciesId = selected?.toCharaId,
                                            )
                                        ) {
                                            EditorSaveResult.Saved -> {
                                                original = prepared.draft
                                                proposal = null
                                                savedMessage = true
                                                saveError = null
                                                CrashDebugLog.operation(
                                                    context = appContext,
                                                    event = "Save completed",
                                                    phase = "saving",
                                                    characterId = characterId,
                                                    deviceType = deviceType.name,
                                                    detail = prepared.draft.describe(),
                                                )
                                                true
                                            }
                                            EditorSaveResult.MissingCharacter -> {
                                                saveFailed = true
                                                saveError = "missing"
                                                CrashDebugLog.operation(
                                                    context = appContext,
                                                    event = "Operation failed",
                                                    phase = "saving",
                                                    characterId = characterId,
                                                    deviceType = deviceType.name,
                                                    detail = "Character row was missing. Nothing was written.",
                                                )
                                                false
                                            }
                                            EditorSaveResult.Rejected -> {
                                                saveFailed = true
                                                saveError = "rejected"
                                                CrashDebugLog.operation(
                                                    context = appContext,
                                                    event = "Operation failed",
                                                    phase = "saving",
                                                    characterId = characterId,
                                                    deviceType = deviceType.name,
                                                    detail = "Repository rejected the values. Nothing was written.",
                                                )
                                                false
                                            }
                                        }
                                    }
                                    val completed = if (consumeEvoOnSave) {
                                        application.container.customItemInventory.runCharged(saved)
                                    } else {
                                        saved()
                                    }
                                    if (consumeEvoOnSave && !completed && !saveFailed) {
                                        saveError = "no_item"
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: SQLException) {
                                    saveError = "database"
                                    CrashDebugLog.failure(
                                        context = appContext,
                                        event = "Operation failed",
                                        phase = "saving",
                                        characterId = characterId,
                                        deviceType = deviceType.name,
                                        throwable = error,
                                    )
                                } catch (error: Throwable) {
                                    CrashDebugLog.failure(
                                        context = appContext,
                                        event = "Operation failed",
                                        phase = "saving",
                                        characterId = characterId,
                                        deviceType = deviceType.name,
                                        throwable = error,
                                    )
                                    throw error
                                } finally {
                                    saveInProgress = false
                                }
                            }
                        },
                        enabled = canSave,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.evolution_save))
                    }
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
                missing -> Text(stringResource(R.string.editor_missing_character))
                databaseError -> Text(stringResource(R.string.editor_database_error))
                currentCharacter != null && currentCard != null && currentOriginal != null -> {
                    Text(stringResource(R.string.evolution_species_unchanged))
                    Text(stringResource(R.string.editor_character_id) + ": " + currentCharacter.id)
                    Text(stringResource(R.string.evolution_species_id) + ": " + currentCharacter.charId)
                    Text(stringResource(R.string.editor_device_type) + ": " + deviceLabel(currentCharacter.characterType))
                    Text(
                        stringResource(
                            R.string.evolution_card_line,
                            currentCard.cardName,
                            if (currentCard.bemCard) "BEM" else "DIM",
                        )
                    )
                    Text(stringResource(R.string.editor_stage) + ": " + currentCharacter.stage)
                    Text(stringResource(R.string.editor_attribute) + ": " + currentCharacter.attribute.name)
                    if (deviceMismatchesCard(currentCharacter.characterType, currentCard.bemCard)) {
                        Text(stringResource(R.string.evolution_device_mismatch))
                    }
                    if (evolutions.isEmpty()) {
                        Text(stringResource(R.string.evolution_empty))
                    } else {
                        Text(stringResource(R.string.evolution_select_prompt))
                        evolutions.forEach { evolution ->
                            EvolutionChoice(
                                evolution = evolution,
                                pictures = pictures[evolution.evolutionId],
                                selected = evolution.evolutionId == selectedId,
                                onSelect = {
                                    if (selectedId != evolution.evolutionId) {
                                        selectedId = evolution.evolutionId
                                        proposal = null
                                        savedMessage = false
                                    }
                                },
                            )
                        }
                    }
                    if (selected != null && preview != null) {
                        Text(stringResource(R.string.evolution_requirements))
                        Text(
                            stringResource(
                                R.string.evolution_card_timer,
                                selected.changeTimerHours,
                            )
                        )
                        Text(
                            stringResource(
                                R.string.evolution_countdown_override,
                                EvolutionPlanner.preparedCountdownMinutes(currentCharacter.characterType),
                                countdownDeviceLabel(currentCharacter.characterType),
                            )
                        )
                        preview.lines
                            .filter { it.kind != RequirementKind.ADVENTURE }
                            .forEach { line ->
                                RequirementText(line, currentCharacter.characterType)
                            }
                        Text(
                            stringResource(
                                R.string.evolution_adventure_external,
                                selected.requiredAdventureLevelCompleted,
                                selected.requiredAdventureLevelCompleted + 1,
                                sharedStage?.toString() ?: stringResource(R.string.evolution_adventure_missing),
                            )
                        )
                        if (sharedStage == null) {
                            Text(stringResource(R.string.evolution_adventure_missing))
                        }
                    }
                    if (pendingProposal != null) {
                        Text(stringResource(R.string.evolution_confirm))
                        ProgressDiff(currentOriginal, pendingProposal.draft, currentCharacter.characterType)
                        if (pendingProposal.draft == currentOriginal) {
                            Text(stringResource(R.string.evolution_no_changes))
                        }
                        proposalIssues.forEach { issue ->
                            Text(
                                text = issueMessage(issue),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (savedMessage && proposal == null) {
                        Text(stringResource(R.string.evolution_saved_prepared))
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
                    Text(stringResource(R.string.editor_send_requires_save))
                    OutlinedButton(
                        onClick = {
                            navController.navigate(
                                NavigationItems.Scan.route.replace("{characterId}", characterId.toString())
                            )
                        },
                        enabled = proposal == null && saveError == null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.editor_send_to_watch))
                    }
                }
            }
        }
    }
}

@Composable
private fun EvolutionChoice(
    evolution: CharacterDtos.OutgoingEvolution,
    pictures: EvolutionPictures?,
    selected: Boolean,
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
            SpriteImage(pictures?.name, evolution.nameWidth, evolution.nameHeight)
            Column {
                Text(stringResource(R.string.evolution_destination_stage, evolution.stage))
                Text(evolution.attribute.name)
                if (selected) {
                    Text(stringResource(R.string.evolution_selected))
                }
            }
        }
    }
}

@Composable
internal fun SpriteImage(bitmap: ImageBitmap?, width: Int, height: Int) {
    if (bitmap == null || width <= 0 || height <= 0) {
        return
    }
    val density = LocalContext.current.resources.displayMetrics.density
    Image(
        bitmap = bitmap,
        contentDescription = stringResource(R.string.storage_character_image_description),
        filterQuality = FilterQuality.None,
        modifier = Modifier.size((width * 3 / density).dp),
    )
}

@Composable
private fun RequirementText(line: RequirementLine, deviceType: DeviceType) {
    val label = requirementLabel(line.kind, deviceType)
    val state = when (line.state) {
        RequirementState.SATISFIED -> stringResource(R.string.evolution_state_satisfied)
        RequirementState.UNMET -> stringResource(R.string.evolution_state_unmet, line.target ?: line.current)
        RequirementState.PREPARED -> stringResource(R.string.evolution_state_prepared, line.target ?: line.current)
        RequirementState.UNAVAILABLE -> stringResource(R.string.evolution_state_unavailable)
        RequirementState.EXTERNAL -> stringResource(R.string.evolution_state_external)
    }
    if (line.kind == RequirementKind.ADVENTURE) {
        Text(stringResource(R.string.evolution_state_external))
        return
    }
    Text(stringResource(R.string.evolution_requirement_line, label, line.required, line.current.toString(), state))
}

@Composable
private fun ProgressDiff(
    before: DigimonProgressDraft,
    after: DigimonProgressDraft,
    deviceType: DeviceType,
) {
    DiffLine(stringResource(R.string.editor_vital_points), before.vitalPoints, after.vitalPoints)
    DiffLine(trophyLabel(deviceType), before.trophies, after.trophies)
    if (before.totalTrophies != null || after.totalTrophies != null) {
        DiffLine(
            stringResource(R.string.editor_accumulated_trophies),
            before.totalTrophies ?: 0,
            after.totalTrophies ?: 0,
        )
    }
    DiffLine(stringResource(R.string.editor_phase_wins), before.phaseWins, after.phaseWins)
    DiffLine(stringResource(R.string.editor_phase_losses), before.phaseLosses, after.phaseLosses)
    DiffLine(stringResource(R.string.editor_total_wins), before.totalWins, after.totalWins)
    DiffLine(stringResource(R.string.editor_total_losses), before.totalLosses, after.totalLosses)
    DiffLine(stringResource(R.string.editor_win_percent), before.phaseWinPercent(), after.phaseWinPercent())
    DiffLine(stringResource(R.string.evolution_countdown_minutes), before.countdownTotalMinutes, after.countdownTotalMinutes)
}

@Composable
private fun DiffLine(label: String, before: Int, after: Int) {
    Text(stringResource(R.string.evolution_diff, label, before, after))
}

@Composable
private fun requirementLabel(kind: RequirementKind, deviceType: DeviceType): String {
    return when (kind) {
        RequirementKind.VITALS -> stringResource(R.string.editor_vital_points)
        RequirementKind.TROPHIES -> trophyLabel(deviceType)
        RequirementKind.BATTLES -> stringResource(R.string.evolution_battles)
        RequirementKind.WIN_RATE -> stringResource(R.string.editor_win_percent)
        RequirementKind.COUNTDOWN -> stringResource(R.string.evolution_countdown)
        RequirementKind.ADVENTURE -> stringResource(R.string.evolution_adventure)
    }
}

@Composable
private fun trophyLabel(deviceType: DeviceType): String {
    return when (deviceType) {
        DeviceType.BEDevice -> stringResource(R.string.editor_training_pp)
        DeviceType.VBDevice -> stringResource(R.string.editor_phase_trophies)
        DeviceType.VitalWear -> stringResource(R.string.editor_vitalwear_trophies)
    }
}

@Composable
private fun deviceLabel(deviceType: DeviceType): String {
    return when (deviceType) {
        DeviceType.VBDevice -> "Vital Bracelet"
        DeviceType.BEDevice -> "Vital Bracelet BE"
        DeviceType.VitalWear -> "Vital Wear"
    }
}

@Composable
private fun countdownDeviceLabel(deviceType: DeviceType): String {
    return when (deviceType) {
        DeviceType.BEDevice -> stringResource(R.string.evolution_countdown_be)
        DeviceType.VBDevice -> stringResource(R.string.evolution_countdown_vb)
        DeviceType.VitalWear -> stringResource(R.string.evolution_countdown_vb)
    }
}

private fun deviceMismatchesCard(deviceType: DeviceType, bemCard: Boolean): Boolean {
    val storedAsBe = deviceType == DeviceType.BEDevice
    return storedAsBe != bemCard
}

@Composable
private fun issueMessage(issue: DigimonEditIssue): String {
    return when (issue) {
        DigimonEditIssue.VITALS_RANGE -> stringResource(R.string.editor_issue_ushort, stringResource(R.string.editor_vital_points))
        DigimonEditIssue.TROPHIES_RANGE -> stringResource(R.string.editor_issue_ushort, stringResource(R.string.editor_phase_trophies))
        DigimonEditIssue.TOTAL_TROPHIES_RANGE -> stringResource(R.string.editor_issue_ushort, stringResource(R.string.editor_accumulated_trophies))
        DigimonEditIssue.PHASE_WINS_RANGE -> stringResource(R.string.editor_issue_ushort, stringResource(R.string.editor_phase_wins))
        DigimonEditIssue.PHASE_LOSSES_RANGE -> stringResource(R.string.editor_issue_ushort, stringResource(R.string.editor_phase_losses))
        DigimonEditIssue.TOTAL_WINS_RANGE -> stringResource(R.string.editor_issue_ushort, stringResource(R.string.editor_total_wins))
        DigimonEditIssue.TOTAL_LOSSES_RANGE -> stringResource(R.string.editor_issue_ushort, stringResource(R.string.editor_total_losses))
        DigimonEditIssue.PHASE_WINS_ABOVE_TOTAL -> stringResource(R.string.editor_issue_phase_wins)
        DigimonEditIssue.PHASE_LOSSES_ABOVE_TOTAL -> stringResource(R.string.editor_issue_phase_losses)
        DigimonEditIssue.COUNTDOWN_MINUTES_PART -> stringResource(R.string.editor_issue_minutes)
        DigimonEditIssue.COUNTDOWN_RANGE -> stringResource(R.string.editor_issue_countdown_range)
        DigimonEditIssue.COUNTDOWN_MINIMUM -> stringResource(R.string.editor_issue_countdown_vb)
    }
}

internal fun decodeSprite(
    context: android.content.Context,
    characterId: Long,
    deviceType: String,
    label: String,
    data: BitmapData,
): ImageBitmap? {
    if (data.width <= 0 || data.height <= 0) {
        return null
    }
    return try {
        val decoded = data.getBitmap()
        val drawable = if (decoded.config == Bitmap.Config.HARDWARE) {
            decoded.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            decoded
        } ?: return null
        drawable.asImageBitmap()
    } catch (error: IllegalArgumentException) {
        logSprite(context, characterId, deviceType, label, data, error)
        null
    } catch (error: IndexOutOfBoundsException) {
        logSprite(context, characterId, deviceType, label, data, error)
        null
    } catch (error: IllegalStateException) {
        logSprite(context, characterId, deviceType, label, data, error)
        null
    }
}

private fun logSprite(
    context: android.content.Context,
    characterId: Long,
    deviceType: String,
    label: String,
    data: BitmapData,
    error: Throwable,
) {
    CrashDebugLog.failure(
        context = context,
        event = "Operation failed",
        phase = "opening",
        characterId = characterId,
        deviceType = deviceType,
        throwable = IllegalStateException(
            "Sprite $label could not be drawn. Size ${data.width}x${data.height}, bytes ${data.bitmap.size}.",
            error,
        ),
    )
}

private fun DigimonProgressDraft.describe(): String {
    return "vitals=$vitalPoints trophies=$trophies totalTrophies=$totalTrophies " +
        "phaseWins=$phaseWins phaseLosses=$phaseLosses totalWins=$totalWins totalLosses=$totalLosses " +
        "countdownMinutes=$countdownTotalMinutes"
}

internal fun CharacterDtos.CharacterWithSprites.toDraft(totalTrophies: Int?): DigimonProgressDraft {
    val minutes = transformationCountdown.coerceAtLeast(0)
    return DigimonProgressDraft(
        vitalPoints = vitalPoints,
        trophies = trophies,
        totalTrophies = totalTrophies,
        phaseWins = currentPhaseBattlesWon,
        phaseLosses = currentPhaseBattlesLost,
        totalWins = totalBattlesWon,
        totalLosses = totalBattlesLost,
        countdownHours = minutes / 60,
        countdownMinutesPart = minutes % 60,
    )
}
