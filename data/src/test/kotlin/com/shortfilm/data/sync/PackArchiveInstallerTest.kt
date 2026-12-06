package com.shortfilm.data.sync

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import com.shortfilm.engine.template.TemplateParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PackArchiveInstallerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val installer = PackArchiveInstaller(TemplateParser())

    private fun validTemplateJson(
        id: String = "pack_tpl_01",
        thumb: String? = "previews/thumb.png",
        video: String? = "previews/demo.mp4"
    ): String {
        val thumbField = thumb?.let { "\"thumbnailUri\": \"$it\"," } ?: ""
        val videoField = video?.let { "\"previewVideoUri\": \"$it\"," } ?: ""
        return """
            {
              "schemaVersion": 2,
              "id": "$id",
              "name": "Remote Pack Film",
              "tagline": "Tag",
              "description": "Desc",
              "category": "travel",
              "difficulty": "beginner",
              "defaultAspectRatio": "9:16",
              "supportedAspectRatios": ["9:16", "16:9"],
              "defaultRenderProfile": "cinematic",
              "accentHex": "#38BDF8",
              $thumbField
              $videoField
              "renderProfiles": {
                "cinematic": {
                  "durationScale": 1.0,
                  "targetDurationSec": 18,
                  "colorGrading": "warm_cinema",
                  "defaultTransition": "cross_dissolve",
                  "musicTrackId": "travel_ambient_01",
                  "musicTitle": "Horizon",
                  "musicMood": "Ambient",
                  "musicAssetPath": "audio/travel_ambient_01.wav",
                  "titleTypography": "Serif"
                }
              },
              "scenes": [
                {
                  "id": "sc1",
                  "title": "Scene 1",
                  "narrativeRole": "Intro",
                  "shots": [
                    {
                      "id": "s1",
                      "title": "Shot 1",
                      "shotType": "wide",
                      "cameraMovement": "static",
                      "framingGuide": "rule_of_thirds",
                      "instruction": "Hold steady",
                      "targetDurationMs": 3000,
                      "minSourceDurationMs": 5000
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
    }

    private fun zipFile(vararg entries: Pair<String, ByteArray>): File {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            entries.forEach { (name, data) ->
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return tmp.newFile("archive_${System.nanoTime()}.zip").apply { writeBytes(bos.toByteArray()) }
    }

    @Test
    fun `valid remote zip installs atomically, rewrites media uris, and cleans staging`() = runTest {
        val stagingRoot = File(tmp.root, "cache/pack_staging")
        val packsRoot = File(tmp.root, "files/templates/packs")
        val archive = zipFile(
            "pack_tpl_01.json" to validTemplateJson().toByteArray(),
            "previews/thumb.png" to byteArrayOf(1, 2, 3, 4),
            "previews/demo.mp4" to byteArrayOf(5, 6, 7, 8)
        )
        val sha = SafePackArchiveExtractor.sha256Of(archive)

        var committedTemplates: List<String> = emptyList()
        var committedThumbUri: String? = null
        val res = installer.stageValidateAndSwapZipArchive(
            packId = "pack_remote_1",
            archiveFile = archive,
            expectedSizeBytes = archive.length(),
            expectedSha256 = sha,
            stagingRootDir = stagingRoot,
            packsRootDir = packsRoot
        ) { items ->
            committedTemplates = items.map { it.first.id }
            committedThumbUri = items.first().first.thumbnailUri
        }

        assertThat(res).isEqualTo(AppResult.Success(1))
        assertThat(committedTemplates).containsExactly("pack_tpl_01")
        val finalDir = File(packsRoot, "pack_remote_1")
        assertThat(File(finalDir, "pack_tpl_01.json").isFile).isTrue()
        assertThat(File(finalDir, "previews/thumb.png").isFile).isTrue()
        assertThat(committedThumbUri).startsWith("file:")
        assertThat(committedThumbUri).contains("pack_remote_1")
        assertThat(stagingRoot.listFiles().orEmpty()).isEmpty()
    }

    @Test
    fun `invalid internal json or missing media preserves previously installed pack untouched`() = runTest {
        val stagingRoot = File(tmp.root, "cache/pack_staging")
        val packsRoot = File(tmp.root, "files/templates/packs")
        val existingDir = File(packsRoot, "pack_remote_1").apply { mkdirs() }
        val sentinelFile = File(existingDir, "existing.json").apply { writeText("sentinel-v1") }

        val badJsonArchive = zipFile(
            "broken.json" to "{ invalid json".toByteArray()
        )
        var dbCommitted = false
        val badJsonRes = installer.stageValidateAndSwapZipArchive(
            packId = "pack_remote_1",
            archiveFile = badJsonArchive,
            expectedSizeBytes = badJsonArchive.length(),
            expectedSha256 = SafePackArchiveExtractor.sha256Of(badJsonArchive),
            stagingRootDir = stagingRoot,
            packsRootDir = packsRoot
        ) { dbCommitted = true }

        assertThat(badJsonRes).isInstanceOf(AppResult.Error::class.java)
        assertThat(dbCommitted).isFalse()
        assertThat(sentinelFile.readText()).isEqualTo("sentinel-v1")

        // Valid JSON referencing missing preview MP4 inside ZIP
        val missingMediaArchive = zipFile(
            "pack_tpl_01.json" to validTemplateJson().toByteArray(),
            "previews/thumb.png" to byteArrayOf(1, 2, 3)
        )
        val missingMediaRes = installer.stageValidateAndSwapZipArchive(
            packId = "pack_remote_1",
            archiveFile = missingMediaArchive,
            expectedSizeBytes = missingMediaArchive.length(),
            expectedSha256 = SafePackArchiveExtractor.sha256Of(missingMediaArchive),
            stagingRootDir = stagingRoot,
            packsRootDir = packsRoot
        ) { dbCommitted = true }

        assertThat(missingMediaRes).isInstanceOf(AppResult.Error::class.java)
        assertThat(dbCommitted).isFalse()
        assertThat(sentinelFile.readText()).isEqualTo("sentinel-v1")
        assertThat(stagingRoot.listFiles().orEmpty()).isEmpty()
    }

    @Test
    fun `database commit failure rolls back swapped pack directory to prior version`() = runTest {
        val stagingRoot = File(tmp.root, "cache/pack_staging")
        val packsRoot = File(tmp.root, "files/templates/packs")
        val existingDir = File(packsRoot, "pack_remote_1").apply { mkdirs() }
        val originalFile = File(existingDir, "existing.json").apply { writeText("keep-me-safe") }

        val archive = zipFile(
            "pack_tpl_01.json" to validTemplateJson(thumb = null, video = null).toByteArray()
        )
        val res = installer.stageValidateAndSwapZipArchive(
            packId = "pack_remote_1",
            archiveFile = archive,
            expectedSizeBytes = archive.length(),
            expectedSha256 = SafePackArchiveExtractor.sha256Of(archive),
            stagingRootDir = stagingRoot,
            packsRootDir = packsRoot
        ) {
            throw IllegalStateException("Simulated Room transaction failure")
        }

        assertThat(res).isInstanceOf(AppResult.Error::class.java)
        assertThat(originalFile.isFile).isTrue()
        assertThat(originalFile.readText()).isEqualTo("keep-me-safe")
        assertThat(File(existingDir, "pack_tpl_01.json").exists()).isFalse()
    }

    @Test
    fun `validateHttpsUrl rejects http, file, and blank urls`() {
        listOf("", "   ", "http://example.com/pack.zip", "file:///etc/passwd", "not a url").forEach { bad ->
            try {
                installer.validateHttpsUrl(bad)
                fail("Expected PackArchiveException for '$bad'")
            } catch (_: PackArchiveException) {
            }
        }
        val ok = installer.validateHttpsUrl("https://cdn.example.com/packs/roadtrip_v2.zip")
        assertThat(ok.protocol).isEqualTo("https")
        assertThat(ok.host).isEqualTo("cdn.example.com")
    }
}
