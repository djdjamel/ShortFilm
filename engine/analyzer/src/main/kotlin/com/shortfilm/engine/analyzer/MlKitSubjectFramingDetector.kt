package com.shortfilm.engine.analyzer

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.NormalizedBoundingBox
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

/**
 * Analyseur ML Kit embarqué (Face + Object Detection) appliqué aux frames échantillonnées
 * de [SourceAnalyzer] pour mesurer l'alignement réel du sujet sur le guide de cadrage.
 */
internal object MlKitSubjectFramingDetector {

    private val faceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.14f)
            .build()
        FaceDetection.getClient(options)
    }

    private val objectDetector by lazy {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .build()
        ObjectDetection.getClient(options)
    }

    private val THIRDS_POINTS = listOf(
        1f / 3f to 1f / 3f,
        2f / 3f to 1f / 3f,
        1f / 3f to 2f / 3f,
        2f / 3f to 2f / 3f
    )

    fun detectPrimaryBox(bitmap: Bitmap): NormalizedBoundingBox? = runCatching {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val input = InputImage.fromBitmap(bitmap, 0)

        val primaryRect = runCatching {
            val faces = Tasks.await(faceDetector.process(input), 180, TimeUnit.MILLISECONDS)
            faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }?.boundingBox
        }.getOrNull() ?: runCatching {
            val objects = Tasks.await(objectDetector.process(input), 180, TimeUnit.MILLISECONDS)
            objects.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }?.boundingBox
        }.getOrNull() ?: return@runCatching null

        NormalizedBoundingBox(
            left = (primaryRect.left.toFloat() / w).coerceIn(0f, 1f),
            top = (primaryRect.top.toFloat() / h).coerceIn(0f, 1f),
            right = (primaryRect.right.toFloat() / w).coerceIn(0f, 1f),
            bottom = (primaryRect.bottom.toFloat() / h).coerceIn(0f, 1f)
        )
    }.getOrNull()

    fun detectFramingAlignmentNorm(
        bitmap: Bitmap,
        framingGuide: FramingGuide
    ): Float? = detectPrimaryBox(bitmap)?.let { box ->
        scoreBoxAlignment(box, framingGuide)
    }

    fun scoreBoxAlignment(
        box: NormalizedBoundingBox,
        framingGuide: FramingGuide
    ): Float {
        val cx = box.centerX
        val cy = box.centerY
        return when (framingGuide) {
            FramingGuide.CENTER_SUBJECT,
            FramingGuide.CLOSE_DETAIL -> {
                val dist = hypot(cx - 0.5f, cy - 0.5f)
                (1f - dist * 1.6f).coerceIn(0.25f, 1f)
            }
            FramingGuide.RULE_OF_THIRDS,
            FramingGuide.LEADING_LINES -> {
                val minDist = THIRDS_POINTS.minOf { (px, py) -> hypot(cx - px, cy - py) }
                (1f - minDist * 1.55f).coerceIn(0.25f, 1f)
            }
            FramingGuide.HORIZON_LEVEL -> {
                val verticalBalanced = if (cy in 0.26f..0.76f) 0.92f else 0.55f
                val horizontalBalanced = (1f - kotlin.math.abs(cx - 0.5f) * 0.9f).coerceIn(0.4f, 1f)
                (verticalBalanced * 0.6f + horizontalBalanced * 0.4f).coerceIn(0.3f, 1f)
            }
        }
    }
}
