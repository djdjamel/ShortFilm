package com.shortfilm.domain.model

import kotlin.math.roundToInt

data class ScoringWeights(
    val sharpness: Float = 0.30f,
    val motion: Float = 0.25f,
    val exposure: Float = 0.25f,
    val framing: Float = 0.20f
)

data class RenderProfileSpec(
    val profile: RenderProfile,
    val durationScale: Float,
    val targetDurationSec: Int,
    val colorGrading: ColorGradingProfile,
    val defaultTransition: TransitionType,
    val musicTrackId: String,
    val musicTitle: String,
    val musicMood: String,
    val musicAssetPath: String,
    val titleTypography: String,
    val supportedRatios: List<AspectRatio>,
    val lutIntensity: Float = 1.0f,
    val visualEffects: List<VisualEffectSpec> = emptyList(),
    val transitionDurationMs: Long? = null,
    val rhythmStyle: RhythmStyle = RhythmStyle.STEADY,
    val transitionSfxAssetPath: String? = null,
    val sfxVolume: Float = 0.35f,
    val shotSpeedProfiles: Map<String, SpeedProfile> = emptyMap()
)

data class TemplateShot(
    val id: String,
    val sceneId: String,
    val sceneTitle: String,
    val orderIndex: Int,
    val title: String,
    val shotType: ShotType,
    val cameraMovement: CameraMovement,
    val framingGuide: FramingGuide,
    val instruction: String,
    val lightingOrSetupTip: String,
    val targetDurationMs: Long,
    val minSourceDurationMs: Long,
    val stabilizationRequired: Boolean,
    val allowSlowMotion: Boolean,
    val transitionOut: TransitionType? = null,
    val scoringWeights: ScoringWeights
) {
    fun effectiveDurationMs(profileSpec: RenderProfileSpec?): Long {
        val scale = profileSpec?.durationScale ?: 1f
        return (targetDurationMs * scale).roundToInt().toLong().coerceAtLeast(800L)
    }

    /**
     * Retourne la transition explicite du plan si renseignée, ou hérite de
     * `profileSpec.defaultTransition` lorsque `transitionOut` est omis (`null`).
     */
    fun effectiveTransitionOut(profileSpec: RenderProfileSpec?): TransitionType =
        transitionOut ?: profileSpec?.defaultTransition ?: TransitionType.CUT
}

data class TemplateScene(
    val id: String,
    val orderIndex: Int,
    val title: String,
    val narrativeRole: String,
    val shots: List<TemplateShot>
)

data class FilmTemplate(
    val id: String,
    val schemaVersion: Int,
    val name: String,
    val tagline: String,
    val description: String,
    val category: TemplateCategory,
    val difficulty: DifficultyLevel,
    val shootingConditions: List<String>,
    val defaultAspectRatio: AspectRatio,
    val supportedAspectRatios: List<AspectRatio>,
    val defaultRenderProfile: RenderProfile,
    val renderProfiles: Map<RenderProfile, RenderProfileSpec>,
    val scenes: List<TemplateScene>,
    val isPremium: Boolean,
    val accentHex: String,
    val thumbnailUri: String? = null,
    val previewVideoUri: String? = null
) {
    val allShots: List<TemplateShot>
        get() = scenes.flatMap { it.shots }.sortedBy { it.orderIndex }

    val totalShots: Int
        get() = allShots.size

    fun profileSpec(profile: RenderProfile): RenderProfileSpec =
        renderProfiles[profile]
            ?: renderProfiles[defaultRenderProfile]
            ?: renderProfiles.values.first()

    fun durationSecondsFor(profile: RenderProfile): Int =
        profileSpec(profile).targetDurationSec
}
