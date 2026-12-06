package com.shortfilm.engine.effects

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.TransitionType
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TransitionVideoBlendTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `CrossDissolve shader contains dual texture mix and smoothstep contract`() {
        assertThat(TransitionShaders.CROSS_DISSOLVE_FRAGMENT_SHADER).contains("uTexA")
        assertThat(TransitionShaders.CROSS_DISSOLVE_FRAGMENT_SHADER).contains("uTexB")
        assertThat(TransitionShaders.CROSS_DISSOLVE_FRAGMENT_SHADER).contains("smoothstep")
        assertThat(TransitionShaders.CROSS_DISSOLVE_FRAGMENT_SHADER).contains("mix(")
    }

    @Test
    fun `midpoint frame blend mixes both textures with alpha in (0, 1) and no black dip`() {
        val redPixel = (0xFF shl 24) or (200 shl 16) or (20 shl 8) or 20
        val bluePixel = (0xFF shl 24) or (20 shl 16) or (40 shl 8) or 220
        val frameA = IntArray(4) { redPixel }
        val frameB = IntArray(4) { bluePixel }

        val start = TransitionBlendMath.blendRgbFrames(frameA, frameB, 0f)
        assertThat(start[0]).isEqualTo(redPixel)

        val end = TransitionBlendMath.blendRgbFrames(frameA, frameB, 1f)
        assertThat(end[0]).isEqualTo(bluePixel)

        val mid = TransitionBlendMath.blendRgbFrames(frameA, frameB, 0.5f)
        val rMid = (mid[0] ushr 16) and 0xFF
        val bMid = mid[0] and 0xFF
        assertThat(rMid).isIn(100..120)
        assertThat(bMid).isIn(110..130)
        assertThat((mid[0] ushr 24) and 0xFF).isEqualTo(255)
    }

    @Test
    fun `WhipPan blur weight peaks cleanly at midpoint`() {
        assertThat(TransitionBlendMath.computeWhipBlurWeight(0f)).isWithin(0.001f).of(0f)
        assertThat(TransitionBlendMath.computeWhipBlurWeight(0.5f)).isWithin(0.001f).of(1f)
        assertThat(TransitionBlendMath.computeWhipBlurWeight(1f)).isWithin(0.001f).of(0f)
    }

    @Test
    fun `GlTransitionRenderer falls back cleanly to CUT on non-bridge type or missing file`() = runTest {
        val renderer = GlTransitionRenderer()
        val cutRes = renderer.renderTransition(
            TransitionRequest(
                transitionType = TransitionType.CUT,
                outgoingVideoPath = "a.mp4",
                outgoingStartMs = 0L,
                outgoingEndMs = 300L,
                incomingVideoPath = "b.mp4",
                incomingStartMs = 0L,
                incomingEndMs = 300L,
                overlapDurationMs = 300L,
                outputWidth = 1080,
                outputHeight = 1920,
                outputFile = File(tempFolder.root, "cut.mp4")
            )
        )
        assertThat(cutRes).isInstanceOf(TransitionResult.FallbackToCut::class.java)

        val missingRes = renderer.renderTransition(
            TransitionRequest(
                transitionType = TransitionType.CROSS_DISSOLVE,
                outgoingVideoPath = File(tempFolder.root, "missing_a.mp4").absolutePath,
                outgoingStartMs = 0L,
                outgoingEndMs = 300L,
                incomingVideoPath = File(tempFolder.root, "missing_b.mp4").absolutePath,
                incomingStartMs = 0L,
                incomingEndMs = 300L,
                overlapDurationMs = 300L,
                outputWidth = 1080,
                outputHeight = 1920,
                outputFile = File(tempFolder.root, "missing_bridge.mp4")
            )
        )
        assertThat(missingRes).isInstanceOf(TransitionResult.FallbackToCut::class.java)
    }
}
