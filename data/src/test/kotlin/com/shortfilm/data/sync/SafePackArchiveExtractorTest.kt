package com.shortfilm.data.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SafePackArchiveExtractorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun zip(vararg entries: Pair<String, ByteArray>): File {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            entries.forEach { (name, data) ->
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return tmp.newFile().apply { writeBytes(bos.toByteArray()) }
    }

    private fun assertRejected(archive: File, limits: PackExtractionLimits = PackExtractionLimits()): File {
        val staging = File(tmp.root, "staging_${System.nanoTime()}")
        try {
            SafePackArchiveExtractor.extract(archive, staging, limits)
            fail("Expected PackArchiveException")
        } catch (_: PackArchiveException) {
        }
        assertThat(staging.exists()).isFalse()
        return staging
    }

    @Test
    fun `valid archive is extracted inside staging`() {
        val a = zip("template.json" to "{}".toByteArray(), "media/thumb.png" to ByteArray(10))
        val staging = File(tmp.root, "ok")
        val files = SafePackArchiveExtractor.extract(a, staging)
        assertThat(files).hasSize(2)
        files.forEach { assertThat(it.canonicalPath).startsWith(staging.canonicalPath) }
    }

    @Test
    fun `zip slip variants are blocked`() {
        assertRejected(zip("../../evil.sh" to ByteArray(4)))
        assertRejected(zip("/abs/evil" to ByteArray(4)))
        assertRejected(zip("a/../../evil" to ByteArray(4)))
        assertRejected(zip("C:/evil.txt" to ByteArray(4)))
        assertRejected(zip("..\\evil.txt" to ByteArray(4)))
        assertThat(File(tmp.root.parentFile, "evil.sh").exists()).isFalse()
    }

    @Test
    fun `zip bomb quotas are enforced on real stream size`() {
        val big = ByteArray(2 * 1024 * 1024)
        assertRejected(zip("big.bin" to big), PackExtractionLimits(maxEntryBytes = 1024 * 1024))
        assertRejected(
            zip("a.bin" to big, "b.bin" to big),
            PackExtractionLimits(maxTotalBytes = 3L * 1024 * 1024, maxCompressionRatio = 100000)
        )
        assertRejected(zip("zeros.bin" to ByteArray(5 * 1024 * 1024)), PackExtractionLimits(maxCompressionRatio = 50))
        assertRejected(zip("1" to ByteArray(1), "2" to ByteArray(1), "3" to ByteArray(1)), PackExtractionLimits(maxEntries = 2))
    }

    @Test
    fun `wrong sha256 or size is rejected and correct one accepted`() {
        val a = zip("t.json" to "{}".toByteArray())
        val sha = SafePackArchiveExtractor.sha256Of(a)
        SafePackArchiveExtractor.verifyIntegrity(a, a.length(), sha)
        try {
            SafePackArchiveExtractor.verifyIntegrity(a, a.length(), "00".repeat(32))
            fail("sha")
        } catch (_: PackArchiveException) {
        }
        try {
            SafePackArchiveExtractor.verifyIntegrity(a, a.length() + 1, sha)
            fail("size")
        } catch (_: PackArchiveException) {
        }
    }

    @Test
    fun `failed extraction does not touch an existing installed pack`() {
        val installed = File(tmp.root, "installed/pack").apply { mkdirs() }
        File(installed, "t.json").writeText("original")
        assertRejected(zip("../x" to ByteArray(1)))
        assertThat(File(installed, "t.json").readText()).isEqualTo("original")
    }
}
