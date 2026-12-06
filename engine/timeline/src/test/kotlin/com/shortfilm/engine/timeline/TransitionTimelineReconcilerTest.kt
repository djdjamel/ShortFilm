package com.shortfilm.engine.timeline

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TransitionType
import org.junit.Test

class TransitionTimelineReconcilerTest {

    private fun clip(
        idx: Int,
        durationMs: Long = 3_000L,
        transitionIn: TransitionType = TransitionType.CUT,
        transitionOut: TransitionType = TransitionType.CUT,
        overlapInMs: Long = 0L,
        overlapOutMs: Long = 0L,
        fadeInMs: Long = if (idx == 0) 450L else 0L,
        fadeOutMs: Long = 0L,
        audioFadeInMs: Long = if (overlapInMs > 0L) overlapInMs else fadeInMs,
        audioFadeOutMs: Long = if (overlapOutMs > 0L) overlapOutMs else fadeOutMs,
        whipX: Float = 0f,
        whipY: Float = 0f,
        startMs: Long = 0L
    ) = TimelineClip(
        projectShotId = "ps_$idx",
        shotOrderIndex = idx,
        shotTitle = "Plan $idx",
        sceneTitle = "Scène 1",
        takeId = "t_$idx",
        takeNumber = 1,
        localVideoPath = "/tmp/p$idx.mp4",
        sourceDurationMs = 6_000L,
        trimStartMs = 0L,
        trimEndMs = durationMs,
        timelineStartMs = startMs,
        timelineEndMs = startMs + durationMs,
        isManualTrim = false,
        transitionIn = transitionIn,
        transitionOut = transitionOut,
        fadeInDurationMs = fadeInMs,
        fadeOutDurationMs = fadeOutMs,
        requestedTransitionOut = transitionOut,
        overlapInMs = overlapInMs,
        overlapOutMs = overlapOutMs,
        whipPanAxisX = whipX,
        whipPanAxisY = whipY,
        audioFadeInMs = audioFadeInMs,
        audioFadeOutMs = audioFadeOutMs
    )

    private fun timelineOf(clips: List<TimelineClip>): FilmTimeline = FilmTimeline(
        projectId = "p1",
        title = "Film",
        renderProfile = RenderProfile.CINEMATIC,
        aspectRatio = AspectRatio.HORIZONTAL_16_9,
        outputWidth = 1920,
        outputHeight = 1080,
        colorGrading = ColorGradingProfile.WARM_CINEMA,
        keepOriginalAudio = true,
        showOpeningTitle = true,
        musicAssetPath = "audio/travel_ambient_01.wav",
        musicTitle = "Horizon",
        clips = clips,
        openingTitle = TimelineTitleOverlay("FILM", "SUB", 150L, 2350L),
        totalDurationMs = clips.lastOrNull()?.timelineEndMs ?: 0L
    )

