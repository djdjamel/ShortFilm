package com.shortfilm.engine.analyzer

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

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
    val bitmap: Bitmap?
)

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
 * Samples distinct frames across a video clip using `OPTION_CLOSEST` (avoiding repeating
 * `OPTION_CLOSEST_SYNC` keyframes) and filters duplicate/too-close images while tracking
 * exact inter-frame presentation time gaps.
 */
internal object VideoFrameSampler {

    fun sampleDistinctFrames(
        retriever: MediaMetadataRetriever,
        actualDurationMs: Long,
        maxSamples: Int = 16
    ): List<SampledVideoFrame> {
        if (actualDurationMs < 600L) return emptyList()
        val startMs = if (actualDurationMs > 2_000L) 200L else 80L
        val endMs = (actualDurationMs - 100L).coerceAtLeast(startMs + 200L)
        val spanMs = (endMs - startMs).coerceAtLeast(200L)
        val countTarget = max(4, minOf(maxSamples, (spanMs / 350L).toInt()))
        val stepMs = (spanMs / countTarget.toLong()).coerceAtLeast(180L)

        val frames = mutableListOf<SampledVideoFrame>()
        var prevDistinctLuma: IntArray? = null
        var prevDistinctTsMs = -1L

        var tMs = startMs
        var idx = 0
        while (tMs <= endMs && frames.size < maxSamples) {
            val bmp = retriever.getScaledFrameAtTime(
                tMs * 1_000L,
                MediaMetadataRetriever.OPTION_CLOSEST,
                192,
                192
            ) ?: retriever.getScaledFrameAtTime(
                tMs * 1_000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                192,
                192
            )

            if (bmp != null) {
                val (lumaGrid, meanLuma) = extractLumaGrid64(bmp)
                val dtMs = if (prevDistinctTsMs >= 0L) tMs - prevDistinctTsMs else stepMs
                val duplicate = prevDistinctLuma != null &&
                    FrameMotionAnalyzer.isDuplicateFrame(prevDistinctLuma, lumaGrid, dtMs)
                if (!duplicate) {
                    val keepBitmap = idx % 2 == 0
                    frames += SampledVideoFrame(
                        actualTimestampMs = tMs,
                        deltaTimeMs = dtMs.coerceAtLeast(FrameMotionAnalyzer.MIN_DISTINCT_DELTA_MS),
                        lumaGrid64 = lumaGrid,
                        meanLuma = meanLuma,
                        bitmap = if (keepBitmap) bmp else null
                    )
                    if (!keepBitmap) {
                        bmp.recycle()
                    }
                    prevDistinctLuma = lumaGrid
                    prevDistinctTsMs = tMs
                    idx++
                } else {
                    bmp.recycle()
                }
            }
            tMs += stepMs
        }
        return frames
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
