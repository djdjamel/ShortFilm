package com.shortfilm.engine.template

import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DifficultyLevel
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.MusicTrack
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RenderProfileSpec
import com.shortfilm.domain.model.RhythmStyle
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplateScene
import com.shortfilm.domain.model.TemplateShot
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import javax.inject.Inject

class TemplateParser @Inject constructor() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        encodeDefaults = true
    }

    fun parseIndex(rawJson: String): AppResult<TemplateIndexJsonDto> = try {
        val dto = json.decodeFromString(TemplateIndexJsonDto.serializer(), rawJson)
        val errors = mutableListOf<String>()
        if (dto.templateFiles.isEmpty()) {
            errors += "Template index must declare at least one template file"
        }
        val seenTrackIds = mutableSetOf<String>()
        dto.musicTracks.forEach { track ->
            if (!seenTrackIds.add(track.id)) {
                errors += "Duplicate music track id '${track.id}'"
            }
            errors += TemplateValidator.validateMusicTrack(track)
        }
        if (errors.isNotEmpty()) {
            AppResult.Error("Invalid template index: ${errors.joinToString("; ")}")
        } else {
            AppResult.Success(dto)
        }
    } catch (e: Exception) {
        AppResult.Error("Invalid template index JSON: ${e.message}", e)
    }

    fun parseAndValidate(
        rawJson: String,
        knownMusicTrackIds: Set<String>? = null
    ): AppResult<FilmTemplate> {
        val dto = try {
            json.decodeFromString(TemplateJsonDto.serializer(), rawJson)
        } catch (e: Exception) {
            return AppResult.Error("Malformed template JSON: ${e.message}", e)
        }

        val migrated = when (val migration = TemplateSchemaMigrator.migrateToLatest(dto)) {
            is AppResult.Error -> return migration
            is AppResult.Success -> migration.data
        }

        return when (val validation = TemplateValidator.validate(migrated, knownMusicTrackIds)) {
            is TemplateValidationResult.Invalid -> AppResult.Error(
                "Template '${migrated.id}' failed validation: ${validation.errors.joinToString("; ")}"
            )
            TemplateValidationResult.Valid -> AppResult.Success(migrated.toDomain())
        }
    }

    fun computeSha256(rawJson: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(rawJson.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun mapMusicTrack(dto: MusicTrackJsonDto): MusicTrack = MusicTrack(
        id = dto.id,
        title = dto.title,
        mood = dto.mood,
        bpm = dto.bpm,
        durationMs = dto.durationMs,
        assetPath = dto.assetPath,
        isPremium = dto.isPremium
    )

    private fun TemplateJsonDto.toDomain(): FilmTemplate {
        var globalShotOrder = 0
        val mappedScenes = scenes.mapIndexed { sceneIdx, sceneDto ->
            val mappedShots = sceneDto.shots.map { shotDto ->
                val w = shotDto.scoringWeights
                val sum = (w.sharpness + w.motion + w.exposure + w.framing).coerceAtLeast(0.001f)
                val normalizedWeights = ScoringWeights(
                    sharpness = w.sharpness / sum,
                    motion = w.motion / sum,
                    exposure = w.exposure / sum,
                    framing = w.framing / sum
                )
                TemplateShot(
                    id = shotDto.id,
                    sceneId = sceneDto.id,
                    sceneTitle = sceneDto.title,
                    orderIndex = globalShotOrder++,
                    title = shotDto.title,
                    shotType = ShotType.fromId(shotDto.shotType),
                    cameraMovement = CameraMovement.fromId(shotDto.cameraMovement),
                    framingGuide = FramingGuide.fromId(shotDto.framingGuide),
                    instruction = shotDto.instruction,
                    lightingOrSetupTip = shotDto.lightingOrSetupTip,
                    targetDurationMs = shotDto.targetDurationMs,
                    minSourceDurationMs = shotDto.minSourceDurationMs,
                    stabilizationRequired = shotDto.stabilizationRequired,
                    allowSlowMotion = shotDto.allowSlowMotion,
                    transitionOut = shotDto.transitionOut?.takeIf { it.isNotBlank() }?.let(TransitionType::fromId),
                    scoringWeights = normalizedWeights
                )
            }
            TemplateScene(
                id = sceneDto.id,
                orderIndex = sceneIdx,
                title = sceneDto.title,
                narrativeRole = sceneDto.narrativeRole,
                shots = mappedShots
            )
        }

        val shotLevelSpeedDefaults = scenes.flatMap { it.shots }
            .mapNotNull { shotDto ->
                val speed = shotDto.speedProfile?.takeIf { it.isNotBlank() }?.let(SpeedProfile::fromIdStrict)
                    ?: return@mapNotNull null
                shotDto.id to speed
            }
            .toMap()

        val mappedProfiles = renderProfiles.entries.associate { (key, pDto) ->
            val profile = RenderProfile.fromId(key)
            val profileSpeeds = pDto.shotSpeedProfiles.mapNotNull { (shotId, speedId) ->
                val speed = SpeedProfile.fromIdStrict(speedId) ?: return@mapNotNull null
                shotId to speed
            }.toMap()
            profile to RenderProfileSpec(
                profile = profile,
                durationScale = pDto.durationScale,
                targetDurationSec = pDto.targetDurationSec,
                colorGrading = ColorGradingProfile.fromId(pDto.colorGrading),
                defaultTransition = TransitionType.fromId(pDto.defaultTransition),
                musicTrackId = pDto.musicTrackId,
                musicTitle = pDto.musicTitle,
                musicMood = pDto.musicMood,
                musicAssetPath = pDto.musicAssetPath,
                titleTypography = pDto.titleTypography,
                supportedRatios = pDto.supportedRatios.map(AspectRatio::fromCode).distinct(),
                lutIntensity = pDto.lutIntensity.coerceIn(0f, 1f),
                visualEffects = pDto.visualEffects.mapNotNull { vfx ->
                    val type = VisualEffectType.fromIdStrict(vfx.type) ?: return@mapNotNull null
                    VisualEffectSpec(type = type, intensity = vfx.intensity.coerceIn(0f, 1f))
                },
                transitionDurationMs = pDto.transitionDurationMs?.coerceIn(200L, 700L),
                rhythmStyle = RhythmStyle.fromId(pDto.rhythmStyle),
                transitionSfxAssetPath = pDto.transitionSfxAssetPath?.takeIf { it.isNotBlank() },
                sfxVolume = pDto.sfxVolume.coerceIn(0f, 1f),
                shotSpeedProfiles = shotLevelSpeedDefaults + profileSpeeds
            )
        }

        val supportedRatios = supportedAspectRatios.map(AspectRatio::fromCode).distinct()
            .ifEmpty { listOf(AspectRatio.VERTICAL_9_16) }

        return FilmTemplate(
            id = id,
            schemaVersion = schemaVersion,
            name = name,
            tagline = tagline,
            description = description,
            category = TemplateCategory.fromId(category),
            difficulty = DifficultyLevel.fromId(difficulty),
            shootingConditions = shootingConditions,
            defaultAspectRatio = AspectRatio.fromCode(defaultAspectRatio),
            supportedAspectRatios = supportedRatios,
            defaultRenderProfile = RenderProfile.fromId(defaultRenderProfile),
            renderProfiles = mappedProfiles,
            scenes = mappedScenes,
            isPremium = isPremium,
            accentHex = accentHex,
            thumbnailUri = thumbnailUri,
            previewVideoUri = previewVideoUri
        )
    }
}
