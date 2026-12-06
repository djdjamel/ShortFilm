package com.shortfilm.engine.timeline

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.SpeedProfile
import org.junit.Test

class SpeedCurveCalculatorTest {

    @Test
    fun `slow motion 0_5x doubles source clip duration`() {
        val out = SpeedCurveCalculator.calculateOutputDurationMs(2_000L, SpeedProfile.SLOW_MO)
        assertThat(out).isEqualTo(4_000L)
    }

    @Test
    fun `speed ramp splits clip into 3 segments 1_5x - 0_5x - 1_5x`() {
        val segments = SpeedCurveCalculator.buildSegments(2_400L, SpeedProfile.SPEED_RAMP)
        assertThat(segments).hasSize(3)
        assertThat(segments[0].speed).isEqualTo(1.5f)
        assertThat(segments[1].speed).isEqualTo(0.5f)
        assertThat(segments[2].speed).isEqualTo(1.5f)

        val out = SpeedCurveCalculator.calculateOutputDurationMs(2_400L, SpeedProfile.SPEED_RAMP)
        // 600/1.5 (=400) + 1200/0.5 (=2400) + 600/1.5 (=400) = 3200 ms
        assertThat(out).isEqualTo(3_200L)
    }

    @Test
    fun `speedAtSourceTimeMs and nextSpeedChangeSourceTimeMs advance monotonically without overlap`() {
        val dur = 2_400L
        assertThat(SpeedCurveCalculator.speedAtSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, 0L)).isEqualTo(1.5f)
        assertThat(SpeedCurveCalculator.nextSpeedChangeSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, 0L)).isEqualTo(600L)

        assertThat(SpeedCurveCalculator.speedAtSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, 600L)).isEqualTo(0.5f)
        assertThat(SpeedCurveCalculator.nextSpeedChangeSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, 600L)).isEqualTo(1_800L)

        assertThat(SpeedCurveCalculator.speedAtSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, 1_800L)).isEqualTo(1.5f)
        assertThat(SpeedCurveCalculator.nextSpeedChangeSourceTimeMs(dur, SpeedProfile.SPEED_RAMP, 1_800L)).isNull()

        assertThat(SpeedCurveCalculator.integrateOutputDurationMs(dur, SpeedProfile.SLOW_MO))
            .isWithin(0.01).of(4_800.0)
    }
}
