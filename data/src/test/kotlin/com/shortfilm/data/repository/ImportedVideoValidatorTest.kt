package com.shortfilm.data.repository

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class ImportedVideoValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun copyStreamToTarget_copiesValidBytesAndReturnsLength() {
        val target = File(tempFolder.root, "nested/takes/clip.mp4")
        val payload = ByteArray(16_384) { (it % 251).toByte() }

        val result = ImportedVideoValidator.copyStreamToTarget(
            input = ByteArrayInputStream(payload),
            targetFile = target
        )

        assertThat(result).isInstanceOf(AppResult.Success::class.java)
        assertThat((result as AppResult.Success).data).isEqualTo(payload.size.toLong())
        assertThat(target.exists()).isTrue()
        assertThat(target.readBytes()).isEqualTo(payload)
    }

    @Test
    fun copyStreamToTarget_rejectsEmptyStreamAndDeletesTarget() {
        val target = File(tempFolder.root, "takes/empty.mp4")

        val result = ImportedVideoValidator.copyStreamToTarget(
            input = ByteArrayInputStream(ByteArray(0)),
            targetFile = target
        )

        assertThat(result).isInstanceOf(AppResult.Error::class.java)
        assertThat(target.exists()).isFalse()
    }

    @Test
    fun copyStreamToTarget_rejectsOversizedStreamAndDeletesPartialFile() {
        val target = File(tempFolder.root, "takes/oversized.mp4")
        val payload = ByteArray(2_048) { 0x2A }

        val result = ImportedVideoValidator.copyStreamToTarget(
            input = ByteArrayInputStream(payload),
            targetFile = target,
            maxBytes = 1_024L
        )

        assertThat(result).isInstanceOf(AppResult.Error::class.java)
        assertThat(target.exists()).isFalse()
    }

    @Test
    fun copyStreamToTarget_deletesPartialFileOnReadFailure() {
        val target = File(tempFolder.root, "takes/broken.mp4")
        val failingStream = object : InputStream() {
            private var emitted = false
            override fun read(): Int = throw IOException("Disk read failure")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (!emitted) {
                    emitted = true
                    b[off] = 1
                    b[off + 1] = 2
                    return 2
                }
                throw IOException("Stream aborted mid-copy")
            }
        }

        val result = ImportedVideoValidator.copyStreamToTarget(
            input = failingStream,
            targetFile = target
        )

        assertThat(result).isInstanceOf(AppResult.Error::class.java)
        assertThat(target.exists()).isFalse()
    }

    @Test
    fun validateMetadata_rejectsMissingVideoTrackShortDurationAndZeroDimensions() {
        val noTrack = ImportedVideoValidator.validateMetadata(
            hasVideoTrack = false,
            durationMs = 3_000L,
            width = 1920,
            height = 1080
        )
        assertThat(noTrack).isInstanceOf(AppResult.Error::class.java)

        val tooShort = ImportedVideoValidator.validateMetadata(
            hasVideoTrack = true,
            durationMs = 350L,
            width = 1920,
            height = 1080
        )
        assertThat(tooShort).isInstanceOf(AppResult.Error::class.java)

        val zeroDims = ImportedVideoValidator.validateMetadata(
            hasVideoTrack = true,
            durationMs = 3_000L,
            width = 0,
            height = 1080
        )
        assertThat(zeroDims).isInstanceOf(AppResult.Error::class.java)
    }

    @Test
    fun validateMetadata_acceptsValidVideoMetadata() {
        val valid = ImportedVideoValidator.validateMetadata(
            hasVideoTrack = true,
            durationMs = 3_000L,
            width = 1920,
            height = 1080
        )
        assertThat(valid).isInstanceOf(AppResult.Success::class.java)
    }
}
