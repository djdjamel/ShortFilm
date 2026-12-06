package com.shortfilm.feature.templates

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.audio.rememberAssetAudioController
import com.shortfilm.core.designsystem.component.CameraMovementGuideCanvas
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.component.CinemaProBadge
import com.shortfilm.core.designsystem.component.DifficultyBadge
import com.shortfilm.core.designsystem.component.PremiumUpgradeDialog
import com.shortfilm.core.designsystem.component.RenderProfileSelector
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaSurfaceElevated
import com.shortfilm.core.designsystem.theme.CinemaSurfaceVariant
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.core.designsystem.theme.parseHexColorOrDefault
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.PackSource
import com.shortfilm.domain.model.RenderProfileSpec
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplatePackInfo
import com.shortfilm.domain.model.TemplatePackSyncState
import com.shortfilm.domain.model.TemplateScene
import com.shortfilm.domain.model.TemplateShot

@Composable
fun TemplatesCatalogRoute(
    onOpenTemplate: (String) -> Unit,
    viewModel: TemplatesCatalogViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TemplatesCatalogScreen(
        state = state,
        onSelectCategory = viewModel::selectCategory,
        onSelectProfile = viewModel::selectPreviewProfile,
        onOpenTemplate = onOpenTemplate,
        onDownloadPack = viewModel::requestDownloadPack
    )
    PremiumUpgradeDialog(
        feature = state.lockedFeaturePrompt,
        onDismiss = viewModel::dismissUpgradePrompt,
        onUnlockPro = viewModel::activateProFromPrompt
    )
}

@Composable
fun TemplatesCatalogScreen(
    state: TemplatesCatalogUiState,
    onSelectCategory: (TemplateCategory?) -> Unit,
    onSelectProfile: (com.shortfilm.domain.model.RenderProfile) -> Unit,
    onOpenTemplate: (String) -> Unit,
    onDownloadPack: (TemplatePackInfo) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Bibliothèque de Templates",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "Chaque modèle définit une narration complète, les cadrages et la recette de montage.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            RenderProfileSelector(
                selectedProfile = state.previewProfile,
                onProfileSelected = onSelectProfile
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = state.selectedCategory == null,
                        onClick = { onSelectCategory(null) },
                        label = { Text("Tous") }
                    )
                }
                items(TemplateCategory.entries) { category ->
                    FilterChip(
                        selected = state.selectedCategory == category,
                        onClick = { onSelectCategory(category) },
                        label = { Text(category.labelFr) }
                    )
                }
            }
        }

        items(state.templates, key = { it.id }) { template ->
            CatalogTemplateCard(
                template = template,
                previewProfile = state.previewProfile,
                isProUnlocked = state.entitlement.isPro,
                onClick = { onOpenTemplate(template.id) }
            )
        }

        if (state.downloadablePacks.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Packs téléchargeables (WorkManager)",
                        style = MaterialTheme.typography.titleLarge
                    )
                    val syncStatus = when (val s = state.packSyncState) {
                        is TemplatePackSyncState.Downloading -> "Synchronisation en cours (${s.packId})..."
                        is TemplatePackSyncState.Completed -> "Dernier pack installé (${s.installedTemplatesCount} modèle)"
                        is TemplatePackSyncState.Failed -> "Erreur : ${s.message}"
                        TemplatePackSyncState.Idle -> "Installez des scénarios additionnels localement."
                    }
                    Text(
                        text = syncStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(state.downloadablePacks, key = { it.id }) { pack ->
                DownloadablePackCard(
                    pack = pack,
                    isProUser = state.entitlement.isPro,
                    onDownloadClick = { onDownloadPack(pack) }
                )
            }
        }
    }
}

