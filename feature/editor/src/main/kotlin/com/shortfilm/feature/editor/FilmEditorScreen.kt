package com.shortfilm.feature.editor

import android.media.MediaPlayer
import android.net.Uri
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.component.CinemaProBadge
import com.shortfilm.core.designsystem.component.PremiumUpgradeDialog
import com.shortfilm.core.designsystem.component.RenderProfileSelector
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaSurfaceElevated
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.ExportResolution
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
import java.io.File
import kotlin.math.roundToLong

@Composable
fun FilmEditorRoute(
    onBack: () -> Unit,
    onStartExport: (
        projectId: String,
        colorGradingId: String,
        keepOriginalAudio: Boolean,
        showOpeningTitle: Boolean,
        shortEdgePx: Int,
        multiVersion: Boolean,
        encodedSpeedOverrides: String
    ) -> Unit,
    viewModel: FilmEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    FilmEditorScreen(
        state = state,
        onBack = onBack,
        onSwitchMode = viewModel::switchExperienceMode,
        onSwitchProfile = viewModel::switchRenderProfile,
        onSelectColorGrading = viewModel::selectColorGrading,
        onSelectSpeedForShot = viewModel::selectSpeedForShot,
        onSelectResolution = viewModel::selectExportResolution,
        onToggleMultiVersion = viewModel::setMultiVersionExport,
        onToggleKeepAudio = viewModel::setKeepOriginalAudio,
        onToggleOpeningTitle = viewModel::setShowOpeningTitle,
        onSelectClipIndex = viewModel::selectClipIndex,
        onUpdateCustomTrim = viewModel::updateCustomTrim,
        onResetTrimToAuto = viewModel::resetCustomTrimToAuto,
        onSelectTakeForShot = viewModel::selectTakeForShot,
        onExportRequested = {
            val tl = state.timeline ?: return@FilmEditorScreen
            val encodedSpeeds = state.controls.speedOverridesByShotId.entries
                .joinToString(",") { "${it.key}=${it.value.id}" }
            onStartExport(
                tl.projectId,
                tl.colorGrading.id,
                tl.keepOriginalAudio,
                tl.showOpeningTitle,
                state.controls.selectedResolution.shortEdgePx,
                state.controls.multiVersionExport,
                encodedSpeeds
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
fun FilmEditorScreen(
    state: FilmEditorUiState,
    onBack: () -> Unit,
    onSwitchMode: (ExperienceMode) -> Unit,
    onSwitchProfile: (com.shortfilm.domain.model.RenderProfile) -> Unit,
    onSelectColorGrading: (ColorGradingProfile) -> Unit,
    onSelectSpeedForShot: (projectShotId: String, SpeedProfile) -> Unit,
    onSelectResolution: (ExportResolution) -> Unit,
    onToggleMultiVersion: (Boolean) -> Unit,
    onToggleKeepAudio: (Boolean) -> Unit,
    onToggleOpeningTitle: (Boolean) -> Unit,
    onSelectClipIndex: (Int) -> Unit,
    onUpdateCustomTrim: (projectShotId: String, startMs: Long, endMs: Long) -> Unit,
    onResetTrimToAuto: (projectShotId: String) -> Unit,
    onSelectTakeForShot: (projectShotId: String, takeId: String) -> Unit,
    onExportRequested: () -> Unit
) {
    val project = state.project
    val timeline = state.timeline

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (timeline != null && timeline.clips.isNotEmpty()) {
                val resTag = if (state.controls.selectedResolution == ExportResolution.UHD_4K) "4K" else "1080p"
                val ctaLabel = if (state.controls.multiVersionExport) {
                    "Exporter Multi-Version $resTag (2 films)"
                } else {
                    "Exporter $resTag (${DurationFormatters.formatMillisAsSeconds(timeline.totalDurationMs)})"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinemaSurface)
                        .border(1.dp, CinemaOutline)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = onExportRequested,
                        colors = ButtonDefaults.buttonColors(containerColor = CinemaGold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.Default.MovieCreation, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = ctaLabel,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        if (project == null || timeline == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Analyse et construction de la timeline...")
            }
            return@Scaffold
        }

        val isCreatorMode = project.experienceMode == ExperienceMode.CREATOR
        val supports4K = state.capabilities?.supports4K == true

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                        }
                        Column {
                            Text(
                                text = project.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${timeline.clips.size} plans montés · ${timeline.outputWidth}x${timeline.outputHeight}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinemaTeal
                            )
                        }
                    }

                    FilterChip(
                        selected = isCreatorMode,
                        onClick = {
                            onSwitchMode(
                                if (isCreatorMode) ExperienceMode.QUICK_CINEMA else ExperienceMode.CREATOR
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isCreatorMode) Icons.Default.Tune else Icons.Default.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(if (isCreatorMode) "Creator" else "Quick Cinema")
                        }
                    )
                }
            }

            item {
                TimelinePreviewPlayerCard(timeline = timeline)
            }

            // Profil de montage + Export 4K + Multi-Version Film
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Profil de montage & Export", style = MaterialTheme.typography.titleMedium)
                        RenderProfileSelector(
                            selectedProfile = project.renderProfile,
                            onProfileSelected = onSwitchProfile
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CinemaBadge("LUT 3D : ${timeline.colorGrading.labelFr}")
                            CinemaBadge("Musique : ${timeline.musicTitle}")
                            if (timeline.beatSyncApplied && timeline.musicBpm > 0) {
                                CinemaBadge(
                                    text = "Sync ${timeline.musicBpm} BPM",
                                    containerColor = CinemaGold.copy(alpha = 0.2f),
                                    contentColor = CinemaGold
                                )
                            }
                            val slowCount = timeline.clips.count { it.speedProfile != SpeedProfile.NORMAL }
                            if (slowCount > 0) {
                                CinemaBadge(
                                    text = "$slowCount plan(s) ralenti/ramp",
                                    containerColor = CinemaTeal.copy(alpha = 0.2f),
                                    contentColor = CinemaTeal
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExportResolution.entries.forEach { res ->
                                val hardwareOk = res == ExportResolution.FULL_HD_1080P || supports4K
                                val isProLocked = res.isPremium && !state.entitlement.isPro
                                FilterChip(
                                    selected = state.controls.selectedResolution == res,
                                    onClick = { if (hardwareOk) onSelectResolution(res) },
                                    enabled = hardwareOk,
                                    label = {
                                        Text(
                                            when {
                                                res == ExportResolution.UHD_4K && !supports4K -> "4K (Indisponible)"
                                                isProLocked -> "${res.labelFr} · PRO"
                                                else -> res.labelFr
                                            }
                                        )
                                    }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Multi-Version Film",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (!state.entitlement.isPro) {
                                        CinemaProBadge()
                                    }
                                }
                                Text(
                                    text = "Génère à la fois Cinema Edition (16:9) et Social Edition (9:16)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.controls.multiVersionExport,
                                onCheckedChange = onToggleMultiVersion
                            )
                        }
                    }
                }
            }

            if (isCreatorMode) {
                item {
                    CreatorGradingAndAudioPanel(
                        selectedGrading = timeline.colorGrading,
                        keepOriginalAudio = timeline.keepOriginalAudio,
                        showOpeningTitle = timeline.showOpeningTitle,
                        isProUser = state.entitlement.isPro,
                        onSelectGrading = onSelectColorGrading,
                        onToggleKeepAudio = onToggleKeepAudio,
                        onToggleTitle = onToggleOpeningTitle
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isCreatorMode) {
                            "Timeline interactive (touchez un plan pour découper ou régler la vitesse)"
                        } else {
                            "Séquences sélectionnées automatiquement"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(timeline.clips) { idx, clip ->
                            val selected = idx == state.controls.selectedClipIndex
                            TimelineClipPill(
                                clip = clip,
                                selected = selected && isCreatorMode,
                                onClick = { onSelectClipIndex(idx) }
                            )
                        }
                    }
                }
            }

            if (isCreatorMode && timeline.clips.isNotEmpty()) {
                val activeClip = timeline.clips[state.controls.selectedClipIndex]
                val matchingProjectShot = project.shots.firstOrNull { it.id == activeClip.projectShotId }
                item {
                    CreatorClipTrimCard(
                        clip = activeClip,
                        availableTakes = matchingProjectShot?.takes.orEmpty(),
                        onUpdateTrim = { startMs, endMs ->
                            onUpdateCustomTrim(activeClip.projectShotId, startMs, endMs)
                        },
                        onResetAuto = { onResetTrimToAuto(activeClip.projectShotId) },
                        onSelectTake = { takeId ->
                            onSelectTakeForShot(activeClip.projectShotId, takeId)
                        },
                        onSelectSpeed = { speedProfile ->
                            onSelectSpeedForShot(activeClip.projectShotId, speedProfile)
                        }
                    )
                }
            }
        }
    }
}

