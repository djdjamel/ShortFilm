package com.shortfilm.data.mapper

import com.shortfilm.core.database.entity.MusicTrackEntity
import com.shortfilm.core.database.entity.ProjectFullRelation
import com.shortfilm.core.database.entity.RenderJobEntity
import com.shortfilm.core.database.entity.TemplateEntity
import com.shortfilm.core.database.entity.TemplateShotEntity
import com.shortfilm.core.database.entity.TemplateWithShotsRelation
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DifficultyLevel
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.MusicTrack
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.ProjectStatus
import com.shortfilm.domain.model.RenderJob
import com.shortfilm.domain.model.RenderJobStatus
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RenderProfileSpec
import com.shortfilm.domain.model.RhythmStyle
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotCaptureStatus
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplateScene
import com.shortfilm.domain.model.TemplateShot
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VideoTake
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.engine.template.RenderProfileJsonDto
import com.shortfilm.engine.template.VisualEffectJsonDto
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

object EntityMappers {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val stringListSerializer = ListSerializer(String.serializer())
    private val profilesMapSerializer = MapSerializer(String.serializer(), RenderProfileJsonDto.serializer())

    fun FilmTemplate.toEntities(rawJsonHash: String): Pair<TemplateEntity, List<TemplateShotEntity>> {
        val profilesDtoMap = renderProfiles.entries.associate { (profile, spec) ->
            profile.id to RenderProfileJsonDto(
                durationScale = spec.durationScale,
                targetDurationSec = spec.targetDurationSec,
                colorGrading = spec.colorGrading.id,
                defaultTransition = spec.defaultTransition.id,
                musicTrackId = spec.musicTrackId,
                musicTitle = spec.musicTitle,
                musicMood = spec.musicMood,
                musicAssetPath = spec.musicAssetPath,
                titleTypography = spec.titleTypography,
                supportedRatios = spec.supportedRatios.map { it.code },
                lutIntensity = spec.lutIntensity.coerceIn(0f, 1f),
                visualEffects = spec.visualEffects.map {
                    VisualEffectJsonDto(type = it.type.id, intensity = it.clampedIntensity)
                },
                transitionDurationMs = spec.transitionDurationMs,
                rhythmStyle = spec.rhythmStyle.id,
                transitionSfxAssetPath = spec.transitionSfxAssetPath,
                sfxVolume = spec.sfxVolume.coerceIn(0f, 1f),
                shotSpeedProfiles = spec.shotSpeedProfiles.mapValues { it.value.id }
            )
        }

        val templateEntity = TemplateEntity(
            id = id,
            schemaVersion = schemaVersion,
            name = name,
            tagline = tagline,
            description = description,
            category = category.id,
            difficulty = difficulty.id,
            shootingConditionsJson = json.encodeToString(stringListSerializer, shootingConditions),
            defaultAspectRatio = defaultAspectRatio.code,
            supportedAspectRatiosJson = json.encodeToString(
                stringListSerializer,
                supportedAspectRatios.map { it.code }
            ),
            defaultRenderProfile = defaultRenderProfile.id,
            renderProfilesJson = json.encodeToString(profilesMapSerializer, profilesDtoMap),
            isPremium = isPremium,
            accentHex = accentHex,
            rawJsonHash = rawJsonHash,
            thumbnailUri = thumbnailUri,
            previewVideoUri = previewVideoUri
        )

        val shotEntities = scenes.flatMap { scene ->
            scene.shots.map { shot ->
                TemplateShotEntity(
                    uid = "${id}:${shot.id}",
                    templateId = id,
                    shotId = shot.id,
                    sceneId = scene.id,
                    sceneOrderIndex = scene.orderIndex,
                    sceneTitle = scene.title,
                    sceneNarrativeRole = scene.narrativeRole,
                    orderIndex = shot.orderIndex,
                    title = shot.title,
                    shotType = shot.shotType.id,
                    cameraMovement = shot.cameraMovement.id,
                    framingGuide = shot.framingGuide.id,
                    instruction = shot.instruction,
                    lightingOrSetupTip = shot.lightingOrSetupTip,
                    targetDurationMs = shot.targetDurationMs,
                    minSourceDurationMs = shot.minSourceDurationMs,
                    stabilizationRequired = shot.stabilizationRequired,
                    allowSlowMotion = shot.allowSlowMotion,
                    transitionOut = shot.transitionOut?.id.orEmpty(),
                    weightSharpness = shot.scoringWeights.sharpness,
                    weightMotion = shot.scoringWeights.motion,
                    weightExposure = shot.scoringWeights.exposure,
                    weightFraming = shot.scoringWeights.framing
                )
            }
        }

        return templateEntity to shotEntities
    }

