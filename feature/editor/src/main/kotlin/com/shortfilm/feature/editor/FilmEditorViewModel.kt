package com.shortfilm.feature.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.core.camera.DeviceCapabilityManager
import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DeviceCapabilities
import com.shortfilm.domain.model.EntitlementState
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.ExportResolution
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.PremiumFeature
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.repository.EntitlementManager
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
    val speedOverridesByShotId: Map<String, SpeedProfile> = emptyMap(),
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
    val controls: EditorControlsState = EditorControlsState(),
    val entitlement: EntitlementState = EntitlementState(),
    val lockedFeaturePrompt: PremiumFeature? = null
)

@HiltViewModel
class FilmEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projectRepository: ProjectRepository,
    templateRepository: TemplateRepository,
    private val sourceAnalyzer: SourceAnalyzer,
    private val timelineGenerator: TimelineGenerator,
    private val capabilityManager: DeviceCapabilityManager,
    private val entitlementManager: EntitlementManager
) : ViewModel() {

    val projectId: String = checkNotNull(savedStateHandle["projectId"])

    private val controlsFlow = MutableStateFlow(EditorControlsState())
    private val analyzedWindowsFlow = MutableStateFlow<Map<String, Pair<Long, Long>>>(emptyMap())
    private val analyzedConfidenceFlow = MutableStateFlow<Map<String, AnalysisConfidence>>(emptyMap())
    private val capabilitiesFlow = MutableStateFlow<DeviceCapabilities?>(null)
    private val isAnalyzingFlow = MutableStateFlow(true)
    private val lockedFeaturePromptFlow = MutableStateFlow<PremiumFeature?>(null)

    private val capabilitiesAnalyzingAndTracksFlow = combine(
        capabilitiesFlow,
        isAnalyzingFlow,
        templateRepository.observeMusicTracks()
    ) { c, a, tracks -> Triple(c, a, tracks) }
    private val entitlementAndPromptFlow = combine(
        entitlementManager.entitlementState,
        lockedFeaturePromptFlow
    ) { ent, prompt -> ent to prompt }

    val uiState: StateFlow<FilmEditorUiState> = combine(
        projectRepository.observeProjectById(projectId),
        controlsFlow,
        combine(analyzedWindowsFlow, analyzedConfidenceFlow) { w, c -> w to c },
        capabilitiesAnalyzingAndTracksFlow,
        entitlementAndPromptFlow
    ) { project, controls, windowsAndConfidence, capsTracks, entPrompt ->
        val (autoWindows, autoConfidence) = windowsAndConfidence
        val (caps, analyzing, musicTracks) = capsTracks
        val (ent, prompt) = entPrompt
        if (project == null) {
            return@combine FilmEditorUiState(
                isAnalyzing = false,
                project = null,
                capabilities = caps,
                entitlement = ent,
                lockedFeaturePrompt = prompt
            )
        }
        val effectiveRes = if (
            (caps?.supports4K == false || !ent.canUseResolution(controls.selectedResolution)) &&
            controls.selectedResolution == ExportResolution.UHD_4K
        ) {
            ExportResolution.FULL_HD_1080P
        } else {
            controls.selectedResolution
        }
        val effectiveMultiVersion = controls.multiVersionExport && ent.canExportMultiVersion()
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
        val timeline = timelineGenerator.generate(
            project = project,
            autoWindowsByTakeId = autoWindows,
            colorGradingOverride = controls.colorGradingOverride,
            speedOverridesByShotId = controls.speedOverridesByShotId,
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
                multiVersionExport = effectiveMultiVersion,
                selectedClipIndex = safeClipIdx
            ),
            entitlement = ent,
            lockedFeaturePrompt = prompt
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

    fun selectColorGrading(profile: ColorGradingProfile) {
        if (!uiState.value.entitlement.canUseColorGrading(profile)) {
            lockedFeaturePromptFlow.value = PremiumFeature.LUT_PRO
            return
        }
        controlsFlow.value = controlsFlow.value.copy(colorGradingOverride = profile)
    }

    fun selectSpeedForShot(projectShotId: String, speedProfile: SpeedProfile) {
        val updated = controlsFlow.value.speedOverridesByShotId.toMutableMap()
        updated[projectShotId] = speedProfile
        controlsFlow.value = controlsFlow.value.copy(speedOverridesByShotId = updated)
    }

    fun selectExportResolution(resolution: ExportResolution) {
        if (!uiState.value.entitlement.canUseResolution(resolution)) {
            lockedFeaturePromptFlow.value = PremiumFeature.EXPORT_4K
            return
        }
        controlsFlow.value = controlsFlow.value.copy(selectedResolution = resolution)
    }

    fun setMultiVersionExport(enabled: Boolean) {
        if (enabled && !uiState.value.entitlement.canExportMultiVersion()) {
            lockedFeaturePromptFlow.value = PremiumFeature.MULTI_VERSION_EXPORT
            return
        }
        controlsFlow.value = controlsFlow.value.copy(multiVersionExport = enabled)
    }

    fun dismissUpgradePrompt() {
        lockedFeaturePromptFlow.value = null
    }

    fun activateProFromPrompt() {
        viewModelScope.launch {
            entitlementManager.activateProPlan()
            lockedFeaturePromptFlow.value = null
        }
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
