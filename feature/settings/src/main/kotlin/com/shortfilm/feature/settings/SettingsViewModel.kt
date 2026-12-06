package com.shortfilm.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortfilm.core.camera.DeviceCapabilityManager
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.DeviceCapabilities
import com.shortfilm.domain.model.EntitlementState
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.SubscriptionTier
import com.shortfilm.domain.model.TemplatePackInfo
import com.shortfilm.domain.model.UserSettings
import com.shortfilm.domain.repository.EntitlementManager
import com.shortfilm.domain.repository.SettingsRepository
import com.shortfilm.domain.repository.TemplatePackManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val capabilityManager: DeviceCapabilityManager,
    private val entitlementManager: EntitlementManager,
    private val templatePackManager: TemplatePackManager
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.userSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserSettings()
        )

    val entitlement: StateFlow<EntitlementState> = entitlementManager.entitlementState

    val packs: StateFlow<List<TemplatePackInfo>> = templatePackManager.observeAvailablePacks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _capabilities = MutableStateFlow<DeviceCapabilities?>(null)
    val capabilities: StateFlow<DeviceCapabilities?> = _capabilities.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { capabilityManager.queryCapabilities() }
                .onSuccess { _capabilities.value = it }
        }
    }

    fun setExperienceMode(mode: ExperienceMode) {
        viewModelScope.launch { settingsRepository.setDefaultExperienceMode(mode) }
    }

    fun setRenderProfile(profile: RenderProfile) {
        viewModelScope.launch { settingsRepository.setPreferredRenderProfile(profile) }
    }

    fun setAspectRatio(ratio: AspectRatio) {
        viewModelScope.launch { settingsRepository.setPreferredAspectRatio(ratio) }
    }

    fun setKeepUnusedTakes(keep: Boolean) {
        viewModelScope.launch { settingsRepository.setKeepUnusedTakes(keep) }
    }

    fun setProTierPreview(isPro: Boolean) {
        viewModelScope.launch {
            entitlementManager.setTierForPreview(
                if (isPro) SubscriptionTier.PRO else SubscriptionTier.FREE
            )
        }
    }

    fun refreshPurchases() {
        viewModelScope.launch { entitlementManager.refreshPurchases() }
    }

    fun downloadPack(packId: String) {
        templatePackManager.schedulePackDownload(packId)
    }
}
