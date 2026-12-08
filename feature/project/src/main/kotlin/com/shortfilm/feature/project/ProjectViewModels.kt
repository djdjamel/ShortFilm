package com.shortfilm.feature.project

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.RenderJob
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.domain.repository.RenderJobRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.shortfilm.core.common.AppResult
import javax.inject.Inject

data class MyFilmsUiState(
    val isLoading: Boolean = true,
    val projects: List<FilmProject> = emptyList()
)

sealed interface ImportStatusMessage {
    data class Imported(val takeNumber: Int, val scorePct: Int) : ImportStatusMessage
    data class Error(val detail: String) : ImportStatusMessage
}

@HiltViewModel
class MyFilmsViewModel @Inject constructor(
    private val projectRepository: ProjectRepository
) : ViewModel() {

    val uiState: StateFlow<MyFilmsUiState> = projectRepository.observeAllProjects()
        .map { MyFilmsUiState(isLoading = false, projects = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MyFilmsUiState()
        )

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            projectRepository.deleteProject(projectId)
        }
    }
}

@HiltViewModel
class ProjectPreparationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projectRepository: ProjectRepository,
    renderJobRepository: RenderJobRepository
) : ViewModel() {

    private val projectId: String = checkNotNull(savedStateHandle["projectId"])

    val projectState: StateFlow<FilmProject?> = projectRepository.observeProjectById(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    val latestInterruptedJob: StateFlow<RenderJob?> =
        renderJobRepository.observeLatestInterruptedJob(projectId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null
            )

    private val _isImportingTake = MutableStateFlow(false)
    val isImportingTake: StateFlow<Boolean> = _isImportingTake.asStateFlow()

    private val _importStatusMessage = MutableStateFlow<ImportStatusMessage?>(null)
    val importStatusMessage: StateFlow<ImportStatusMessage?> = _importStatusMessage.asStateFlow()

    fun clearImportStatusMessage() {
        _importStatusMessage.value = null
    }

    fun importVideoForShot(projectShotId: String, contentUri: String) {
        if (_isImportingTake.value) return
        viewModelScope.launch {
            _isImportingTake.value = true
            try {
                when (val result = projectRepository.importTakeFromContentUri(projectId, projectShotId, contentUri)) {
                    is AppResult.Success -> {
                        val scoreInt = result.data.qualityScore?.toInt() ?: 0
                        _importStatusMessage.value = ImportStatusMessage.Imported(
                            takeNumber = result.data.takeNumber,
                            scorePct = scoreInt
                        )
                    }
                    is AppResult.Error -> {
                        _importStatusMessage.value = ImportStatusMessage.Error(result.message)
                    }
                }
            } finally {
                _isImportingTake.value = false
            }
        }
    }

    fun selectShotIndex(index: Int) {
        viewModelScope.launch {
            projectRepository.updateCurrentShotIndex(projectId, index)
        }
    }

    fun switchRenderProfile(profile: RenderProfile) {
        val current = projectState.value ?: return
        viewModelScope.launch {
            projectRepository.updateProjectConfig(
                projectId = current.id,
                experienceMode = current.experienceMode,
                renderProfile = profile,
                aspectRatio = current.aspectRatio
            )
        }
    }

    fun deleteCurrentProject(onDeleted: () -> Unit) {
        viewModelScope.launch {
            projectRepository.deleteProject(projectId)
            onDeleted()
        }
    }
}
