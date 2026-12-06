package com.shortfilm.engine.analyzer

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

data class DetectedAudioBeats(
    val strongBeatTimestampsMs: List<Long>,
    val firstOnsetMs: Long
)

/**
 * Extracts deterministic musical onset timestamps and first-onset alignment from PCM audio
 * (fast WAV path + MediaExtractor/MediaCodec fallback), cached by SHA-256 file digest.
 */
@Singleton
class AudioBeatDetector @Inject constructor(
    @Dispatcher(SfDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher
) {

    private val cache = ConcurrentHashMap<String, DetectedAudioBeats>()

    suspend fun detectBeatsForAudioFile(file: File): DetectedAudioBeats = withContext(defaultDispatcher) {
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            return@withContext DetectedAudioBeats(emptyList(), 0L)
        }
        val hash = sha256(file)
        cache[hash]?.let { return@withContext it }

        val decoded = decodePcm16FromWav(file) ?: decodePcm16WithMediaCodec(file)
        val result = if (decoded == null) {
            DetectedAudioBeats(emptyList(), 0L)
        } else {
            val (samples, sampleRate, channels) = decoded
            DetectedAudioBeats(
                strongBeatTimestampsMs = detectStrongBeatsFromPcm16(samples, sampleRate, channels),
                firstOnsetMs = detectFirstOnsetMsFromPcm16(samples, sampleRate, channels)
            )
        }
        cache[hash] = result
        result
    }

    private fun decodePcm16WithMediaCodec(file: File): Triple<ShortArray, Int, Int>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return null
            extractor.selectTrack(audioTrackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val maxSamples = sampleRate * channels * 60 // Cap to 60 seconds analysis
            val collected = ShortArray(maxSamples)
            var count = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && count < maxSamples) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val read = extractor.readSampleData(inBuf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val toCopy = minOf(shortBuf.remaining(), maxSamples - count)
                            shortBuf.get(collected, count, toCopy)
                            count += toCopy
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            Triple(collected.copyOf(count), sampleRate.coerceAtLeast(1), channels.coerceAtLeast(1))
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val WINDOW_MS = 20
        private const val MIN_BEAT_SPACING_MS = 260L

        fun decodePcm16FromWav(file: File): Triple<ShortArray, Int, Int>? {
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
            return decodePcm16FromWavBytes(bytes)
        }

        fun decodePcm16FromWavBytes(bytes: ByteArray): Triple<ShortArray, Int, Int>? {
            if (bytes.size < 44) return null
            if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE"
            ) {
                return null
            }

            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var pos = 12
            var sampleRate = 0
            var channels = 0
            var bitsPerSample = 0
            var audioFormat = 0
            var dataOffset = -1
            var dataSize = 0

            while (pos + 8 <= bytes.size) {
                val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = buf.getInt(pos + 4).coerceAtLeast(0)
                val chunkBody = pos + 8
                when (chunkId) {
                    "fmt " -> if (chunkBody + 16 <= bytes.size) {
                        audioFormat = buf.getShort(chunkBody).toInt() and 0xFFFF
                        channels = buf.getShort(chunkBody + 2).toInt() and 0xFFFF
                        sampleRate = buf.getInt(chunkBody + 4)
                        bitsPerSample = buf.getShort(chunkBody + 14).toInt() and 0xFFFF
                    }
                    "data" -> {
                        dataOffset = chunkBody
                        dataSize = minOf(chunkSize, bytes.size - chunkBody).coerceAtLeast(0)
                    }
                }
                pos = chunkBody + chunkSize + (chunkSize % 2)
            }

            if (audioFormat != 1 || bitsPerSample != 16 || dataOffset < 0 || dataSize <= 0 ||
                sampleRate <= 0 || channels <= 0
            ) {
                return null
            }

            val sampleCount = dataSize / 2
            val out = ShortArray(sampleCount)
            val dataBuf = ByteBuffer.wrap(bytes, dataOffset, sampleCount * 2)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
            dataBuf.get(out)
            return Triple(out, sampleRate, channels)
        }

        fun detectFirstOnsetMsFromPcm16(
            samples: ShortArray,
            sampleRateHz: Int,
            channelCount: Int
        ): Long {
            val energies = computeWindowRmsEnergies(samples, sampleRateHz, channelCount)
            if (energies.isEmpty()) return 0L
            val maxE = energies.maxOrNull() ?: return 0L
            if (maxE <= 0.005) return 0L
            val threshold = maxE * 0.12
            val firstIdx = energies.indexOfFirst { it >= threshold }
            return if (firstIdx <= 0) 0L else firstIdx.toLong() * WINDOW_MS
        }

        fun detectStrongBeatsFromPcm16(
            samples: ShortArray,
            sampleRateHz: Int,
            channelCount: Int
        ): List<Long> {
            val energies = computeWindowRmsEnergies(samples, sampleRateHz, channelCount)
            if (energies.size < 3) return emptyList()

            val flux = DoubleArray(energies.size)
            for (i in 1 until energies.size) {
                flux[i] = (energies[i] - energies[i - 1]).coerceAtLeast(0.0)
            }

            val positive = flux.filter { it > 0.0 }
            if (positive.isEmpty()) return emptyList()

            val mean = flux.average()
            val variance = flux.sumOf { (it - mean) * (it - mean) } / flux.size.toDouble()
            val std = sqrt(variance)
            val maxFlux = positive.max()
            val threshold = maxOf(mean + std * 1.35, maxFlux * 0.30)

            val peaks = mutableListOf<Long>()
            for (i in 1 until flux.lastIndex) {
                val cur = flux[i]
                if (cur >= threshold && cur >= flux[i - 1] && cur > flux[i + 1]) {
                    val tsMs = i.toLong() * WINDOW_MS
                    if (peaks.isEmpty() || tsMs - peaks.last() >= MIN_BEAT_SPACING_MS) {
                        peaks += tsMs
                    }
                }
            }
            return peaks
        }

        private fun computeWindowRmsEnergies(
            samples: ShortArray,
            sampleRateHz: Int,
            channelCount: Int
        ): DoubleArray {
            val safeRate = sampleRateHz.coerceAtLeast(1)
            val safeCh = channelCount.coerceAtLeast(1)
            val framesTotal = samples.size / safeCh
            val framesPerWin = ((safeRate * WINDOW_MS) / 1000).coerceAtLeast(1)
            val winCount = framesTotal / framesPerWin
            if (winCount <= 0) return DoubleArray(0)

            return DoubleArray(winCount) { wIdx ->
                val startFrame = wIdx * framesPerWin
                val endFrame = startFrame + framesPerWin
                var sqSum = 0.0
                for (f in startFrame until endFrame) {
                    var mono = 0.0
                    val base = f * safeCh
                    for (c in 0 until safeCh) {
                        mono += samples[base + c].toDouble() / 32768.0
                    }
                    mono /= safeCh.toDouble()
                    sqSum += mono * mono
                }
                sqrt(sqSum / framesPerWin.toDouble())
            }
        }
    }
}
