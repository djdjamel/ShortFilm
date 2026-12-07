package com.shortfilm.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.designsystem.theme.ShortFilmTheme
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ExposureState
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.LensZoomPreset
import com.shortfilm.domain.model.LiveAssistanceTelemetry
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.SharpnessState
import com.shortfilm.domain.model.ShotCaptureStatus
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.StabilityState
import com.shortfilm.domain.model.SubjectPresenceState
import com.shortfilm.domain.model.TemplateShot
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VideoTake
import com.shortfilm.feature.guidedcamera.GuidedCameraHudLayout
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class GuidedCameraHudStabilityAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun telemetryStrip_staysAboveZoomAndFixedHeight_acrossScreenSizes() {
        verifyHudStabilityForViewport(widthDp = 360.dp, heightDp = 640.dp)
    }

    @Test
    fun telemetryStrip_staysAboveZoomAndFixedHeight_standardPhone() {
        verifyHudStabilityForViewport(widthDp = 412.dp, heightDp = 915.dp)
    }

    @Test
    fun telemetryStrip_staysAboveZoomAndFixedHeight_largeDisplay() {
        verifyHudStabilityForViewport(widthDp = 600.dp, heightDp = 960.dp)
    }

    private fun verifyHudStabilityForViewport(widthDp: Dp, heightDp: Dp) {
        val telemetryState = mutableStateOf(
            LiveAssistanceTelemetry(
                stabilityState = StabilityState.STEADY,
                exposureState = ExposureState.OPTIMAL,
                sharpnessState = SharpnessState.SHARP,
                liveQualityScore = 94f,
                coachingMessageFr = "",
                isWarning = false,
                subjectDetected = false
            )
        )

        val shot = sampleTemplateShot()
        val take = VideoTake(
            id = "take_1",
            projectShotId = "ps_1",
            takeNumber = 1,
            localUri = "/tmp/sample.mp4",
            thumbnailUri = null,
            proxyUri = null,
            durationMs = 8400L,
            width = 1920,
            height = 1080,
            fps = 30f,
            rotationDegrees = 0,
            qualityScore = 88f,
            isPreferred = true,
            createdAtEpochMs = 1L
        )
        val projectShot = ProjectShot(
            id = "ps_1",
            projectId = "proj_1",
            templateShot = shot,
            selectedTakeId = take.id,
            customTrimStartMs = null,
            customTrimEndMs = null,
            status = ShotCaptureStatus.CAPTURED,
            takes = listOf(take)
        )
        val zoomPresets = listOf(
            LensZoomPreset("0.6x", 0.6f),
            LensZoomPreset("1x", 1.0f),
            LensZoomPreset("2x", 2.0f),
            LensZoomPreset("3.2x", 3.2f),
            LensZoomPreset("5x", 5.0f)
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ShortFilmTheme {
                var currentTelemetry by remember { telemetryState }
                Box(modifier = Modifier.size(width = widthDp, height = heightDp)) {
                    GuidedCameraHudLayout(
                        projectTitle = "Alpine Roadtrip",
                        shotIndex = 4,
                        totalShots = 5,
                        activeTemplateShot = shot,
                        activeProjectShot = projectShot,
                        accentColor = Color(0xFF2DD4BF),
                        telemetry = currentTelemetry,
                        isRecording = false,
                        isSaving = false,
                        elapsedMs = 0L,
                        reachedMinDuration = false,
                        canSwitchLens = true,
                        isReferenceVisible = true,
                        isFrontCamera = false,
                        zoomPresets = zoomPresets,
                        currentZoomRatio = 1.0f,
                        hardwareTierLabel = "Advanced",
                        lastTakeRecommendation = null,
                        snackbarHostState = remember { SnackbarHostState() },
                        usableDurationMs = 4000L,
                        onBack = {},
                        onPreviousShot = {},
                        onNextShot = {},
                        onToggleReference = {},
                        onSwitchLens = {},
                        onSelectZoom = {},
                        onShutterClick = {},
                        onDismissRecommendation = {},
                        onOpenTakePreview = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        val refInitial = composeRule.onNodeWithTag("reference_instruction_card").getUnclippedBoundsInRoot()
        val stripInitial = composeRule.onNodeWithTag("level2_telemetry_strip").getUnclippedBoundsInRoot()
        val zoomInitial = composeRule.onNodeWithTag("zoom_presets_row").getUnclippedBoundsInRoot()
        val controlsInitial = composeRule.onNodeWithTag("camera_bottom_controls").getUnclippedBoundsInRoot()

        // Telemetry strip must live in the lower HUD directly above the zoom presets
        assertThat(stripInitial.top.value).isAtLeast(refInitial.bottom.value)
        assertThat(stripInitial.bottom.value).isAtMost(zoomInitial.top.value)

        // Mutate telemetry to a long verbose warning with all badges visible
        composeRule.runOnIdle {
            telemetryState.value = LiveAssistanceTelemetry(
                stabilityState = StabilityState.TOO_FAST,
                exposureState = ExposureState.UNDEREXPOSED,
                sharpnessState = SharpnessState.SOFT_FOCUS,
                liveQualityScore = 100f,
                coachingMessageFr = "Ralentissez votre panoramique et replacez le sujet principal dans la grille des tiers pour améliorer l'équilibre du cadre cinématographique.",
                isWarning = true,
                subjectDetected = true,
                subjectKindFr = "Visage principal",
                subjectPresenceState = SubjectPresenceState.OFF_FRAME
            )
        }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()

        val refAfter = composeRule.onNodeWithTag("reference_instruction_card").getUnclippedBoundsInRoot()
        val stripAfter = composeRule.onNodeWithTag("level2_telemetry_strip").getUnclippedBoundsInRoot()
        val zoomAfter = composeRule.onNodeWithTag("zoom_presets_row").getUnclippedBoundsInRoot()
        val controlsAfter = composeRule.onNodeWithTag("camera_bottom_controls").getUnclippedBoundsInRoot()

        val stripHeightInitial = stripInitial.bottom.value - stripInitial.top.value
        val stripHeightAfter = stripAfter.bottom.value - stripAfter.top.value

        assertThat(abs(stripHeightAfter - stripHeightInitial)).isLessThan(1.0f)
        assertThat(abs(stripAfter.top.value - stripInitial.top.value)).isLessThan(1.0f)
        assertThat(abs(refAfter.top.value - refInitial.top.value)).isLessThan(1.0f)
        assertThat(abs(refAfter.bottom.value - refInitial.bottom.value)).isLessThan(1.0f)
        assertThat(abs(zoomAfter.top.value - zoomInitial.top.value)).isLessThan(1.0f)
        assertThat(abs(controlsAfter.top.value - controlsInitial.top.value)).isLessThan(1.0f)
    }

    private fun sampleTemplateShot(): TemplateShot = TemplateShot(
        id = "shot_05",
        sceneId = "scene_2",
        sceneTitle = "Panorama",
        orderIndex = 4,
        title = "Panoramique final",
        shotType = ShotType.WIDE,
        cameraMovement = CameraMovement.PAN_RIGHT,
        framingGuide = FramingGuide.RULE_OF_THIRDS,
        instruction = "Balayez lentement le panorama de gauche à droite sur la crête alpine.",
        lightingOrSetupTip = "Lumière rasante de fin d'après-midi",
        targetDurationMs = 4000L,
        minSourceDurationMs = 6000L,
        stabilizationRequired = true,
        allowSlowMotion = false,
        transitionOut = TransitionType.FADE_BLACK,
        scoringWeights = ScoringWeights()
    )
}
