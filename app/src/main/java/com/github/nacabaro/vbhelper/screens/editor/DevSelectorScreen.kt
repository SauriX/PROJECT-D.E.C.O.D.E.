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
import com.github.nacabaro.vbhelper.source.DeEvolutionResult
import com.github.nacabaro.vbhelper.source.StorageRepository
import com.github.nacabaro.vbhelper.utils.BitmapData
import com.github.nacabaro.vbhelper.utils.DeviceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun DevSelectorScreen(
    navController: NavController,
    characterId: Long? = null,
) {
    val appContext = LocalContext.current.applicationContext
    val application = appContext as VBHelper
    val repository = StorageRepository(application.container.db)
    val scope = rememberCoroutineScope()

    var character by remember { mutableStateOf<CharacterDtos.CharacterWithSprites?>(null) }
    var cardName by remember { mutableStateOf<String?>(null) }
    var bemCard by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<List<CharacterDtos.OutgoingEvolution>>(emptyList()) }
    var pictures by remember { mutableStateOf<Map<Long, EvolutionPictures>>(emptyMap()) }
    var currentPictures by remember { mutableStateOf<EvolutionPictures?>(null) }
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
            val cardContext = active?.let { repository.getCharacterCardContext(it.id) }
            if (active == null || cardContext == null) {
                missingActive = true
                return@LaunchedEffect
            }
            val paths = repository.getPreviousEvolutions(cardContext.speciesId)
            val deviceType = active.characterType.name
            character = active
            cardName = cardContext.cardName
            bemCard = cardContext.bemCard
            options = paths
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
                evolution.fromCharaId to EvolutionPictures(
                    idle = decodeSprite(
                        appContext,
                        active.id,
                        deviceType,
                        "previous-idle",
                        BitmapData(evolution.spriteIdle, evolution.spriteWidth, evolution.spriteHeight),
                    ),
                    name = decodeSprite(
                        appContext,
                        active.id,
                        deviceType,
                        "previous-name",
                        BitmapData(evolution.nameSprite, evolution.nameWidth, evolution.nameHeight),
                    ),
                )
            }
            if (paths.size == 1) {
                selectedId = paths.first().fromCharaId
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SQLException) {
            databaseError = true
        }
    }

    val currentCharacter = character
    val selected = options.firstOrNull { it.fromCharaId == selectedId }
    val canConfirm = selected != null && currentCharacter != null && !saveInProgress

    Scaffold(
        topBar = {
            TopBanner(
                text = stringResource(R.string.dev_title),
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
                    val characterId = currentCharacter?.id ?: return@Button
                    saveError = null
                    saveInProgress = true
                    scope.launch {
                        try {
                            when (repository.revertToPreviousSpecies(characterId, evolution.fromCharaId)) {
                                DeEvolutionResult.Saved -> {
                                    navController.navigate(NavigationItems.Home.route) {
                                        popUpTo(0) { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                                DeEvolutionResult.MissingCharacter -> saveError = "missing"
                                DeEvolutionResult.Rejected -> saveError = "rejected"
                                DeEvolutionResult.MissingSidecar -> saveError = "sidecar"
                                DeEvolutionResult.AmbiguousSpecies -> saveError = "ambiguous"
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
                currentCharacter != null -> {
                    Text(stringResource(R.string.evolution_current))
                    SpeciesRow(
                        pictures = currentPictures,
                        idleWidth = currentCharacter.spriteWidth,
                        idleHeight = currentCharacter.spriteHeight,
                        nameWidth = currentCharacter.nameSpriteWidth,
                        nameHeight = currentCharacter.nameSpriteHeight,
                        stage = currentCharacter.stage,
                        attribute = currentCharacter.attribute.name,
                        selected = false,
                        onSelect = {},
                    )
                    Text(
                        stringResource(
                            R.string.evolution_card_line,
                            cardName.orEmpty(),
                            if (bemCard) "BEM" else "DIM",
                        )
                    )
                    if (options.isEmpty()) {
                        Text(stringResource(R.string.dev_none))
                    } else {
                        options.forEach { evolution ->
                            val isSelected = evolution.fromCharaId == selectedId
                            SpeciesRow(
                                pictures = pictures[evolution.fromCharaId],
                                idleWidth = evolution.spriteWidth,
                                idleHeight = evolution.spriteHeight,
                                nameWidth = evolution.nameWidth,
                                nameHeight = evolution.nameHeight,
                                stage = evolution.stage,
                                attribute = evolution.attribute.name,
                                selected = isSelected,
                                onSelect = {
                                    if (!saveInProgress) {
                                        selectedId = evolution.fromCharaId
                                        saveError = null
                                    }
                                },
                            )
                        }
                    }
                    if (selected != null) {
                        Text(
                            stringResource(
                                if (currentCharacter.characterType == DeviceType.VBDevice) {
                                    R.string.dev_changes_vb
                                } else {
                                    R.string.dev_changes_be
                                }
                            )
                        )
                    }
                    if (saveError == "missing") {
                        Text(stringResource(R.string.editor_missing_character), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "rejected") {
                        Text(stringResource(R.string.dev_rejected), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "sidecar") {
                        Text(stringResource(R.string.dev_missing_sidecar), color = MaterialTheme.colorScheme.error)
                    }
                    if (saveError == "ambiguous") {
                        Text(stringResource(R.string.dev_ambiguous), color = MaterialTheme.colorScheme.error)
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
private fun SpeciesRow(
    pictures: EvolutionPictures?,
    idleWidth: Int,
    idleHeight: Int,
    nameWidth: Int,
    nameHeight: Int,
    stage: Int,
    attribute: String,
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