private data class ClipSignature(
    val path: String,
    val startMs: Long,
    val endMs: Long
)

@Composable
private fun TimelinePreviewPlayerCard(
    timeline: FilmTimeline
) {
    val context = LocalContext.current
    var isOnFirstClip by remember { mutableStateOf(true) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            playWhenReady = true
        }
    }

    val musicPlayer = remember(timeline.musicAssetPath) {
        runCatching {
            val afd = context.assets.openFd(timeline.musicAssetPath)
            MediaPlayer().apply {
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = true
                setVolume(0.85f, 0.85f)
                prepare()
            }
        }.getOrNull()
    }

    DisposableEffect(exoPlayer, musicPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                runCatching {
                    if (isPlaying) musicPlayer?.start() else musicPlayer?.pause()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = exoPlayer.currentMediaItemIndex
                isOnFirstClip = idx == 0
                val clipSpeed = timeline.clips.getOrNull(idx)?.speedProfile
                val previewSpeed = when (clipSpeed) {
                    SpeedProfile.SLOW_MO -> 0.5f
                    SpeedProfile.SPEED_RAMP -> 0.75f
                    else -> 1.0f
                }
                exoPlayer.setPlaybackSpeed(previewSpeed)
            }
        }
        exoPlayer.addListener(listener)
        if (exoPlayer.isPlaying) {
            runCatching { musicPlayer?.start() }
        }
        onDispose {
            exoPlayer.removeListener(listener)
            runCatching { musicPlayer?.stop() }
            runCatching { musicPlayer?.release() }
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    val clipsSignature = remember(timeline.clips) {
        timeline.clips.map { ClipSignature(it.localVideoPath, it.trimStartMs, it.trimEndMs) }
    }

    LaunchedEffect(clipsSignature) {
        val mediaItems = timeline.clips.map { clip ->
            MediaItem.Builder()
                .setUri(Uri.fromFile(File(clip.localVideoPath)))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs(clip.trimEndMs)
                        .build()
                )
                .build()
        }
        exoPlayer.setMediaItems(mediaItems, true)
        exoPlayer.prepare()
        isOnFirstClip = true
    }

    LaunchedEffect(timeline.keepOriginalAudio) {
        exoPlayer.volume = if (timeline.keepOriginalAudio) 0.65f else 0f
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black)
            .border(1.dp, CinemaOutline, RoundedCornerShape(20.dp))
    ) {
        if (timeline.clips.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Aucune prise enregistrée pour ce projet.",
                    color = Color.White
                )
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )

            LiveColorGradingPreviewOverlay(
                profile = timeline.colorGrading,
                modifier = Modifier.fillMaxSize()
            )

            if (timeline.showOpeningTitle && isOnFirstClip && timeline.openingTitle != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 24.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = timeline.openingTitle!!.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = timeline.openingTitle!!.subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = CinemaGold
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveColorGradingPreviewOverlay(
    profile: ColorGradingProfile,
    modifier: Modifier = Modifier
) {
    val brush = when (profile) {
        ColorGradingProfile.WARM_CINEMA -> Brush.verticalGradient(
            listOf(Color(0x1FF59E0B), Color(0x14B45309))
        )
        ColorGradingProfile.TEAL_AND_ORANGE -> Brush.verticalGradient(
            listOf(Color(0x260D9488), Color(0x24EA580C))
        )
        ColorGradingProfile.VINTAGE_FILM -> Brush.verticalGradient(
            listOf(Color(0x28D97706), Color(0x2278350F))
        )
        ColorGradingProfile.NATURAL_LANDSCAPE -> Brush.verticalGradient(
            listOf(Color(0x180284C7), Color(0x1816A34A))
        )
        ColorGradingProfile.MOODY_DARK -> Brush.verticalGradient(
            listOf(Color(0x380F172A), Color(0x48020617))
        )
        ColorGradingProfile.CLEAN_COMMERCIAL -> Brush.verticalGradient(
            listOf(Color(0x10FFFFFF), Color(0x0838BDF8))
        )
    }
    Box(modifier = modifier.background(brush))
}

@Composable
private fun CreatorGradingAndAudioPanel(
    selectedGrading: ColorGradingProfile,
    keepOriginalAudio: Boolean,
    showOpeningTitle: Boolean,
    isProUser: Boolean,
    onSelectGrading: (ColorGradingProfile) -> Unit,
    onToggleKeepAudio: (Boolean) -> Unit,
    onToggleTitle: (Boolean) -> Unit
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Étalonnage LUT 3D (Creator Mode)", style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ColorGradingProfile.entries) { grading ->
                    val label = if (grading.isPremium && !isProUser) {
                        "${grading.labelFr} · PRO"
                    } else {
                        grading.labelFr
                    }
                    FilterChip(
                        selected = grading == selectedGrading,
                        onClick = { onSelectGrading(grading) },
                        label = { Text(label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Titre cinématographique d'ouverture", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = showOpeningTitle, onCheckedChange = onToggleTitle)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mixer le son d'ambiance caméra", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Combine le son original des prises avec la musique",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = keepOriginalAudio, onCheckedChange = onToggleKeepAudio)
            }
        }
    }
}

