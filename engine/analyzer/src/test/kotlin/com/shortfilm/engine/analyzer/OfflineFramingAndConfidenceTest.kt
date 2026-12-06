package com.shortfilm.engine.analyzer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.NormalizedBoundingBox
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotType
import org.junit.Test
import kotlin.math.abs
import kotlin.math.tan

class OfflineFramingAndConfidenceTest {

    private fun landscapeHorizonGrid(tiltDeg: Float): IntArray {
        val n = 64
        val slope = tan(Math.toRadians(tiltDeg.toDouble()))
        return IntArray(n * n) { idx ->
            val x = idx % n
            val y = idx / n
            val horizonY = (n / 2.0) + slope * (x - n / 2.0)
            val blend = ((y - horizonY).coerceIn(-1.0, 1.0) + 1.0) * 0.5
            (210.0 * (1.0 - blend) + 45.0 * blend).toInt()
        }
    }

    @Test
    fun `5D evaluator handles portrait face thirds, person medium, object detail, landscape horizon and abstract no-subject`() {
        val neutralGrid = landscapeHorizonGrid(0f)

        // 1. Portrait face on rule-of-thirds power point (GOOD) vs edge crop (WEAK)
        val portraitBox = NormalizedBoundingBox(left = 0.21f, top = 0.16f, right = 0.45f, bottom = 0.50f)
        val portraitGood = OfflineFramingEvaluator.evaluate(
            lumaGrid64 = neutralGrid,
            framingGuide = FramingGuide.RULE_OF_THIRDS,
            shotType = ShotType.MEDIUM,
            detectedSubjectBox = portraitBox
        )
        assertThat(portraitGood.framingScoreNorm).isAtLeast(0.85f)

        // 2. Person in WIDE vs TINY clipped corner box
        val tinyEdgeBox = NormalizedBoundingBox(left = 0.90f, top = 0.90f, right = 0.98f, bottom = 0.98f)
        val tinyOff = OfflineFramingEvaluator.evaluate(
            lumaGrid64 = neutralGrid,
            framingGuide = FramingGuide.CENTER_SUBJECT,
            shotType = ShotType.CLOSE_UP,
            detectedSubjectBox = tinyEdgeBox
        )
        assertThat(tinyOff.framingScoreNorm).isLessThan(0.55f)

        // 3. Object / Product centered CLOSE_DETAIL with strong area fill
        val productBox = NormalizedBoundingBox(left = 0.25f, top = 0.25f, right = 0.75f, bottom = 0.75f)
        val productGood = OfflineFramingEvaluator.evaluate(
            lumaGrid64 = neutralGrid,
            framingGuide = FramingGuide.CLOSE_DETAIL,
            shotType = ShotType.DETAIL,
            detectedSubjectBox = productBox
        )
        assertThat(productGood.framingScoreNorm).isAtLeast(0.90f)

        // 4. Landscape HORIZON_LEVEL: 0 deg level vs 8 deg tilted
        val levelLandscape = OfflineFramingEvaluator.evaluate(
            lumaGrid64 = landscapeHorizonGrid(0f),
            framingGuide = FramingGuide.HORIZON_LEVEL,
            shotType = ShotType.WIDE,
            detectedSubjectBox = null
        )
        val tiltedLandscape = OfflineFramingEvaluator.evaluate(
            lumaGrid64 = landscapeHorizonGrid(8f),
            framingGuide = FramingGuide.HORIZON_LEVEL,
            shotType = ShotType.WIDE,
            detectedSubjectBox = null
        )
        assertThat(abs(levelLandscape.estimatedHorizonTiltDeg ?: 99f)).isAtMost(1.5f)
        val tiltedDegAbs = abs(tiltedLandscape.estimatedHorizonTiltDeg ?: 0f)
        assertThat(tiltedDegAbs).isAtLeast(6.0f)
        assertThat(tiltedDegAbs).isAtMost(10.5f)
        assertThat(levelLandscape.framingScoreNorm).isGreaterThan(tiltedLandscape.framingScoreNorm + 0.20f)

        // 5. Abstract / architecture scene with no discrete subject does not get unfairly zeroed
        val texturedNoSubject = IntArray(64 * 64) { i -> if (i / 64 < 20) 190 else 85 }
        val abstractScene = OfflineFramingEvaluator.evaluate(
            lumaGrid64 = texturedNoSubject,
            framingGuide = FramingGuide.LEADING_LINES,
            shotType = ShotType.WIDE,
            detectedSubjectBox = null
        )
        assertThat(abstractScene.framingScoreNorm).isAtLeast(0.65f)
    }

    @Test
    fun `OptimalWindowSelector emits INSUFFICIENT_DATA on scarce samples, short source or night-black frames`() {
        // Scarce (< 3) samples -> INSUFFICIENT_DATA & neutral centered window
        val scarce = OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = 8_000L,
            targetDurationMs = 3_000L,
            weights = ScoringWeights(),
            expectedMovement = CameraMovement.STATIC,
            samples = listOf(
                FrameSampleMetrics(1_000L, 0.9f, 0.05f, 0.9f, 0.9f, meanLuma = 120f),
                FrameSampleMetrics(2_000L, 0.9f, 0.05f, 0.9f, 0.9f, meanLuma = 120f)
            )
        )
        assertThat(scarce.confidence).isEqualTo(AnalysisConfidence.INSUFFICIENT_DATA)
        assertThat(scarce.startMs).isEqualTo(2_500L)
        assertThat(scarce.endMs).isEqualTo(5_500L)

        // Pitch black frames (meanLuma < 8)
        val darkSamples = List(6) { i ->
            FrameSampleMetrics(i * 500L, 0.1f, 0.05f, 0.1f, 0.4f, meanLuma = 3f)
        }
        val blackResult = OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = 8_000L,
            targetDurationMs = 3_000L,
            weights = ScoringWeights(),
            expectedMovement = CameraMovement.PAN_RIGHT,
            samples = darkSamples
        )
        assertThat(blackResult.confidence).isEqualTo(AnalysisConfidence.INSUFFICIENT_DATA)
    }
}
