package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DifficultyLevel
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.ProjectStatus
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RenderProfileSpec
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotCaptureStatus
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplateScene
import com.shortfilm.domain.model.TemplateShot
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VideoTake
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

class RenderPreflightAndGalleryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildProject(videoPath: String?): FilmProject {
        val tShot = TemplateShot(
            id = "s1",
            sceneId = "sc1",
            sceneTitle = "Intro",
            orderIndex = 0,
            title = "Plan 1",
            shotType = ShotType.WIDE,
            cameraMovement = CameraMovement.STATIC,
            framingGuide = FramingGuide.CENTER_SUBJECT,
            instruction = "Hold still",
            lightingOrSetupTip = "Daylight",
            targetDurationMs = 3_000L,
            minSourceDurationMs = 1_500L,
            stabilizationRequired = false,
            allowSlowMotion = false,
            transitionOut = TransitionType.CUT,
            scoringWeights = ScoringWeights()
        )
        val template = FilmTemplate(
            id = "tpl",
            schemaVersion = 1,
            name = "Test",
            tagline = "Tag",
            description = "Desc",
            category = TemplateCategory.CINEMATIC,
            difficulty = DifficultyLevel.BEGINNER,
            shootingConditions = emptyList(),
            defaultAspectRatio = AspectRatio.VERTICAL_9_16,
            supportedAspectRatios = listOf(AspectRatio.VERTICAL_9_16),
            defaultRenderProfile = RenderProfile.CINEMATIC,
            renderProfiles = mapOf(
                RenderProfile.CINEMATIC to RenderProfileSpec(
                    profile = RenderProfile.CINEMATIC,
                    durationScale = 1f,
                    targetDurationSec = 15,
                    colorGrading = ColorGradingProfile.WARM_CINEMA,
                    defaultTransition = TransitionType.CUT,
                    musicTrackId = "m1",
                    musicTitle = "Music",
                    musicMood = "Calm",
                    musicAssetPath = "audio/travel_ambient_01.wav",
                    titleTypography = "sans",
                    supportedRatios = listOf(AspectRatio.VERTICAL_9_16)
                )
            ),
            scenes = listOf(TemplateScene("sc1", 0, "Intro", "Open", listOf(tShot))),
            isPremium = false,
            accentHex = "#D4AF37"
        )
        val take = videoPath?.let { path ->
            VideoTake(
                id = "t1",
                projectShotId = "ps1",
                takeNumber = 1,
                localUri = path,
                thumbnailUri = null,
                proxyUri = null,
                durationMs = 4_000L,
                width = 1920,
                height = 1080,
                fps = 30f,
                rotationDegrees = 0,
                qualityScore = 0.9f,
                isPreferred = true,
                createdAtEpochMs = 1_000L
            )
        }
        return FilmProject(
            id = "proj-1",
            title = "Film",
            template = template,
            experienceMode = ExperienceMode.QUICK_CINEMA,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.VERTICAL_9_16,
            status = ProjectStatus.READY_TO_RENDER,
            currentShotIndex = 0,
            shots = listOf(
                ProjectShot(
                    id = "ps1",
                    projectId = "proj-1",
                    templateShot = tShot,
                    selectedTakeId = take?.id,
                    customTrimStartMs = null,
                    customTrimEndMs = null,
                    status = if (take != null) ShotCaptureStatus.CAPTURED else ShotCaptureStatus.PENDING,
                    takes = listOfNotNull(take)
                )
            ),
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L
        )
    }

    @Test
    fun `validateSources rejects missing file and zero-byte file and accepts non-empty file`() {
        val missingPath = File(tempFolder.root, "missing.mp4").absolutePath
        assertThat(RenderPreflightValidator.validateSources(buildProject(missingPath)))
            .isInstanceOf(PreflightResult.Invalid::class.java)

        val emptyFile = tempFolder.newFile("empty.mp4")
        assertThat(RenderPreflightValidator.validateSources(buildProject(emptyFile.absolutePath)))
            .isInstanceOf(PreflightResult.Invalid::class.java)

        val validFile = tempFolder.newFile("valid.mp4").apply { writeBytes(ByteArray(128)) }
        assertThat(RenderPreflightValidator.validateSources(buildProject(validFile.absolutePath)))
            .isEqualTo(PreflightResult.Valid)
    }

    @Test
    fun `validateStorage requires estimated bytes plus 150 MiB margin`() {
        val providerLow = object : StorageSpaceProvider {
            override fun availableBytes(directory: File): Long = 100L * 1024L * 1024L
        }
        val lowResult = RenderPreflightValidator.validateStorage(
            exportsDir = tempFolder.root,
            totalDurationMs = 15_000L,
            shortEdgePx = 1080,
            passCount = 1,
            storageProvider = providerLow
        )
        assertThat(lowResult).isInstanceOf(PreflightResult.Invalid::class.java)

        val providerOk = object : StorageSpaceProvider {
            override fun availableBytes(directory: File): Long = 500L * 1024L * 1024L
        }
        val okResult = RenderPreflightValidator.validateStorage(
            exportsDir = tempFolder.root,
            totalDurationMs = 15_000L,
            shortEdgePx = 1080,
            passCount = 2,
            storageProvider = providerOk
        )
        assertThat(okResult).isEqualTo(PreflightResult.Valid)
    }

    @Test
    fun `exportMp4UsingGateway cleans up item if openOutputStream returns null`() {
        val src = tempFolder.newFile("film.mp4").apply { writeBytes(ByteArray(64) { 1 }) }
        var publishedCalled = false
        var deletedRef: String? = null

        val gateway = object : GalleryStorageGateway<String> {
            override fun insertPending(displayName: String): String = "content://media/video/1"
            override fun openOutputStream(ref: String): OutputStream? = null
            override fun markPublished(ref: String): Boolean {
                publishedCalled = true
                return true
            }
            override fun delete(ref: String) {
                deletedRef = ref
            }
        }

        try {
            GalleryMediaExporter.exportMp4UsingGateway(src, "My Film", gateway)
            fail("Expected IOException when output stream is null")
        } catch (_: IOException) {
            // Expected
        }

        assertThat(publishedCalled).isFalse()
        assertThat(deletedRef).isEqualTo("content://media/video/1")
    }

    @Test
    fun `exportMp4UsingGateway cleans up item on IO failure during copy`() {
        val src = tempFolder.newFile("film2.mp4").apply { writeBytes(ByteArray(1024) { 7 }) }
        var publishedCalled = false
        var deletedRef: String? = null

        val failingStream = object : FilterOutputStream(ByteArrayOutputStream()) {
            override fun write(b: ByteArray, off: Int, len: Int) {
                throw IOException("Simulated disk write error")
            }
        }

        val gateway = object : GalleryStorageGateway<String> {
            override fun insertPending(displayName: String): String = "content://media/video/2"
            override fun openOutputStream(ref: String): OutputStream = failingStream
            override fun markPublished(ref: String): Boolean {
                publishedCalled = true
                return true
            }
            override fun delete(ref: String) {
                deletedRef = ref
            }
        }

        try {
            GalleryMediaExporter.exportMp4UsingGateway(src, "My Film", gateway)
            fail("Expected IOException on copy failure")
        } catch (_: IOException) {
            // Expected
        }

        assertThat(publishedCalled).isFalse()
        assertThat(deletedRef).isEqualTo("content://media/video/2")
    }

    @Test
    fun `exportMp4UsingGateway marks published only after full byte count verified`() {
        val payload = ByteArray(256) { it.toByte() }
        val src = tempFolder.newFile("film3.mp4").apply { writeBytes(payload) }
        val captured = ByteArrayOutputStream()
        val steps = mutableListOf<String>()

        val gateway = object : GalleryStorageGateway<String> {
            override fun insertPending(displayName: String): String {
                steps += "insertPending"
                return "content://media/video/3"
            }

            override fun openOutputStream(ref: String): OutputStream {
                steps += "openOutputStream"
                return captured
            }

            override fun markPublished(ref: String): Boolean {
                assertThat(captured.size()).isEqualTo(payload.size)
                steps += "markPublished"
                return true
            }

            override fun delete(ref: String) {
                steps += "delete"
            }
        }

        val uri = GalleryMediaExporter.exportMp4UsingGateway(src, "Sunset Walk!", gateway)

        assertThat(uri).isEqualTo("content://media/video/3")
        assertThat(steps).containsExactly("insertPending", "openOutputStream", "markPublished").inOrder()
        assertThat(captured.toByteArray()).isEqualTo(payload)
    }
}