@Composable
private fun TimelineClipPill(
    clip: TimelineClip,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) CinemaSurfaceElevated else CinemaSurface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) CinemaGold else CinemaOutline,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "PLAN %02d".format(clip.shotOrderIndex + 1),
                style = MaterialTheme.typography.labelMedium,
                color = CinemaGold
            )
            Text(
                text = when {
                    clip.speedProfile == SpeedProfile.SLOW_MO -> "0.5x"
                    clip.speedProfile == SpeedProfile.SPEED_RAMP -> "Ramp"
                    clip.isManualTrim -> "Manuel"
                    clip.analysisConfidence == AnalysisConfidence.INSUFFICIENT_DATA -> "Centré"
                    else -> "Auto IA"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (clip.speedProfile != SpeedProfile.NORMAL || clip.isManualTrim) {
                    CinemaTeal
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        Text(
            text = clip.shotTitle,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${DurationFormatters.formatMillisAsSeconds(clip.outputDurationMs)} (T${clip.takeNumber})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreatorClipTrimCard(
    clip: TimelineClip,
    availableTakes: List<com.shortfilm.domain.model.VideoTake>,
    onUpdateTrim: (Long, Long) -> Unit,
    onResetAuto: () -> Unit,
    onSelectTake: (String) -> Unit,
    onSelectSpeed: (SpeedProfile) -> Unit
) {
    val maxSec = (clip.sourceDurationMs / 1000f).coerceAtLeast(1f)
    var sliderRange by remember(clip.takeId, clip.trimStartMs, clip.trimEndMs) {
        mutableStateOf(
            (clip.trimStartMs / 1000f).coerceIn(0f, maxSec) ..
                (clip.trimEndMs / 1000f).coerceIn(0.4f, maxSec)
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Plan %02d · %s".format(clip.shotOrderIndex + 1, clip.shotTitle),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (clip.isManualTrim) {
                    OutlinedButton(
                        onClick = onResetAuto,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = CinemaGold,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Recalibrer",
                            color = CinemaGold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (!clip.isManualTrim && clip.analysisConfidence == AnalysisConfidence.INSUFFICIENT_DATA) {
                CinemaBadge(
                    text = "Découpe centrée · analyse limitée",
                    containerColor = CinemaTeal.copy(alpha = 0.16f),
                    contentColor = CinemaTeal
                )
            }
            if (availableTakes.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableTakes.forEach { take ->
                        FilterChip(
                            selected = take.id == clip.takeId,
                            onClick = { onSelectTake(take.id) },
                            label = { Text("Take ${take.takeNumber}") }
                        )
                    }
                }
            }

            Text(
                text = "Vitesse & Effets temporels (${clip.transitionOut.labelFr})",
                style = MaterialTheme.typography.labelMedium,
                color = CinemaGold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SpeedProfile.entries.forEach { sp ->
                    FilterChip(
                        selected = clip.speedProfile == sp,
                        onClick = { onSelectSpeed(sp) },
                        label = { Text(sp.labelFr) }
                    )
                }
            }

            Text(
                text = "Source : %.1fs → %.1fs (durée finale : %s)".format(
                    sliderRange.start,
                    sliderRange.endInclusive,
                    DurationFormatters.formatMillisAsSeconds(clip.outputDurationMs)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = CinemaTeal
            )

            RangeSlider(
                value = sliderRange,
                onValueChange = { range ->
                    if (range.endInclusive - range.start >= 0.5f) {
                        sliderRange = range
                    }
                },
                valueRange = 0f..maxSec,
                onValueChangeFinished = {
                    val sMs = (sliderRange.start * 1000f).roundToLong()
                    val eMs = (sliderRange.endInclusive * 1000f).roundToLong()
                    onUpdateTrim(sMs, eMs)
                }
            )
        }
    }
}
