package com.shortfilm.engine.analyzer

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class AudioBeatDetectorTest {

    @Test
    fun `detectStrongBeatsFromPcm16 recovers deterministic onset timestamps from synthetic beat track`() {
        val sampleRate = 8_000
        val totalMs = 3_000
        val samples = ShortArray(sampleRate * totalMs / 1000)

        // Inject sharp percussive bursts at 500ms, 1000ms, 1500ms, 2000ms, 2500ms (120 BPM)
        val expectedBeatsMs = listOf(500L, 1_000L, 1_500L, 2_000L, 2_500L)
        expectedBeatsMs.forEach { beatMs ->
            val startIdx = (beatMs.toInt() * sampleRate) / 1000
            for (k in 0 until (sampleRate * 40) / 1000) {
                if (startIdx + k < samples.size) {
                    samples[startIdx + k] = if (k % 2 == 0) 24_000 else -24_000
                }
            }
        }

        val detected = AudioBeatDetector.detectStrongBeatsFromPcm16(samples, sampleRate, channelCount = 1)
        val firstOnset = AudioBeatDetector.detectFirstOnsetMsFromPcm16(samples, sampleRate, channelCount = 1)

        assertThat(firstOnset).isIn(460L..540L)
        assertThat(detected.size).isEqualTo(expectedBeatsMs.size)
        expectedBeatsMs.zip(detected).forEach { (expected, actual) ->
            assertThat(abs(expected - actual)).isAtMost(30L)
        }
    }
}
