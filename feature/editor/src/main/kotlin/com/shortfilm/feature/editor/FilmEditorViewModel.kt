package com.shortfilm.feature.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.core.camera.DeviceCapabilityManager
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DeviceCapabilities
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.ExportResolution
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.domain.repository.TemplateRepository
import com.shortfilm.engine.analyzer.SourceAnalyzer
import com.shortfilm.engine.renderer.FilmRenderEngine
import com.shortfilm.engine.timeline.BeatGridGenerator
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DraftPreviewState {
    data object Idle : DraftPreviewState
    data class Rendering(val progressPercent: Int) : DraftPreviewState
    data class Ready(val mp4Path: String) : DraftPreviewState
    data class Error(val message: String) : DraftPreviewState
}

data class EditorControlsState(
    val colorGradingOverride: ColorGradingProfile? = null,
    val lutIntensityOverride: Float? = null,
    val visualEffectsOverride: Map<VisualEffectType, Float>? = null,
    val speedOverridesByShotId: Map<String, SpeedProfile> = emptyMap(),
    val transitionOverridesByShotId: Map<String, TransitionType> = emptyMap(),
    val transitionDurationOverridesMsByShotId: Map<String, Long> = emptyMap(),
    val keepOriginalAudio: Boolean = false,
    val showOpeningTitle: Boolean = true,
    val customOpeningTitle: String? = null,
    val customOpeningSubtitle: String? = null,
    val showClosingTitle: Boolean = false,
    val customClosingTitle: String? = null,
    val customClosingSubtitle: String? = null,
    val selectedResolution: ExportResolution = ExportResolution.FULL_HD_1080P,
    val multiVersionExport: Boolean = false,
    val selectedClipIndex: Int = 0
)

data class FilmEditorUiState(
    val isAnalyzing: Boolean = true,
    val project: FilmProject? = null,
    val timeline: FilmTimeline? = null,
    val capabilities: DeviceCapabilities? = null,
    val controls: EditorControlsState = EditorControlsState(),
    val draftPreviewState: DraftPreviewState = DraftPreviewState.Idle
)

