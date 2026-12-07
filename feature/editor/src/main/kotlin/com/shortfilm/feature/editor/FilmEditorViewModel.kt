package com.shortfilm.feature.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.core.camera.DeviceCapabilityManager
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
import com.shortfilm.engine.timeline.BeatGridGenerator
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EditorControlsState(
    val colorGradingOverride: ColorGradingProfile? = null,
    val lutIntensityOverride: Float? = null,
    val visualEffectsOverride: Map<VisualEffectType, Float>? = null,
    val speedOverridesByShotId: Map<String, SpeedProfile> = emptyMap(),
    val transitionOverridesByShotId: Map<String, TransitionType> = emptyMap(),
    val transitionDurationOverridesMsByShotId: Map<String, Long> = emptyMap(),
    val keepOriginalAudio: Boolean = false,
    val showOpeningTitle: Boolean = true,
    val selectedResolution: ExportResolution = ExportResolution.FULL_HD_1080P,
    val multiVersionExport: Boolean = false,
    val selectedClipIndex: Int = 0
)

data class FilmEditorUiState(
    val isAnalyzing: Boolean = true,
    val project: FilmProject? = null,
    val timeline: FilmTimeline? = null,
    val capabilities: DeviceCapabilities? = null,
    val controls: EditorControlsState = EditorControlsState()
)

@HiltViewModel
class FilmEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projectRepository: ProjectRepository,
    templateRepository: TemplateRepository,
    private val sourceAnalyzer: SourceAnalyzer,
    private val timelineGenerator: TimelineGenerator,
    private val capabilityManager: DeviceCapabilityManager
) : ViewModel() {

    val projectId: String = checkNotNull(savedStateHandle["projectId"])

    private val controlsFlow = MutableStateFlow(EditorControlsState())
    private val analyzedWindowsFlow = MutableStateFlow<Map<String, Pair<Long, Long>>>(emptyMap())
    private val analyzedConfidenceFlow = MutableStateFlow<Map<String, AnalysisConfidence>>(emptyMap())
    private val capabilitiesFlow = MutableStateFlow<DeviceCapabilities?>(null)
    private val isAnalyzingFlow = MutableStateFlow(true)

    private val capabilitiesAnalyzingAndTracksFlow = combine(
        capabilitiesFlow,
        isAnalyzingFlow,
        templateRepository.observeMusicTracks()
    ) { c, a, tracks -> Triple(c, a, tracks) }

    val uiState: StateFlow<FilmEditorUiState> = combine(
        projectRepository.observeProjectById(projectId),
        controlsFlow,
        combine(analyzedWindowsFlow, analyzedConfidenceFlow) { w, c -> w to c },
        capabilitiesAnalyzingAndTracksFlow
    ) { project, controls, windowsAndConfidence, capsTracks ->
        val (autoWindows, autoConfidence) = windowsAndConfidence
        val (caps, analyzing, musicTracks) = capsTracks
        if (project == null) {
            return@combine FilmEditorUiState(
                isAnalyzing = false,
                project = null,
                capabilities = caps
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
            )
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

    fun switchExperienceMode(mode: ExperienceMode) {
        val current = uiState.value.project ?: return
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
        controlsFlow.value = controlsFlow.value.copy(colorGradingOverride = null)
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
        controlsFlow.value = controlsFlow.value.copy(colorGradingOverride = profile)
    }

    fun resetColorAndIntensityToAuto() {
        controlsFlow.value = controlsFlow.value.copy(
            colorGradingOverride = null,
            lutIntensityOverride = null
        )
    }

    fun setLutIntensity(intensity: Float) {
        controlsFlow.value = controlsFlow.value.copy(lutIntensityOverride = intensity.coerceIn(0f, 1f))
    }

    fun resetLutIntensityToAuto() {
        controlsFlow.value = controlsFlow.value.copy(lutIntensityOverride = null)
    }

    fun resetVisualEffectsToAuto() {
        controlsFlow.value = controlsFlow.value.copy(visualEffectsOverride = null)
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
        controlsFlow.value = controlsFlow.value.copy(visualEffectsOverride = updated)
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
        controlsFlow.value = controlsFlow.value.copy(visualEffectsOverride = updated)
    }

    fun selectTransitionForShot(projectShotId: String, transitionType: TransitionType?) {
        val updated = controlsFlow.value.transitionOverridesByShotId.toMutableMap()
        if (transitionType == null) {
            updated.remove(projectShotId)
        } else {
            updated[projectShotId] = transitionType
        }
        controlsFlow.value = controlsFlow.value.copy(transitionOverridesByShotId = updated)
    }

    fun setTransitionDurationForShot(projectShotId: String, durationMs: Long?) {
        val updated = controlsFlow.value.transitionDurationOverridesMsByShotId.toMutableMap()
        if (durationMs == null) {
            updated.remove(projectShotId)
        } else {
            updated[projectShotId] = durationMs.coerceIn(200L, 700L)
        }
        controlsFlow.value = controlsFlow.value.copy(transitionDurationOverridesMsByShotId = updated)
    }

    fun selectSpeedForShot(projectShotId: String, speedProfile: SpeedProfile) {
        val updated = controlsFlow.value.speedOverridesByShotId.toMutableMap()
        updated[projectShotId] = speedProfile
        controlsFlow.value = controlsFlow.value.copy(speedOverridesByShotId = updated)
    }

    fun selectExportResolution(resolution: ExportResolution) {
        controlsFlow.value = controlsFlow.value.copy(selectedResolution = resolution)
    }

    fun setMultiVersionExport(enabled: Boolean) {
        controlsFlow.value = controlsFlow.value.copy(multiVersionExport = enabled)
    }

    fun setKeepOriginalAudio(keep: Boolean) {
        controlsFlow.value = controlsFlow.value.copy(keepOriginalAudio = keep)
    }

    fun setShowOpeningTitle(show: Boolean) {
        controlsFlow.value = controlsFlow.value.copy(showOpeningTitle = show)
    }

    fun selectClipIndex(index: Int) {
        controlsFlow.value = controlsFlow.value.copy(selectedClipIndex = index)
    }

    fun updateCustomTrim(projectShotId: String, startMs: Long, endMs: Long) {
        viewModelScope.launch {
            projectRepository.updateShotCustomTrim(projectId, projectShotId, startMs, endMs)
        }
    }

    fun resetCustomTrimToAuto(projectShotId: String) {
        viewModelScope.launch {
            projectRepository.updateShotCustomTrim(projectId, projectShotId, null, null)
        }
    }

    fun selectTakeForShot(projectShotId: String, takeId: String) {
        viewModelScope.launch {
            projectRepository.selectPreferredTake(projectId, projectShotId, takeId)
        }
    }
}
