package com.shortfilm.engine.template

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.TemplateCategory
import org.junit.Test
import java.io.File

class BundledTemplatesCatalogTest {

    private val parser = TemplateParser()

    private fun resolveAssetsRoot(): File {
        val candidates = listOf(
            File("../../app/src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate app/src/main/assets from ${File(".").absolutePath}")
    }

    @Test
    fun `all bundled JSON templates and synthetic audio assets in app assets are valid`() {
        val assetsDir = resolveAssetsRoot()
        val indexFile = File(assetsDir, "templates/index.json")
        assertThat(indexFile.exists()).isTrue()

        val indexRes = parser.parseIndex(indexFile.readText(Charsets.UTF_8))
        assertThat(indexRes).isInstanceOf(AppResult.Success::class.java)
        val index = (indexRes as AppResult.Success).data

        assertThat(index.templateFiles).hasSize(16)
        assertThat(index.musicTracks).hasSize(10)

        index.musicTracks.forEach { track ->
            assertThat(track.assetPath.endsWith(".m4a")).isTrue()
            assertThat(track.durationMs).isAtLeast(10_000L)
            val audioFile = File(assetsDir, track.assetPath)
            assertThat(audioFile.exists()).isTrue()
            assertThat(audioFile.length()).isGreaterThan(1_024L)
            assertValidAudioContainerHeader(audioFile, track.assetPath)
        }

        val expectedSfxPaths = listOf(
            "audio/sfx/sfx_whoosh.wav",
            "audio/sfx/sfx_impact.wav",
            "audio/sfx/sfx_bass_drop.wav",
            "audio/sfx/sfx_shutter.wav",
            "audio/sfx/sfx_projector.wav",
            "audio/sfx/sfx_cheer.wav"
        )
        expectedSfxPaths.forEach { sfxPath ->
            val sfxFile = File(assetsDir, sfxPath)
            assertThat(sfxFile.exists()).isTrue()
            assertThat(sfxFile.length()).isGreaterThan(44L)
            val riffHeader = sfxFile.inputStream().use { String(it.readNBytes(4), Charsets.ISO_8859_1) }
            assertThat(riffHeader).isEqualTo("RIFF")
        }

        val knownMusicIds = index.musicTracks.map { it.id }.toSet()
        val categoriesCovered = mutableSetOf<TemplateCategory>()
        val seenIds = mutableSetOf<String>()
        index.templateFiles.forEach { relPath ->
            val file = File(assetsDir, relPath)
            assertThat(file.exists()).isTrue()
            val parseRes = parser.parseAndValidate(file.readText(Charsets.UTF_8), knownMusicIds)
            assertThat(parseRes).isInstanceOf(AppResult.Success::class.java)
            val tpl = (parseRes as AppResult.Success).data
            assertThat(seenIds.add(tpl.id)).isTrue()
            assertThat(tpl.isPremium).isFalse()
            categoriesCovered += tpl.category
            assertThat(tpl.totalShots).isAtLeast(5)
            tpl.renderProfiles.values.forEach { spec ->
                assertThat(File(assetsDir, spec.musicAssetPath).isFile).isTrue()
                spec.transitionSfxAssetPath?.let { sfxPath ->
                    assertThat(File(assetsDir, sfxPath).isFile).isTrue()
                }
            }
            assertTemplatePreviewAssetsExist(assetsDir, tpl)
        }

        assertThat(categoriesCovered).containsExactlyElementsIn(TemplateCategory.entries)

        CameraMovement.entries.forEach { movement ->
            val guideFile = File(assetsDir, "guides/movements/${movement.id}.mp4")
            assertThat(guideFile.isFile).isTrue()
            assertThat(guideFile.length()).isGreaterThan(10_000L)
            val mp4Header = guideFile.inputStream().use { String(it.readNBytes(16), Charsets.ISO_8859_1) }
            assertThat(mp4Header).contains("ftyp")
        }
    }

    @Test
    fun `all downloadable expansion pack templates are valid and 100 percent free`() {
        val assetsDir = resolveAssetsRoot()
        val catalogJson = File(assetsDir, "packs/packs_catalog.json").readText(Charsets.UTF_8)
        assertThat(catalogJson).doesNotContain("\"isPremium\": true")

        val packFiles = listOf("packs/alpine_roadtrip_001.json", "packs/film_noir_001.json")
        packFiles.forEach { relPath ->
            val file = File(assetsDir, relPath)
            assertThat(file.exists()).isTrue()
            val parseRes = parser.parseAndValidate(file.readText(Charsets.UTF_8))
            assertThat(parseRes).isInstanceOf(AppResult.Success::class.java)
            val tpl = (parseRes as AppResult.Success).data
            assertThat(tpl.isPremium).isFalse()
            assertThat(tpl.totalShots).isAtLeast(5)
            tpl.renderProfiles.values.forEach { spec ->
                assertThat(File(assetsDir, spec.musicAssetPath).isFile).isTrue()
                spec.transitionSfxAssetPath?.let { sfxPath ->
                    assertThat(File(assetsDir, sfxPath).isFile).isTrue()
                }
            }
            assertTemplatePreviewAssetsExist(assetsDir, tpl)
        }
    }

    private fun assertTemplatePreviewAssetsExist(
        assetsDir: File,
        tpl: com.shortfilm.domain.model.FilmTemplate
    ) {
        val thumbRel = tpl.thumbnailUri
        val videoRel = tpl.previewVideoUri
        assertThat(thumbRel).isNotNull()
        assertThat(videoRel).isNotNull()

        val thumbFile = File(assetsDir, thumbRel!!)
        assertThat(thumbFile.isFile).isTrue()
        assertThat(thumbFile.length()).isGreaterThan(5_000L)
        val pngHeader = thumbFile.inputStream().use { it.readNBytes(4) }
        assertThat(pngHeader.toList()).containsExactly(
            0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte()
        ).inOrder()

        val videoFile = File(assetsDir, videoRel!!)
        assertThat(videoFile.isFile).isTrue()
        assertThat(videoFile.length()).isGreaterThan(50_000L)
        val mp4Header = videoFile.inputStream().use { String(it.readNBytes(16), Charsets.ISO_8859_1) }
        assertThat(mp4Header).contains("ftyp")
    }

    private fun assertValidAudioContainerHeader(audioFile: File, assetPath: String) {
        val header = audioFile.inputStream().use { it.readNBytes(12) }
        val lower = assetPath.lowercase()
        when {
            lower.endsWith(".wav") -> {
                assertThat(header.size).isAtLeast(12)
                assertThat(String(header, 0, 4, Charsets.ISO_8859_1)).isEqualTo("RIFF")
            }
            lower.endsWith(".m4a") -> {
                assertThat(header.size).isAtLeast(8)
                assertThat(String(header, 4, 4, Charsets.ISO_8859_1)).isEqualTo("ftyp")
            }
            lower.endsWith(".ogg") -> {
                assertThat(header.size).isAtLeast(4)
                assertThat(String(header, 0, 4, Charsets.ISO_8859_1)).isEqualTo("OggS")
            }
            else -> error("Unsupported audio extension for $assetPath")
        }
    }
}
