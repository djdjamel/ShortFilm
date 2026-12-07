package com.shortfilm.engine.template

import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DifficultyLevel
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RhythmStyle
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectType

sealed interface TemplateValidationResult {
    data object Valid : TemplateValidationResult
    data class Invalid(val errors: List<String>) : TemplateValidationResult
}

/**
 * Validation stricte : enums inconnues, identifiants dupliqués, formats et bornes numériques.
 * Chaque Float est contrôlé avec `isFinite()` AVANT toute comparaison de plage (NaN/Infinity).
 */
object TemplateValidator {

    private val HEX_COLOR = Regex("^#[0-9A-Fa-f]{6}$")

    fun validate(
        dto: TemplateJsonDto,
        knownMusicTrackIds: Set<String>? = null
    ): TemplateValidationResult {
        val errors = mutableListOf<String>()

        if (dto.schemaVersion !in TemplateSchemaMigrator.MIN_SCHEMA_VERSION..TemplateSchemaMigrator.CURRENT_SCHEMA_VERSION) {
            errors += "Unsupported schemaVersion=${dto.schemaVersion} (expected ${TemplateSchemaMigrator.MIN_SCHEMA_VERSION}..${TemplateSchemaMigrator.CURRENT_SCHEMA_VERSION})"
        }
        if (dto.id.isBlank()) errors += "Template id must not be blank"
        if (dto.name.isBlank()) errors += "Template name must not be blank"
        if (!HEX_COLOR.matches(dto.accentHex)) {
            errors += "Template '${dto.id}' accentHex='${dto.accentHex}' must match #RRGGBB"
        }
        validateOptionalRelativeAssetUri(dto.thumbnailUri, "thumbnailUri", dto.id, errors)
        validateOptionalRelativeAssetUri(dto.previewVideoUri, "previewVideoUri", dto.id, errors)

        if (TemplateCategory.fromIdStrict(dto.category) == null) {
            errors += "Template '${dto.id}' has unknown category '${dto.category}'"
        }
        if (DifficultyLevel.fromIdStrict(dto.difficulty) == null) {
            errors += "Template '${dto.id}' has unknown difficulty '${dto.difficulty}'"
        }
        if (RenderProfile.fromIdStrict(dto.defaultRenderProfile) == null) {
            errors += "Template '${dto.id}' has unknown defaultRenderProfile '${dto.defaultRenderProfile}'"
        }

        if (dto.supportedAspectRatios.isEmpty()) {
            errors += "Template '${dto.id}' must support at least one aspect ratio"
        }
        (dto.supportedAspectRatios + dto.defaultAspectRatio).forEach { code ->
            if (AspectRatio.fromCodeStrict(code) == null) {
                errors += "Template '${dto.id}' has unknown aspect ratio '$code'"
            }
        }
        if (dto.defaultAspectRatio !in dto.supportedAspectRatios) {
            errors += "Template '${dto.id}' defaultAspectRatio '${dto.defaultAspectRatio}' not in supportedAspectRatios"
        }

        if (dto.renderProfiles.isEmpty()) {
            errors += "Template '${dto.id}' must define at least one renderProfile"
        }
        if (dto.defaultRenderProfile !in dto.renderProfiles.keys) {
            errors += "Template '${dto.id}' defaultRenderProfile '${dto.defaultRenderProfile}' has no matching renderProfile"
        }
        dto.renderProfiles.forEach { (key, profile) ->
            if (RenderProfile.fromIdStrict(key) == null) {
                errors += "RenderProfile key '$key' is unknown"
            }
            if (!profile.durationScale.isFinite() || profile.durationScale !in 0.25f..2.5f) {
                errors += "RenderProfile '$key' has invalid durationScale=${profile.durationScale}"
            }
            if (profile.targetDurationSec !in 3..300) {
                errors += "RenderProfile '$key' targetDurationSec=${profile.targetDurationSec} out of [3..300]"
            }
            if (ColorGradingProfile.fromIdStrict(profile.colorGrading) == null) {
                errors += "RenderProfile '$key' has unknown colorGrading '${profile.colorGrading}'"
            }
            if (TransitionType.fromIdStrict(profile.defaultTransition) == null) {
                errors += "RenderProfile '$key' has unknown defaultTransition '${profile.defaultTransition}'"
            }
            profile.supportedRatios.forEach { code ->
                if (AspectRatio.fromCodeStrict(code) == null) {
                    errors += "RenderProfile '$key' has unknown ratio '$code'"
                }
            }
            if (profile.musicTrackId.isBlank()) {
                errors += "RenderProfile '$key' must reference a musicTrackId"
            } else if (knownMusicTrackIds != null && profile.musicTrackId !in knownMusicTrackIds) {
                errors += "RenderProfile '$key' references unknown musicTrackId '${profile.musicTrackId}'"
            }
            if (!profile.lutIntensity.isFinite() || profile.lutIntensity !in 0f..1f) {
                errors += "RenderProfile '$key' lutIntensity=${profile.lutIntensity} out of [0..1]"
            }
            if (profile.transitionDurationMs != null && profile.transitionDurationMs !in 200L..700L) {
                errors += "RenderProfile '$key' transitionDurationMs=${profile.transitionDurationMs} out of [200..700]"
            }
            if (RhythmStyle.fromIdStrict(profile.rhythmStyle) == null) {
                errors += "RenderProfile '$key' has unknown rhythmStyle '${profile.rhythmStyle}'"
            }
            if (!profile.sfxVolume.isFinite() || profile.sfxVolume !in 0f..1f) {
                errors += "RenderProfile '$key' sfxVolume=${profile.sfxVolume} out of [0..1]"
            }
            validateOptionalRelativeAssetUri(
                uri = profile.transitionSfxAssetPath,
                fieldName = "renderProfiles.$key.transitionSfxAssetPath",
                templateId = dto.id,
                errors = errors
            )
            profile.shotSpeedProfiles.forEach { (shotId, speedId) ->
                if (shotId.isBlank()) {
                    errors += "RenderProfile '$key' shotSpeedProfiles contains blank shotId"
                }
                if (SpeedProfile.fromIdStrict(speedId) == null) {
                    errors += "RenderProfile '$key' shotSpeedProfiles['$shotId'] has unknown speedProfile '$speedId'"
                }
            }
            profile.visualEffects.forEach { vfx ->
                if (VisualEffectType.fromIdStrict(vfx.type) == null) {
                    errors += "RenderProfile '$key' has unknown visualEffect '${vfx.type}'"
                }
                if (!vfx.intensity.isFinite() || vfx.intensity !in 0f..1f) {
                    errors += "RenderProfile '$key' visualEffect '${vfx.type}' intensity=${vfx.intensity} out of [0..1]"
                }
            }
        }

        if (dto.scenes.isEmpty()) {
            errors += "Template '${dto.id}' must contain at least one scene"
        }

        val seenSceneIds = mutableSetOf<String>()
        val seenShotIds = mutableSetOf<String>()
        var totalShots = 0
        dto.scenes.forEach { scene ->
            if (scene.id.isBlank()) {
                errors += "Scene id must not be blank in template '${dto.id}'"
            } else if (!seenSceneIds.add(scene.id)) {
                errors += "Duplicate scene id '${scene.id}' in template '${dto.id}'"
            }
            if (scene.shots.isEmpty()) {
                errors += "Scene '${scene.id}' must contain at least one shot"
            }
            scene.shots.forEach { shot ->
                totalShots++
                if (shot.id.isBlank()) {
                    errors += "Shot id must not be blank in scene '${scene.id}'"
                } else if (!seenShotIds.add(shot.id)) {
                    errors += "Duplicate shot id '${shot.id}' in template '${dto.id}'"
                }
                if (ShotType.fromIdStrict(shot.shotType) == null) {
                    errors += "Shot '${shot.id}' has unknown shotType '${shot.shotType}'"
                }
                if (CameraMovement.fromIdStrict(shot.cameraMovement) == null) {
                    errors += "Shot '${shot.id}' has unknown cameraMovement '${shot.cameraMovement}'"
                }
                if (FramingGuide.fromIdStrict(shot.framingGuide) == null) {
                    errors += "Shot '${shot.id}' has unknown framingGuide '${shot.framingGuide}'"
                }
                if (shot.transitionOut != null && TransitionType.fromIdStrict(shot.transitionOut) == null) {
                    errors += "Shot '${shot.id}' has unknown transitionOut '${shot.transitionOut}'"
                }
                if (shot.speedProfile != null && SpeedProfile.fromIdStrict(shot.speedProfile) == null) {
                    errors += "Shot '${shot.id}' has unknown speedProfile '${shot.speedProfile}'"
                }
                if (shot.targetDurationMs !in 500L..30_000L) {
                    errors += "Shot '${shot.id}' targetDurationMs=${shot.targetDurationMs} out of [500..30000]"
                }
                if (shot.minSourceDurationMs < shot.targetDurationMs || shot.minSourceDurationMs > 60_000L) {
                    errors += "Shot '${shot.id}' minSourceDurationMs (${shot.minSourceDurationMs}) must be in [targetDurationMs..60000]"
                }
                val w = shot.scoringWeights
                val values = listOf(w.sharpness, w.motion, w.exposure, w.framing)
                if (values.any { !it.isFinite() || it < 0f || it > 10f }) {
                    errors += "Shot '${shot.id}' has invalid scoringWeights (non-finite or outside [0..10])"
                } else if (values.sum() !in 0.1f..10f) {
                    errors += "Shot '${shot.id}' scoringWeights sum must be within [0.1..10]"
                }
            }
        }

        if (totalShots == 0) {
            errors += "Template '${dto.id}' contains zero shots"
        }

        return if (errors.isEmpty()) TemplateValidationResult.Valid
        else TemplateValidationResult.Invalid(errors)
    }

