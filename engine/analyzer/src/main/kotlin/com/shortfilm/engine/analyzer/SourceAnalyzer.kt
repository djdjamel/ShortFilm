package com.shortfilm.engine.analyzer

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.ScoringWeights
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.sqrt

@Singleton
class SourceAnalyzer @Inject constructor(
    @Dispatcher(SfDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher
) {
    private data class CacheKey(
        val filePath: String,
        val fileLastModified: Long,
        val targetDurationMs: Long,
        val movement: CameraMovement,
        val framingGuide: FramingGuide
    )

    private val cache = ConcurrentHashMap<CacheKey, SelectedWindowResult>()

    suspend fun analyzeBestSubClip(
        videoFilePath: String,
        sourceDurationMsHint: Long,
        targetDurationMs: Long,
        weights: ScoringWeights,
        expectedMovement: CameraMovement,
        framingGuide: FramingGuide
    ): SelectedWindowResult = withContext(defaultDispatcher) {
        val file = File(videoFilePath)
        if (!file.exists()) {
            return@withContext OptimalWindowSelector.selectBestWindow(
                sourceDurationMs = sourceDurationMsHint.coerceAtLeast(targetDurationMs),
                targetDurationMs = targetDurationMs,
                weights = weights,
                expectedMovement = expectedMovement,
                samples = emptyList()
            )
        }

        val key = CacheKey(
            filePath = file.absolutePath,
            fileLastModified = file.lastModified(),
            targetDurationMs = targetDurationMs,
            movement = expectedMovement,
            framingGuide = framingGuide
        )
        cache[key]?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        val samples = mutableListOf<FrameSampleMetrics>()
        var actualDurationMs = sourceDurationMsHint

        try {
            retriever.setDataSource(file.absolutePath)
            actualDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?: sourceDurationMsHint

            if (actualDurationMs > targetDurationMs) {
                // Pas d'échantillonnage déterministe borné à max 18 frames pour garantir rapidité & batterie
                val stepMs = ((actualDurationMs / 16L).coerceAtLeast(400L))
                var prevLumaGrid: IntArray? = null
                var tMs = 200L
                var sampleIndex = 0
                while (tMs < actualDurationMs - 100L) {
                    val bmp = retriever.getScaledFrameAtTime(
                        tMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        192,
                        192
                    )
                    if (bmp != null) {
                        val mlKitFraming = if (sampleIndex % 2 == 0) {
                            MlKitSubjectFramingDetector.detectFramingAlignmentNorm(bmp, framingGuide)
                        } else {
                            null
                        }
                        val (metrics, lumaGrid) = extractBitmapMetrics(
                            bmp = bmp,
                            timestampMs = tMs,
                            prevLuma = prevLumaGrid,
                            framingGuide = framingGuide,
                            mlKitFramingNorm = mlKitFraming
                        )
                        prevLumaGrid = lumaGrid
                        samples += metrics
                        bmp.recycle()
                    }
                    sampleIndex++
                    tMs += stepMs
                }
            }
        } catch (_: Exception) {
            // Fallback déterministe centré si le décodeur échoue sur un échantillon
        } finally {
            runCatching { retriever.release() }
        }

        val selected = OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = actualDurationMs,
            targetDurationMs = targetDurationMs,
            weights = weights,
            expectedMovement = expectedMovement,
            samples = samples
        )
        cache[key] = selected
        selected
    }

    private fun extractBitmapMetrics(
        bmp: Bitmap,
        timestampMs: Long,
        prevLuma: IntArray?,
        framingGuide: FramingGuide,
        mlKitFramingNorm: Float?
    ): Pair<FrameSampleMetrics, IntArray> {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val gridSize = 64
        val luma = IntArray(gridSize * gridSize)

        var lumaSum = 0L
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
                lumaSum += y
            }
        }
        val meanLuma = lumaSum.toFloat() / luma.size.coerceAtLeast(1)

        // Exposition optimale autour de 120 (pénalité sous <35 ou sur >235)
        val exposureNorm = when {
            meanLuma < 35f -> (meanLuma / 35f) * 0.5f
            meanLuma > 235f -> ((255f - meanLuma) / 20f).coerceIn(0.1f, 0.6f)
            else -> (1f - abs(meanLuma - 122f) / 140f).coerceIn(0.3f, 1f)
        }

        // Netteté Laplacienne & saillance zone de cadrage
        var lapSqSum = 0.0
        var roiContrastSum = 0.0
        var roiCount = 0
        var count = 0

        for (y in 1 until gridSize - 1 step 2) {
            for (x in 1 until gridSize - 1 step 2) {
                val c = luma[y * gridSize + x]
                val lap = abs(
                    4 * c -
                        luma[y * gridSize + x - 1] -
                        luma[y * gridSize + x + 1] -
                        luma[(y - 1) * gridSize + x] -
                        luma[(y + 1) * gridSize + x]
                )
                lapSqSum += (lap * lap).toDouble()
                count++

                val inRoi = when (framingGuide) {
                    FramingGuide.CENTER_SUBJECT, FramingGuide.CLOSE_DETAIL ->
                        x in (gridSize / 4)..(3 * gridSize / 4) && y in (gridSize / 4)..(3 * gridSize / 4)
                    else ->
                        x in (gridSize / 5)..(4 * gridSize / 5) && y in (gridSize / 5)..(4 * gridSize / 5)
                }
                if (inRoi) {
                    roiContrastSum += lap.toDouble()
                    roiCount++
                }
            }
        }

        val lapRms = if (count > 0) sqrt(lapSqSum / count).toFloat() else 20f
        val sharpnessNorm = (lapRms / 48f).coerceIn(0f, 1f)
        val roiFramingNorm = if (roiCount > 0) ((roiContrastSum / roiCount).toFloat() / 32f).coerceIn(0.2f, 1f) else 0.7f
        val framingNorm = if (mlKitFramingNorm != null) {
            (mlKitFramingNorm * 0.65f + roiFramingNorm * 0.35f).coerceIn(0f, 1f)
        } else {
            roiFramingNorm
        }

        // Mouvement inter-frames normalisé
        val rawMotionNorm = if (prevLuma != null && prevLuma.size == luma.size) {
            var diffSum = 0L
            for (i in luma.indices step 2) {
                diffSum += abs(luma[i] - prevLuma[i])
            }
            val avgDiff = diffSum.toFloat() / (luma.size / 2).coerceAtLeast(1)
            (avgDiff / 36f).coerceIn(0f, 1f)
        } else {
            0.22f
        }

        return FrameSampleMetrics(
            timestampMs = timestampMs,
            sharpnessNorm = sharpnessNorm,
            rawMotionNorm = rawMotionNorm,
            exposureNorm = exposureNorm,
            framingSalienceNorm = framingNorm
        ) to luma
    }
}
