package com.shortfilm.engine.effects

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Deterministic PCM 16-bit audio envelope processor applying equal-power (`sin`/`cos`)
 * fade-in and fade-out aligned to timeline transition windows.
 */
@OptIn(UnstableApi::class)
class CrossfadeGainAudioProcessor(
    private val totalDurationMs: Long,
    private val fadeInMs: Long,
    private val fadeOutMs: Long,
    private val masterGain: Float = 1.0f
) : BaseAudioProcessor() {

    private var processedFrames: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding == C.ENCODING_INVALID) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        val bytesPerFrame = channels * 2
        val frameCount = remaining / bytesPerFrame
        if (frameCount <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val out = replaceOutputBuffer(frameCount * bytesPerFrame)
        for (f in 0 until frameCount) {
            val posMs = ((processedFrames + f) * 1000.0) / sampleRate.toDouble()
            val gain = EqualPowerFadeMath.envelopeGainAtMs(
                positionMs = posMs,
                totalDurationMs = totalDurationMs,
                fadeInMs = fadeInMs,
                fadeOutMs = fadeOutMs,
                masterGain = masterGain
            )
            for (c in 0 until channels) {
                val sample = inputBuffer.getShort()
                val scaled = (sample * gain).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                out.putShort(scaled)
            }
        }
        processedFrames += frameCount
        if (inputBuffer.hasRemaining()) {
            inputBuffer.position(inputBuffer.limit())
        }
        out.flip()
    }

    override fun onFlush() {
        processedFrames = 0L
    }

    override fun onReset() {
        processedFrames = 0L
    }
}
