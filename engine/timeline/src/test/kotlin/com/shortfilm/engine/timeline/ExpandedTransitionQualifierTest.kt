package com.shortfilm.engine.timeline

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TransitionType
import org.junit.Test

class ExpandedTransitionQualifierTest {

    @Test
    fun newBridgedTransitionsQualifyWithClampedDurationAndFallbackWhenReserveTooSmall() {
        val newBridged = listOf(
            TransitionType.FADE_WHITE,
            TransitionType.SLIDE_LEFT,
            TransitionType.SLIDE_RIGHT,
            TransitionType.ZOOM_BLUR,
            TransitionType.LUMA_WIPE,
            TransitionType.GLITCH
        )
        newBridged.forEach { tr ->
            val qualified = TransitionQualifier.qualifyTransition(
                requestedType = tr,
                renderProfile = RenderProfile.CINEMATIC,
                outgoingMovement = CameraMovement.STATIC,
                incomingMovement = CameraMovement.PAN_RIGHT,
                outgoingVisual = null,
                incomingVisual = null,
                maxAllowedOverlapMs = 900L,
                requestedDurationMs = 520L
            )
            assertThat(qualified.effectiveType).isEqualTo(tr)
            assertThat(qualified.overlapMs).isEqualTo(520L)

            val clampedUpper = TransitionQualifier.qualifyTransition(
                requestedType = tr,
                renderProfile = RenderProfile.CINEMATIC,
                outgoingMovement = CameraMovement.STATIC,
                incomingMovement = CameraMovement.STATIC,
                outgoingVisual = null,
                incomingVisual = null,
                maxAllowedOverlapMs = 900L,
                requestedDurationMs = 1_400L
            )
            assertThat(clampedUpper.overlapMs).isEqualTo(TransitionQualifier.MAX_UI_DURATION_MS)

            val fallback = TransitionQualifier.qualifyTransition(
                requestedType = tr,
                renderProfile = RenderProfile.CINEMATIC,
                outgoingMovement = CameraMovement.STATIC,
                incomingMovement = CameraMovement.STATIC,
                outgoingVisual = null,
                incomingVisual = null,
                maxAllowedOverlapMs = 100L,
                requestedDurationMs = 400L
            )
            assertThat(fallback.effectiveType).isEqualTo(TransitionType.CUT)
            assertThat(fallback.overlapMs).isEqualTo(0L)
        }
    }

    @Test
    fun reconcilerConvertsFailedNewBridgedTransitionToCleanCut() {
        val c1 = TimelineClip(
            projectShotId = "s1",
            shotOrderIndex = 0,
            shotTitle = "Plan 1",
            sceneTitle = "S1",
            takeId = "t1",
            takeNumber = 1,
            localVideoPath = "/tmp/1.mp4",
            sourceDurationMs = 4000L,
            trimStartMs = 0L,
            trimEndMs = 3000L,
            timelineStartMs = 0L,
            timelineEndMs = 3000L,
            isManualTrim = false,
            transitionIn = TransitionType.CUT,
            transitionOut = TransitionType.SLIDE_LEFT,
            overlapInMs = 0L,
            overlapOutMs = 400L
        )
        val c2 = c1.copy(
            projectShotId = "s2",
            shotOrderIndex = 1,
            timelineStartMs = 2600L,
            timelineEndMs = 5600L,
            transitionIn = TransitionType.SLIDE_LEFT,
            transitionOut = TransitionType.CUT,
            overlapInMs = 400L,
            overlapOutMs = 0L
        )
        val tl = FilmTimeline(
            projectId = "p1",
            title = "Film",
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9,
            outputWidth = 1920,
            outputHeight = 1080,
            colorGrading = ColorGradingProfile.WARM_CINEMA,
            keepOriginalAudio = false,
            showOpeningTitle = false,
            musicAssetPath = "",
            musicTitle = "",
            clips = listOf(c1, c2),
            openingTitle = null,
            totalDurationMs = 5600L
        )

        val reconciled = TransitionTimelineReconciler.reconcileAfterBridgeRender(tl, emptyMap())
        assertThat(reconciled.clips[0].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(reconciled.clips[0].overlapOutMs).isEqualTo(0L)
        assertThat(reconciled.clips[1].transitionIn).isEqualTo(TransitionType.CUT)
        assertThat(reconciled.clips[1].overlapInMs).isEqualTo(0L)
        assertThat(reconciled.totalDurationMs).isEqualTo(6000L)
    }
}
