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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MyFilmsUiState(
    val isLoading: Boolean = true,
    val projects: List<FilmProject> = emptyList()
)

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
