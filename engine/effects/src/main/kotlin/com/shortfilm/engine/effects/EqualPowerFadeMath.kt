package com.shortfilm.engine.effects

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure Kotlin equal-power (`cos`/`sin`) audio gain curves used independently by
 * [CrossfadeGainAudioProcessor] and unit-tested for smooth fade-in / fade-out without clipping.
 */
object EqualPowerFadeMath {

    const val SOFT_LIMIT_THRESHOLD: Float = 0.82f
    const val MAX_MASTER_GAIN: Float = 1.5f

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
        val safeMaster = masterGain.coerceIn(0f, MAX_MASTER_GAIN)
        if (totalDurationMs <= 0L) return safeMaster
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
        return (safeMaster * inGain * outGain).coerceIn(0f, MAX_MASTER_GAIN)
    }

    /**
     * Protège les crêtes au-dessus de [SOFT_LIMIT_THRESHOLD] via une compression douce `tanh`
     * sans altérer les signaux nominaux sous le seuil ni produire d'écrêtage brutal.
     */
    fun softLimitPcmSample(scaledFloat: Float): Short {
        val norm = scaledFloat / Short.MAX_VALUE.toFloat()
        val absNorm = abs(norm)
        val limitedNorm = if (absNorm <= SOFT_LIMIT_THRESHOLD) {
            norm
        } else {
            val headroom = 1.0f - SOFT_LIMIT_THRESHOLD
            val excess = (absNorm - SOFT_LIMIT_THRESHOLD) / headroom
            val compressed = SOFT_LIMIT_THRESHOLD + headroom * tanh(excess.toDouble()).toFloat()
            if (norm >= 0f) compressed else -compressed
        }
        val quantized = (limitedNorm * Short.MAX_VALUE.toFloat()).roundToInt()
        return quantized.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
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
                out[base + c] = softLimitPcmSample(samples[base + c] * gain)
            }
        }
        return out
    }
}
