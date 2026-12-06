package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.engine.effects.TransitionRenderer
import com.shortfilm.engine.effects.TransitionRequest
import com.shortfilm.engine.effects.TransitionResult
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TransitionFallbackReconciliationRendererTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `renderBridgesAndReconcileTimeline deletes failed bridge file and converts seam to CUT`() = runTest {
        val transitionsDir = tmp.newFolder("transitions")
        val strayFile = File(transitionsDir, "stale_temp.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val timeline = FilmTimeline(
            projectId = "p",
            title = "T",
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9,
            outputWidth = 1920,
            outputHeight = 1080,
            colorGrading = ColorGradingProfile.WARM_CINEMA,
            keepOriginalAudio = true,
            showOpeningTitle = false,
            musicAssetPath = "",
            musicTitle = "M",
            clips = listOf(
                TimelineClip(
                    projectShotId = "s0",
                    shotOrderIndex = 0,
                    shotTitle = "0",
                    sceneTitle = "S",
                    takeId = "t0",
                    takeNumber = 1,
                    localVideoPath = "/tmp/a.mp4",
                    sourceDurationMs = 5000L,
                    trimStartMs = 0L,
                    trimEndMs = 3000L,
                    timelineStartMs = 0L,
                    timelineEndMs = 3000L,
                    isManualTrim = false,
                    transitionOut = TransitionType.WHIP_PAN,
                    overlapOutMs = 280L,
                    whipPanAxisX = 1f,
                    audioFadeOutMs = 280L
                ),
                TimelineClip(
                    projectShotId = "s1",
                    shotOrderIndex = 1,
                    shotTitle = "1",
                    sceneTitle = "S",
                    takeId = "t1",
                    takeNumber = 1,
                    localVideoPath = "/tmp/b.mp4",
                    sourceDurationMs = 5000L,
                    trimStartMs = 0L,
                    trimEndMs = 3000L,
                    timelineStartMs = 2720L,
                    timelineEndMs = 5720L,
                    isManualTrim = false,
                    transitionIn = TransitionType.WHIP_PAN,
                    overlapInMs = 280L,
                    audioFadeInMs = 280L
                )
            ),
            openingTitle = null,
            totalDurationMs = 5720L
        )

        val failingRenderer = object : TransitionRenderer {
            override suspend fun renderTransition(request: TransitionRequest): TransitionResult {
                request.outputFile.writeBytes(byteArrayOf(9, 9)) // partial garbage
                return TransitionResult.FallbackToCut("Simulated codec error")
            }
        }

        val (effective, bridges) = FilmRenderEngine.renderBridgesAndReconcileTimeline(
            timeline = timeline,
            transitionsDir = transitionsDir,
            transitionRenderer = failingRenderer
        )

        assertThat(bridges).isEmpty()
        assertThat(File(transitionsDir, "bridge_0.mp4").exists()).isFalse()
        assertThat(strayFile.exists()).isFalse()
        assertThat(effective.clips[0].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(effective.clips[0].overlapOutMs).isEqualTo(0L)
        assertThat(effective.clips[0].whipPanAxisX).isEqualTo(0f)
        assertThat(effective.clips[1].transitionIn).isEqualTo(TransitionType.CUT)
        assertThat(effective.clips[1].overlapInMs).isEqualTo(0L)
        assertThat(effective.totalDurationMs).isEqualTo(6000L)
    }
}
