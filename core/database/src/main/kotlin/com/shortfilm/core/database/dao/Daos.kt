package com.shortfilm.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.shortfilm.core.database.entity.MusicTrackEntity
import com.shortfilm.core.database.entity.ProjectEntity
import com.shortfilm.core.database.entity.ProjectFullRelation
import com.shortfilm.core.database.entity.ProjectShotEntity
import com.shortfilm.core.database.entity.RenderJobEntity
import com.shortfilm.core.database.entity.TemplateEntity
import com.shortfilm.core.database.entity.TemplateShotEntity
import com.shortfilm.core.database.entity.TemplateWithShotsRelation
import com.shortfilm.core.database.entity.VideoTakeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TemplateDao {
    @Transaction
    @Query("SELECT * FROM templates ORDER BY name ASC")
    fun observeAllTemplatesWithShots(): Flow<List<TemplateWithShotsRelation>>

    @Transaction
    @Query("SELECT * FROM templates WHERE category = :category ORDER BY name ASC")
    fun observeTemplatesByCategoryWithShots(category: String): Flow<List<TemplateWithShotsRelation>>

    @Transaction
    @Query("SELECT * FROM templates WHERE id = :templateId LIMIT 1")
    fun observeTemplateWithShots(templateId: String): Flow<TemplateWithShotsRelation?>

    @Transaction
    @Query("SELECT * FROM templates WHERE id = :templateId LIMIT 1")
    suspend fun getTemplateWithShots(templateId: String): TemplateWithShotsRelation?

    @Query("SELECT id, rawJsonHash FROM templates")
    suspend fun getTemplateHashes(): List<TemplateHashProjection>

    @Upsert
    suspend fun upsertTemplate(template: TemplateEntity)

    @Query("DELETE FROM template_shots WHERE templateId = :templateId")
    suspend fun deleteShotsForTemplate(templateId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplateShots(shots: List<TemplateShotEntity>)

    @Transaction
    suspend fun upsertTemplateWithShots(template: TemplateEntity, shots: List<TemplateShotEntity>) {
        upsertTemplate(template)
        deleteShotsForTemplate(template.id)
        insertTemplateShots(shots)
    }

    @Transaction
    suspend fun upsertTemplatesWithShots(items: List<Pair<TemplateEntity, List<TemplateShotEntity>>>) {
        items.forEach { (template, shots) ->
            upsertTemplate(template)
            deleteShotsForTemplate(template.id)
            insertTemplateShots(shots)
        }
    }
}

data class TemplateHashProjection(
    val id: String,
    val rawJsonHash: String
)

@Dao
interface ProjectDao {
    @Transaction
    @Query("SELECT * FROM projects ORDER BY updatedAtEpochMs DESC")
    fun observeAllProjects(): Flow<List<ProjectFullRelation>>

    @Transaction
    @Query("SELECT * FROM projects WHERE status != 'exported' ORDER BY updatedAtEpochMs DESC LIMIT 1")
    fun observeMostRecentActiveProject(): Flow<ProjectFullRelation?>

    @Transaction
    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    fun observeProjectById(projectId: String): Flow<ProjectFullRelation?>

    @Transaction
    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectByIdOnce(projectId: String): ProjectFullRelation?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProjectShots(shots: List<ProjectShotEntity>)

    @Transaction
    suspend fun insertProjectWithShots(project: ProjectEntity, shots: List<ProjectShotEntity>) {
        insertProject(project)
        insertProjectShots(shots)
    }

    @Query(
        """
        UPDATE projects 
        SET experienceMode = :experienceMode,
            renderProfile = :renderProfile,
            aspectRatio = :aspectRatio,
            updatedAtEpochMs = :updatedAtEpochMs
        WHERE id = :projectId
        """
    )
    suspend fun updateProjectConfig(
        projectId: String,
        experienceMode: String,
        renderProfile: String,
        aspectRatio: String,
        updatedAtEpochMs: Long
    )

    @Query("UPDATE projects SET currentShotIndex = :shotIndex, updatedAtEpochMs = :updatedAtEpochMs WHERE id = :projectId")
    suspend fun updateCurrentShotIndex(projectId: String, shotIndex: Int, updatedAtEpochMs: Long)

    @Query("UPDATE projects SET status = :status, updatedAtEpochMs = :updatedAtEpochMs WHERE id = :projectId")
    suspend fun updateProjectStatus(projectId: String, status: String, updatedAtEpochMs: Long)

    @Query("SELECT * FROM video_takes WHERE projectShotId = :projectShotId ORDER BY takeNumber ASC")
    suspend fun getTakesForShot(projectShotId: String): List<VideoTakeEntity>

    @Query("SELECT * FROM video_takes WHERE id = :takeId LIMIT 1")
    suspend fun getTakeById(takeId: String): VideoTakeEntity?

    @Query("UPDATE video_takes SET isPreferred = 0 WHERE projectShotId = :projectShotId")
    suspend fun clearPreferredForShot(projectShotId: String)

    @Query("UPDATE video_takes SET isPreferred = 1 WHERE id = :takeId")
    suspend fun setPreferredTake(takeId: String)

    @Query("UPDATE project_shots SET selectedTakeId = :selectedTakeId, status = :status WHERE id = :projectShotId")
    suspend fun updateProjectShotSelection(projectShotId: String, selectedTakeId: String?, status: String)

    @Query("UPDATE project_shots SET customTrimStartMs = :trimStartMs, customTrimEndMs = :trimEndMs WHERE id = :projectShotId")
    suspend fun updateShotCustomTrim(projectShotId: String, trimStartMs: Long?, trimEndMs: Long?)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideoTake(take: VideoTakeEntity)

    @Query("DELETE FROM video_takes WHERE id = :takeId")
    suspend fun deleteVideoTakeById(takeId: String)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: String)

    @Transaction
    suspend fun registerRecordedTakeTransaction(
        projectId: String,
        projectShotId: String,
        take: VideoTakeEntity,
        nowMs: Long
    ) {
        clearPreferredForShot(projectShotId)
        insertVideoTake(take)
        updateProjectShotSelection(
            projectShotId = projectShotId,
            selectedTakeId = take.id,
            status = "captured"
        )
        updateProjectStatus(
            projectId = projectId,
            status = computeProjectStatusInTx(projectId),
            updatedAtEpochMs = nowMs
        )
    }

    @Transaction
    suspend fun selectPreferredTakeTransaction(
        projectId: String,
        projectShotId: String,
        takeId: String,
        nowMs: Long
    ) {
        clearPreferredForShot(projectShotId)
        setPreferredTake(takeId)
        updateProjectShotSelection(
            projectShotId = projectShotId,
            selectedTakeId = takeId,
            status = "captured"
        )
        updateProjectStatus(
            projectId = projectId,
            status = computeProjectStatusInTx(projectId),
            updatedAtEpochMs = nowMs
        )
    }

    @Transaction
    suspend fun deleteTakeTransaction(
        projectId: String,
        projectShotId: String,
        takeId: String,
        nowMs: Long
    ): VideoTakeEntity? {
        val target = getTakeById(takeId)
        deleteVideoTakeById(takeId)
        val remaining = getTakesForShot(projectShotId)
        if (remaining.isEmpty()) {
            updateProjectShotSelection(
                projectShotId = projectShotId,
                selectedTakeId = null,
                status = "pending"
            )
        } else {
            val fallback = remaining.firstOrNull { it.isPreferred } ?: remaining.last()
            clearPreferredForShot(projectShotId)
            setPreferredTake(fallback.id)
            updateProjectShotSelection(
                projectShotId = projectShotId,
                selectedTakeId = fallback.id,
                status = "captured"
            )
        }
        updateProjectStatus(
            projectId = projectId,
            status = computeProjectStatusInTx(projectId),
            updatedAtEpochMs = nowMs
        )
        return target
    }

    @Transaction
    suspend fun deleteUnusedTakesForProject(projectId: String): List<VideoTakeEntity> {
        val full = getProjectByIdOnce(projectId) ?: return emptyList()
        val deleted = mutableListOf<VideoTakeEntity>()
        for (shotRel in full.shots) {
            val takes = shotRel.takes
            if (takes.size <= 1) continue
            val keptId = shotRel.projectShot.selectedTakeId
                ?: takes.firstOrNull { it.isPreferred }?.id
                ?: continue
            for (take in takes) {
                if (take.id != keptId && !take.isPreferred) {
                    deleteVideoTakeById(take.id)
                    deleted += take
                }
            }
        }
        return deleted
    }

    suspend fun computeProjectStatusInTx(projectId: String): String {
        val full = getProjectByIdOnce(projectId) ?: return "shooting"
        if (full.project.status == "exported") return "exported"
        val total = full.shots.size
        val captured = full.shots.count { it.takes.isNotEmpty() }
        return when {
            captured == 0 -> "draft"
            captured >= total && total > 0 -> "ready_to_render"
            else -> "shooting"
        }
    }
}

