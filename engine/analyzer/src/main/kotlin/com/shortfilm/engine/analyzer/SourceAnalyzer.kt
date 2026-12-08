package com.shortfilm.engine.analyzer

import android.media.MediaMetadataRetriever
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotType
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
    internal data class CacheKey(
        val filePath: String,
        val fileLastModified: Long,
        val fileSizeBytes: Long,
        val targetDurationMs: Long,
        val weights: ScoringWeights,
        val shotType: ShotType,
        val movement: CameraMovement,
        val framingGuide: FramingGuide,
        val algoVersion: Int = ANALYZER_ALGO_VERSION
    )

    private val cache = ConcurrentHashMap<CacheKey, SelectedWindowResult>()

    internal fun buildCacheKey(
        file: File,
        targetDurationMs: Long,
        weights: ScoringWeights,
        shotType: ShotType,
        expectedMovement: CameraMovement,
        framingGuide: FramingGuide
    ): CacheKey = CacheKey(
        filePath = file.absolutePath,
        fileLastModified = file.lastModified(),
        fileSizeBytes = file.length(),
        targetDurationMs = targetDurationMs,
        weights = weights,
        shotType = shotType,
        movement = expectedMovement,
        framingGuide = framingGuide,
        algoVersion = ANALYZER_ALGO_VERSION
    )

    suspend fun analyzeBestSubClip(
        videoFilePath: String,
        sourceDurationMsHint: Long,
        targetDurationMs: Long,
        weights: ScoringWeights,
        expectedMovement: CameraMovement,
        framingGuide: FramingGuide,
        shotType: ShotType = ShotType.MEDIUM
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

        val key = buildCacheKey(
            file = file,
            targetDurationMs = targetDurationMs,
            weights = weights,
            shotType = shotType,
            expectedMovement = expectedMovement,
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
                samples += extractSamples(
                    file = file,
                    retriever = retriever,
                    actualDurationMs = actualDurationMs,
                    framingGuide = framingGuide,
                    shotType = shotType
                )
            }
        } catch (_: Exception) {
            // Fallback géré explicitement par OptimalWindowSelector (INSUFFICIENT_DATA si < 3 échantillons)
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

    /**
     * Evaluates overall framing, exposure, sharpness and motion quality across the whole take,
     * even when the source duration is shorter than or equal to [targetDurationMs].
     */
    suspend fun evaluateTakeQuality(
        videoFilePath: String,
        targetDurationMs: Long,
        weights: ScoringWeights,
        expectedMovement: CameraMovement,
        framingGuide: FramingGuide,
        shotType: ShotType = ShotType.MEDIUM
    ): SelectedWindowResult = withContext(defaultDispatcher) {
        val file = File(videoFilePath)
        if (!file.exists()) {
            return@withContext OptimalWindowSelector.selectBestWindow(
                sourceDurationMs = 500L,
                targetDurationMs = targetDurationMs,
                weights = weights,
                expectedMovement = expectedMovement,
                samples = emptyList()
            )
        }

        val retriever = MediaMetadataRetriever()
        val samples = mutableListOf<FrameSampleMetrics>()
        var actualDurationMs = 0L

        try {
            retriever.setDataSource(file.absolutePath)
            actualDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?: 0L

            if (actualDurationMs >= 500L) {
                samples += extractSamples(
                    file = file,
                    retriever = retriever,
                    actualDurationMs = actualDurationMs,
                    framingGuide = framingGuide,
                    shotType = shotType
                )
            }
        } catch (_: Exception) {
            // Fallback géré explicitement par OptimalWindowSelector (INSUFFICIENT_DATA si < 3 échantillons)
        } finally {
            runCatching { retriever.release() }
        }

        OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = actualDurationMs.coerceAtLeast(500L),
            targetDurationMs = targetDurationMs,
            weights = weights,
            expectedMovement = expectedMovement,
            samples = samples
        )
    }

    private fun extractSamples(
        file: File,
        retriever: MediaMetadataRetriever,
        actualDurationMs: Long,
        framingGuide: FramingGuide,
        shotType: ShotType
    ): List<FrameSampleMetrics> {
        val distinctFrames = VideoFrameSampler.sampleDistinctFrames(
            file = file,
            retriever = retriever,
            actualDurationMs = actualDurationMs
        )
        val collected = ArrayList<FrameSampleMetrics>(distinctFrames.size)
        var prevLumaGrid: IntArray? = null
        distinctFrames.forEach { sampled ->
            val subjectBox = sampled.bitmap?.let { bmp ->
                try {
                    MlKitSubjectFramingDetector.detectPrimaryBox(bmp)
                } finally {
                    bmp.recycle()
                }
            }
            collected += buildFrameMetrics(
                luma = sampled.lumaGrid64,
                meanLuma = sampled.meanLuma,
                timestampMs = sampled.actualTimestampMs,
                deltaTimeMs = sampled.deltaTimeMs,
                prevLuma = prevLumaGrid,
                framingGuide = framingGuide,
                shotType = shotType,
                detectedSubjectBox = subjectBox
            )
            prevLumaGrid = sampled.lumaGrid64
        }
        return collected
    }

    private fun buildFrameMetrics(
        luma: IntArray,
        meanLuma: Float,
        timestampMs: Long,
        deltaTimeMs: Long,
        prevLuma: IntArray?,
        framingGuide: FramingGuide,
        shotType: ShotType,
        detectedSubjectBox: com.shortfilm.domain.model.NormalizedBoundingBox?
    ): FrameSampleMetrics {
        val gridSize = FrameMotionAnalyzer.GRID_SIZE

        // Exposition optimale autour de 122
        val exposureNorm = when {
            meanLuma < 35f -> (meanLuma / 35f) * 0.5f
            meanLuma > 235f -> ((255f - meanLuma) / 20f).coerceIn(0.1f, 0.6f)
            else -> (1f - abs(meanLuma - 122f) / 140f).coerceIn(0.3f, 1f)
        }

        // Netteté Laplacienne globale
        var lapSqSum = 0.0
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
            }
        }
        val lapRms = if (count > 0) sqrt(lapSqSum / count).toFloat() else 20f
        val sharpnessNorm = (lapRms / 48f).coerceIn(0f, 1f)

        val framingReport = OfflineFramingEvaluator.evaluate(
            lumaGrid64 = luma,
            framingGuide = framingGuide,
            shotType = shotType,
            detectedSubjectBox = detectedSubjectBox
        )

        val motionMetrics = if (prevLuma != null && prevLuma.size == luma.size) {
            FrameMotionAnalyzer.computeBlockMotionMetrics(prevLuma, luma, deltaTimeMs)
        } else {
            BlockMotionMetrics(normalizedMotionRate = 0.22f, spatialCoherence = 0.75f, opticalFlowMagNorm = 0.22f)
        }

        return FrameSampleMetrics(
            timestampMs = timestampMs,
            sharpnessNorm = sharpnessNorm,
            rawMotionNorm = motionMetrics.normalizedMotionRate,
            exposureNorm = exposureNorm,
            framingSalienceNorm = framingReport.framingScoreNorm,
            deltaTimeMs = deltaTimeMs,
            meanLuma = meanLuma,
            motionCoherence = motionMetrics.spatialCoherence
        )
    }

    companion object {
        const val ANALYZER_ALGO_VERSION = 2
    }
}
