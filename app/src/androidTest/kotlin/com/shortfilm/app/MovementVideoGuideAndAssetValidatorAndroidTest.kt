package com.shortfilm.app

import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.shortfilm.core.designsystem.theme.ShortFilmTheme
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.engine.renderer.VideoAssetValidator
import com.shortfilm.feature.guidedcamera.MovementVideoGuidePlayer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MovementVideoGuideAndAssetValidatorAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun all13BundledTemplatePreviewsPassCodecAspectAndBudgetChecks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reports = VideoAssetValidator.allTemplatePreviewSpecs().map { spec ->
            VideoAssetValidator.validateAsset(context, spec)
        }
        reports.forEach { report ->
            assertWithMessage("Issues for ${report.spec.assetPath}")
                .that(report.issues)
                .isEmpty()
            assertThat(report.isValid).isTrue()
        }
        val budget = VideoAssetValidator.evaluateBundleBudget(reports)
        assertThat(budget.withinBudget).isTrue()
    }

    @Test
    fun synthetic1By1MovementMp4PassesValidatorAndPlaysInGuidePlayer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cacheDir = File(context.cacheDir, "movement_guide_test").apply { mkdirs() }
        val sampleFile = File(cacheDir, "orbit_sample.mp4")

        try {
            val frameCount = 72 // 3.0s at 24fps
            val stepUs = 1_000_000L / 24L
            val pts = List(frameCount) { i -> i * stepUs }
            SyntheticMp4Generator.generateCustomPtsClip(
                outputFile = sampleFile,
                width = 360,
                height = 360,
                nominalFps = 24,
                framePtsUs = pts,
                iFrameIntervalSec = 1,
                includeAudio = false,
                primaryColor = Color.rgb(24, 34, 52),
                secondaryColor = Color.rgb(212, 162, 56),
                label = "ORBIT"
            )

            val report = VideoAssetValidator.validateFile(
                file = sampleFile,
                spec = VideoAssetValidator.movementSpecFor(CameraMovement.ORBIT)
            )
            assertThat(report.issues).isEmpty()
            assertThat(report.isValid).isTrue()

            val showPlayer = mutableStateOf(true)
            composeRule.setContent {
                ShortFilmTheme {
                    if (showPlayer.value) {
                        MovementVideoGuidePlayer(
                            movement = CameraMovement.ORBIT,
                            framingGuide = FramingGuide.CENTER_SUBJECT,
                            overrideVideoUri = Uri.fromFile(sampleFile),
                            modifier = Modifier.size(160.dp)
                        )
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("movement_guide_video_player").assertIsDisplayed()

            // Verify clean teardown and ExoPlayer release when unmounted
            composeRule.runOnIdle { showPlayer.value = false }
            composeRule.waitForIdle()
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun missingMovementAssetFallsBackCleanlyToVectorGuide() {
        composeRule.setContent {
            ShortFilmTheme {
                MovementVideoGuidePlayer(
                    movement = CameraMovement.PUSH_IN,
                    framingGuide = FramingGuide.RULE_OF_THIRDS,
                    overrideVideoUri = null,
                    modifier = Modifier.size(96.dp)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("movement_guide_vector_fallback").assertIsDisplayed()
    }
}