@Dao
interface MusicTrackDao {
    @Query("SELECT * FROM music_tracks ORDER BY title ASC")
    fun observeAllMusicTracks(): Flow<List<MusicTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMusicTracks(tracks: List<MusicTrackEntity>)
}

@Dao
interface RenderJobDao {
    @Query("SELECT * FROM render_jobs WHERE projectId = :projectId ORDER BY createdAtEpochMs DESC")
    fun observeJobsForProject(projectId: String): Flow<List<RenderJobEntity>>

    @Query("SELECT * FROM render_jobs WHERE projectId = :projectId AND status = :status ORDER BY createdAtEpochMs DESC LIMIT 1")
    fun observeLatestJobWithStatus(projectId: String, status: String): Flow<RenderJobEntity?>

    @Query("SELECT * FROM render_jobs WHERE id = :jobId")
    suspend fun getJobById(jobId: String): RenderJobEntity?

    @Query("SELECT * FROM render_jobs WHERE status IN (:statuses)")
    suspend fun getJobsByStatuses(statuses: List<String>): List<RenderJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRenderJob(job: RenderJobEntity)

    @Query(
        "UPDATE render_jobs SET status = :status, startedAtEpochMs = :startedAtEpochMs, " +
            "tempFilePath = :tempFilePath WHERE id = :jobId"
    )
    suspend fun markRunning(
        jobId: String,
        status: String,
        startedAtEpochMs: Long,
        tempFilePath: String?
    )

