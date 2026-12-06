package com.shortfilm.data.repository

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.database.entity.VideoTakeEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.fail
import org.junit.Test

class PostExportTakeRetentionTest {

    private fun fakeTake(id: String, path: String, thumb: String? = null) = VideoTakeEntity(
        id = id,
        projectShotId = "ps_1",
        takeNumber = 1,
        localUri = path,
        thumbnailUri = thumb,
        proxyUri = null,
        durationMs = 4000L,
        width = 1920,
        height = 1080,
        fps = 30f,
        rotationDegrees = 0,
        qualityScore = 0.8f,
        isPreferred = false,
        createdAtEpochMs = 1L
    )

    @Test
    fun `keepUnusedTakes true performs no DB purge and deletes no files`() = runTest {
        var dbPurged = false
        val deletedPaths = mutableListOf<String>()

        val count = OfflineFirstProjectRepository.executePostExportRetention(
            keepUnusedTakes = true,
            purgeUnusedTakesInDb = {
                dbPurged = true
                listOf(fakeTake("t1", "/tmp/unused.mp4"))
            },
            deleteFile = { deletedPaths += it }
        )

        assertThat(count).isEqualTo(0)
        assertThat(dbPurged).isFalse()
        assertThat(deletedPaths).isEmpty()
    }

    @Test
    fun `keepUnusedTakes false purges unused takes in DB first then deletes video and thumbnail files`() = runTest {
        val log = mutableListOf<String>()

        val count = OfflineFirstProjectRepository.executePostExportRetention(
            keepUnusedTakes = false,
            purgeUnusedTakesInDb = {
                log += "db-purge"
                listOf(
                    fakeTake("t1", "/tmp/take1.mp4", "/tmp/thumb1.jpg"),
                    fakeTake("t2", "/tmp/take2.mp4", null)
                )
            },
            deleteFile = { path -> log += "del:$path" }
        )

        assertThat(count).isEqualTo(2)
        assertThat(log).containsExactly(
            "db-purge",
            "del:/tmp/take1.mp4",
            "del:/tmp/thumb1.jpg",
            "del:/tmp/take2.mp4"
        ).inOrder()
    }

    @Test
    fun `DB purge failure leaves all unused files untouched`() = runTest {
        val deleted = mutableListOf<String>()
        try {
            OfflineFirstProjectRepository.executePostExportRetention(
                keepUnusedTakes = false,
                purgeUnusedTakesInDb = { error("DB failure") },
                deleteFile = { deleted += it }
            )
            fail("Expected IllegalStateException")
        } catch (_: IllegalStateException) {
        }
        assertThat(deleted).isEmpty()
    }
}
