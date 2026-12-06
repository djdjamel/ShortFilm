package com.shortfilm.core.database.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "templates",
    indices = [Index("category")]
)
data class TemplateEntity(
    @PrimaryKey val id: String,
    val schemaVersion: Int,
    val name: String,
    val tagline: String,
    val description: String,
    val category: String,
    val difficulty: String,
    val shootingConditionsJson: String,
    val defaultAspectRatio: String,
    val supportedAspectRatiosJson: String,
    val defaultRenderProfile: String,
    val renderProfilesJson: String,
    val isPremium: Boolean,
    val accentHex: String,
    val rawJsonHash: String,
    val thumbnailUri: String? = null,
    val previewVideoUri: String? = null
)

@Entity(
    tableName = "template_shots",
    foreignKeys = [
        ForeignKey(
            entity = TemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("templateId"), Index(value = ["templateId", "orderIndex"])]
)
data class TemplateShotEntity(
    @PrimaryKey val uid: String, // "<templateId>:<shotId>"
    val templateId: String,
    val shotId: String,
    val sceneId: String,
    val sceneOrderIndex: Int,
    val sceneTitle: String,
    val sceneNarrativeRole: String,
    val orderIndex: Int,
    val title: String,
    val shotType: String,
    val cameraMovement: String,
    val framingGuide: String,
    val instruction: String,
    val lightingOrSetupTip: String,
    val targetDurationMs: Long,
    val minSourceDurationMs: Long,
    val stabilizationRequired: Boolean,
    val allowSlowMotion: Boolean,
    val transitionOut: String,
    val weightSharpness: Float,
    val weightMotion: Float,
    val weightExposure: Float,
    val weightFraming: Float
)

data class TemplateWithShotsRelation(
    @Embedded val template: TemplateEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "templateId"
    )
    val shots: List<TemplateShotEntity>
)

@Entity(
    tableName = "projects",
    foreignKeys = [
        ForeignKey(
            entity = TemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("templateId"), Index("updatedAtEpochMs")]
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val templateId: String,
    val title: String,
    val experienceMode: String,
    val renderProfile: String,
    val aspectRatio: String,
    val status: String,
    val currentShotIndex: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "project_shots",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId"), Index("templateShotUid")]
)
data class ProjectShotEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val templateShotUid: String,
    val orderIndex: Int,
    val selectedTakeId: String?,
    val customTrimStartMs: Long?,
    val customTrimEndMs: Long?,
    val status: String
)

@Entity(
    tableName = "video_takes",
    foreignKeys = [
        ForeignKey(
            entity = ProjectShotEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectShotId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectShotId")]
)
data class VideoTakeEntity(
    @PrimaryKey val id: String,
    val projectShotId: String,
    val takeNumber: Int,
    val localUri: String,
    val thumbnailUri: String?,
    val proxyUri: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fps: Float,
    val rotationDegrees: Int,
    val qualityScore: Float?,
    val isPreferred: Boolean,
    val createdAtEpochMs: Long
)

data class ProjectShotWithTakesRelation(
    @Embedded val projectShot: ProjectShotEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "projectShotId"
    )
    val takes: List<VideoTakeEntity>
)

data class ProjectFullRelation(
    @Embedded val project: ProjectEntity,
    @Relation(
        entity = ProjectShotEntity::class,
        parentColumn = "id",
        entityColumn = "projectId"
    )
    val shots: List<ProjectShotWithTakesRelation>
)

@Entity(tableName = "music_tracks")
data class MusicTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val mood: String,
    val bpm: Int,
    val durationMs: Long,
    val assetPath: String,
    val isPremium: Boolean
)

@Entity(
    tableName = "render_jobs",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class RenderJobEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val renderProfile: String,
    val aspectRatio: String,
    val resolutionHeight: Int,
    val status: String,
    val progressPercent: Int,
    val outputUri: String?,
    val errorMessage: String?,
    val createdAtEpochMs: Long,
    val optionsJson: String? = null,
    val tempFilePath: String? = null,
    val startedAtEpochMs: Long? = null,
    val finishedAtEpochMs: Long? = null
)
