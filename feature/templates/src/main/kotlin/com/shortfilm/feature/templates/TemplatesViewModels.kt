package com.shortfilm.feature.templates

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplatePackInfo
import com.shortfilm.domain.model.TemplatePackSyncState
import com.shortfilm.domain.repository.SettingsRepository
import com.shortfilm.domain.repository.TemplatePackManager
import com.shortfilm.domain.repository.TemplateRepository
import com.shortfilm.domain.usecase.CreateProjectFromTemplateUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TemplatesCatalogUiState(
    val selectedCategory: TemplateCategory? = null,
    val previewProfile: RenderProfile = RenderProfile.CINEMATIC,
    val templates: List<FilmTemplate> = emptyList(),
    val downloadablePacks: List<TemplatePackInfo> = emptyList(),
    val packSyncState: TemplatePackSyncState = TemplatePackSyncState.Idle
)

@HiltViewModel
class TemplatesCatalogViewModel @Inject constructor(
    private val templateRepository: TemplateRepository,
    settingsRepository: SettingsRepository,
    private val templatePackManager: TemplatePackManager,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val initialCategory = savedStateHandle.get<String>("category")
        ?.takeIf { it.isNotBlank() }
        ?.let(TemplateCategory::fromId)

    private val selectedCategory = MutableStateFlow(initialCategory)
    private val previewProfileOverride = MutableStateFlow<RenderProfile?>(null)

    val uiState: StateFlow<TemplatesCatalogUiState> = combine(
        templateRepository.observeTemplates(),
        selectedCategory,
        previewProfileOverride,
        settingsRepository.userSettings,
        combine(
            templatePackManager.observeAvailablePacks(),
            templatePackManager.observeSyncState()
        ) { packs, sync -> packs to sync }
    ) { allTemplates, category, profileOverride, settings, packMeta ->
        val (packs, sync) = packMeta
        val profile = profileOverride ?: settings.preferredRenderProfile
        val filtered = if (category == null) {
            allTemplates
        } else {
            allTemplates.filter { it.category == category }
        }
        TemplatesCatalogUiState(
            selectedCategory = category,
            previewProfile = profile,
            templates = filtered,
            downloadablePacks = packs,
            packSyncState = sync
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TemplatesCatalogUiState(selectedCategory = initialCategory)
    )

    fun selectCategory(category: TemplateCategory?) {
        selectedCategory.value = category
    }

    fun selectPreviewProfile(profile: RenderProfile) {
        previewProfileOverride.value = profile
    }

    fun requestDownloadPack(pack: TemplatePackInfo) {
        templatePackManager.schedulePackDownload(pack.id)
    }
}

data class TemplateDetailUiState(
    val template: FilmTemplate? = null,
    val selectedProfile: RenderProfile = RenderProfile.CINEMATIC,
    val selectedMode: ExperienceMode = ExperienceMode.QUICK_CINEMA,
    val selectedRatio: AspectRatio = AspectRatio.VERTICAL_9_16,
    val isCreatingProject: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class TemplateDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    templateRepository: TemplateRepository,
    private val settingsRepository: SettingsRepository,
    private val createProjectUseCase: CreateProjectFromTemplateUseCase
) : ViewModel() {

    private val templateId: String = checkNotNull(savedStateHandle["templateId"])

    private val selectedProfile = MutableStateFlow<RenderProfile?>(null)
    private val selectedMode = MutableStateFlow<ExperienceMode?>(null)
    private val selectedRatio = MutableStateFlow<AspectRatio?>(null)
    private val isCreating = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<TemplateDetailUiState> = combine(
        templateRepository.observeTemplateById(templateId),
        settingsRepository.userSettings,
        selectedProfile,
        selectedMode,
        combine(selectedRatio, isCreating, errorMessage) { r, c, e -> Triple(r, c, e) }
    ) { template, settings, profileOpt, modeOpt, extras ->
        val (ratioOpt, creating, err) = extras

        val effectiveProfile = profileOpt ?: template?.defaultRenderProfile ?: settings.preferredRenderProfile
        val effectiveMode = modeOpt ?: settings.defaultExperienceMode
        val allowedRatios = template?.profileSpec(effectiveProfile)?.supportedRatios
            ?: template?.supportedAspectRatios
            ?: listOf(AspectRatio.VERTICAL_9_16)
        val effectiveRatio = ratioOpt?.takeIf { it in allowedRatios }
            ?: settings.preferredAspectRatio.takeIf { it in allowedRatios }
            ?: allowedRatios.first()

        TemplateDetailUiState(
            template = template,
            selectedProfile = effectiveProfile,
            selectedMode = effectiveMode,
            selectedRatio = effectiveRatio,
            isCreatingProject = creating,
            errorMessage = err
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TemplateDetailUiState()
    )

    fun onSelectProfile(profile: RenderProfile) {
        selectedProfile.value = profile
    }

    fun onSelectMode(mode: ExperienceMode) {
        selectedMode.value = mode
    }

    fun onSelectRatio(ratio: AspectRatio) {
        selectedRatio.value = ratio
    }

    fun createProjectAndProceed(
        customTitle: String?,
        onProjectCreated: (String) -> Unit
    ) {
        val current = uiState.value
        val template = current.template ?: return
        if (current.isCreatingProject) return

        viewModelScope.launch {
            isCreating.value = true
            errorMessage.value = null
            val result = createProjectUseCase(
                templateId = template.id,
                customTitle = customTitle,
                experienceMode = current.selectedMode,
                renderProfile = current.selectedProfile,
                aspectRatio = current.selectedRatio
            )
            isCreating.value = false
            when (result) {
                is AppResult.Success -> onProjectCreated(result.data)
                is AppResult.Error -> errorMessage.value = result.message
            }
        }
    }
}