@Composable
private fun DownloadablePackCard(
    pack: TemplatePackInfo,
    isProUser: Boolean,
    onDownloadClick: () -> Unit
) {
    val accent = parseHexColorOrDefault(pack.accentHex)
    Card(
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CinemaBadge(
                        text = "${pack.templateCount} template(s)",
                        containerColor = accent.copy(alpha = 0.2f),
                        contentColor = accent
                    )
                    CinemaBadge(
                        text = when (pack.source) {
                            PackSource.BundledAsset -> "Hors ligne"
                            is PackSource.RemoteHttps -> "HTTPS"
                        }
                    )
                    if (pack.isPremium) {
                        CinemaProBadge(label = if (isProUser) "PRO INCLUS" else "PRO")
                    }
                }
                Text(pack.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = pack.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onDownloadClick,
                enabled = !pack.isInstalled && !pack.isDownloading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (pack.isInstalled) CinemaSurfaceElevated else CinemaGold
                )
            ) {
                Text(
                    text = when {
                        pack.isInstalled -> "Installé"
                        pack.isDownloading -> "Sync..."
                        pack.isPremium && !isProUser -> "Pro"
                        else -> "Télécharger"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogTemplateCard(
    template: FilmTemplate,
    previewProfile: com.shortfilm.domain.model.RenderProfile,
    isProUnlocked: Boolean,
    onClick: () -> Unit
) {
    val accent = parseHexColorOrDefault(template.accentHex)
    val spec = template.profileSpec(previewProfile)
    val leadShot = template.allShots.firstOrNull()
    val thumbnail = rememberTemplateThumbnail(template.thumbnailUri)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = "Miniature ${template.name}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 112.dp, height = 72.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    )
                } else if (leadShot != null) {
                    CameraMovementGuideCanvas(
                        movement = leadShot.cameraMovement,
                        framingGuide = leadShot.framingGuide,
                        accentColor = accent,
                        showLabelOverlay = false,
                        modifier = Modifier.size(width = 96.dp, height = 96.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CinemaBadge(
                            text = template.category.labelFr,
                            containerColor = accent.copy(alpha = 0.2f),
                            contentColor = accent
                        )
                        DifficultyBadge(template.difficulty)
                        if (template.isPremium) {
                            CinemaProBadge(label = if (isProUnlocked) "PRO DÉBLOQUÉ" else "PRO")
                        }
                    }
                    Text(template.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = template.tagline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CinemaBadge("${spec.targetDurationSec}s · ${previewProfile.labelFr}")
                CinemaBadge(template.defaultAspectRatio.code)
                CinemaBadge("${template.scenes.size} scènes · ${template.totalShots} plans")
                CinemaBadge(spec.colorGrading.labelFr)
            }
        }
    }
}

@Composable
fun TemplateDetailRoute(
    onBack: () -> Unit,
    onProjectCreated: (String) -> Unit,
    viewModel: TemplateDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TemplateDetailScreen(
        state = state,
        onBack = onBack,
        onSelectProfile = viewModel::onSelectProfile,
        onSelectMode = viewModel::onSelectMode,
        onSelectRatio = viewModel::onSelectRatio,
        onStartPreparation = {
            viewModel.createProjectAndProceed(
                customTitle = null,
                onProjectCreated = onProjectCreated
            )
        }
    )
    PremiumUpgradeDialog(
        feature = state.lockedFeaturePrompt,
        onDismiss = viewModel::dismissUpgradePrompt,
        onUnlockPro = viewModel::activateProFromPrompt
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplateDetailScreen(
    state: TemplateDetailUiState,
    onBack: () -> Unit,
    onSelectProfile: (com.shortfilm.domain.model.RenderProfile) -> Unit,
    onSelectMode: (ExperienceMode) -> Unit,
    onSelectRatio: (com.shortfilm.domain.model.AspectRatio) -> Unit,
    onStartPreparation: () -> Unit
) {
    val template = state.template
    val audioController = rememberAssetAudioController()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (template != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinemaSurface)
                        .border(1.dp, CinemaOutline)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = onStartPreparation,
                        enabled = !state.isCreatingProject,
                        colors = ButtonDefaults.buttonColors(containerColor = CinemaGold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.isCreatingProject) {
                                "Création du projet..."
                            } else {
                                "Préparer ce film (${template.totalShots} plans)"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        if (template == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Chargement du template...")
            }
            return@Scaffold
        }

        val accent = parseHexColorOrDefault(template.accentHex)
        val spec: RenderProfileSpec = template.profileSpec(state.selectedProfile)
        val isPlayingMusic = audioController.playingAssetPath == spec.musicAssetPath

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                    Column {
                        Text(template.name, style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "${template.category.labelFr} · ${template.scenes.size} scènes · ${template.totalShots} plans",
                            style = MaterialTheme.typography.bodyMedium,
                            color = accent
                        )
                    }
                }
            }

            item {
                TemplateVideoPreviewPlayer(
                    previewVideoUri = template.previewVideoUri,
                    thumbnailUri = template.thumbnailUri,
                    accentColor = accent
                )
            }

            item {
                Text(
                    text = template.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CinemaSurface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("1. Univers & Profil de rendu", style = MaterialTheme.typography.titleMedium)
                        RenderProfileSelector(
                            selectedProfile = state.selectedProfile,
                            onProfileSelected = onSelectProfile
                        )
                        Text(
                            text = state.selectedProfile.descriptionFr,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CinemaBadge("Durée : ${spec.targetDurationSec}s")
                            CinemaBadge("LUT : ${spec.colorGrading.labelFr}")
                            CinemaBadge(spec.defaultTransition.labelFr)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CinemaSurfaceElevated)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = CinemaGold)
                                Column {
                                    Text(spec.musicTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        spec.musicMood,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(onClick = { audioController.toggle(spec.musicAssetPath) }) {
                                Icon(
                                    imageVector = if (isPlayingMusic) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPlayingMusic) "Stop" else "Écouter")
                            }
                        }

                        Text("2. Niveau d'accompagnement", style = MaterialTheme.typography.titleMedium)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExperienceMode.entries.forEach { mode ->
                                val selected = mode == state.selectedMode
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) CinemaGold.copy(alpha = 0.14f) else CinemaSurfaceVariant)
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) CinemaGold else CinemaOutline,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable { onSelectMode(mode) }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (selected) CinemaGold else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Column {
                                        Text(mode.labelFr, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            mode.descriptionFr,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Text("3. Format du cadre", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            spec.supportedRatios.forEach { ratio ->
                                FilterChip(
                                    selected = ratio == state.selectedRatio,
                                    onClick = { onSelectRatio(ratio) },
                                    label = { Text(ratio.labelFr) }
                                )
                            }
                        }
                    }
                }
            }

            if (template.shootingConditions.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Conditions recommandées", style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(template.shootingConditions) { condition ->
                                CinemaBadge(
                                    text = condition,
                                    containerColor = CinemaTeal.copy(alpha = 0.16f),
                                    contentColor = CinemaTeal
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Découpage narratif (Film → Scènes → Plans)",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            items(template.scenes, key = { it.id }) { scene ->
                SceneBreakdownCard(
                    scene = scene,
                    profileSpec = spec,
                    accentColor = accent
                )
            }
        }
    }
}

