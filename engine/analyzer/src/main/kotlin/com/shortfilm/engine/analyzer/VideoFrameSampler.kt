package com.shortfilm.engine.analyzer

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

enum class FrameTimestampSource {
    /** Timestamp réel `MediaCodec.BufferInfo.presentationTimeUs` issu du flux décodé. */
    REAL_DECODER_PTS,
    /** Fallback sur timestamp demandé via `MediaMetadataRetriever` (non garanti exact par le conteneur). */
    ESTIMATED_REQUESTED_FALLBACK
}

data class BlockMotionMetrics(
    val normalizedMotionRate: Float,
    val spatialCoherence: Float,
    val opticalFlowMagNorm: Float
)

data class SampledVideoFrame(
    val actualTimestampMs: Long,
    val deltaTimeMs: Long,
    val lumaGrid64: IntArray,
    val meanLuma: Float,
    val bitmap: Bitmap?,
    val timestampSource: FrameTimestampSource = FrameTimestampSource.REAL_DECODER_PTS
)

internal data class DecodedRawFrame(
    val presentationTimeUs: Long,
    val lumaGrid64: IntArray,
    val meanLuma: Float,
    val bitmap: Bitmap? = null,
    val timestampSource: FrameTimestampSource = FrameTimestampSource.REAL_DECODER_PTS
)

/**
 * Normalisateur pur Kotlin garantissant des échantillons temporels strictement croissants,
 * sans timestamps invalides ni doublons d'images, avec `deltaTimeMs` réel entre échantillons.
 */
internal object FrameTimestampNormalizer {

    fun normalize(
        rawFrames: List<DecodedRawFrame>,
        maxSamples: Int = 16
    ): List<SampledVideoFrame> {
        if (rawFrames.isEmpty() || maxSamples <= 0) return emptyList()

        val result = mutableListOf<SampledVideoFrame>()
        var prevTsMs = -1L
        var prevLuma: IntArray? = null

        for (raw in rawFrames) {
            if (result.size >= maxSamples) {
                raw.bitmap?.recycle()
                continue
            }
            if (raw.presentationTimeUs < 0L || raw.lumaGrid64.isEmpty()) {
                raw.bitmap?.recycle()
                continue
            }
            val ptsMs = raw.presentationTimeUs / 1_000L
            if (prevTsMs >= 0L && ptsMs <= prevTsMs) {
                raw.bitmap?.recycle()
                continue
            }
            val dtMs = if (prevTsMs >= 0L) (ptsMs - prevTsMs) else 0L
            val isDup = prevLuma != null &&
                FrameMotionAnalyzer.isDuplicateFrame(prevLuma, raw.lumaGrid64, dtMs)
            if (isDup) {
                raw.bitmap?.recycle()
                continue
            }

            result += SampledVideoFrame(
                actualTimestampMs = ptsMs,
                deltaTimeMs = dtMs,
                lumaGrid64 = raw.lumaGrid64,
                meanLuma = raw.meanLuma,
                bitmap = raw.bitmap,
                timestampSource = raw.timestampSource
            )
            prevTsMs = ptsMs
            prevLuma = raw.lumaGrid64
        }
        return result
    }
}

/**
 * Pure Kotlin frame motion & duplicate-frame analyzer operating on 64×64 luma grids.
 * Separates coherent camera movement from global auto-exposure changes and erratic tremor,
 * and includes a lightweight `8×8` SAD block-matching optical flow magnitude estimator.
 */
object FrameMotionAnalyzer {

    const val GRID_SIZE = 64
    private const val BLOCK_SIZE = 8
    private const val BLOCKS_PER_AXIS = GRID_SIZE / BLOCK_SIZE // 8x8 = 64 blocks
    const val MIN_DISTINCT_DELTA_MS = 50L
    private const val DUPLICATE_MEAN_PIXEL_DIFF = 0.75f

    fun isDuplicateFrame(
        prevLuma: IntArray,
        currLuma: IntArray,
        deltaTimeMs: Long
    ): Boolean {
        if (deltaTimeMs < MIN_DISTINCT_DELTA_MS) return true
        if (prevLuma.size != currLuma.size || prevLuma.isEmpty()) return false
        var diffSum = 0L
        for (i in currLuma.indices step 2) {
            diffSum += abs(currLuma[i] - prevLuma[i])
        }
        val sampledCount = ((currLuma.size + 1) / 2).coerceAtLeast(1)
        val meanDiff = diffSum.toFloat() / sampledCount.toFloat()
        return meanDiff < DUPLICATE_MEAN_PIXEL_DIFF
    }

