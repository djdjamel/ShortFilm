package com.shortfilm.engine.timeline

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.SpeedProfile
import org.junit.Test
import kotlin.math.abs

class SpeedCurveCalculatorTest {

    @Test
    fun `slow motion 0_5x doubles source clip duration`() {
        val out = SpeedCurveCalculator.calculateOutputDurationMs(2_000L, SpeedProfile.SLOW_MO)
        assertThat(out).isEqualTo(4_000L)
    }

    @Test
    fun `speed ramp builds smooth cosine-eased multi-step curve without abrupt speed jumps`() {
        val dur = 2_400L
        val segments = SpeedCurveCalculator.buildSegments(dur, SpeedProfile.SPEED_RAMP)
        assertThat(segments.size).isAtLeast(5)
        assertThat(segments.first().sourceStartMs).isEqualTo(0L)
        assertThat(segments.last().sourceEndMs).isEqualTo(dur)

        // Courbe symétrique : rapide -> plateau ralenti central (~0.5x) -> rapide
        assertThat(segments.first().speed).isGreaterThan(1.4f)
        assertThat(segments[segments.size / 2].speed).isWithin(0.05f).of(0.50f)
        assertThat(segments.last().speed).isGreaterThan(1.4f)

        // Transitions progressives sans saut brutal (< 0.5x par palier) et segments >= 120ms
        segments.forEach { seg ->
            assertThat(seg.sourceEndMs - seg.sourceStartMs).isAtLeast(120L)
        }
        segments.zipWithNext { a, b ->
            assertThat(b.sourceStartMs).isEqualTo(a.sourceEndMs)
            assertThat(abs(b.speed - a.speed)).isLessThan(0.50f)
        }

        val out = SpeedCurveCalculator.calculateOutputDurationMs(dur, SpeedProfile.SPEED_RAMP)
        assertThat(out).isGreaterThan(dur)
    }

    @Test
    fun `ramp slow in decelerates monotonically and ramp fast out accelerates monotonically`() {
        val dur = 2_000L
        val slowIn = SpeedCurveCalculator.buildSegments(dur, SpeedProfile.RAMP_SLOW_IN)
        assertThat(slowIn.size).isAtLeast(5)
        assertThat(slowIn.first().speed).isGreaterThan(slowIn.last().speed + 0.8f)
        slowIn.zipWithNext { a, b ->
            assertThat(b.speed).isAtMost(a.speed)
            assertThat(abs(b.speed - a.speed)).isLessThan(0.40f)
        }

        val fastOut = SpeedCurveCalculator.buildSegments(dur, SpeedProfile.RAMP_FAST_OUT)
        assertThat(fastOut.size).isAtLeast(5)
        assertThat(fastOut.last().speed).isGreaterThan(fastOut.first().speed + 0.8f)
        fastOut.zipWithNext { a, b ->
            assertThat(b.speed).isAtLeast(a.speed)
            assertThat(abs(b.speed - a.speed)).isLessThan(0.40f)
        }
    }

    @Test
    fun `speedAtSourceTimeMs and nextSpeedChangeSourceTimeMs advance monotonically without overlap`() {
        val dur = 2_400L
        val segments = SpeedCurveCalculator.buildSegments(dur, SpeedProfile.SPEED_RAMP)
        var t = 0L
        segments.forEachIndexed { idx, seg ->
            assertThat(SpeedCurveCalculator.speedAtSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, t))
                .isWithin(0.01f).of(seg.speed)
            val next = SpeedCurveCalculator.nextSpeedChangeSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, t)
            if (idx < segments.lastIndex) {
                assertThat(next).isEqualTo(seg.sourceEndMs)
                t = next!!
            } else {
                assertThat(next).isNull()
            }
        }

        assertThat(SpeedCurveCalculator.integrateOutputDurationMs(dur, SpeedProfile.SLOW_MO))
            .isWithin(0.01).of(4_800.0)
    }

    @Test
    fun `requiredSourceDurationMs matches integrated target output duration within 35ms across ramps`() {
        listOf(
            SpeedProfile.SPEED_RAMP,
            SpeedProfile.RAMP_SLOW_IN,
            SpeedProfile.RAMP_FAST_OUT
        ).forEach { profile ->
            val desiredOut = 3_000L
            val neededSource = SpeedCurveCalculator.requiredSourceDurationMs(desiredOut, profile)
            val actualOut = SpeedCurveCalculator.calculateOutputDurationMs(neededSource, profile)
            assertThat(abs(actualOut - desiredOut)).isAtMost(35L)
        }
    }
}
