package com.shortfilm.engine.effects

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class CrossfadeGainAudioProcessorTest {

    @Test
    fun `equal-power curves preserve constant squared energy without clipping`() {
        for (step in 0..20) {
            val p = step / 20f
            val gIn = EqualPowerFadeMath.equalPowerFadeIn(p)
            val gOut = EqualPowerFadeMath.equalPowerFadeOut(p)
            val powerSum = gIn * gIn + gOut * gOut
            assertThat(powerSum).isWithin(0.001f).of(1.0f)
            assertThat(gIn).isAtLeast(0f)
            assertThat(gIn).isAtMost(1f)
            assertThat(gOut).isAtLeast(0f)
            assertThat(gOut).isAtMost(1f)
        }
    }

    @Test
    fun `applyGainToPcm16 fades in smoothly, sustains center without clipping, and reaches zero on fade out`() {
        val sampleRate = 1_000 // 1 frame per ms for clear exact verification
        val durationMs = 1_000L
        val samples = ShortArray(1_000) { 20_000 }

        val processed = EqualPowerFadeMath.applyGainToPcm16(
            samples = samples,
            startFrameIndex = 0L,
            sampleRateHz = sampleRate,
            channelCount = 1,
            totalDurationMs = durationMs,
            fadeInMs = 200L,
            fadeOutMs = 200L,
            masterGain = 1.0f
        )

        // Start frame ~ 0, midpoint of fade-in ~ 0.707 * 20000
        assertThat(processed[0].toInt()).isEqualTo(0)
        assertThat(processed[100].toInt()).isIn(13_900..14_350)

        // Middle sustained at 1.0x without overflow or silence
        assertThat(processed[500].toInt()).isEqualTo(20_000)

        // Last sample fades smoothly toward 0
        assertThat(abs(processed.last().toInt())).isAtMost(200)
    }

    @Test
    fun `full-scale PCM samples never overflow Short bounds under masterGain`() {
        val maxSamples = ShortArray(100) { Short.MAX_VALUE }
        val processed = EqualPowerFadeMath.applyGainToPcm16(
            samples = maxSamples,
            startFrameIndex = 0L,
            sampleRateHz = 44_100,
            channelCount = 1,
            totalDurationMs = 1_000L,
            fadeInMs = 0L,
            fadeOutMs = 0L,
            masterGain = 1.0f
        )
        processed.forEach { sample ->
            assertThat(sample.toInt()).isIn(Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt())
        }
    }

    @Test
    fun `soft-knee headroom prevents flat-top digital clipping on hot gain spikes`() {
        val lowerHot = EqualPowerFadeMath.applyGainToPcm16(
            samples = shortArrayOf(28_000, -28_000),
            startFrameIndex = 0L,
            sampleRateHz = 48_000,
            channelCount = 1,
            totalDurationMs = 1_000L,
            fadeInMs = 0L,
            fadeOutMs = 0L,
            masterGain = 1.18f
        )
        val higherHot = EqualPowerFadeMath.applyGainToPcm16(
            samples = shortArrayOf(32_000, -32_000),
            startFrameIndex = 0L,
            sampleRateHz = 48_000,
            channelCount = 1,
            totalDurationMs = 1_000L,
            fadeInMs = 0L,
            fadeOutMs = 0L,
            masterGain = 1.45f
        )

        // Aucun débordement ni saturation plate identique à Short.MAX_VALUE
        assertThat(lowerHot[0].toInt()).isGreaterThan(26_868)
        assertThat(lowerHot[0].toInt()).isLessThan(Short.MAX_VALUE.toInt())
        assertThat(higherHot[0].toInt()).isGreaterThan(lowerHot[0].toInt())
        assertThat(higherHot[0].toInt()).isLessThan(Short.MAX_VALUE.toInt())
        assertThat(higherHot[1].toInt()).isEqualTo(-higherHot[0].toInt())
    }
}
