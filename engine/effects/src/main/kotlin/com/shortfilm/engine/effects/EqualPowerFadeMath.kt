package com.shortfilm.engine.effects

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure Kotlin equal-power (`cos`/`sin`) audio gain curves used independently by
 * [CrossfadeGainAudioProcessor] and unit-tested for smooth fade-in / fade-out without clipping.
 */
object EqualPowerFadeMath {

    fun equalPowerFadeIn(progress: Float): Float =
        sin(progress.coerceIn(0f, 1f) * (PI * 0.5)).toFloat().coerceIn(0f, 1f)

    fun equalPowerFadeOut(progress: Float): Float =
        cos(progress.coerceIn(0f, 1f) * (PI * 0.5)).toFloat().coerceIn(0f, 1f)

    fun envelopeGainAtMs(
        positionMs: Double,
        totalDurationMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long,
        masterGain: Float = 1.0f
    ): Float {
        if (totalDurationMs <= 0L) return masterGain.coerceIn(0f, 1f)
        val clampedPos = positionMs.coerceIn(0.0, totalDurationMs.toDouble())
        val inGain = if (fadeInMs > 0L && clampedPos < fadeInMs.toDouble()) {
            equalPowerFadeIn((clampedPos / fadeInMs.toDouble()).toFloat())
        } else {
            1.0f
        }
        val outStartMs = (totalDurationMs - fadeOutMs).coerceAtLeast(0L).toDouble()
        val outGain = if (fadeOutMs > 0L && clampedPos > outStartMs) {
            val outProgress = ((clampedPos - outStartMs) / fadeOutMs.toDouble()).toFloat()
            equalPowerFadeOut(outProgress)
        } else {
            1.0f
        }
        return (masterGain * inGain * outGain).coerceIn(0f, 1.0f)
    }

    fun applyGainToPcm16(
        samples: ShortArray,
        startFrameIndex: Long,
        sampleRateHz: Int,
        channelCount: Int,
        totalDurationMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long,
        masterGain: Float = 1.0f
    ): ShortArray {
        val safeChannels = channelCount.coerceAtLeast(1)
        val safeRate = sampleRateHz.coerceAtLeast(1)
        val out = ShortArray(samples.size)
        val frames = samples.size / safeChannels
        for (f in 0 until frames) {
            val frameIndex = startFrameIndex + f
            val posMs = (frameIndex * 1000.0) / safeRate.toDouble()
            val gain = envelopeGainAtMs(posMs, totalDurationMs, fadeInMs, fadeOutMs, masterGain)
            val base = f * safeChannels
            for (c in 0 until safeChannels) {
                val scaled = (samples[base + c] * gain).roundToInt()
                out[base + c] = scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return out
    }
}