@Composable
private fun SceneBreakdownCard(
    scene: TemplateScene,
    profileSpec: RenderProfileSpec,
    accentColor: androidx.compose.ui.graphics.Color
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(scene.title, style = MaterialTheme.typography.titleLarge, color = accentColor)
                Text(
                    scene.narrativeRole,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            scene.shots.forEach { shot ->
                ShotPreviewRow(shot = shot, profileSpec = profileSpec, accentColor = accentColor)
            }
        }
    }
}

@Composable
private fun ShotPreviewRow(
    shot: TemplateShot,
    profileSpec: RenderProfileSpec,
    accentColor: androidx.compose.ui.graphics.Color
) {
    val effectiveMs = shot.effectiveDurationMs(profileSpec)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaSurfaceVariant)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraMovementGuideCanvas(
            movement = shot.cameraMovement,
            framingGuide = shot.framingGuide,
            accentColor = accentColor,
            showLabelOverlay = false,
            modifier = Modifier.size(width = 88.dp, height = 88.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Plan %02d · %s".format(shot.orderIndex + 1, shot.title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "${shot.shotType.labelFr} · ${shot.cameraMovement.labelFr}",
                style = MaterialTheme.typography.labelMedium,
                color = accentColor
            )
            Text(
                text = shot.instruction,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CinemaBadge(
                    text = "Monté : ${DurationFormatters.formatMillisAsSeconds(effectiveMs)}",
                    containerColor = CinemaSurface
                )
                CinemaBadge(
                    text = "Filmer ≥ ${DurationFormatters.formatMillisAsSeconds(shot.minSourceDurationMs)}",
                    containerColor = CinemaSurface
                )
            }
        }
    }
}
