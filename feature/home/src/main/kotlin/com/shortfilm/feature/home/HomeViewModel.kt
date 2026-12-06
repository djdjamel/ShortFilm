package com.shortfilm.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.UserSettings
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.domain.repository.SettingsRepository
import com.shortfilm.domain.repository.TemplateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = true,
    val featuredTemplates: List<FilmTemplate> = emptyList(),
    val recentProject: FilmProject? = null,
    val preferredProfile: RenderProfile = RenderProfile.CINEMATIC
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    templateRepository: TemplateRepository,
    private val projectRepository: ProjectRepository,
    settingsRepository: SettingsRepository
) : ViewModel() {

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            projectRepository.deleteProject(projectId)
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        templateRepository.observeTemplates(),
        projectRepository.observeRecentActiveProject(),
        settingsRepository.userSettings
    ) { templates, recentProject, settings: UserSettings ->
        HomeUiState(
            isLoading = false,
            featuredTemplates = templates,
            recentProject = recentProject,
            preferredProfile = settings.preferredRenderProfile
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )
}
