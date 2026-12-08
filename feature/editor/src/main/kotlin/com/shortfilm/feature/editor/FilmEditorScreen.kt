package com.shortfilm.feature.editor

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.component.RenderProfileSelector
import com.shortfilm.core.designsystem.theme.CinemaCrimson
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
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.engine.effects.CinemaEffectsFactory
import com.shortfilm.engine.effects.CinemaLut3DGenerator
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class EditorExportRequest(
    val projectId: String,
    val colorGradingOverride: ColorGradingProfile?,
    val lutIntensityOverride: Float?,
    val visualEffectsOverride: List<VisualEffectSpec>?,
    val speedOverridesByShotId: Map<String, SpeedProfile>,
    val transitionOverridesByShotId: Map<String, TransitionType>,
    val transitionDurationOverridesMsByShotId: Map<String, Long>,
    val keepOriginalAudio: Boolean,
    val showOpeningTitle: Boolean,
    val openingTitleOverride: String? = null,
    val openingSubtitleOverride: String? = null,
    val showClosingTitle: Boolean = false,
    val closingTitleOverride: String? = null,
    val closingSubtitleOverride: String? = null,
    val shortEdgePx: Int,
    val multiVersion: Boolean
)

@Composable
fun FilmEditorRoute(
    onBack: () -> Unit,
    onStartExport: (EditorExportRequest) -> Unit,
    viewModel: FilmEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    FilmEditorScreen(
        state = state,
        onBack = onBack,
        onSwitchMode = viewModel::switchExperienceMode,
        onSwitchProfile = viewModel::switchRenderProfile,
        onSelectColorGrading = viewModel::selectColorGrading,
        onResetColorAndIntensityToAuto = viewModel::resetColorAndIntensityToAuto,
        onSetLutIntensity = viewModel::setLutIntensity,
        onResetLutIntensityToAuto = viewModel::resetLutIntensityToAuto,
        onToggleVisualEffect = viewModel::toggleVisualEffect,
        onSetVisualEffectIntensity = viewModel::setVisualEffectIntensity,
        onResetVisualEffectsToAuto = viewModel::resetVisualEffectsToAuto,
        onSelectSpeedForShot = viewModel::selectSpeedForShot,
        onSelectTransitionForShot = viewModel::selectTransitionForShot,
        onSetTransitionDurationForShot = viewModel::setTransitionDurationForShot,
        onSelectResolution = viewModel::selectExportResolution,
        onToggleMultiVersion = viewModel::setMultiVersionExport,
        onToggleKeepAudio = viewModel::setKeepOriginalAudio,
        onToggleOpeningTitle = viewModel::setShowOpeningTitle,
        onSetOpeningTitle = viewModel::setCustomOpeningTitle,
        onSetOpeningSubtitle = viewModel::setCustomOpeningSubtitle,
        onToggleClosingTitle = viewModel::setShowClosingTitle,
        onSetClosingTitle = viewModel::setCustomClosingTitle,
        onSetClosingSubtitle = viewModel::setCustomClosingSubtitle,
        onGenerateDraftPreview = viewModel::generateDraftPreview,
        onDismissDraftPreview = viewModel::dismissDraftPreview,
        onSelectClipIndex = viewModel::selectClipIndex,
        onUpdateCustomTrim = viewModel::updateCustomTrim,
        onResetTrimToAuto = viewModel::resetCustomTrimToAuto,
        onSelectTakeForShot = viewModel::selectTakeForShot,
        onExportRequested = {
            val project = state.project ?: return@FilmEditorScreen
            if (state.timeline == null) return@FilmEditorScreen
            onStartExport(
                EditorOptionsResolver.buildExportRequest(
                    project = project,
                    controls = state.controls,
                    selectedShortEdgePx = state.controls.selectedResolution.shortEdgePx
                )
            )
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilmEditorScreen(
    state: FilmEditorUiState,
    onBack: () -> Unit,
    onSwitchMode: (ExperienceMode) -> Unit,
    onSwitchProfile: (com.shortfilm.domain.model.RenderProfile) -> Unit,
    onSelectColorGrading: (ColorGradingProfile?) -> Unit,
    onResetColorAndIntensityToAuto: () -> Unit = { onSelectColorGrading(null) },
    onSetLutIntensity: (Float) -> Unit,
    onResetLutIntensityToAuto: () -> Unit = {},
    onToggleVisualEffect: (VisualEffectType, Boolean) -> Unit,
    onSetVisualEffectIntensity: (VisualEffectType, Float) -> Unit,
    onResetVisualEffectsToAuto: () -> Unit = {},
    onSelectSpeedForShot: (projectShotId: String, SpeedProfile) -> Unit,
    onSelectTransitionForShot: (projectShotId: String, TransitionType?) -> Unit,
    onSetTransitionDurationForShot: (projectShotId: String, Long?) -> Unit,
    onSelectResolution: (ExportResolution) -> Unit,
    onToggleMultiVersion: (Boolean) -> Unit,
    onToggleKeepAudio: (Boolean) -> Unit,
    onToggleOpeningTitle: (Boolean) -> Unit,
    onSetOpeningTitle: (String) -> Unit = {},
    onSetOpeningSubtitle: (String) -> Unit = {},
    onToggleClosingTitle: (Boolean) -> Unit = {},
    onSetClosingTitle: (String) -> Unit = {},
    onSetClosingSubtitle: (String) -> Unit = {},
    onGenerateDraftPreview: () -> Unit = {},
    onDismissDraftPreview: () -> Unit = {},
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
                val resTag = stringResource(
                    if (state.controls.selectedResolution == ExportResolution.UHD_4K) {
                        R.string.editor_res_4k
                    } else {
                        R.string.editor_res_1080p
                    }
                )
                val ctaLabel = if (state.controls.multiVersionExport) {
                    stringResource(R.string.editor_export_multi_version, resTag)
                } else {
                    stringResource(
                        R.string.editor_export_single_cta,
                        resTag,
                        DurationFormatters.formatMillisAsSeconds(timeline.totalDurationMs)
                    )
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
                Text(stringResource(R.string.editor_loading_timeline))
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
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.editor_cd_back))
                        }
                        Column {
                            Text(
                                text = project.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.editor_header_stats,
                                    timeline.clips.size,
                                    timeline.outputWidth,
                                    timeline.outputHeight
                                ),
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
                            Text(stringResource(if (isCreatorMode) R.string.editor_mode_creator else R.string.editor_mode_quick))
                        }
                    )
                }
            }

            item {
                val draftPath = (state.draftPreviewState as? DraftPreviewState.Ready)?.mp4Path
                TimelinePreviewPlayerCard(
                    timeline = timeline,
                    draftPreviewMp4Path = draftPath
                )
            }

            item {
                DraftPreviewActionBar(
                    draftState = state.draftPreviewState,
                    hasClips = timeline.clips.isNotEmpty(),
                    onGenerateDraft = onGenerateDraftPreview,
                    onCancelOrDismissDraft = onDismissDraftPreview
                )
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
                        Text(stringResource(R.string.editor_section_profile_export), style = MaterialTheme.typography.titleMedium)
                        RenderProfileSelector(
                            selectedProfile = project.renderProfile,
                            onProfileSelected = onSwitchProfile
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CinemaBadge(stringResource(R.string.editor_badge_lut, timeline.colorGrading.labelFr))
                            CinemaBadge(stringResource(R.string.editor_badge_music, timeline.musicTitle))
                            if (timeline.beatSyncApplied && timeline.musicBpm > 0) {
                                CinemaBadge(
                                    text = stringResource(R.string.editor_badge_bpm, timeline.musicBpm),
                                    containerColor = CinemaGold.copy(alpha = 0.2f),
                                    contentColor = CinemaGold
                                )
                            }
                            val slowCount = timeline.clips.count { it.speedProfile != SpeedProfile.NORMAL }
                            if (slowCount > 0) {
                                CinemaBadge(
                                    text = stringResource(R.string.editor_badge_slow_shots, slowCount),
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
                                FilterChip(
                                    selected = state.controls.selectedResolution == res,
                                    onClick = { if (hardwareOk) onSelectResolution(res) },
                                    enabled = hardwareOk,
                                    label = {
                                        Text(
                                            if (res == ExportResolution.UHD_4K && !supports4K) {
                                                stringResource(R.string.editor_res_4k_unavailable)
                                            } else {
                                                res.labelFr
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
                                Text(
                                    text = stringResource(R.string.editor_multi_version_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.editor_multi_version_subtitle),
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
                    val activeEffectsMap = state.controls.visualEffectsOverride
                        ?: timeline.visualEffects.associate { it.type to it.clampedIntensity }
                    CreatorGradingAndAudioPanel(
                        projectTitle = project.title,
                        defaultSubtitle = "${project.template.category.labelFr} · ${timeline.renderProfile.labelFr}",
                        selectedGrading = state.controls.colorGradingOverride,
                        activeGrading = timeline.colorGrading,
                        lutIntensity = timeline.lutIntensity,
                        templateLutIntensity = project.activeProfileSpec.lutIntensity,
                        isLutIntensityManual = state.controls.lutIntensityOverride != null,
                        activeEffects = activeEffectsMap,
                        isVisualEffectsManual = state.controls.visualEffectsOverride != null,
                        keepOriginalAudio = timeline.keepOriginalAudio,
                        showOpeningTitle = timeline.showOpeningTitle,
                        customOpeningTitle = state.controls.customOpeningTitle.orEmpty(),
                        customOpeningSubtitle = state.controls.customOpeningSubtitle.orEmpty(),
                        showClosingTitle = state.controls.showClosingTitle,
                        customClosingTitle = state.controls.customClosingTitle.orEmpty(),
                        customClosingSubtitle = state.controls.customClosingSubtitle.orEmpty(),
                        onSelectGrading = onSelectColorGrading,
                        onResetColorAndIntensityToAuto = onResetColorAndIntensityToAuto,
                        onSetLutIntensity = onSetLutIntensity,
                        onResetLutIntensityToAuto = onResetLutIntensityToAuto,
                        onToggleVisualEffect = onToggleVisualEffect,
                        onSetVisualEffectIntensity = onSetVisualEffectIntensity,
                        onResetVisualEffectsToAuto = onResetVisualEffectsToAuto,
                        onToggleKeepAudio = onToggleKeepAudio,
                        onToggleTitle = onToggleOpeningTitle,
                        onSetOpeningTitle = onSetOpeningTitle,
                        onSetOpeningSubtitle = onSetOpeningSubtitle,
                        onToggleClosingTitle = onToggleClosingTitle,
                        onSetClosingTitle = onSetClosingTitle,
                        onSetClosingSubtitle = onSetClosingSubtitle
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(
                            if (isCreatorMode) R.string.editor_timeline_creator_title else R.string.editor_timeline_quick_title
                        ),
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
                val selectedIdx = state.controls.selectedClipIndex
                val activeClip = timeline.clips[selectedIdx]
                val matchingProjectShot = project.shots.firstOrNull { it.id == activeClip.projectShotId }
                val isLastClip = selectedIdx >= timeline.clips.lastIndex
                item {
                    CreatorClipTrimCard(
                        clip = activeClip,
                        isLastClip = isLastClip,
                        availableTakes = matchingProjectShot?.takes.orEmpty(),
                        manualTransitionOverride = state.controls.transitionOverridesByShotId[activeClip.projectShotId],
                        manualTransitionDurationMs = state.controls.transitionDurationOverridesMsByShotId[activeClip.projectShotId],
                        onUpdateTrim = { startMs, endMs ->
                            onUpdateCustomTrim(activeClip.projectShotId, startMs, endMs)
                        },
                        onResetAuto = { onResetTrimToAuto(activeClip.projectShotId) },
                        onSelectTake = { takeId ->
                            onSelectTakeForShot(activeClip.projectShotId, takeId)
                        },
                        onSelectSpeed = { speedProfile ->
                            onSelectSpeedForShot(activeClip.projectShotId, speedProfile)
                        },
                        onSelectTransition = { transition ->
                            onSelectTransitionForShot(activeClip.projectShotId, transition)
                        },
                        onSetTransitionDuration = { durMs ->
                            onSetTransitionDurationForShot(activeClip.projectShotId, durMs)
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

private data class GpuPreviewEffectsSignature(
    val grading: ColorGradingProfile,
    val lutIntensityPct: Int,
    val visualEffects: List<VisualEffectSpec>
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TimelinePreviewPlayerCard(
    timeline: FilmTimeline,
    draftPreviewMp4Path: String? = null
) {
    val context = LocalContext.current
    val validDraftFile = remember(draftPreviewMp4Path) {
        draftPreviewMp4Path?.let { File(it) }?.takeIf { it.isFile && it.length() > 0L }
    }
    val isDraftMode = validDraftFile != null
    val isDraftModeState by rememberUpdatedState(isDraftMode)
    val timelineState by rememberUpdatedState(timeline)

    var isOnFirstClip by remember { mutableStateOf(true) }
    var isOnLastClip by remember { mutableStateOf(false) }
    var isGpuEffectsActive by remember { mutableStateOf(false) }
    var lastAppliedClipsSignature by remember { mutableStateOf<List<ClipSignature>?>(null) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            playWhenReady = true
        }
    }

    val musicPlayer = remember(timeline.musicAssetPath) {
        val resolvedPath = com.shortfilm.engine.renderer.Media3CompositionFactory
            .resolveAudioAssetPath(context, timeline.musicAssetPath)
            ?: timeline.musicAssetPath
        runCatching {
            MediaPlayer().apply {
                val openedDirect = runCatching {
                    context.assets.openFd(resolvedPath).use { afd ->
                        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    }
                    true
                }.getOrDefault(false)
                if (!openedDirect) {
                    val cached = com.shortfilm.engine.renderer.Media3CompositionFactory
                        .materializeMusicAsset(context, resolvedPath)
                        ?: error("Missing music asset $resolvedPath")
                    setDataSource(cached.absolutePath)
                }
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
                    if (isPlaying && !isDraftModeState) musicPlayer?.start() else musicPlayer?.pause()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (isDraftModeState) {
                    isOnFirstClip = false
                    isOnLastClip = false
                    exoPlayer.setPlaybackSpeed(1.0f)
                    return
                }
                val currentTimeline = timelineState
                val idx = exoPlayer.currentMediaItemIndex
                isOnFirstClip = idx == 0
                isOnLastClip = idx == currentTimeline.clips.lastIndex
                val clipSpeed = currentTimeline.clips.getOrNull(idx)?.speedProfile
                val previewSpeed = when (clipSpeed) {
                    SpeedProfile.SLOW_MO -> 0.5f
                    SpeedProfile.SPEED_RAMP,
                    SpeedProfile.RAMP_SLOW_IN,
                    SpeedProfile.RAMP_FAST_OUT -> 0.80f
                    else -> 1.0f
                }
                exoPlayer.setPlaybackSpeed(previewSpeed)
            }
        }
        exoPlayer.addListener(listener)
        if (exoPlayer.isPlaying && !isDraftModeState) {
            runCatching { musicPlayer?.start() }
        } else if (isDraftModeState) {
            runCatching { musicPlayer?.pause() }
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
    val gpuEffectsSignature = remember(timeline.colorGrading, timeline.lutIntensity, timeline.visualEffects) {
        GpuPreviewEffectsSignature(
            grading = timeline.colorGrading,
            lutIntensityPct = (timeline.lutIntensity * 100f).roundToInt(),
            visualEffects = timeline.visualEffects
        )
    }

    LaunchedEffect(clipsSignature, gpuEffectsSignature, validDraftFile?.absolutePath) {
        if (validDraftFile != null) {
            runCatching { musicPlayer?.pause() }
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            runCatching { exoPlayer.setVideoEffects(emptyList()) }
            isGpuEffectsActive = true
            exoPlayer.setPlaybackSpeed(1.0f)
            exoPlayer.volume = 1.0f
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(validDraftFile)), true)
            exoPlayer.prepare()
            isOnFirstClip = false
            isOnLastClip = false
            lastAppliedClipsSignature = null
            return@LaunchedEffect
        }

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
        val gpuEffects = buildList {
            CinemaEffectsFactory.createLut3DEffect(
                profile = timeline.colorGrading,
                intensity = timeline.lutIntensity
            )?.let { add(it) }
            CinemaEffectsFactory.createPostProcessEffect(timeline.visualEffects)?.let { add(it) }
        }

        val preservePosition = lastAppliedClipsSignature == clipsSignature && mediaItems.isNotEmpty()
        val resumeIndex = if (preservePosition) {
            exoPlayer.currentMediaItemIndex.coerceIn(0, mediaItems.lastIndex)
        } else 0
        val resumePosMs = if (preservePosition) exoPlayer.currentPosition.coerceAtLeast(0L) else 0L

        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        val appliedGpu = runCatching {
            exoPlayer.setVideoEffects(gpuEffects)
        }.isSuccess
        isGpuEffectsActive = appliedGpu

        if (preservePosition) {
            exoPlayer.setMediaItems(mediaItems, resumeIndex, resumePosMs)
            isOnFirstClip = resumeIndex == 0
            isOnLastClip = resumeIndex == mediaItems.lastIndex
        } else {
            exoPlayer.setMediaItems(mediaItems, true)
            isOnFirstClip = true
            isOnLastClip = mediaItems.size == 1
        }
        exoPlayer.volume = if (timeline.keepOriginalAudio) 0.65f else 0f
        exoPlayer.prepare()
        lastAppliedClipsSignature = clipsSignature
    }

    LaunchedEffect(timeline.keepOriginalAudio, validDraftFile?.absolutePath) {
        exoPlayer.volume = when {
            validDraftFile != null -> 1.0f
            timeline.keepOriginalAudio -> 0.65f
            else -> 0f
        }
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
                    text = stringResource(R.string.editor_no_clips),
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

            if (!isDraftMode && !isGpuEffectsActive) {
                LiveColorGradingPreviewOverlay(
                    profile = timeline.colorGrading,
                    lutIntensity = timeline.lutIntensity,
                    visualEffects = timeline.visualEffects,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(
                        when {
                            isDraftMode -> R.string.editor_preview_badge_draft
                            isGpuEffectsActive -> R.string.editor_preview_badge_gpu
                            else -> R.string.editor_preview_badge_fallback
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDraftMode) CinemaGold else Color.White.copy(alpha = 0.88f)
                )
            }

            if (!isDraftMode && timeline.showOpeningTitle && isOnFirstClip && timeline.openingTitle != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 36.dp)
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
                    val openSub = timeline.openingTitle!!.subtitle
                    if (openSub.isNotBlank()) {
                        Text(
                            text = openSub,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinemaGold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (!isDraftMode && timeline.showClosingTitle && isOnLastClip && timeline.closingTitle != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xA6000000))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = timeline.closingTitle!!.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    val endSub = timeline.closingTitle!!.subtitle
                    if (endSub.isNotBlank()) {
                        Text(
                            text = endSub,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinemaGold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftPreviewActionBar(
    draftState: DraftPreviewState,
    hasClips: Boolean,
    onGenerateDraft: () -> Unit,
    onCancelOrDismissDraft: () -> Unit
) {
    if (!hasClips) return
    when (draftState) {
        DraftPreviewState.Idle -> {
            OutlinedButton(
                onClick = onGenerateDraft,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_draft_preview_button")
            ) {
                Icon(
                    imageVector = Icons.Default.MovieCreation,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.editor_draft_generate_button))
            }
        }
        is DraftPreviewState.Rendering -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CinemaSurfaceElevated)
                    .border(1.dp, CinemaOutline, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.editor_draft_rendering_progress, draftState.progressPercent),
                        style = MaterialTheme.typography.labelMedium,
                        color = CinemaGold
                    )
                    TextButton(onClick = onCancelOrDismissDraft) {
                        Text(stringResource(R.string.editor_draft_cancel), color = CinemaCrimson)
                    }
                }
                LinearProgressIndicator(
                    progress = { (draftState.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = CinemaGold
                )
            }
        }
        is DraftPreviewState.Ready -> {
            OutlinedButton(
                onClick = onCancelOrDismissDraft,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_draft_preview_dismiss_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.editor_draft_dismiss_button))
            }
        }
        is DraftPreviewState.Error -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = draftState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = CinemaCrimson
                )
                OutlinedButton(
                    onClick = onGenerateDraft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_draft_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.MovieCreation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.editor_draft_retry_button))
                }
            }
        }
    }
}

@Composable
private fun LiveColorGradingPreviewOverlay(
    profile: ColorGradingProfile,
    lutIntensity: Float,
    visualEffects: List<VisualEffectSpec>,
    modifier: Modifier = Modifier
) {
    val alphaScale = lutIntensity.coerceIn(0f, 1f)
    val brush = when (profile) {
        ColorGradingProfile.WARM_CINEMA -> Brush.verticalGradient(
            listOf(Color(0xFFF59E0B).copy(alpha = 0.14f * alphaScale), Color(0xFFB45309).copy(alpha = 0.10f * alphaScale))
        )
        ColorGradingProfile.TEAL_AND_ORANGE -> Brush.verticalGradient(
            listOf(Color(0xFF0D9488).copy(alpha = 0.18f * alphaScale), Color(0xFFEA580C).copy(alpha = 0.16f * alphaScale))
        )
        ColorGradingProfile.VINTAGE_FILM -> Brush.verticalGradient(
            listOf(Color(0xFFD97706).copy(alpha = 0.18f * alphaScale), Color(0xFF78350F).copy(alpha = 0.15f * alphaScale))
        )
        ColorGradingProfile.NATURAL_LANDSCAPE -> Brush.verticalGradient(
            listOf(Color(0xFF0284C7).copy(alpha = 0.11f * alphaScale), Color(0xFF16A34A).copy(alpha = 0.11f * alphaScale))
        )
        ColorGradingProfile.MOODY_DARK -> Brush.verticalGradient(
            listOf(Color(0xFF0F172A).copy(alpha = 0.25f * alphaScale), Color(0xFF020617).copy(alpha = 0.30f * alphaScale))
        )
        ColorGradingProfile.CLEAN_COMMERCIAL -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.08f * alphaScale), Color(0xFF38BDF8).copy(alpha = 0.05f * alphaScale))
        )
        ColorGradingProfile.BLACK_AND_WHITE -> Brush.verticalGradient(
            listOf(Color(0xFF94A3B8).copy(alpha = 0.28f * alphaScale), Color(0xFF1E293B).copy(alpha = 0.32f * alphaScale))
        )
        ColorGradingProfile.SEPIA -> Brush.verticalGradient(
            listOf(Color(0xFFD69E5C).copy(alpha = 0.26f * alphaScale), Color(0xFF6B4226).copy(alpha = 0.28f * alphaScale))
        )
    }
    val vignetteIntensity = visualEffects.firstOrNull { it.type == VisualEffectType.VIGNETTE }?.clampedIntensity ?: 0f
    val glowIntensity = visualEffects.firstOrNull { it.type == VisualEffectType.GLOW_HALATION }?.clampedIntensity ?: 0f
    val grainIntensity = visualEffects.firstOrNull { it.type == VisualEffectType.FILM_GRAIN }?.clampedIntensity ?: 0f
    val lightLeakIntensity = visualEffects.firstOrNull { it.type == VisualEffectType.LIGHT_LEAK }?.clampedIntensity ?: 0f
    val rgbSplitIntensity = visualEffects.firstOrNull { it.type == VisualEffectType.RGB_SPLIT }?.clampedIntensity ?: 0f
    val flickerIntensity = visualEffects.firstOrNull { it.type == VisualEffectType.FLICKER }?.clampedIntensity ?: 0f

    Box(modifier = modifier.background(brush)) {
        if (glowIntensity > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFE5B4).copy(alpha = 0.20f * glowIntensity),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        if (vignetteIntensity > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.62f * vignetteIntensity)
                            )
                        )
                    )
            )
        }
        if (grainIntensity > 0.01f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dotColor = Color.White.copy(alpha = 0.14f * grainIntensity)
                val step = 18f
                var y = 6f
                var row = 0
                while (y < size.height) {
                    var x = if (row % 2 == 0) 6f else 15f
                    while (x < size.width) {
                        drawCircle(dotColor, radius = 0.9f, center = Offset(x, y))
                        x += step
                    }
                    y += step
                    row++
                }
            }
        }
        if (lightLeakIntensity > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                Color(0xFFFF7A2E).copy(alpha = 0.24f * lightLeakIntensity)
                            )
                        )
                    )
            )
        }
        if (rgbSplitIntensity > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.dp, Color(0xFF00E5FF).copy(alpha = 0.22f * rgbSplitIntensity))
                    .padding(1.dp)
                    .border(1.dp, Color(0xFFFF2A6D).copy(alpha = 0.20f * rgbSplitIntensity))
            )
        }
        if (flickerIntensity > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFFF3D6).copy(alpha = 0.06f * flickerIntensity))
            )
        }
    }
}