@HiltViewModel
class FilmEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projectRepository: ProjectRepository,
    templateRepository: TemplateRepository,
    private val sourceAnalyzer: SourceAnalyzer,
    private val timelineGenerator: TimelineGenerator,
    private val capabilityManager: DeviceCapabilityManager,
    private val filmRenderEngine: FilmRenderEngine
) : ViewModel() {

    val projectId: String = checkNotNull(savedStateHandle["projectId"])

    private val controlsFlow = MutableStateFlow(EditorControlsState())
    private val analyzedWindowsFlow = MutableStateFlow<Map<String, Pair<Long, Long>>>(emptyMap())
    private val analyzedConfidenceFlow = MutableStateFlow<Map<String, AnalysisConfidence>>(emptyMap())
    private val capabilitiesFlow = MutableStateFlow<DeviceCapabilities?>(null)
    private val isAnalyzingFlow = MutableStateFlow(true)
    private val draftPreviewFlow = MutableStateFlow<DraftPreviewState>(DraftPreviewState.Idle)
    private var draftPreviewJob: Job? = null

    private val capabilitiesAnalyzingAndTracksFlow = combine(
        capabilitiesFlow,
        isAnalyzingFlow,
        templateRepository.observeMusicTracks(),
        draftPreviewFlow
    ) { c, a, tracks, draftState -> DraftAndCapsBundle(c, a, tracks, draftState) }

    private data class DraftAndCapsBundle(
        val capabilities: DeviceCapabilities?,
        val isAnalyzing: Boolean,
        val musicTracks: List<com.shortfilm.domain.model.MusicTrack>,
        val draftPreviewState: DraftPreviewState
    )

    val uiState: StateFlow<FilmEditorUiState> = combine(
        projectRepository.observeProjectById(projectId),
        controlsFlow,
        combine(analyzedWindowsFlow, analyzedConfidenceFlow) { w, c -> w to c },
        capabilitiesAnalyzingAndTracksFlow
    ) { project, controls, windowsAndConfidence, bundle ->
        val (autoWindows, autoConfidence) = windowsAndConfidence
        val caps = bundle.capabilities
        val analyzing = bundle.isAnalyzing
        val musicTracks = bundle.musicTracks
        if (project == null) {
            return@combine FilmEditorUiState(
                isAnalyzing = false,
                project = null,
                capabilities = caps,
                draftPreviewState = bundle.draftPreviewState
            )
        }
        val effectiveRes = if (
            caps?.supports4K == false &&
            controls.selectedResolution == ExportResolution.UHD_4K
        ) {
            ExportResolution.FULL_HD_1080P
        } else {
            controls.selectedResolution
        }
        val activeSpec = project.activeProfileSpec
        val activeTrack = musicTracks.firstOrNull { it.id == activeSpec.musicTrackId }
        val previewBeatGrid = activeTrack
            ?.takeIf { BeatGridGenerator.isValidBpm(it.bpm) }
            ?.let {
                BeatGridGenerator.generateFromBpm(
                    bpm = it.bpm,
                    totalDurationMs = maxOf(activeSpec.targetDurationSec * 1_000L, 45_000L)
                )
            }
        val resolvedParams = EditorOptionsResolver.resolveForTimeline(project, controls)
        val timeline = timelineGenerator.generate(
            project = project,
            autoWindowsByTakeId = autoWindows,
            colorGradingOverride = resolvedParams.colorGradingOverride,
            lutIntensityOverride = resolvedParams.lutIntensityOverride,
            visualEffectsOverride = resolvedParams.visualEffectsOverride,
            speedOverridesByShotId = resolvedParams.speedOverridesByShotId,
            transitionOverridesByShotId = resolvedParams.transitionOverridesByShotId,
            transitionDurationOverridesMsByShotId = resolvedParams.transitionDurationOverridesMsByShotId,
            keepOriginalAudio = controls.keepOriginalAudio,
            showOpeningTitle = controls.showOpeningTitle,
            openingTitleOverride = controls.customOpeningTitle,
            openingSubtitleOverride = controls.customOpeningSubtitle,
            showClosingTitle = controls.showClosingTitle,
            closingTitleOverride = controls.customClosingTitle,
            closingSubtitleOverride = controls.customClosingSubtitle,
            shortEdgePx = effectiveRes.shortEdgePx,
            beatGrid = previewBeatGrid,
            analysisConfidenceByTakeId = autoConfidence
        )
        val safeClipIdx = controls.selectedClipIndex
            .coerceIn(0, (timeline.clips.size - 1).coerceAtLeast(0))

        FilmEditorUiState(
            isAnalyzing = analyzing,
            project = project,
            timeline = timeline,
            capabilities = caps,
            controls = controls.copy(
                selectedResolution = effectiveRes,
                selectedClipIndex = safeClipIdx
            ),
            draftPreviewState = bundle.draftPreviewState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FilmEditorUiState()
    )

    init {
        viewModelScope.launch {
            runCatching { capabilityManager.queryCapabilities() }
                .onSuccess { capabilitiesFlow.value = it }
        }
        viewModelScope.launch {
            projectRepository.observeProjectById(projectId).collect { project ->
                if (project != null) {
                    computeAutoWindowsForProject(project)
                }
            }
        }
    }

    private suspend fun computeAutoWindowsForProject(project: FilmProject) {
        isAnalyzingFlow.value = true
        val spec = project.activeProfileSpec
        val windows = mutableMapOf<String, Pair<Long, Long>>()
        val confidences = mutableMapOf<String, AnalysisConfidence>()
        for (pShot in project.shots) {
            val take = pShot.selectedTake ?: continue
            val targetMs = pShot.templateShot.effectiveDurationMs(spec)
            val res = sourceAnalyzer.analyzeBestSubClip(
                videoFilePath = take.localUri,
                sourceDurationMsHint = take.durationMs,
                targetDurationMs = targetMs,
                weights = pShot.templateShot.scoringWeights,
                expectedMovement = pShot.templateShot.cameraMovement,
                framingGuide = pShot.templateShot.framingGuide,
                shotType = pShot.templateShot.shotType
            )
            windows[take.id] = res.startMs to res.endMs
            confidences[take.id] = res.confidence
        }
        analyzedWindowsFlow.value = windows
        analyzedConfidenceFlow.value = confidences
        isAnalyzingFlow.value = false
    }

    private fun updateControls(invalidateDraft: Boolean = true, transform: (EditorControlsState) -> EditorControlsState) {
        controlsFlow.value = transform(controlsFlow.value)
        if (invalidateDraft) {
            dismissDraftPreview()
        }
    }

    fun switchExperienceMode(mode: ExperienceMode) {
        val current = uiState.value.project ?: return
        dismissDraftPreview()
        viewModelScope.launch {
            projectRepository.updateProjectConfig(
                projectId = current.id,
                experienceMode = mode,
                renderProfile = current.renderProfile,
                aspectRatio = current.aspectRatio
            )
        }
    }

    fun switchRenderProfile(profile: RenderProfile) {
        val current = uiState.value.project ?: return
        // Conserve les surcharges explicites d'intensité/effets si l'utilisateur les a posées ;
        // sinon (null), le changement de profil réapplique automatiquement les valeurs du JSON.
        updateControls { it.copy(colorGradingOverride = null) }
        viewModelScope.launch {
            projectRepository.updateProjectConfig(
                projectId = current.id,
                experienceMode = current.experienceMode,
                renderProfile = profile,
                aspectRatio = current.aspectRatio
            )
        }
    }

    fun selectColorGrading(profile: ColorGradingProfile?) {
        updateControls { it.copy(colorGradingOverride = profile) }
    }

    fun resetColorAndIntensityToAuto() {
        updateControls {
            it.copy(
                colorGradingOverride = null,
                lutIntensityOverride = null
            )
        }
    }

    fun setLutIntensity(intensity: Float) {
        updateControls { it.copy(lutIntensityOverride = intensity.coerceIn(0f, 1f)) }
    }

    fun resetLutIntensityToAuto() {
        updateControls { it.copy(lutIntensityOverride = null) }
    }

    fun resetVisualEffectsToAuto() {
        updateControls { it.copy(visualEffectsOverride = null) }
    }

    fun toggleVisualEffect(type: VisualEffectType, enabled: Boolean) {
        val specEffects = uiState.value.project?.activeProfileSpec?.visualEffects.orEmpty()
        val updated = EditorOptionsResolver.seedVisualEffectsMap(
            specEffects = specEffects,
            currentOverride = controlsFlow.value.visualEffectsOverride
        )
        if (enabled) {
            updated[type] = (updated[type]?.takeIf { it > 0.05f }) ?: 0.55f
        } else {
            updated.remove(type)
        }
        updateControls { it.copy(visualEffectsOverride = updated) }
    }

    fun setVisualEffectIntensity(type: VisualEffectType, intensity: Float) {
        val specEffects = uiState.value.project?.activeProfileSpec?.visualEffects.orEmpty()
        val clamped = intensity.coerceIn(0f, 1f)
        val updated = EditorOptionsResolver.seedVisualEffectsMap(
            specEffects = specEffects,
            currentOverride = controlsFlow.value.visualEffectsOverride
        )
        if (clamped <= 0.005f) {
            updated.remove(type)
        } else {
            updated[type] = clamped
        }
        updateControls { it.copy(visualEffectsOverride = updated) }
    }

    fun selectTransitionForShot(projectShotId: String, transitionType: TransitionType?) {
        val updated = controlsFlow.value.transitionOverridesByShotId.toMutableMap()
        if (transitionType == null) {
            updated.remove(projectShotId)
        } else {
            updated[projectShotId] = transitionType
        }
        updateControls { it.copy(transitionOverridesByShotId = updated) }
    }

    fun setTransitionDurationForShot(projectShotId: String, durationMs: Long?) {
        val updated = controlsFlow.value.transitionDurationOverridesMsByShotId.toMutableMap()
        if (durationMs == null) {
            updated.remove(projectShotId)
        } else {
            updated[projectShotId] = durationMs.coerceIn(200L, 700L)
        }
        updateControls { it.copy(transitionDurationOverridesMsByShotId = updated) }
    }

    fun selectSpeedForShot(projectShotId: String, speedProfile: SpeedProfile) {
        val updated = controlsFlow.value.speedOverridesByShotId.toMutableMap()
        updated[projectShotId] = speedProfile
        updateControls { it.copy(speedOverridesByShotId = updated) }
    }

    fun selectExportResolution(resolution: ExportResolution) {
        updateControls(invalidateDraft = false) { it.copy(selectedResolution = resolution) }
    }

    fun setMultiVersionExport(enabled: Boolean) {
        updateControls(invalidateDraft = false) { it.copy(multiVersionExport = enabled) }
    }

    fun setKeepOriginalAudio(keep: Boolean) {
        updateControls { it.copy(keepOriginalAudio = keep) }
    }

    fun setShowOpeningTitle(show: Boolean) {
        updateControls { it.copy(showOpeningTitle = show) }
    }

    fun setCustomOpeningTitle(value: String) {
        updateControls { it.copy(customOpeningTitle = value) }
    }

    fun setCustomOpeningSubtitle(value: String) {
        updateControls { it.copy(customOpeningSubtitle = value) }
    }

    fun setShowClosingTitle(show: Boolean) {
        updateControls { it.copy(showClosingTitle = show) }
    }

    fun setCustomClosingTitle(value: String) {
        updateControls { it.copy(customClosingTitle = value) }
    }

    fun setCustomClosingSubtitle(value: String) {
        updateControls { it.copy(customClosingSubtitle = value) }
    }

    fun selectClipIndex(index: Int) {
        updateControls(invalidateDraft = false) { it.copy(selectedClipIndex = index) }
    }

    fun generateDraftPreview() {
        val project = uiState.value.project ?: return
        if (draftPreviewJob?.isActive == true) return
        val options = EditorOptionsResolver.buildRenderOptions(
            project = project,
            controls = controlsFlow.value,
            shortEdgePx = 540
        )
        draftPreviewJob = viewModelScope.launch {
            draftPreviewFlow.value = DraftPreviewState.Rendering(progressPercent = 0)
            try {
                when (
                    val res = filmRenderEngine.renderDraftPreviewMp4(
                        projectId = project.id,
                        options = options,
                        onProgressPct = { pct ->
                            draftPreviewFlow.value = DraftPreviewState.Rendering(pct)
                        }
                    )
                ) {
                    is AppResult.Success -> {
                        draftPreviewFlow.value = DraftPreviewState.Ready(res.data.absolutePath)
                    }
                    is AppResult.Error -> {
                        draftPreviewFlow.value = DraftPreviewState.Error(res.message)
                    }
                }
            } catch (_: CancellationException) {
                draftPreviewFlow.value = DraftPreviewState.Idle
            }
        }
    }

    fun dismissDraftPreview() {
        draftPreviewJob?.cancel()
        draftPreviewJob = null
        draftPreviewFlow.value = DraftPreviewState.Idle
    }

    fun updateCustomTrim(projectShotId: String, startMs: Long, endMs: Long) {
        dismissDraftPreview()
        viewModelScope.launch {
            projectRepository.updateShotCustomTrim(projectId, projectShotId, startMs, endMs)
        }
    }

    fun resetCustomTrimToAuto(projectShotId: String) {
        dismissDraftPreview()
        viewModelScope.launch {
            projectRepository.updateShotCustomTrim(projectId, projectShotId, null, null)
        }
    }

    fun selectTakeForShot(projectShotId: String, takeId: String) {
        dismissDraftPreview()
        viewModelScope.launch {
            projectRepository.selectPreferredTake(projectId, projectShotId, takeId)
        }
    }

    override fun onCleared() {
        draftPreviewJob?.cancel()
        super.onCleared()
    }
}