    @Query("UPDATE render_jobs SET tempFilePath = :tempFilePath WHERE id = :jobId")
    suspend fun updateTempFilePath(jobId: String, tempFilePath: String?)

    @Query("UPDATE render_jobs SET progressPercent = :progressPercent WHERE id = :jobId AND status = 'running'")
    suspend fun updateProgress(jobId: String, progressPercent: Int)

    @Query(
        "UPDATE render_jobs SET status = :status, " +
            "progressPercent = COALESCE(:progressPercent, progressPercent), " +
            "outputUri = :outputUri, errorMessage = :errorMessage, " +
            "tempFilePath = NULL, finishedAtEpochMs = :finishedAtEpochMs WHERE id = :jobId"
    )
    suspend fun markTerminal(
        jobId: String,
        status: String,
        progressPercent: Int?,
        outputUri: String?,
        errorMessage: String?,
        finishedAtEpochMs: Long
    )

    @Transaction
    suspend fun reconcileOrphanedJobsTransaction(
        nowEpochMs: Long,
        reason: String,
        activeJobId: String? = null
    ): List<RenderJobEntity> {
        val candidates = getJobsByStatuses(listOf("queued", "running"))
            .filter { activeJobId == null || it.id != activeJobId }
        candidates.forEach { orphan ->
            markTerminal(
                jobId = orphan.id,
                status = "interrupted",
                progressPercent = null,
                outputUri = null,
                errorMessage = reason,
                finishedAtEpochMs = nowEpochMs
            )
        }
        return candidates
    }
}
