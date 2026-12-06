package com.shortfilm.domain.repository

import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.EntitlementState
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.MusicTrack
import com.shortfilm.domain.model.RenderJob
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.SubscriptionTier
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplatePackInfo
import com.shortfilm.domain.model.TemplatePackSyncState
import com.shortfilm.domain.model.UserSettings
import com.shortfilm.domain.model.VideoTake
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface TemplateRepository {
    suspend fun ensureSeeded(): AppResult<Int>
    fun observeTemplates(category: TemplateCategory? = null): Flow<List<FilmTemplate>>
    fun observeTemplateById(templateId: String): Flow<FilmTemplate?>
    suspend fun getTemplateById(templateId: String): FilmTemplate?
    fun observeMusicTracks(): Flow<List<MusicTrack>>
}

interface ProjectRepository {
    fun observeAllProjects(): Flow<List<FilmProject>>
    fun observeRecentActiveProject(): Flow<FilmProject?>
    fun observeProjectById(projectId: String): Flow<FilmProject?>
    suspend fun getProjectById(projectId: String): FilmProject?
    suspend fun createProject(
        templateId: String,
        customTitle: String?,
        experienceMode: ExperienceMode,
        renderProfile: RenderProfile,
        aspectRatio: AspectRatio
    ): AppResult<String>
    suspend fun updateProjectConfig(
        projectId: String,
        experienceMode: ExperienceMode,
        renderProfile: RenderProfile,
        aspectRatio: AspectRatio
    ): AppResult<Unit>
    suspend fun updateCurrentShotIndex(projectId: String, shotIndex: Int): AppResult<Unit>
    fun prepareNextTakeFilePath(projectId: String, projectShotId: String): String
    suspend fun registerRecordedTake(
        projectId: String,
        projectShotId: String,
        videoFilePath: String,
        qualityScore: Float?
    ): AppResult<VideoTake>
    suspend fun selectPreferredTake(
        projectId: String,
        projectShotId: String,
        takeId: String
    ): AppResult<Unit>
    suspend fun deleteTake(
        projectId: String,
        projectShotId: String,
        takeId: String
    ): AppResult<Unit>
    suspend fun updateShotCustomTrim(
        projectId: String,
        projectShotId: String,
        trimStartMs: Long?,
        trimEndMs: Long?
    ): AppResult<Unit>
    suspend fun markProjectExported(projectId: String): AppResult<Unit>
    suspend fun deleteProject(projectId: String): AppResult<Unit>
}

interface SettingsRepository {
    val userSettings: Flow<UserSettings>
    suspend fun setDefaultExperienceMode(mode: ExperienceMode)
    suspend fun setPreferredRenderProfile(profile: RenderProfile)
    suspend fun setPreferredAspectRatio(ratio: AspectRatio)
    suspend fun setKeepUnusedTakes(keep: Boolean)
}

/**
 * Abstraction Freemium prête pour Google Play Billing (`BillingClient`).
 * En phase locale/pré-lancement, l'état est persisté dans DataStore et pilotable
 * depuis les réglages pour valider les parcours Gratuit vs Pro.
 */
interface EntitlementManager {
    val entitlementState: StateFlow<EntitlementState>
    suspend fun refreshPurchases(): AppResult<Unit>
    suspend fun activateProPlan(): AppResult<Unit>
    suspend fun unlockTemplatePack(packId: String): AppResult<Unit>
    suspend fun setTierForPreview(tier: SubscriptionTier)
}

interface TemplatePackManager {
    fun observeAvailablePacks(): Flow<List<TemplatePackInfo>>
    fun observeSyncState(): Flow<TemplatePackSyncState>
    fun schedulePackDownload(packId: String)
    suspend fun installPackNow(packId: String): AppResult<Int>
}

interface RenderJobRepository {
    fun observeJobsForProject(projectId: String): Flow<List<RenderJob>>
    fun observeLatestInterruptedJob(projectId: String): Flow<RenderJob?>
    suspend fun getJobById(jobId: String): RenderJob?
    suspend fun createQueuedJob(job: RenderJob)
    suspend fun markRunning(jobId: String, startedAtEpochMs: Long, tempFilePath: String?)
    suspend fun updateTempFilePath(jobId: String, tempFilePath: String?)
    suspend fun updateProgress(jobId: String, progressPercent: Int)
    suspend fun markCompleted(jobId: String, outputUri: String?, finishedAtEpochMs: Long)
    suspend fun markFailed(jobId: String, errorMessage: String, finishedAtEpochMs: Long)
    suspend fun markCancelled(jobId: String, finishedAtEpochMs: Long)
    suspend fun markInterrupted(jobId: String, reason: String, finishedAtEpochMs: Long)
    suspend fun reconcileOrphanedJobs(nowEpochMs: Long, activeJobId: String? = null): List<RenderJob>
}
