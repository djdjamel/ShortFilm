package com.shortfilm.app

import android.content.Context
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.engine.timeline.TimelineGenerator
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class GalleryVideoImportIntegrationAndroidTest {

    private lateinit var appContext: Context
    private lateinit var entryPoint: AppQualificationEntryPoint
    private lateinit var workDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        entryPoint = EntryPointAccessors.fromApplication(appContext, AppQualificationEntryPoint::class.java)
        workDir = File(appContext.cacheDir, "gallery_import_test").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @Test
    fun importTakeFromContentUri_copiesValidatesAnalyzesGeneratesThumbnailAndRejectsCorruptFiles() = runBlocking<Unit> {
        val projectRepo = entryPoint.projectRepository()
        val templateRepo = entryPoint.templateRepository()
        templateRepo.ensureSeeded()

        val projectId = (projectRepo.createProject(
            templateId = "travel_cinematic_001",
            customTitle = "GalleryImport_${System.currentTimeMillis()}",
            experienceMode = ExperienceMode.QUICK_CINEMA,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9
        ) as AppResult.Success).data

        try {
            val created = checkNotNull(projectRepo.getProjectById(projectId))
            val firstShot = created.shots.first()

            val sampleMp4 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "external_gallery_clip.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 3_000L,
                primaryColor = Color.rgb(36, 128, 210),
                secondaryColor = Color.rgb(244, 178, 52),
                label = "IMPORT",
                toneHz = 260.0
            )

            val importResult = projectRepo.importTakeFromContentUri(
                projectId = projectId,
                projectShotId = firstShot.id,
                contentUri = Uri.fromFile(sampleMp4).toString()
            )
            assertThat(importResult).isInstanceOf(AppResult.Success::class.java)

            val importedTake = (importResult as AppResult.Success).data
            val takesDir = File(appContext.filesDir, "projects/$projectId/takes")
            val copiedFile = File(importedTake.localUri)

            assertThat(copiedFile.exists()).isTrue()
            assertThat(copiedFile.absolutePath).isNotEqualTo(sampleMp4.absolutePath)
            assertThat(copiedFile.parentFile?.absolutePath).isEqualTo(takesDir.absolutePath)
            assertThat(importedTake.durationMs).isAtLeast(2_500L)
            assertThat(importedTake.width).isGreaterThan(0)
            assertThat(importedTake.height).isGreaterThan(0)
            assertThat(importedTake.qualityScore).isNotNull()
            assertThat(importedTake.qualityScore!!).isAtLeast(1f)
            assertThat(importedTake.qualityScore!!).isAtMost(100f)

            val thumbFile = File(checkNotNull(importedTake.thumbnailUri))
            assertThat(thumbFile.exists()).isTrue()
            assertThat(thumbFile.length()).isGreaterThan(0L)

            val updatedProject = checkNotNull(projectRepo.getProjectById(projectId))
            assertThat(updatedProject.shots.first().isCaptured).isTrue()
            assertThat(updatedProject.shots.first().selectedTake?.id).isEqualTo(importedTake.id)

            // Verifier que TimelineGenerator consomme sans erreur la prise importee
            val timeline = TimelineGenerator().generate(updatedProject)
            assertThat(timeline.clips).hasSize(1)
            assertThat(timeline.clips.first().localVideoPath).isEqualTo(copiedFile.absolutePath)

            // Verifier rejet d'un fichier corrompu / non-video sans laisser de fichier orphelin
            val corruptFile = File(workDir, "not_a_video.mp4").apply {
                writeText("not-a-valid-mp4-container")
            }
            val takeCountBefore = takesDir.listFiles()?.size ?: 0
            val corruptResult = projectRepo.importTakeFromContentUri(
                projectId = projectId,
                projectShotId = firstShot.id,
                contentUri = Uri.fromFile(corruptFile).toString()
            )
            assertThat(corruptResult).isInstanceOf(AppResult.Error::class.java)
            val takeCountAfter = takesDir.listFiles()?.size ?: 0
            assertThat(takeCountAfter).isEqualTo(takeCountBefore)
        } finally {
            projectRepo.deleteProject(projectId)
            workDir.deleteRecursively()
        }
    }
}
