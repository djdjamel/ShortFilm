package com.shortfilm.data.repository

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.database.entity.VideoTakeEntity
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DeleteTakeOrderingTest {

    private fun sampleTake() = VideoTakeEntity(
        id = "take-1",
        projectShotId = "shot-1",
        takeNumber = 1,
        localUri = "/tmp/take_1.mp4",
        thumbnailUri = "/tmp/thumb_1.jpg",
        proxyUri = null,
        durationMs = 4500L,
        width = 1920,
        height = 1080,
        fps = 30f,
        rotationDegrees = 0,
        qualityScore = 88f,
        isPreferred = true,
        createdAtEpochMs = 1_000L
    )

    @Test
    fun `files are deleted only after database transaction succeeds`() = runTest {
        val events = mutableListOf<String>()
        val entity = sampleTake()

        OfflineFirstProjectRepository.executeDeleteTakeWithPostCommitCleanup(
            commitDbDeletion = {
                events += "db_commit"
                entity
            },
            deleteFile = { path ->
                events += "delete:$path"
            }
        )

        assertThat(events).containsExactly(
            "db_commit",
            "delete:/tmp/take_1.mp4",
            "delete:/tmp/thumb_1.jpg"
        ).inOrder()
    }

    @Test
    fun `files are preserved when database transaction fails`() = runTest {
        val deletedPaths = mutableListOf<String>()
        var failure: Throwable? = null

        try {
            OfflineFirstProjectRepository.executeDeleteTakeWithPostCommitCleanup(
                commitDbDeletion = {
                    throw IllegalStateException("SQLite write failure")
                },
                deleteFile = { path ->
                    deletedPaths += path
                }
            )
        } catch (t: Throwable) {
            failure = t
        }

        assertThat(failure).isInstanceOf(IllegalStateException::class.java)
        assertThat(deletedPaths).isEmpty()
    }
}
