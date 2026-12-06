package com.shortfilm.engine.analyzer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotType
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.sin

class SourceAnalyzerCacheAndMotionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `cache keys differ cleanly when ScoringWeights or ShotType change`() {
        val file = tempFolder.newFile("sample.mp4").apply { writeBytes(ByteArray(256)) }
        val analyzer = SourceAnalyzer(Dispatchers.Unconfined)

        val keySharpness = analyzer.buildCacheKey(
            file = file,
            targetDurationMs = 3_000L,
            weights = ScoringWeights(sharpness = 0.6f, motion = 0.1f, exposure = 0.15f, framing = 0.15f),
            shotType = ShotType.WIDE,
            expectedMovement = CameraMovement.PAN_RIGHT,
            framingGuide = FramingGuide.RULE_OF_THIRDS
        )
        val keyFraming = analyzer.buildCacheKey(
            file = file,
            targetDurationMs = 3_000L,
            weights = ScoringWeights(sharpness = 0.1f, motion = 0.1f, exposure = 0.2f, framing = 0.6f),
            shotType = ShotType.WIDE,
            expectedMovement = CameraMovement.PAN_RIGHT,
            framingGuide = FramingGuide.RULE_OF_THIRDS
        )
        val keyCloseUp = analyzer.buildCacheKey(
            file = file,
            targetDurationMs = 3_000L,
            weights = ScoringWeights(sharpness = 0.6f, motion = 0.1f, exposure = 0.15f, framing = 0.15f),
            shotType = ShotType.CLOSE_UP,
            expectedMovement = CameraMovement.PAN_RIGHT,
            framingGuide = FramingGuide.RULE_OF_THIRDS
        )

        assertThat(keySharpness).isNotEqualTo(keyFraming)
        assertThat(keySharpness).isNotEqualTo(keyCloseUp)
        assertThat(keySharpness.algoVersion).isEqualTo(SourceAnalyzer.ANALYZER_ALGO_VERSION)
    }

    @Test
    fun `isDuplicateFrame rejects IDR duplicates and deltas below 50ms`() {
        val frameA = IntArray(64 * 64) { idx -> (idx % 200) }
        val sameFrame = frameA.copyOf()
        val distinctFrame = IntArray(64 * 64) { idx -> ((idx + 35) % 200) }

        assertThat(FrameMotionAnalyzer.isDuplicateFrame(frameA, sameFrame, deltaTimeMs = 400L)).isTrue()
        assertThat(FrameMotionAnalyzer.isDuplicateFrame(frameA, distinctFrame, deltaTimeMs = 30L)).isTrue()
        assertThat(FrameMotionAnalyzer.isDuplicateFrame(frameA, distinctFrame, deltaTimeMs = 250L)).isFalse()
    }

    @Test
    fun `normalized block motion is invariant to uniform brightness shift without camera movement`() {
        val baseFrame = IntArray(64 * 64) { idx ->
            val x = idx % 64
            val y = idx / 64
            (90 + (30 * sin(x * 0.25) * sin(y * 0.25))).toInt().coerceIn(0, 255)
        }
        val brightenedFrame = IntArray(baseFrame.size) { i ->
            (baseFrame[i] + 45).coerceIn(0, 255)
        }

        val metrics = FrameMotionAnalyzer.computeBlockMotionMetrics(
            prevLuma = baseFrame,
            currLuma = brightenedFrame,
            deltaTimeMs = 400L
        )

        assertThat(metrics.normalizedMotionRate).isLessThan(0.08f)
        assertThat(metrics.opticalFlowMagNorm).isLessThan(0.05f)
    }

    @Test
    fun `optical flow and block metrics distinguish static from shifted motion at irregular dt`() {
        val f1 = IntArray(64 * 64) { idx ->
            val x = idx % 64
            if ((x / 6) % 2 == 0) 190 else 45
        }
        // Horizontal camera shift of 2 pixels across pattern
        val f2Shifted = IntArray(64 * 64) { idx ->
            val x = (idx % 64 + 2).coerceAtMost(63)
            if ((x / 6) % 2 == 0) 190 else 45
        }

        val shortDt = FrameMotionAnalyzer.computeBlockMotionMetrics(f1, f2Shifted, deltaTimeMs = 200L)
        val longDt = FrameMotionAnalyzer.computeBlockMotionMetrics(f1, f2Shifted, deltaTimeMs = 800L)

        assertThat(shortDt.normalizedMotionRate).isGreaterThan(longDt.normalizedMotionRate)
        assertThat(shortDt.opticalFlowMagNorm).isGreaterThan(0.15f)
    }
}