@Composable
private fun LutSwatchThumbnail(
    profile: ColorGradingProfile,
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) CinemaSurfaceElevated else Color(0xFF101520))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) CinemaGold else CinemaOutline,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(8.dp))
        ) {
            // Grille colorimétrique représentative transformée en direct par CinemaLut3DGenerator
            val baseColumns = listOf(
                Triple(0.18f, 0.28f, 0.48f), // Ombres ciel/froid
                Triple(0.84f, 0.65f, 0.50f), // Ton chair / sable
                Triple(0.22f, 0.56f, 0.34f), // Végétation
                Triple(0.95f, 0.72f, 0.34f)  // Haute lumière dorée
            )
            val colW = size.width / baseColumns.size
            baseColumns.forEachIndexed { idx, (r, g, b) ->
                val (tr, tg, tb) = CinemaLut3DGenerator.transformSample(profile, r, g, b)
                drawRect(
                    color = Color(tr, tg, tb),
                    topLeft = Offset(idx * colW, 0f),
                    size = Size(colW + 1f, size.height)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) CinemaGold else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CreatorGradingAndAudioPanel(
    projectTitle: String,
    defaultSubtitle: String,
    selectedGrading: ColorGradingProfile?,
    activeGrading: ColorGradingProfile,
    lutIntensity: Float,
    templateLutIntensity: Float,
    isLutIntensityManual: Boolean,
    activeEffects: Map<VisualEffectType, Float>,
    isVisualEffectsManual: Boolean,
    keepOriginalAudio: Boolean,
    showOpeningTitle: Boolean,
    customOpeningTitle: String,
    customOpeningSubtitle: String,
    showClosingTitle: Boolean,
    customClosingTitle: String,
    customClosingSubtitle: String,
    onSelectGrading: (ColorGradingProfile?) -> Unit,
    onResetColorAndIntensityToAuto: () -> Unit,
    onSetLutIntensity: (Float) -> Unit,
    onResetLutIntensityToAuto: () -> Unit,
    onToggleVisualEffect: (VisualEffectType, Boolean) -> Unit,
    onSetVisualEffectIntensity: (VisualEffectType, Float) -> Unit,
    onResetVisualEffectsToAuto: () -> Unit,
    onToggleKeepAudio: (Boolean) -> Unit,
    onToggleTitle: (Boolean) -> Unit,
    onSetOpeningTitle: (String) -> Unit,
    onSetOpeningSubtitle: (String) -> Unit,
    onToggleClosingTitle: (Boolean) -> Unit,
    onSetClosingTitle: (String) -> Unit,
    onSetClosingSubtitle: (String) -> Unit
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.editor_creator_lut_title), style = MaterialTheme.typography.titleMedium)
                FilterChip(
                    selected = selectedGrading == null && !isLutIntensityManual,
                    onClick = onResetColorAndIntensityToAuto,
                    label = { Text(stringResource(R.string.editor_auto_template_chip)) }
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ColorGradingProfile.entries) { grading ->
                    LutSwatchThumbnail(
                        profile = grading,
                        selected = grading == activeGrading,
                        label = grading.labelFr,
                        onClick = { onSelectGrading(grading) }
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isLutIntensityManual) {
                            stringResource(R.string.editor_lut_intensity_manual)
                        } else {
                            stringResource(R.string.editor_lut_intensity_auto, (templateLutIntensity * 100f).roundToInt())
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = CinemaGold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isLutIntensityManual) {
                            FilterChip(
                                selected = false,
                                onClick = onResetLutIntensityToAuto,
                                label = { Text(stringResource(R.string.editor_auto_pct_chip, (templateLutIntensity * 100f).roundToInt())) }
                            )
                        }
                        Text(
                            stringResource(R.string.editor_percent, (lutIntensity * 100f).roundToInt()),
                            style = MaterialTheme.typography.labelMedium,
                            color = CinemaTeal
                        )
                    }
                }
                Slider(
                    value = lutIntensity.coerceIn(0f, 1f),
                    onValueChange = onSetLutIntensity
                )
            }

            Text(
                text = stringResource(R.string.editor_preview_note_lut),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.editor_vfx_title), style = MaterialTheme.typography.titleSmall, color = CinemaGold)
                FilterChip(
                    selected = !isVisualEffectsManual,
                    onClick = onResetVisualEffectsToAuto,
                    label = { Text(stringResource(R.string.editor_auto_template_chip)) }
                )
            }
            VisualEffectType.entries.forEach { effectType ->
                val currentIntensity = activeEffects[effectType]
                val isEnabled = currentIntensity != null && currentIntensity > 0.005f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF101520))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(effectType.labelFr, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            Text(
                                text = effectType.descriptionFr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { enabled -> onToggleVisualEffect(effectType, enabled) }
                        )
                    }
                    if (isEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Slider(
                                value = currentIntensity ?: 0.55f,
                                onValueChange = { value -> onSetVisualEffectIntensity(effectType, value) },
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = stringResource(R.string.editor_percent, ((currentIntensity ?: 0.55f) * 100f).roundToInt()),
                                style = MaterialTheme.typography.labelMedium,
                                color = CinemaTeal
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.editor_opening_title_toggle), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = showOpeningTitle, onCheckedChange = onToggleTitle)
            }

            if (showOpeningTitle) {
                OutlinedTextField(
                    value = customOpeningTitle,
                    onValueChange = onSetOpeningTitle,
                    label = { Text(stringResource(R.string.editor_opening_title_label)) },
                    placeholder = { Text(projectTitle) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customOpeningSubtitle,
                    onValueChange = onSetOpeningSubtitle,
                    label = { Text(stringResource(R.string.editor_opening_subtitle_label)) },
                    placeholder = { Text(defaultSubtitle) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.editor_closing_title_toggle), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = showClosingTitle, onCheckedChange = onToggleClosingTitle)
            }

            if (showClosingTitle) {
                OutlinedTextField(
                    value = customClosingTitle,
                    onValueChange = onSetClosingTitle,
                    label = { Text(stringResource(R.string.editor_closing_title_label)) },
                    placeholder = { Text(projectTitle) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customClosingSubtitle,
                    onValueChange = onSetClosingSubtitle,
                    label = { Text(stringResource(R.string.editor_closing_subtitle_label)) },
                    placeholder = { Text(stringResource(R.string.editor_closing_subtitle_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.editor_keep_audio_title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(R.string.editor_keep_audio_subtitle),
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
                text = stringResource(R.string.editor_clip_pill_label, clip.shotOrderIndex + 1),
                style = MaterialTheme.typography.labelMedium,
                color = CinemaGold
            )
            Text(
                text = stringResource(
                    when {
                        clip.speedProfile == SpeedProfile.SLOW_MO -> R.string.editor_clip_tag_slow
                        clip.speedProfile == SpeedProfile.SPEED_RAMP -> R.string.editor_clip_tag_ramp
                        clip.isManualTrim -> R.string.editor_clip_tag_manual
                        clip.analysisConfidence == AnalysisConfidence.INSUFFICIENT_DATA -> R.string.editor_clip_tag_centered
                        else -> R.string.editor_clip_tag_auto
                    }
                ),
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
            text = stringResource(
                R.string.editor_clip_pill_duration,
                DurationFormatters.formatMillisAsSeconds(clip.outputDurationMs),
                clip.takeNumber
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreatorClipTrimCard(
    clip: TimelineClip,
    isLastClip: Boolean,
    availableTakes: List<com.shortfilm.domain.model.VideoTake>,
    manualTransitionOverride: TransitionType?,
    manualTransitionDurationMs: Long?,
    onUpdateTrim: (Long, Long) -> Unit,
    onResetAuto: () -> Unit,
    onSelectTake: (String) -> Unit,
    onSelectSpeed: (SpeedProfile) -> Unit,
    onSelectTransition: (TransitionType?) -> Unit,
    onSetTransitionDuration: (Long?) -> Unit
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
                    text = stringResource(R.string.editor_clip_card_heading, clip.shotOrderIndex + 1, clip.shotTitle),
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
                            text = stringResource(R.string.editor_clip_recalibrate),
                            color = CinemaGold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (!clip.isManualTrim && clip.analysisConfidence == AnalysisConfidence.INSUFFICIENT_DATA) {
                CinemaBadge(
                    text = stringResource(R.string.editor_clip_centered_warning),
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
                            label = { Text(stringResource(R.string.editor_clip_take_chip, take.takeNumber)) }
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.editor_clip_speed_heading, clip.transitionOut.labelFr),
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

            if (!isLastClip) {
                Text(
                    text = stringResource(R.string.editor_clip_transition_heading, clip.transitionOut.labelFr),
                    style = MaterialTheme.typography.labelMedium,
                    color = CinemaGold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = manualTransitionOverride == null,
                            onClick = { onSelectTransition(null) },
                            label = { Text(stringResource(R.string.editor_auto_template_chip)) }
                        )
                    }
                    items(TransitionType.entries) { trType ->
                        FilterChip(
                            selected = manualTransitionOverride == trType,
                            onClick = { onSelectTransition(trType) },
                            label = { Text(trType.labelFr) }
                        )
                    }
                }
                if (clip.transitionOut.isBridgedTransition) {
                    val activeDurMs = (manualTransitionDurationMs ?: clip.overlapOutMs.coerceIn(200L, 700L))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.editor_clip_transition_duration_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = activeDurMs.toFloat(),
                            onValueChange = { onSetTransitionDuration(it.roundToLong().coerceIn(200L, 700L)) },
                            valueRange = 200f..700f,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = stringResource(R.string.editor_clip_transition_duration_ms, activeDurMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = CinemaTeal
                        )
                    }
                }
            }

            Text(
                text = stringResource(
                    R.string.editor_clip_trim_range,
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