    fun TemplateWithShotsRelation.toDomain(): FilmTemplate {
        val conditions = runCatching {
            json.decodeFromString(stringListSerializer, template.shootingConditionsJson)
        }.getOrDefault(emptyList())

        val supportedRatios = runCatching {
            json.decodeFromString(stringListSerializer, template.supportedAspectRatiosJson)
                .map(AspectRatio::fromCode)
        }.getOrDefault(listOf(AspectRatio.VERTICAL_9_16))

        val profilesMap = runCatching {
            json.decodeFromString(profilesMapSerializer, template.renderProfilesJson)
                .entries.associate { (key, dto) ->
                    val profile = RenderProfile.fromId(key)
                    profile to RenderProfileSpec(
                        profile = profile,
                        durationScale = dto.durationScale,
                        targetDurationSec = dto.targetDurationSec,
                        colorGrading = ColorGradingProfile.fromId(dto.colorGrading),
                        defaultTransition = TransitionType.fromId(dto.defaultTransition),
                        musicTrackId = dto.musicTrackId,
                        musicTitle = dto.musicTitle,
                        musicMood = dto.musicMood,
                        musicAssetPath = dto.musicAssetPath,
                        titleTypography = dto.titleTypography,
                        supportedRatios = dto.supportedRatios.map(AspectRatio::fromCode),
                        lutIntensity = dto.lutIntensity.coerceIn(0f, 1f),
                        visualEffects = dto.visualEffects.mapNotNull { vfx ->
                            val type = VisualEffectType.fromIdStrict(vfx.type) ?: return@mapNotNull null
                            VisualEffectSpec(type = type, intensity = vfx.intensity.coerceIn(0f, 1f))
                        },
                        transitionDurationMs = dto.transitionDurationMs?.coerceIn(200L, 700L),
                        rhythmStyle = RhythmStyle.fromId(dto.rhythmStyle),
                        transitionSfxAssetPath = dto.transitionSfxAssetPath?.takeIf { it.isNotBlank() },
                        sfxVolume = dto.sfxVolume.coerceIn(0f, 1f),
                        shotSpeedProfiles = dto.shotSpeedProfiles.mapNotNull { (shotId, speedId) ->
                            val speed = SpeedProfile.fromIdStrict(speedId) ?: return@mapNotNull null
                            shotId to speed
                        }.toMap()
                    )
                }
        }.getOrDefault(emptyMap())

        val orderedShots = shots.sortedBy { it.orderIndex }
        val scenes = orderedShots
            .groupBy { it.sceneId }
            .values
            .sortedBy { group -> group.first().sceneOrderIndex }
            .map { sceneShots ->
                val first = sceneShots.first()
                TemplateScene(
                    id = first.sceneId,
                    orderIndex = first.sceneOrderIndex,
                    title = first.sceneTitle,
                    narrativeRole = first.sceneNarrativeRole,
                    shots = sceneShots.map { it.toDomain() }
                )
            }

        return FilmTemplate(
            id = template.id,
            schemaVersion = template.schemaVersion,
            name = template.name,
            tagline = template.tagline,
            description = template.description,
            category = TemplateCategory.fromId(template.category),
            difficulty = DifficultyLevel.fromId(template.difficulty),
            shootingConditions = conditions,
            defaultAspectRatio = AspectRatio.fromCode(template.defaultAspectRatio),
            supportedAspectRatios = supportedRatios,
            defaultRenderProfile = RenderProfile.fromId(template.defaultRenderProfile),
            renderProfiles = profilesMap,
            scenes = scenes,
            isPremium = template.isPremium,
            accentHex = template.accentHex,
            thumbnailUri = template.thumbnailUri,
            previewVideoUri = template.previewVideoUri
        )
    }

    fun TemplateShotEntity.toDomain(): TemplateShot = TemplateShot(
        id = shotId,
        sceneId = sceneId,
        sceneTitle = sceneTitle,
        orderIndex = orderIndex,
        title = title,
        shotType = ShotType.fromId(shotType),
        cameraMovement = CameraMovement.fromId(cameraMovement),
        framingGuide = FramingGuide.fromId(framingGuide),
        instruction = instruction,
        lightingOrSetupTip = lightingOrSetupTip,
        targetDurationMs = targetDurationMs,
        minSourceDurationMs = minSourceDurationMs,
        stabilizationRequired = stabilizationRequired,
        allowSlowMotion = allowSlowMotion,
        transitionOut = transitionOut.takeIf { it.isNotBlank() }?.let(TransitionType::fromId),
        scoringWeights = ScoringWeights(
            sharpness = weightSharpness,
            motion = weightMotion,
            exposure = weightExposure,
            framing = weightFraming
        )
    )

