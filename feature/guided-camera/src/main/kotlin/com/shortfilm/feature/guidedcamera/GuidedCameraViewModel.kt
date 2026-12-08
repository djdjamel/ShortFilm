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

sealed interface CameraStatusMessage {
    data class Recorded(val takeNumber: Int, val scorePct: Int, val recommendationLabel: String) : CameraStatusMessage
    data class Imported(val takeNumber: Int, val scorePct: Int) : CameraStatusMessage
    data class PreferredSelected(val takeNumber: Int) : CameraStatusMessage
    data class Deleted(val takeNumber: Int) : CameraStatusMessage
    data class RawError(val message: String) : CameraStatusMessage
}

data class GuidedCameraUiState(
    val project: FilmProject? = null,
    val activeShotIndex: Int = 0,
    val capabilities: DeviceCapabilities? = null,
    val previewingTake: VideoTake? = null,
    val statusMessage: CameraStatusMessage? = null,
    val lastTakeRecommendation: ShotRecommendation? = null,
    val isImportingTake: Boolean = false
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
    private val statusMessageFlow = MutableStateFlow<CameraStatusMessage?>(null)
    private val recommendationFlow = MutableStateFlow<ShotRecommendation?>(null)
    private val isImportingFlow = MutableStateFlow(false)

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
        combine(
            projectRepository.observeProjectById(projectId),
            capabilitiesFlow,
            previewingTakeFlow
        ) { project, caps, previewTake -> Triple(project, caps, previewTake) },
        statusMessageFlow,
        recommendationFlow,
        isImportingFlow
    ) { (project, caps, previewTake), msg, rec, isImporting ->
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
            lastTakeRecommendation = rec,
            isImportingTake = isImporting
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
                    statusMessageFlow.value = CameraStatusMessage.Recorded(
                        takeNumber = takeNum,
                        scorePct = qualityScore.toInt(),
                        recommendationLabel = recommendation.labelFr
                    )
                }
                is AppResult.Error -> {
                    statusMessageFlow.value = CameraStatusMessage.RawError(res.message)
                }
            }
        }
    }

    fun dismissRecommendation() {
        recommendationFlow.value = null
    }

    fun onRecordingError(message: String) {
        statusMessageFlow.value = CameraStatusMessage.RawError(message)
    }

    fun importVideoForCurrentShot(contentUri: String) {
        if (isImportingFlow.value) return
        val state = uiState.value
        val project = state.project ?: return
        val shot = state.activeProjectShot ?: return

        viewModelScope.launch {
            isImportingFlow.value = true
            try {
                when (val res = projectRepository.importTakeFromContentUri(project.id, shot.id, contentUri)) {
                    is AppResult.Success -> {
                        val scoreInt = res.data.qualityScore?.toInt() ?: 0
                        recommendationFlow.value = null
                        statusMessageFlow.value = CameraStatusMessage.Imported(
                            takeNumber = res.data.takeNumber,
                            scorePct = scoreInt
                        )
                    }
                    is AppResult.Error -> {
                        statusMessageFlow.value = CameraStatusMessage.RawError(res.message)
                    }
                }
            } finally {
                isImportingFlow.value = false
            }
        }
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
            statusMessageFlow.value = CameraStatusMessage.PreferredSelected(take.takeNumber)
        }
    }

    fun deleteTake(take: VideoTake) {
        val project = uiState.value.project ?: return
        viewModelScope.launch {
            if (previewingTakeFlow.value?.id == take.id) {
                previewingTakeFlow.value = null
            }
            projectRepository.deleteTake(project.id, take.projectShotId, take.id)
            statusMessageFlow.value = CameraStatusMessage.Deleted(take.takeNumber)
        }
    }
}
