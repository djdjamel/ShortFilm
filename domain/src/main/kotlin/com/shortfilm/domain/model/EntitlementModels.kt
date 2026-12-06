package com.shortfilm.domain.model

data class EntitlementState(
    val tier: SubscriptionTier = SubscriptionTier.FREE,
    val unlockedPackIds: Set<String> = emptySet(),
    val maxFreeActiveProjects: Int = DEFAULT_FREE_ACTIVE_PROJECTS_LIMIT,
    val isPlayBillingConnected: Boolean = false
) {
    val isPro: Boolean
        get() = tier == SubscriptionTier.PRO

    fun hasAccessTo(feature: PremiumFeature): Boolean = when (feature) {
        PremiumFeature.TEMPLATE_PRO,
        PremiumFeature.EXPORT_4K,
        PremiumFeature.LUT_PRO,
        PremiumFeature.MULTI_VERSION_EXPORT,
        PremiumFeature.UNLIMITED_PROJECTS -> isPro
    }

    fun canUseTemplate(template: FilmTemplate, packId: String? = null): Boolean {
        if (!template.isPremium || isPro) return true
        return packId != null && packId in unlockedPackIds
    }

    fun canUseColorGrading(profile: ColorGradingProfile): Boolean =
        !profile.isPremium || isPro

    fun canUseMusicTrack(track: MusicTrack): Boolean =
        !track.isPremium || isPro

    fun canUseResolution(resolution: ExportResolution): Boolean =
        !resolution.isPremium || isPro

    fun canExportMultiVersion(): Boolean = isPro

    fun canCreateNewProject(activeDraftOrShootingCount: Int): Boolean =
        isPro || activeDraftOrShootingCount < maxFreeActiveProjects

    companion object {
        const val DEFAULT_FREE_ACTIVE_PROJECTS_LIMIT = 3
    }
}

sealed interface PackSource {
    data object BundledAsset : PackSource
    data class RemoteHttps(
        val url: String,
        val expectedSizeBytes: Long? = null,
        val sha256: String,
        val schemaVersion: Int = 2
    ) : PackSource
}

data class TemplatePackInfo(
    val id: String,
    val title: String,
    val description: String,
    val version: Int,
    val templateCount: Int,
    val templateIds: List<String>,
    val isPremium: Boolean,
    val isInstalled: Boolean,
    val isDownloading: Boolean = false,
    val accentHex: String = "#F5B841",
    val source: PackSource = PackSource.BundledAsset
)

sealed interface TemplatePackSyncState {
    data object Idle : TemplatePackSyncState
    data class Downloading(val packId: String) : TemplatePackSyncState
    data class Completed(val packId: String, val installedTemplatesCount: Int) : TemplatePackSyncState
    data class Failed(val packId: String, val message: String) : TemplatePackSyncState
}