    fun validateMusicTrack(track: MusicTrackJsonDto): List<String> {
        val errors = mutableListOf<String>()
        if (track.id.isBlank()) errors += "Music track id must not be blank"
        if (track.title.isBlank()) errors += "Music track '${track.id}' title must not be blank"
        if (track.assetPath.isBlank()) errors += "Music track '${track.id}' assetPath must not be blank"
        if (track.bpm !in 0..260) errors += "Music track '${track.id}' bpm=${track.bpm} out of [0..260]"
        if (track.durationMs !in 1_000L..600_000L) {
            errors += "Music track '${track.id}' durationMs=${track.durationMs} out of [1000..600000]"
        }
        return errors
    }

    private fun validateOptionalRelativeAssetUri(
        uri: String?,
        fieldName: String,
        templateId: String,
        errors: MutableList<String>
    ) {
        if (uri == null) return
        if (uri.isBlank()) {
            errors += "Template '$templateId' $fieldName must not be blank when provided"
            return
        }
        val normalized = uri.replace('\\', '/')
        val segments = normalized.split('/')
        if (segments.any { it == ".." || it == "." } || uri.any { it.code < 32 }) {
            errors += "Template '$templateId' $fieldName '$uri' contains forbidden path traversal or control characters"
        }
    }
}
