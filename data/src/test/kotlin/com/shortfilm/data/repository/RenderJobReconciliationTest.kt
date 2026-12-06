package com.shortfilm.data.repository

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.RenderJob
import com.shortfilm.domain.model.RenderJobStatus
import com.shortfilm.domain.model.RenderProfile
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RenderJobReconciliationTest {

    private fun fakeJob(
        id: String,
        status: RenderJobStatus,
        tempFilePath: String? = null
    ) = RenderJob(
        id = id,
        projectId = "proj-1",
        renderProfile = RenderProfile.CINEMATIC,
        aspectRatio = AspectRatio.VERTICAL_9_16,
        resolutionHeight = 1080,
        status = status,
        progressPercent = 45,
        outputUri = null,
        errorMessage = null,
        createdAtEpochMs = 1_000L,
        tempFilePath = tempFilePath,
        startedAtEpochMs = 2_000L
    )

    @Test
    fun `reconcileOrphanedJobsWithPostCommitCleanup transitions orphans in DB before deleting temp files`() = runTest {
        val events = mutableListOf<String>()
        val jobs = mutableMapOf(
            "job-running" to fakeJob("job-running", RenderJobStatus.RUNNING, "/tmp/running.mp4.tmp"),
            "job-queued" to fakeJob("job-queued", RenderJobStatus.QUEUED, "/tmp/queued.mp4.tmp"),
            "job-done" to fakeJob("job-done", RenderJobStatus.COMPLETED, "/tmp/done.mp4")
        )

        val reconciled = reconcileOrphanedJobsWithPostCommitCleanup(
            reconcileInDb = {
                events += "db_commit"
                val orphans = jobs.values.filter {
                    it.status == RenderJobStatus.QUEUED || it.status == RenderJobStatus.RUNNING
                }
                orphans.forEach { orphan ->
                    jobs[orphan.id] = orphan.copy(
                        status = RenderJobStatus.INTERRUPTED,
                        tempFilePath = null,
                        errorMessage = DEFAULT_ORPHAN_INTERRUPTION_REASON,
                        finishedAtEpochMs = 9_999L
                    )
                }
                orphans
            },
            deleteFile = { path ->
                events += "delete:$path"
            }
        )

        assertThat(reconciled.map { it.id }).containsExactly("job-running", "job-queued")
        assertThat(jobs.getValue("job-running").status).isEqualTo(RenderJobStatus.INTERRUPTED)
        assertThat(jobs.getValue("job-queued").status).isEqualTo(RenderJobStatus.INTERRUPTED)
        assertThat(jobs.getValue("job-done").status).isEqualTo(RenderJobStatus.COMPLETED)
        assertThat(events).containsExactly(
            "db_commit",
            "delete:/tmp/running.mp4.tmp",
            "delete:/tmp/queued.mp4.tmp"
        ).inOrder()
    }

    @Test
    fun `reconcileOrphanedJobsWithPostCommitCleanup ignores null or blank temp paths`() = runTest {
        val deleted = mutableListOf<String>()
        val orphanNoTemp = fakeJob("job-1", RenderJobStatus.QUEUED, tempFilePath = " ")

        val result = reconcileOrphanedJobsWithPostCommitCleanup(
            reconcileInDb = { listOf(orphanNoTemp) },
            deleteFile = { deleted += it }
        )

        assertThat(result).hasSize(1)
        assertThat(deleted).isEmpty()
    }
}
