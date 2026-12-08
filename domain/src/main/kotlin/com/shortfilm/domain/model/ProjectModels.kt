package com.shortfilm.domain.model

data class VideoTake(
    val id: String,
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

data class ProjectShot(
    val id: String,
    val projectId: String,
    val templateShot: TemplateShot,
    val selectedTakeId: String?,
    val customTrimStartMs: Long?,
    val customTrimEndMs: Long?,
    val status: ShotCaptureStatus,
    val takes: List<VideoTake>
) {
    val selectedTake: VideoTake?
        get() = takes.firstOrNull { it.id == selectedTakeId }
            ?: takes.firstOrNull { it.isPreferred }
            ?: takes.lastOrNull()

    val isCaptured: Boolean
        get() = status != ShotCaptureStatus.PENDING && takes.isNotEmpty()
}

data class FilmProject(
    val id: String,
    val title: String,
    val template: FilmTemplate,
    val experienceMode: ExperienceMode,
    val renderProfile: RenderProfile,
    val aspectRatio: AspectRatio,
    val status: ProjectStatus,
    val currentShotIndex: Int,
    val shots: List<ProjectShot>,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
) {
    val totalShotsCount: Int
        get() = shots.size

    val completedShotsCount: Int
        get() = shots.count { it.isCaptured }

    val progressFraction: Float
        get() = if (totalShotsCount == 0) 0f else completedShotsCount.toFloat() / totalShotsCount.toFloat()

    val activeProfileSpec: RenderProfileSpec
        get() = template.profileSpec(renderProfile)
}

data class MusicTrack(
    val id: String,
    val title: String,
    val mood: String,
    val bpm: Int,
    val durationMs: Long,
    val assetPath: String,
    val isPremium: Boolean
)

data class RenderJob(
    val id: String,
    val projectId: String,
    val renderProfile: RenderProfile,
    val aspectRatio: AspectRatio,
    val resolutionHeight: Int,
    val status: RenderJobStatus,
    val progressPercent: Int,
    val outputUri: String?,
    val errorMessage: String?,
    val createdAtEpochMs: Long,
    val optionsJson: String? = null,
    val tempFilePath: String? = null,
    val startedAtEpochMs: Long? = null,
    val finishedAtEpochMs: Long? = null
)

data class UserSettings(
    val defaultExperienceMode: ExperienceMode = ExperienceMode.QUICK_CINEMA,
    val preferredRenderProfile: RenderProfile = RenderProfile.CINEMATIC,
    val preferredAspectRatio: AspectRatio = AspectRatio.VERTICAL_9_16,
    val keepUnusedTakes: Boolean = true,
    val hasCompletedOnboarding: Boolean = false
)