    /**
     * Zero-mean / unit-variance normalization (`std >= 8f` floor) so uniform auto-exposure
     * shifts do not masquerade as camera movement.
     */
    fun normalizeLumaGrid(luma: IntArray): FloatArray {
        if (luma.isEmpty()) return FloatArray(0)
        val mean = luma.average().toFloat()
        var varSum = 0.0
        for (v in luma) {
            val d = v - mean
            varSum += d * d
        }
        val std = sqrt(varSum / luma.size.toDouble()).toFloat().coerceAtLeast(8f)
        return FloatArray(luma.size) { idx ->
            (luma[idx] - mean) / std
        }
    }

    fun computeBlockMotionMetrics(
        prevLuma: IntArray,
        currLuma: IntArray,
        deltaTimeMs: Long
    ): BlockMotionMetrics {
        if (prevLuma.size != GRID_SIZE * GRID_SIZE || currLuma.size != GRID_SIZE * GRID_SIZE) {
            return BlockMotionMetrics(
                normalizedMotionRate = 0.22f,
                spatialCoherence = 0.70f,
                opticalFlowMagNorm = 0.22f
            )
        }
        val dtSec = (deltaTimeMs / 1000f).coerceIn(0.05f, 2.0f)
        val normPrev = normalizeLumaGrid(prevLuma)
        val normCurr = normalizeLumaGrid(currLuma)

        val blockDiffs = FloatArray(BLOCKS_PER_AXIS * BLOCKS_PER_AXIS)
        var bIdx = 0
        for (by in 0 until BLOCKS_PER_AXIS) {
            for (bx in 0 until BLOCKS_PER_AXIS) {
                var sum = 0f
                val y0 = by * BLOCK_SIZE
                val x0 = bx * BLOCK_SIZE
                for (dy in 0 until BLOCK_SIZE) {
                    val rowBase = (y0 + dy) * GRID_SIZE + x0
                    for (dx in 0 until BLOCK_SIZE) {
                        sum += abs(normCurr[rowBase + dx] - normPrev[rowBase + dx])
                    }
                }
                blockDiffs[bIdx++] = (sum / (BLOCK_SIZE * BLOCK_SIZE).toFloat()) / dtSec
            }
        }

        val meanRate = blockDiffs.average().toFloat()
        var devSum = 0f
        for (r in blockDiffs) {
            val d = r - meanRate
            devSum += d * d
        }
        val stdRate = sqrt((devSum / blockDiffs.size.toDouble())).toFloat()
        val cv = stdRate / meanRate.coerceAtLeast(0.18f)
        val spatialCoherence = (1f - cv * 0.55f).coerceIn(0.15f, 1f)
        val flowNorm = estimateBlockOpticalFlowMagNorm(normPrev, normCurr, dtSec)

        // Blend normalized block difference rate and coherent optical flow magnitude
        val rawRateNorm = (meanRate / 2.8f).coerceIn(0f, 1f)
        val combinedMotion = (rawRateNorm * 0.65f + flowNorm * 0.35f).coerceIn(0f, 1f)
        return BlockMotionMetrics(
            normalizedMotionRate = combinedMotion,
            spatialCoherence = spatialCoherence,
            opticalFlowMagNorm = flowNorm
        )
    }

    /**
     * Lightweight 8×8 macro-block SAD block matching (`±3 px` search radius) on normalized `64×64` grids.
     */
    fun estimateBlockOpticalFlowMagNorm(
        normPrev: FloatArray,
        normCurr: FloatArray,
        dtSec: Float
    ): Float {
        if (normPrev.size != GRID_SIZE * GRID_SIZE || normCurr.size != GRID_SIZE * GRID_SIZE) {
            return 0f
        }
        val radius = 3
        val block = 8
        var dispSum = 0f
        var blockCount = 0

        for (y0 in 8 until (GRID_SIZE - 8) step 8) {
            for (x0 in 8 until (GRID_SIZE - 8) step 8) {
                var bestSad = Float.MAX_VALUE
                var bestDx = 0
                var bestDy = 0

                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        var sad = 0f
                        for (py in 0 until block step 2) {
                            val rowPrev = (y0 + py) * GRID_SIZE + x0
                            val rowCurr = (y0 + py + dy) * GRID_SIZE + (x0 + dx)
                            for (px in 0 until block step 2) {
                                sad += abs(normCurr[rowCurr + px] - normPrev[rowPrev + px])
                            }
                        }
                        if (sad < bestSad || (sad == bestSad && abs(dx) + abs(dy) < abs(bestDx) + abs(bestDy))) {
                            bestSad = sad
                            bestDx = dx
                            bestDy = dy
                        }
                    }
                }
                dispSum += hypot(bestDx.toFloat(), bestDy.toFloat())
                blockCount++
            }
        }
        val avgDisplacementPx = if (blockCount > 0) dispSum / blockCount else 0f
        val pxPerSec = avgDisplacementPx / dtSec.coerceAtLeast(0.05f)
        return (pxPerSec / 10f).coerceIn(0f, 1f)
    }
}

