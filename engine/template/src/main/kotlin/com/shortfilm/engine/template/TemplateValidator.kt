package com.shortfilm.engine.template

sealed interface TemplateValidationResult {
    data object Valid : TemplateValidationResult
    data class Invalid(val errors: List<String>) : TemplateValidationResult
}

object TemplateValidator {
    fun validate(dto: TemplateJsonDto): TemplateValidationResult {
        val errors = mutableListOf<String>()

        if (dto.schemaVersion != 1) {
            errors += "Unsupported schemaVersion=${dto.schemaVersion} (expected 1)"
        }
        if (dto.id.isBlank()) {
            errors += "Template id must not be blank"
        }
        if (dto.name.isBlank()) {
            errors += "Template name must not be blank"
        }
        if (dto.renderProfiles.isEmpty()) {
            errors += "Template '${dto.id}' must define at least one renderProfile"
        }
        dto.renderProfiles.forEach { (key, profile) ->
            if (profile.durationScale <= 0f || profile.durationScale > 3f) {
                errors += "RenderProfile '$key' has invalid durationScale=${profile.durationScale}"
            }
            if (profile.targetDurationSec <= 0) {
                errors += "RenderProfile '$key' must have targetDurationSec > 0"
            }
            if (profile.musicTrackId.isBlank()) {
                errors += "RenderProfile '$key' must reference a musicTrackId"
            }
        }

        if (dto.scenes.isEmpty()) {
            errors += "Template '${dto.id}' must contain at least one scene"
        }

        val seenShotIds = mutableSetOf<String>()
        var totalShots = 0
        dto.scenes.forEach { scene ->
            if (scene.id.isBlank()) {
                errors += "Scene id must not be blank in template '${dto.id}'"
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
                if (shot.targetDurationMs < 500L || shot.targetDurationMs > 30_000L) {
                    errors += "Shot '${shot.id}' targetDurationMs=${shot.targetDurationMs} out of [500..30000]"
                }
                if (shot.minSourceDurationMs < shot.targetDurationMs) {
                    errors += "Shot '${shot.id}' minSourceDurationMs (${shot.minSourceDurationMs}) < targetDurationMs (${shot.targetDurationMs})"
                }
                val w = shot.scoringWeights
                val sum = w.sharpness + w.motion + w.exposure + w.framing
                if (w.sharpness < 0f || w.motion < 0f || w.exposure < 0f || w.framing < 0f || sum <= 0.01f) {
                    errors += "Shot '${shot.id}' has invalid scoringWeights"
                }
            }
        }

        if (totalShots == 0) {
            errors += "Template '${dto.id}' contains zero shots"
        }

        return if (errors.isEmpty()) {
            TemplateValidationResult.Valid
        } else {
            TemplateValidationResult.Invalid(errors)
        }
    }
}
