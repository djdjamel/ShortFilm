package com.shortfilm.feature.guidedcamera

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.core.camera.DeviceCapabilityManager
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.DeviceCapabilities
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.ShotRecommendation
import com.shortfilm.domain.model.VideoTake
import com.shortfilm.domain.repository.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class GuidedCameraUiState(
    val project: FilmProject? = null,
    val activeShotIndex: Int = 0,
    val capabilities: DeviceCapabilities? = null,
    val previewingTake: VideoTake? = null,
    val statusMessage: String? = null,
    val lastTakeRecommendation: ShotRecommendation? = null
) {
    val activeProjectShot: ProjectShot?
        get() = project?.shots?.getOrNull(
            activeShotIndex.coerceIn(0, (project.shots.size - 1).coerceAtLeast(0))
        )
}

@HiltViewModel
class GuidedCameraViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projectRepository: ProjectRepository,
    private val capabilityManager: DeviceCapabilityManager
) : ViewModel() {

    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    private val initialShotArg: Int? = savedStateHandle.get<Int>("shotIndex")?.takeIf { it >= 0 }

    private val capabilitiesFlow = MutableStateFlow<DeviceCapabilities?>(null)
    private val previewingTakeFlow = MutableStateFlow<VideoTake?>(null)
    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val recommendationFlow = MutableStateFlow<ShotRecommendation?>(null)

    init {
        viewModelScope.launch {
            if (initialShotArg != null) {
                projectRepository.updateCurrentShotIndex(projectId, initialShotArg)
            }
            runCatching { capabilityManager.queryCapabilities() }
                .onSuccess { capabilitiesFlow.value = it }
        }
    }

    val uiState: StateFlow<GuidedCameraUiState> = combine(
        projectRepository.observeProjectById(projectId),
        capabilitiesFlow,
        previewingTakeFlow,
        statusMessageFlow,
        recommendationFlow
    ) { project, caps, previewTake, msg, rec ->
        val safeIdx = if (project != null && project.shots.isNotEmpty()) {
            project.currentShotIndex.coerceIn(0, project.shots.lastIndex)
        } else {
            0
        }
        GuidedCameraUiState(
            project = project,
            activeShotIndex = safeIdx,
            capabilities = caps,
            previewingTake = previewTake,
            statusMessage = msg,
            lastTakeRecommendation = rec
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GuidedCameraUiState()
    )

    fun prepareOutputFileForCurrentShot(): File? {
        val state = uiState.value
        val project = state.project ?: return null
        val shot = state.activeProjectShot ?: return null
        return File(projectRepository.prepareNextTakeFilePath(project.id, shot.id))
    }

    fun onRecordingFinished(
        file: File,
        qualityScore: Float,
        recommendation: ShotRecommendation = ShotRecommendation.GOOD_TAKE
    ) {
        val state = uiState.value
        val project = state.project ?: return
        val shot = state.activeProjectShot ?: return

        viewModelScope.launch {
            when (val res = projectRepository.registerRecordedTake(project.id, shot.id, file.absolutePath, qualityScore)) {
                is AppResult.Success -> {
                    val takeNum = res.data.takeNumber
                    recommendationFlow.value = recommendation
                    statusMessageFlow.value = "Take $takeNum enregistrée (${qualityScore.toInt()}% · ${recommendation.labelFr})"
                }
                is AppResult.Error -> {
                    statusMessageFlow.value = res.message
                }
            }
        }
    }

    fun dismissRecommendation() {
        recommendationFlow.value = null
    }

    fun onRecordingError(message: String) {
        statusMessageFlow.value = message
    }

    fun clearStatusMessage() {
        statusMessageFlow.value = null
    }

    fun selectShotIndex(newIndex: Int) {
        val project = uiState.value.project ?: return
        if (project.shots.isEmpty()) return
        val clamped = newIndex.coerceIn(0, project.shots.lastIndex)
        viewModelScope.launch {
            projectRepository.updateCurrentShotIndex(project.id, clamped)
        }
    }

    fun goToPreviousShot() {
        selectShotIndex(uiState.value.activeShotIndex - 1)
    }

    fun goToNextShot() {
        selectShotIndex(uiState.value.activeShotIndex + 1)
    }

    fun openTakePreview(take: VideoTake) {
        previewingTakeFlow.value = take
    }

    fun closeTakePreview() {
        previewingTakeFlow.value = null
    }

    fun markTakeAsPreferred(take: VideoTake) {
        val project = uiState.value.project ?: return
        viewModelScope.launch {
            projectRepository.selectPreferredTake(project.id, take.projectShotId, take.id)
            statusMessageFlow.value = "Take ${take.takeNumber} définie comme prise retenue"
        }
    }

    fun deleteTake(take: VideoTake) {
        val project = uiState.value.project ?: return
        viewModelScope.launch {
            if (previewingTakeFlow.value?.id == take.id) {
                previewingTakeFlow.value = null
            }
            projectRepository.deleteTake(project.id, take.projectShotId, take.id)
            statusMessageFlow.value = "Take ${take.takeNumber} supprimée"
        }
    }
}
