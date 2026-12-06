package com.shortfilm.feature.templates

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.EntitlementState
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.PremiumFeature
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplatePackInfo
import com.shortfilm.domain.model.TemplatePackSyncState
import com.shortfilm.domain.repository.EntitlementManager
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.domain.repository.SettingsRepository
import com.shortfilm.domain.repository.TemplatePackManager
import com.shortfilm.domain.repository.TemplateRepository
import com.shortfilm.domain.usecase.CreateProjectFromTemplateUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TemplatesCatalogUiState(
    val selectedCategory: TemplateCategory? = null,
    val previewProfile: RenderProfile = RenderProfile.CINEMATIC,
    val templates: List<FilmTemplate> = emptyList(),
    val entitlement: EntitlementState = EntitlementState(),
    val downloadablePacks: List<TemplatePackInfo> = emptyList(),
    val packSyncState: TemplatePackSyncState = TemplatePackSyncState.Idle,
    val lockedFeaturePrompt: PremiumFeature? = null
)

@HiltViewModel
class TemplatesCatalogViewModel @Inject constructor(
    private val templateRepository: TemplateRepository,
    settingsRepository: SettingsRepository,
    private val entitlementManager: EntitlementManager,
    private val templatePackManager: TemplatePackManager,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val initialCategory = savedStateHandle.get<String>("category")
        ?.takeIf { it.isNotBlank() }
        ?.let(TemplateCategory::fromId)

    private val selectedCategory = MutableStateFlow(initialCategory)
    private val previewProfileOverride = MutableStateFlow<RenderProfile?>(null)
    private val lockedPromptFlow = MutableStateFlow<PremiumFeature?>(null)

    val uiState: StateFlow<TemplatesCatalogUiState> = combine(
        templateRepository.observeTemplates(),
        selectedCategory,
        previewProfileOverride,
        settingsRepository.userSettings,
        combine(
            entitlementManager.entitlementState,
            templatePackManager.observeAvailablePacks(),
            templatePackManager.observeSyncState(),
            lockedPromptFlow
        ) { ent, packs, sync, prompt ->
            listOf<Any?>(ent, packs, sync, prompt)
        }
    ) { allTemplates, category, profileOverride, settings, meta ->
        val ent = meta[0] as EntitlementState
        @Suppress("UNCHECKED_CAST")
        val packs = meta[1] as List<TemplatePackInfo>
        val sync = meta[2] as TemplatePackSyncState
        val prompt = meta[3] as PremiumFeature?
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
            entitlement = ent,
            downloadablePacks = packs,
            packSyncState = sync,
            lockedFeaturePrompt = prompt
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
        if (pack.isPremium && !uiState.value.entitlement.isPro) {
            lockedPromptFlow.value = PremiumFeature.TEMPLATE_PRO
            return
        }
        templatePackManager.schedulePackDownload(pack.id)
    }

    fun dismissUpgradePrompt() {
        lockedPromptFlow.value = null
    }

    fun activateProFromPrompt() {
        viewModelScope.launch {
            entitlementManager.activateProPlan()
            lockedPromptFlow.value = null
        }
    }
}

data class TemplateDetailUiState(
    val template: FilmTemplate? = null,
    val selectedProfile: RenderProfile = RenderProfile.CINEMATIC,
    val selectedMode: ExperienceMode = ExperienceMode.QUICK_CINEMA,
    val selectedRatio: AspectRatio = AspectRatio.VERTICAL_9_16,
    val isCreatingProject: Boolean = false,
    val errorMessage: String? = null,
    val entitlement: EntitlementState = EntitlementState(),
    val activeProjectsCount: Int = 0,
    val lockedFeaturePrompt: PremiumFeature? = null
)

@HiltViewModel
class TemplateDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    templateRepository: TemplateRepository,
    projectRepository: ProjectRepository,
    private val entitlementManager: EntitlementManager,
    private val settingsRepository: SettingsRepository,
    private val createProjectUseCase: CreateProjectFromTemplateUseCase
) : ViewModel() {

    private val templateId: String = checkNotNull(savedStateHandle["templateId"])

    private val selectedProfile = MutableStateFlow<RenderProfile?>(null)
    private val selectedMode = MutableStateFlow<ExperienceMode?>(null)
    private val selectedRatio = MutableStateFlow<AspectRatio?>(null)
    private val isCreating = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val lockedPromptFlow = MutableStateFlow<PremiumFeature?>(null)

    val uiState: StateFlow<TemplateDetailUiState> = combine(
        templateRepository.observeTemplateById(templateId),
        settingsRepository.userSettings,
        selectedProfile,
        selectedMode,
        combine(
            selectedRatio,
            isCreating,
            errorMessage,
            entitlementManager.entitlementState,
            projectRepository.observeAllProjects()
        ) { r, c, e, ent, projects ->
            listOf<Any?>(r, c, e, ent, projects.count { it.status.id != "exported" })
        }
    ) { template, settings, profileOpt, modeOpt, extras ->
        val ratioOpt = extras[0] as AspectRatio?
        val creating = extras[1] as Boolean
        val err = extras[2] as String?
        val ent = extras[3] as EntitlementState
        val activeCount = extras[4] as Int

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
            errorMessage = err,
            entitlement = ent,
            activeProjectsCount = activeCount,
            lockedFeaturePrompt = lockedPromptFlow.value
        )
    }.combine(lockedPromptFlow) { state, prompt ->
        state.copy(lockedFeaturePrompt = prompt)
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

        if (!current.entitlement.canUseTemplate(template)) {
            lockedPromptFlow.value = PremiumFeature.TEMPLATE_PRO
            return
        }
        if (!current.entitlement.canCreateNewProject(current.activeProjectsCount)) {
            lockedPromptFlow.value = PremiumFeature.UNLIMITED_PROJECTS
            return
        }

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

    fun dismissUpgradePrompt() {
        lockedPromptFlow.value = null
    }

    fun activateProFromPrompt() {
        viewModelScope.launch {
            entitlementManager.activateProPlan()
            lockedPromptFlow.value = null
        }
    }
}
