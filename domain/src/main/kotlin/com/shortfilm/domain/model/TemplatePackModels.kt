package com.shortfilm.domain.model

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
