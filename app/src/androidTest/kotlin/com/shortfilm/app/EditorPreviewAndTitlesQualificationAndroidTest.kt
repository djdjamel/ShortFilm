package com.shortfilm.app

import android.content.Context
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.engine.renderer.RenderRequestOptions
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EditorPreviewAndTitlesQualificationAndroidTest {

    private lateinit var appContext: Context
    private lateinit var entryPoint: AppQualificationEntryPoint
    private lateinit var workDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        entryPoint = EntryPointAccessors.fromApplication(appContext, AppQualificationEntryPoint::class.java)
        workDir = File(appContext.cacheDir, "draft_preview_qual_work").apply {
            deleteRecursively()
            mkdirs()
        }
        entryPoint.filmRenderEngine().resetIfFinished()
    }

    @Test
    fun renderDraftPreviewMp4_rendersValid540pFilmWithCustomOpeningAndClosingTitles() = runBlocking<Unit> {
        val engine = entryPoint.filmRenderEngine()
        val projectRepo = entryPoint.projectRepository()
        val templateRepo = entryPoint.templateRepository()
        templateRepo.ensureSeeded()

        val projectId = (projectRepo.createProject(
            templateId = "travel_cinematic_001",
            customTitle = "DraftPreviewQual_${System.currentTimeMillis()}",
            experienceMode = ExperienceMode.CREATOR,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9
        ) as AppResult.Success).data

        var generatedDraftFile: File? = null
        try {
            val loadedProject = checkNotNull(projectRepo.getProjectById(projectId))
            val clip0 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "dp_take0.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 2_800L,
                primaryColor = Color.rgb(175, 64, 42),
                secondaryColor = Color.rgb(225, 180, 75),
                label = "DP_0",
                toneHz = 220.0
            )
            val clip1 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "dp_take1.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 2_800L,
                primaryColor = Color.rgb(34, 98, 185),
                secondaryColor = Color.rgb(86, 198, 224),
                label = "DP_1",
                toneHz = 330.0
            )
            projectRepo.registerRecordedTake(projectId, loadedProject.shots[0].id, clip0.absolutePath, 0.9f)
            projectRepo.registerRecordedTake(projectId, loadedProject.shots[1].id, clip1.absolutePath, 0.9f)

            val progressUpdates = mutableListOf<Int>()
            val result = engine.renderDraftPreviewMp4(
                projectId = projectId,
                options = RenderRequestOptions(
                    colorGradingOverride = ColorGradingProfile.TEAL_AND_ORANGE,
                    lutIntensityOverride = 0.85f,
                    visualEffectsOverride = listOf(VisualEffectSpec(VisualEffectType.VIGNETTE, 0.35f)),
                    keepOriginalAudio = false,
                    showOpeningTitle = true,
                    openingTitleOverride = "MON COURT METRAGE",
                    openingSubtitleOverride = "Édition Test 2026",
                    showClosingTitle = true,
                    closingTitleOverride = "FIN DU FILM",
                    closingSubtitleOverride = "Short Film Maker",
                    shortEdgePx = 540,
                    multiVersion = false
                ),
                onProgressPct = { pct -> progressUpdates += pct }
            )

            assertThat(result).isInstanceOf(AppResult.Success::class.java)
            val draftFile = (result as AppResult.Success).data
            generatedDraftFile = draftFile

            assertThat(draftFile.exists()).isTrue()
            assertThat(draftFile.length()).isGreaterThan(50_000L)
            assertThat(draftFile.parentFile?.name).isEqualTo("render_tmp")
            assertThat(progressUpdates).contains(100)

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(draftFile.absolutePath)
                val outW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val outH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

                assertThat(outH).isEqualTo(540)
                assertThat(outW).isEqualTo(960)
                assertThat(durationMs).isAtLeast(2_500L)

                val firstFrame = retriever.getFrameAtTime(700_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                val lastFrame = retriever.getFrameAtTime(((durationMs - 600L) * 1_000L).coerceAtLeast(1_000_000L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                assertThat(firstFrame).isNotNull()
                assertThat(lastFrame).isNotNull()
                firstFrame?.recycle()
                lastFrame?.recycle()
            } finally {
                runCatching { retriever.release() }
            }
        } finally {
            generatedDraftFile?.let { runCatching { it.delete() } }
            projectRepo.deleteProject(projectId)
            workDir.deleteRecursively()
        }
    }
}