/**
 * Échantillonneur d'images vidéo extrayant en priorité les timestamps réels de présentation
 * (`MediaExtractor` + `MediaCodec` -> `BufferInfo.presentationTimeUs` + plan Y direct), avec
 * repli explicite sur `MediaMetadataRetriever` marqué [FrameTimestampSource.ESTIMATED_REQUESTED_FALLBACK]
 * si le décodeur matériel est indisponible.
 */
object VideoFrameSampler {

    fun sampleDistinctFrames(
        file: File? = null,
        retriever: MediaMetadataRetriever,
        actualDurationMs: Long,
        maxSamples: Int = 16
    ): List<SampledVideoFrame> {
        if (actualDurationMs < 600L) return emptyList()
        if (file != null && file.isFile && file.length() > 0L) {
            val codecSamples = runCatching {
                sampleWithMediaCodecPts(
                    file = file,
                    retriever = retriever,
                    actualDurationMs = actualDurationMs,
                    maxSamples = maxSamples
                )
            }.getOrDefault(emptyList())
            if (codecSamples.size >= 3) {
                return codecSamples
            }
            codecSamples.forEach { it.bitmap?.recycle() }
        }
        return sampleWithRetrieverFallback(retriever, actualDurationMs, maxSamples)
    }

    private fun sampleWithMediaCodecPts(
        file: File,
        retriever: MediaMetadataRetriever,
        actualDurationMs: Long,
        maxSamples: Int
    ): List<SampledVideoFrame> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val rawFrames = mutableListOf<DecodedRawFrame>()
        try {
            extractor.setDataSource(file.absolutePath)
            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = fmt
                    break
                }
            }
            if (videoTrackIndex < 0 || videoFormat == null) return emptyList()
            extractor.selectTrack(videoTrackIndex)

            val mime = videoFormat.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            videoFormat.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(videoFormat, null, null, 0)
                start()
            }

            val targetsMs = computeTargetTimestampsMs(actualDurationMs, maxSamples)
            val bufferInfo = MediaCodec.BufferInfo()
            var lastEmittedPtsUs = -1L
            var keptIdx = 0

            for (targetMs in targetsMs) {
                val targetUs = targetMs * 1_000L
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                codec.flush()

                var inputDone = false
                var outputDone = false
                var loopIterations = 0
                val maxIterations = 400

                while (!outputDone && loopIterations++ < maxIterations) {
                    if (!inputDone) {
                        var peekPtsUs = extractor.sampleTime
                        while (peekPtsUs < 0L) {
                            if (!extractor.advance()) break
                            peekPtsUs = extractor.sampleTime
                        }
                        val inIdx = codec.dequeueInputBuffer(8_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                                val flags = extractor.sampleFlags
                                codec.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, flags)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx >= 0 -> {
                            val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            val ptsUs = bufferInfo.presentationTimeUs
                            if (ptsUs >= targetUs && ptsUs > lastEmittedPtsUs && bufferInfo.size > 0) {
                                val outImg = runCatching { codec.getOutputImage(outIdx) }.getOrNull()
                                val lumaPair = outImg?.let { img ->
                                    try {
                                        extractLumaGrid64FromYuvImage(img)
                                    } finally {
                                        img.close()
                                    }
                                }
                                codec.releaseOutputBuffer(outIdx, false)

                                if (lumaPair != null) {
                                    val bmp = if (keptIdx % 2 == 0) {
                                        runCatching {
                                            retriever.getScaledFrameAtTime(
                                                ptsUs,
                                                MediaMetadataRetriever.OPTION_CLOSEST,
                                                192,
                                                192
                                            )
                                        }.getOrNull()
                                    } else {
                                        null
                                    }
                                    rawFrames += DecodedRawFrame(
                                        presentationTimeUs = ptsUs,
                                        lumaGrid64 = lumaPair.first,
                                        meanLuma = lumaPair.second,
                                        bitmap = bmp,
                                        timestampSource = FrameTimestampSource.REAL_DECODER_PTS
                                    )
                                    lastEmittedPtsUs = ptsUs
                                    keptIdx++
                                    outputDone = true
                                }
                            } else {
                                codec.releaseOutputBuffer(outIdx, false)
                            }
                            if (isEos) outputDone = true
                        }
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone -> outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
        return FrameTimestampNormalizer.normalize(rawFrames, maxSamples)
    }

    private fun sampleWithRetrieverFallback(
        retriever: MediaMetadataRetriever,
        actualDurationMs: Long,
        maxSamples: Int
    ): List<SampledVideoFrame> {
        val targetsMs = computeTargetTimestampsMs(actualDurationMs, maxSamples)
        val rawFrames = mutableListOf<DecodedRawFrame>()
        targetsMs.forEachIndexed { idx, tMs ->
            val bmp = runCatching {
                retriever.getScaledFrameAtTime(
                    tMs * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                    192,
                    192
                )
            }.getOrNull()
            if (bmp != null) {
                val (lumaGrid, meanLuma) = extractLumaGrid64(bmp)
                val keepBitmap = idx % 2 == 0
                rawFrames += DecodedRawFrame(
                    presentationTimeUs = tMs * 1_000L,
                    lumaGrid64 = lumaGrid,
                    meanLuma = meanLuma,
                    bitmap = if (keepBitmap) bmp else null,
                    timestampSource = FrameTimestampSource.ESTIMATED_REQUESTED_FALLBACK
                )
                if (!keepBitmap) {
                    bmp.recycle()
                }
            }
        }
        return FrameTimestampNormalizer.normalize(rawFrames, maxSamples)
    }

    private fun computeTargetTimestampsMs(actualDurationMs: Long, maxSamples: Int): List<Long> {
        val startMs = if (actualDurationMs > 2_000L) 200L else 80L
        val endMs = (actualDurationMs - 100L).coerceAtLeast(startMs + 200L)
        val spanMs = (endMs - startMs).coerceAtLeast(200L)
        val countTarget = max(4, minOf(maxSamples, (spanMs / 350L).toInt()))
        val stepMs = (spanMs / countTarget.toLong()).coerceAtLeast(180L)
        val out = mutableListOf<Long>()
        var t = startMs
        while (t <= endMs && out.size < maxSamples) {
            out += t
            t += stepMs
        }
        return out
    }

    internal fun extractLumaGrid64FromYuvImage(image: Image): Pair<IntArray, Float>? {
        val yPlane = image.planes.firstOrNull() ?: return null
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0) return null
        val buffer = yPlane.buffer
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride
        val limit = buffer.limit()
        val gridSize = FrameMotionAnalyzer.GRID_SIZE
        val luma = IntArray(gridSize * gridSize)
        var sum = 0L
        for (gy in 0 until gridSize) {
            val srcY = (gy * h / gridSize).coerceIn(0, h - 1)
            for (gx in 0 until gridSize) {
                val srcX = (gx * w / gridSize).coerceIn(0, w - 1)
                val pos = srcY * rowStride + srcX * pixelStride
                val y = if (pos in 0 until limit) buffer.get(pos).toInt() and 0xFF else 0
                luma[gy * gridSize + gx] = y
                sum += y
            }
        }
        return luma to (sum.toFloat() / luma.size.toFloat())
    }

    fun extractLumaGrid64(bmp: Bitmap): Pair<IntArray, Float> {
        val w = bmp.width.coerceAtLeast(1)
        val h = bmp.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val gridSize = FrameMotionAnalyzer.GRID_SIZE
        val luma = IntArray(gridSize * gridSize)
        var sum = 0L
        for (gy in 0 until gridSize) {
            val srcY = (gy * h / gridSize).coerceIn(0, h - 1)
            for (gx in 0 until gridSize) {
                val srcX = (gx * w / gridSize).coerceIn(0, w - 1)
                val c = pixels[srcY * w + srcX]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val y = (r * 77 + g * 150 + b * 29) shr 8
                luma[gy * gridSize + gx] = y
                sum += y
            }
        }
        val mean = sum.toFloat() / luma.size.coerceAtLeast(1)
        return luma to mean
    }
}
