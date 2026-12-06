package com.shortfilm.engine.analyzer

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.engine.timeline.ShotBoundaryVisualProfile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Extracts boundary visual profiles (ML Kit subject box + mean luma) at clip edges
 * to qualify or reject `MATCH_CUT` transitions cleanly without false blind zooms.
 */
@Singleton
class ShotBoundaryExtractor @Inject constructor(
    @Dispatcher(SfDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher
) {

    suspend fun extractBoundaryProfiles(
        videoFilePath: String,
        trimStartMs: Long,
        trimEndMs: Long
    ): Pair<ShotBoundaryVisualProfile, ShotBoundaryVisualProfile>? = withContext(defaultDispatcher) {
        val file = File(videoFilePath)
        if (!file.exists() || file.length() <= 0L) return@withContext null

        val retriever = MediaMetadataRetriever()
        return@withContext try {
            retriever.setDataSource(file.absolutePath)
            val startSampleMs = (trimStartMs + 80L).coerceAtLeast(0L)
            val endSampleMs = (trimEndMs - 80L).coerceAtLeast(startSampleMs)
            val startProfile = extractProfileAt(retriever, startSampleMs) ?: return@withContext null
            val endProfile = extractProfileAt(retriever, endSampleMs) ?: return@withContext null
            startProfile to endProfile
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractProfileAt(
        retriever: MediaMetadataRetriever,
        timestampMs: Long
    ): ShotBoundaryVisualProfile? {
        val bmp: Bitmap = retriever.getScaledFrameAtTime(
            timestampMs * 1_000L,
            MediaMetadataRetriever.OPTION_CLOSEST,
            224,
            224
        ) ?: retriever.getScaledFrameAtTime(
            timestampMs * 1_000L,
            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
            224,
            224
        ) ?: return null

        return try {
            val box = MlKitSubjectFramingDetector.detectPrimaryBox(bmp)
            val meanLuma = computeMeanLuma(bmp)
            val area = box?.let {
                ((it.right - it.left).coerceAtLeast(0f) * (it.bottom - it.top).coerceAtLeast(0f))
                    .coerceIn(0f, 1f)
            }
            ShotBoundaryVisualProfile(
                subjectCenterX = box?.centerX,
                subjectCenterY = box?.centerY,
                subjectAreaFraction = area,
                meanLuma = meanLuma
            )
        } finally {
            bmp.recycle()
        }
    }

    private fun computeMeanLuma(bitmap: Bitmap): Float {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        if (pixels.isEmpty()) return 128f
        var sum = 0.0
        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            sum += 0.2126 * r + 0.7152 * g + 0.0722 * b
        }
        return (sum / pixels.size).toFloat()
    }
}
