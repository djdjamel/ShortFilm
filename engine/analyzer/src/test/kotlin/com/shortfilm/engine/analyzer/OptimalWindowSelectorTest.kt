package com.shortfilm.engine.analyzer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ScoringWeights
import org.junit.Test

class OptimalWindowSelectorTest {

    @Test
    fun `selectBestWindow is strictly deterministic and avoids shaky start and end on static shot`() {
        val samples = (0..20).map { idx ->
            val tMs = idx * 500L // 0s .. 10s
            val isSteadyMiddle = tMs in 3500L..7000L
            FrameSampleMetrics(
                timestampMs = tMs,
                sharpnessNorm = if (isSteadyMiddle) 0.92f else 0.45f,
                rawMotionNorm = if (isSteadyMiddle) 0.03f else 0.78f,
                exposureNorm = 0.90f,
                framingSalienceNorm = 0.85f
            )
        }

        val w = ScoringWeights(sharpness = 0.35f, motion = 0.30f, exposure = 0.20f, framing = 0.15f)
        val run1 = OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = 10_000L,
            targetDurationMs = 3_000L,
            weights = w,
            expectedMovement = CameraMovement.STATIC,
            samples = samples
        )
        val run2 = OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = 10_000L,
            targetDurationMs = 3_000L,
            weights = w,
            expectedMovement = CameraMovement.STATIC,
            samples = samples
        )

        assertThat(run1).isEqualTo(run2)
        assertThat(run1.startMs).isAtLeast(3400L)
        assertThat(run1.endMs).isAtMost(7200L)
        assertThat(run1.endMs - run1.startMs).isEqualTo(3_000L)
    }

    @Test
    fun `selectBestWindow clamps gracefully when source is shorter than target`() {
        val res = OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = 2_200L,
            targetDurationMs = 4_000L,
            weights = ScoringWeights(),
            expectedMovement = CameraMovement.TRACKING,
            samples = emptyList()
        )
        assertThat(res.startMs).isEqualTo(0L)
        assertThat(res.endMs).isEqualTo(2_200L)
    }
}
