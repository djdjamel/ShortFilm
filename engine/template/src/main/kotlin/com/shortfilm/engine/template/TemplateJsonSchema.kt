package com.shortfilm.engine.template

import kotlinx.serialization.Serializable

@Serializable
data class TemplateIndexJsonDto(
    val version: Int = 1,
    val templateFiles: List<String>,
    val musicTracks: List<MusicTrackJsonDto> = emptyList()
)

@Serializable
data class MusicTrackJsonDto(
    val id: String,
    val title: String,
    val mood: String,
    val bpm: Int,
    val durationMs: Long,
    val assetPath: String,
    val isPremium: Boolean = false,
    val sourceType: String = "synthesized_master",
    val licenseRef: String = "ShortFilm Built-in Royalty-Free",
    val author: String = "Short Film Maker Studio"
)

@Serializable
data class TemplateJsonDto(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val tagline: String,
    val description: String,
    val category: String,
    val difficulty: String = "beginner",
    val shootingConditions: List<String> = emptyList(),
    val defaultAspectRatio: String = "9:16",
    val supportedAspectRatios: List<String> = listOf("9:16", "16:9"),
    val defaultRenderProfile: String = "cinematic",
    val isPremium: Boolean = false,
    val accentHex: String = "#E8A838",
    val thumbnailUri: String? = null,
    val previewVideoUri: String? = null,
    val renderProfiles: Map<String, RenderProfileJsonDto>,
    val scenes: List<SceneJsonDto>
)

@Serializable
data class VisualEffectJsonDto(
    val type: String,
    val intensity: Float = 0.5f
)

@Serializable
data class RenderProfileJsonDto(
    val durationScale: Float = 1.0f,
    val targetDurationSec: Int,
    val colorGrading: String,
    val defaultTransition: String,
    val musicTrackId: String,
    val musicTitle: String,
    val musicMood: String,
    val musicAssetPath: String,
    val titleTypography: String,
    val supportedRatios: List<String> = listOf("9:16", "16:9"),
    val lutIntensity: Float = 1.0f,
    val visualEffects: List<VisualEffectJsonDto> = emptyList(),
    val transitionDurationMs: Long? = null,
    val rhythmStyle: String = "steady",
    val transitionSfxAssetPath: String? = null,
    val sfxVolume: Float = 0.35f,
    val shotSpeedProfiles: Map<String, String> = emptyMap()
)

@Serializable
data class SceneJsonDto(
    val id: String,
    val title: String,
    val narrativeRole: String,
    val shots: List<ShotJsonDto>
)

@Serializable
data class ShotJsonDto(
    val id: String,
    val title: String,
    val shotType: String,
    val cameraMovement: String,
    val framingGuide: String = "rule_of_thirds",
    val instruction: String,
    val lightingOrSetupTip: String = "",
    val targetDurationMs: Long,
    val minSourceDurationMs: Long,
    val stabilizationRequired: Boolean = true,
    val allowSlowMotion: Boolean = false,
    val speedProfile: String? = null,
    val transitionOut: String? = null,
    val scoringWeights: ScoringWeightsJsonDto = ScoringWeightsJsonDto()
)

@Serializable
data class ScoringWeightsJsonDto(
    val sharpness: Float = 0.30f,
    val motion: Float = 0.25f,
    val exposure: Float = 0.25f,
    val framing: Float = 0.20f
)