    @Test
    fun `1 cross dissolve rendered preserves transition, overlap, audio fades, and timeline bounds`() {
        val initial = timelineOf(
            listOf(
                clip(0, 3000L, transitionOut = TransitionType.CROSS_DISSOLVE, overlapOutMs = 420L, startMs = 0L),
                clip(1, 3000L, transitionIn = TransitionType.CROSS_DISSOLVE, overlapInMs = 420L, startMs = 2580L)
            )
        )
        val result = TransitionTimelineReconciler.reconcileAfterBridgeRender(initial, mapOf(0 to 420L))

        assertThat(result.clips[0].transitionOut).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[0].overlapOutMs).isEqualTo(420L)
        assertThat(result.clips[0].audioFadeOutMs).isEqualTo(420L)
        assertThat(result.clips[1].transitionIn).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[1].overlapInMs).isEqualTo(420L)
        assertThat(result.clips[1].audioFadeInMs).isEqualTo(420L)
        assertThat(result.clips[1].timelineStartMs).isEqualTo(2580L)
        assertThat(result.totalDurationMs).isEqualTo(5580L)
    }

    @Test
    fun `2 cross dissolve failure converts symmetrically to CUT and recalculates bounds and totalDurationMs`() {
        val initial = timelineOf(
            listOf(
                clip(0, 3000L, transitionOut = TransitionType.CROSS_DISSOLVE, overlapOutMs = 420L, fadeInMs = 450L, startMs = 0L),
                clip(1, 3000L, transitionIn = TransitionType.CROSS_DISSOLVE, overlapInMs = 420L, transitionOut = TransitionType.FADE_BLACK, fadeOutMs = 650L, startMs = 2580L)
            )
        )
        val result = TransitionTimelineReconciler.reconcileAfterBridgeRender(initial, emptyMap())

        assertThat(result.clips[0].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[0].overlapOutMs).isEqualTo(0L)
        assertThat(result.clips[0].audioFadeOutMs).isEqualTo(0L)
        assertThat(result.clips[0].fadeInDurationMs).isEqualTo(450L)

        assertThat(result.clips[1].transitionIn).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[1].overlapInMs).isEqualTo(0L)
        assertThat(result.clips[1].audioFadeInMs).isEqualTo(0L)
        assertThat(result.clips[1].timelineStartMs).isEqualTo(3000L)
        assertThat(result.clips[1].timelineEndMs).isEqualTo(6000L)
        assertThat(result.clips[1].transitionOut).isEqualTo(TransitionType.FADE_BLACK)
        assertThat(result.clips[1].fadeOutDurationMs).isEqualTo(650L)
        assertThat(result.totalDurationMs).isEqualTo(6000L)
    }

    @Test
    fun `3 whip pan rendered preserves whip direction and overlap`() {
        val initial = timelineOf(
            listOf(
                clip(0, 2500L, transitionOut = TransitionType.WHIP_PAN, overlapOutMs = 260L, whipX = 1f, whipY = 0f, startMs = 0L),
                clip(1, 2500L, transitionIn = TransitionType.WHIP_PAN, overlapInMs = 260L, startMs = 2240L)
            )
        )
        val result = TransitionTimelineReconciler.reconcileAfterBridgeRender(initial, mapOf(0 to 260L))

        assertThat(result.clips[0].transitionOut).isEqualTo(TransitionType.WHIP_PAN)
        assertThat(result.clips[0].whipPanAxisX).isEqualTo(1f)
        assertThat(result.clips[0].overlapOutMs).isEqualTo(260L)
        assertThat(result.clips[1].timelineStartMs).isEqualTo(2240L)
        assertThat(result.totalDurationMs).isEqualTo(4740L)
    }

    @Test
    fun `4 whip pan failure removes whip axis, clears overlaps, and avoids residual effects`() {
        val initial = timelineOf(
            listOf(
                clip(0, 2500L, transitionOut = TransitionType.WHIP_PAN, overlapOutMs = 260L, whipX = 1f, whipY = -0.2f, startMs = 0L),
                clip(1, 2500L, transitionIn = TransitionType.WHIP_PAN, overlapInMs = 260L, startMs = 2240L)
            )
        )
        val result = TransitionTimelineReconciler.reconcileAfterBridgeRender(initial, emptyMap())

        assertThat(result.clips[0].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[0].overlapOutMs).isEqualTo(0L)
        assertThat(result.clips[0].audioFadeOutMs).isEqualTo(0L)
        assertThat(result.clips[0].whipPanAxisX).isEqualTo(0f)
        assertThat(result.clips[0].whipPanAxisY).isEqualTo(0f)
        assertThat(result.clips[1].transitionIn).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[1].overlapInMs).isEqualTo(0L)
        assertThat(result.clips[1].audioFadeInMs).isEqualTo(0L)
        assertThat(result.clips[1].timelineStartMs).isEqualTo(2500L)
        assertThat(result.totalDurationMs).isEqualTo(5000L)
    }

    @Test
    fun `5 intermediate transition failure shifts all subsequent clips deterministically`() {
        val initial = timelineOf(
            listOf(
                clip(0, 3000L, transitionOut = TransitionType.CROSS_DISSOLVE, overlapOutMs = 400L, startMs = 0L),
                clip(1, 3000L, transitionIn = TransitionType.CROSS_DISSOLVE, overlapInMs = 400L, transitionOut = TransitionType.WHIP_PAN, overlapOutMs = 300L, whipX = 1f, startMs = 2600L),
                clip(2, 3000L, transitionIn = TransitionType.WHIP_PAN, overlapInMs = 300L, transitionOut = TransitionType.CROSS_DISSOLVE, overlapOutMs = 400L, startMs = 5300L),
                clip(3, 3000L, transitionIn = TransitionType.CROSS_DISSOLVE, overlapInMs = 400L, transitionOut = TransitionType.FADE_BLACK, fadeOutMs = 600L, startMs = 7900L)
            )
        )
        // Bridge 0 & 2 succeed; intermediate bridge 1 fails
        val result = TransitionTimelineReconciler.reconcileAfterBridgeRender(
            initial,
            mapOf(0 to 400L, 2 to 400L)
        )

        assertThat(result.clips[0].transitionOut).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[1].transitionIn).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[1].overlapInMs).isEqualTo(400L)
        assertThat(result.clips[1].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[1].overlapOutMs).isEqualTo(0L)
        assertThat(result.clips[1].whipPanAxisX).isEqualTo(0f)

        assertThat(result.clips[2].transitionIn).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[2].overlapInMs).isEqualTo(0L)
        assertThat(result.clips[2].timelineStartMs).isEqualTo(5600L)
        assertThat(result.clips[2].transitionOut).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[2].overlapOutMs).isEqualTo(400L)

        assertThat(result.clips[3].transitionIn).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[3].overlapInMs).isEqualTo(400L)
        assertThat(result.clips[3].timelineStartMs).isEqualTo(8200L)
        assertThat(result.clips[3].timelineEndMs).isEqualTo(11200L)
        assertThat(result.totalDurationMs).isEqualTo(11200L)
    }

    @Test
    fun `6 mixed succeeded and failed transitions preserve boundary fades and eliminate residual overlap fades`() {
        val initial = timelineOf(
            listOf(
                clip(0, 2000L, transitionOut = TransitionType.CROSS_DISSOLVE, overlapOutMs = 300L, fadeInMs = 400L, startMs = 0L),
                clip(1, 2000L, transitionIn = TransitionType.CROSS_DISSOLVE, overlapInMs = 300L, transitionOut = TransitionType.CROSS_DISSOLVE, overlapOutMs = 300L, startMs = 1700L),
                clip(2, 2000L, transitionIn = TransitionType.CROSS_DISSOLVE, overlapInMs = 300L, transitionOut = TransitionType.FADE_BLACK, fadeOutMs = 500L, startMs = 3400L)
            )
        )
        // Only seam 1 succeeds; seam 0 fails
        val result = TransitionTimelineReconciler.reconcileAfterBridgeRender(initial, mapOf(1 to 300L))

        assertThat(result.clips[0].fadeInDurationMs).isEqualTo(400L)
        assertThat(result.clips[0].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[0].audioFadeOutMs).isEqualTo(0L)
        assertThat(result.clips[1].transitionIn).isEqualTo(TransitionType.CUT)
        assertThat(result.clips[1].audioFadeInMs).isEqualTo(0L)
        assertThat(result.clips[1].transitionOut).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[1].audioFadeOutMs).isEqualTo(300L)
        assertThat(result.clips[2].transitionIn).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(result.clips[2].audioFadeInMs).isEqualTo(300L)
        assertThat(result.clips[2].fadeOutDurationMs).isEqualTo(500L)
        assertThat(result.totalDurationMs).isEqualTo(5700L)
    }
}