    fun ProjectFullRelation.toDomain(template: FilmTemplate): FilmProject {
        val templateShotByUid = template.allShots.associateBy { "${template.id}:${it.id}" }
        val mappedShots = shots
            .sortedBy { it.projectShot.orderIndex }
            .mapNotNull { rel ->
                val tShot = templateShotByUid[rel.projectShot.templateShotUid] ?: return@mapNotNull null
                val mappedTakes = rel.takes
                    .sortedBy { it.takeNumber }
                    .map { take ->
                        VideoTake(
                            id = take.id,
                            projectShotId = take.projectShotId,
                            takeNumber = take.takeNumber,
                            localUri = take.localUri,
                            thumbnailUri = take.thumbnailUri,
                            proxyUri = take.proxyUri,
                            durationMs = take.durationMs,
                            width = take.width,
                            height = take.height,
                            fps = take.fps,
                            rotationDegrees = take.rotationDegrees,
                            qualityScore = take.qualityScore,
                            isPreferred = take.isPreferred,
                            createdAtEpochMs = take.createdAtEpochMs
                        )
                    }
                ProjectShot(
                    id = rel.projectShot.id,
                    projectId = rel.projectShot.projectId,
                    templateShot = tShot,
                    selectedTakeId = rel.projectShot.selectedTakeId,
                    customTrimStartMs = rel.projectShot.customTrimStartMs,
                    customTrimEndMs = rel.projectShot.customTrimEndMs,
                    status = ShotCaptureStatus.fromId(rel.projectShot.status),
                    takes = mappedTakes
                )
            }

        return FilmProject(
            id = project.id,
            title = project.title,
            template = template,
            experienceMode = ExperienceMode.fromId(project.experienceMode),
            renderProfile = RenderProfile.fromId(project.renderProfile),
            aspectRatio = AspectRatio.fromCode(project.aspectRatio),
            status = ProjectStatus.fromId(project.status),
            currentShotIndex = project.currentShotIndex,
            shots = mappedShots,
            createdAtEpochMs = project.createdAtEpochMs,
            updatedAtEpochMs = project.updatedAtEpochMs
        )
    }

    fun MusicTrack.toEntity(): MusicTrackEntity = MusicTrackEntity(
        id = id,
        title = title,
        mood = mood,
        bpm = bpm,
        durationMs = durationMs,
        assetPath = assetPath,
        isPremium = isPremium
    )

    fun MusicTrackEntity.toDomain(): MusicTrack = MusicTrack(
        id = id,
        title = title,
        mood = mood,
        bpm = bpm,
        durationMs = durationMs,
        assetPath = assetPath,
        isPremium = isPremium
    )

    fun RenderJobEntity.toDomain(): RenderJob = RenderJob(
        id = id,
        projectId = projectId,
        renderProfile = RenderProfile.fromId(renderProfile),
        aspectRatio = AspectRatio.fromCode(aspectRatio),
        resolutionHeight = resolutionHeight,
        status = RenderJobStatus.fromId(status),
        progressPercent = progressPercent,
        outputUri = outputUri,
        errorMessage = errorMessage,
        createdAtEpochMs = createdAtEpochMs,
        optionsJson = optionsJson,
        tempFilePath = tempFilePath,
        startedAtEpochMs = startedAtEpochMs,
        finishedAtEpochMs = finishedAtEpochMs
    )

    fun RenderJob.toEntity(): RenderJobEntity = RenderJobEntity(
        id = id,
        projectId = projectId,
        renderProfile = renderProfile.id,
        aspectRatio = aspectRatio.code,
        resolutionHeight = resolutionHeight,
        status = status.id,
        progressPercent = progressPercent,
        outputUri = outputUri,
        errorMessage = errorMessage,
        createdAtEpochMs = createdAtEpochMs,
        optionsJson = optionsJson,
        tempFilePath = tempFilePath,
        startedAtEpochMs = startedAtEpochMs,
        finishedAtEpochMs = finishedAtEpochMs
    )
}
