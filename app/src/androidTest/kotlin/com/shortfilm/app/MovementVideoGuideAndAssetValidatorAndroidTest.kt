package com.shortfilm.app

import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.ShortFilmTheme
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.engine.renderer.VideoAssetValidator
import com.shortfilm.feature.guidedcamera.MovementVideoGuidePlayer
import com.shortfilm.feature.guidedcamera.MovementVideoPreviewDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class MovementVideoGuideAndAssetValidatorAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun generate1By1SampleClip(
        outFile: File,
        durationMs: Long,
        label: String
    ): File {
        val fps = 24
        val frameCount = ((durationMs * fps) / 1_000L).toInt().coerceAtLeast(12)
        val stepUs = 1_000_000L / fps.toLong()
        val pts = List(frameCount) { i -> i * stepUs }
        return SyntheticMp4Generator.generateCustomPtsClip(
            outputFile = outFile,
            width = 360,
            height = 360,
            nominalFps = fps,
            framePtsUs = pts,
            iFrameIntervalSec = 1,
            includeAudio = false,
            primaryColor = Color.rgb(24, 34, 52),
            secondaryColor = Color.rgb(212, 162, 56),
            label = label
        )
    }

    private fun waitForTag(tag: String, shouldExist: Boolean, timeoutMs: Long = 10_000L) {
        composeRule.waitUntil(timeoutMillis = timeoutMs) {
            composeRule.mainClock.advanceTimeBy(50L)
            val exists = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
            exists == shouldExist
        }
    }

    @Test
    fun playOnceHoldsEndFrameRevealsReplayClicksReplayRestartsAndEnforcesSingleActivePlayer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cacheDir = File(context.cacheDir, "movement_guide_test").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            // Clip 3.0s pour valider VideoAssetValidator + lecture unique + Rejouer
            val validatedFile = generate1By1SampleClip(
                outFile = File(cacheDir, "orbit_sample.mp4"),
                durationMs = 3_000L,
                label = "ORBIT"
            )
            val shortSwitchFile = generate1By1SampleClip(
                outFile = File(cacheDir, "pan_left_sample.mp4"),
                durationMs = 1_200L,
                label = "PAN"
            )

            val report = VideoAssetValidator.validateFile(
                file = validatedFile,
                spec = VideoAssetValidator.movementSpecFor(CameraMovement.ORBIT)
            )
            assertThat(report.issues).isEmpty()
            assertThat(report.isValid).isTrue()

            val activeCount = AtomicInteger(0)
            var peakActiveCount by mutableIntStateOf(0)
            var showScreen by mutableStateOf(true)
            var showDialog by mutableStateOf(false)
            var currentMovement by mutableStateOf(CameraMovement.ORBIT)
            var currentUri by mutableStateOf<Uri?>(Uri.fromFile(validatedFile))

            val trackActive: (Boolean) -> Unit = { active ->
                val updated = if (active) activeCount.incrementAndGet() else activeCount.decrementAndGet()
                if (updated > peakActiveCount) {
                    peakActiveCount = updated
                }
            }

            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                ShortFilmTheme {
                    if (showScreen) {
                        MovementVideoGuidePlayer(
                            movement = currentMovement,
                            framingGuide = FramingGuide.CENTER_SUBJECT,
                            isPausedExternally = showDialog,
                            overrideVideoUri = currentUri,
                            onPlayerActiveChanged = trackActive,
                            modifier = Modifier.size(160.dp)
                        )
                        if (showDialog && currentUri != null) {
                            MovementVideoPreviewDialog(
                                shotTitle = "Test Shot",
                                movement = currentMovement,
                                framingGuide = FramingGuide.CENTER_SUBJECT,
                                instructionText = "Instruction test",
                                accentColor = CinemaGold,
                                overrideVideoUri = currentUri,
                                onPlayerActiveChanged = trackActive,
                                onDismiss = { showDialog = false }
                            )
                        }
                    }
                }
            }

            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("movement_guide_video_player").assertIsDisplayed()
            assertThat(activeCount.get()).isEqualTo(1)

            // 1. Fin de lecture unique -> le bouton Rejouer apparaît et le lecteur maintient la dernière frame
            waitForTag("movement_guide_replay_button", shouldExist = true, timeoutMs = 10_000L)
            composeRule.onNodeWithTag("movement_guide_replay_button").assertIsDisplayed()
            composeRule.onNodeWithTag("movement_guide_video_player").assertIsDisplayed()

            // 2. Clic sur Rejouer -> masque le bouton et relance la lecture depuis 0
            composeRule.onNodeWithTag("movement_guide_replay_button").performClick()
            waitForTag("movement_guide_replay_button", shouldExist = false, timeoutMs = 4_000L)

            // 3. Changement de mouvement / source -> redémarre automatiquement sans rester bloqué sur STATE_ENDED
            waitForTag("movement_guide_replay_button", shouldExist = true, timeoutMs = 10_000L)
            composeRule.runOnIdle {
                currentMovement = CameraMovement.PAN_LEFT
                currentUri = Uri.fromFile(shortSwitchFile)
            }
            waitForTag("movement_guide_replay_button", shouldExist = false, timeoutMs = 4_000L)

            // 4. Ouverture du dialog agrandi -> la miniature libère son lecteur, max 1 lecteur actif au total
            composeRule.runOnIdle { showDialog = true }
            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.waitForIdle()
            assertThat(peakActiveCount).isEqualTo(1)
            assertThat(activeCount.get()).isEqualTo(1)

            // 5. Fermeture du dialog puis démontage -> retour à 0 lecteur actif
            composeRule.runOnIdle { showDialog = false }
            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.waitForIdle()
            assertThat(activeCount.get()).isEqualTo(1)

            composeRule.runOnIdle { showScreen = false }
            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.waitForIdle()
            assertThat(activeCount.get()).isEqualTo(0)
            assertThat(peakActiveCount).isEqualTo(1)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun injectableNullAssetResolverFallsBackToVectorGuideWithoutCreatingPlayer() {
        val activeCount = AtomicInteger(0)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ShortFilmTheme {
                MovementVideoGuidePlayer(
                    movement = CameraMovement.PUSH_IN,
                    framingGuide = FramingGuide.RULE_OF_THIRDS,
                    assetResolver = { _, _ -> null },
                    onPlayerActiveChanged = { active ->
                        if (active) activeCount.incrementAndGet() else activeCount.decrementAndGet()
                    },
                    modifier = Modifier.size(96.dp)
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("movement_guide_vector_fallback").assertIsDisplayed()
        assertThat(activeCount.get()).isEqualTo(0)
    }
}
