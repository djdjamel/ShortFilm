package com.shortfilm.data.repository

import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.core.database.dao.RenderJobDao
import com.shortfilm.data.mapper.EntityMappers.toDomain
import com.shortfilm.data.mapper.EntityMappers.toEntity
import com.shortfilm.domain.model.RenderJob
import com.shortfilm.domain.model.RenderJobStatus
import com.shortfilm.domain.repository.RenderJobRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

internal const val DEFAULT_ORPHAN_INTERRUPTION_REASON: String =
    "Export interrompu suite à la fermeture de l'application ou de l'appareil. Aucune prise n'a été perdue."

/**
 * Commits DB orphan reconciliation before deleting leftover `.mp4.tmp` files on disk.
 */
internal suspend fun reconcileOrphanedJobsWithPostCommitCleanup(
    reconcileInDb: suspend () -> List<RenderJob>,
    deleteFile: (String) -> Unit
): List<RenderJob> {
    val reconciled = reconcileInDb()
    reconciled.forEach { orphan ->
        val path = orphan.tempFilePath
        if (!path.isNullOrBlank()) {
            runCatching { deleteFile(path) }
        }
    }
    return reconciled
}

@Singleton
class OfflineFirstRenderJobRepository @Inject constructor(
    private val renderJobDao: RenderJobDao,
    @Dispatcher(SfDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : RenderJobRepository {

    override fun observeJobsForProject(projectId: String): Flow<List<RenderJob>> =
        renderJobDao.observeJobsForProject(projectId).map { list -> list.map { it.toDomain() } }

    override fun observeLatestInterruptedJob(projectId: String): Flow<RenderJob?> =
        renderJobDao.observeLatestJobWithStatus(projectId, RenderJobStatus.INTERRUPTED.id)
            .map { it?.toDomain() }

    override suspend fun getJobById(jobId: String): RenderJob? = withContext(ioDispatcher) {
        renderJobDao.getJobById(jobId)?.toDomain()
    }

    override suspend fun createQueuedJob(job: RenderJob) = withContext(ioDispatcher) {
        renderJobDao.upsertRenderJob(job.toEntity())
    }

    override suspend fun markRunning(
        jobId: String,
        startedAtEpochMs: Long,
        tempFilePath: String?
    ) = withContext(ioDispatcher) {
        renderJobDao.markRunning(
            jobId = jobId,
            status = RenderJobStatus.RUNNING.id,
            startedAtEpochMs = startedAtEpochMs,
            tempFilePath = tempFilePath
        )
    }

    override suspend fun updateTempFilePath(jobId: String, tempFilePath: String?) = withContext(ioDispatcher) {
        renderJobDao.updateTempFilePath(jobId, tempFilePath)
    }

    override suspend fun updateProgress(jobId: String, progressPercent: Int) = withContext(ioDispatcher) {
        renderJobDao.updateProgress(jobId, progressPercent.coerceIn(0, 100))
    }

    override suspend fun markCompleted(
        jobId: String,
        outputUri: String?,
        finishedAtEpochMs: Long
    ) = withContext(ioDispatcher) {
        renderJobDao.markTerminal(
            jobId = jobId,
            status = RenderJobStatus.COMPLETED.id,
            progressPercent = 100,
            outputUri = outputUri,
            errorMessage = null,
            finishedAtEpochMs = finishedAtEpochMs
        )
    }

    override suspend fun markFailed(
        jobId: String,
        errorMessage: String,
        finishedAtEpochMs: Long
    ) = withContext(ioDispatcher) {
        renderJobDao.markTerminal(
            jobId = jobId,
            status = RenderJobStatus.FAILED.id,
            progressPercent = null,
            outputUri = null,
            errorMessage = errorMessage,
            finishedAtEpochMs = finishedAtEpochMs
        )
    }

    override suspend fun markCancelled(
        jobId: String,
        finishedAtEpochMs: Long
    ) = withContext(ioDispatcher) {
        renderJobDao.markTerminal(
            jobId = jobId,
            status = RenderJobStatus.CANCELLED.id,
            progressPercent = null,
            outputUri = null,
            errorMessage = null,
            finishedAtEpochMs = finishedAtEpochMs
        )
    }

    override suspend fun markInterrupted(
        jobId: String,
        reason: String,
        finishedAtEpochMs: Long
    ) = withContext(ioDispatcher) {
        renderJobDao.markTerminal(
            jobId = jobId,
            status = RenderJobStatus.INTERRUPTED.id,
            progressPercent = null,
            outputUri = null,
            errorMessage = reason,
            finishedAtEpochMs = finishedAtEpochMs
        )
    }

    override suspend fun reconcileOrphanedJobs(
        nowEpochMs: Long,
        activeJobId: String?
    ): List<RenderJob> = withContext(ioDispatcher) {
        reconcileOrphanedJobsWithPostCommitCleanup(
            reconcileInDb = {
                renderJobDao.reconcileOrphanedJobsTransaction(
                    nowEpochMs = nowEpochMs,
                    reason = DEFAULT_ORPHAN_INTERRUPTION_REASON,
                    activeJobId = activeJobId
                ).map { it.toDomain() }
            },
            deleteFile = { path -> File(path).delete() }
        )
    }
}
