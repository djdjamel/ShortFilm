package com.shortfilm.core.camera

import android.graphics.Rect
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.shortfilm.domain.model.NormalizedBoundingBox
import com.shortfilm.domain.model.ShotType
import java.util.concurrent.atomic.AtomicBoolean

data class DetectedSubject(
    val normalizedBox: NormalizedBoundingBox,
    val kindFr: String
)

/**
 * Détecteur de sujet embarqué Niveau 3 (ML Kit local Face + Object Detection)
 * sans accès réseau, optimisé pour une cadence 5 fps en aperçu CameraX.
 */
class Level3SubjectDetector {

    private val faceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.14f)
            .build()
        FaceDetection.getClient(options)
    }

    private val objectDetector by lazy {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .build()
        ObjectDetection.getClient(options)
    }

    @OptIn(ExperimentalGetImage::class)
    fun analyzeImageProxy(
        image: ImageProxy,
        lease: ImageProxyLease,
        shotType: ShotType,
        isFrontCamera: Boolean,
        onComplete: (DetectedSubject?) -> Unit
    ) {
        val finished = AtomicBoolean(false)
        fun finish(result: DetectedSubject?) {
            if (finished.compareAndSet(false, true)) {
                lease.release()
                onComplete(result)
            }
        }

        val mediaImage = image.image
        if (mediaImage == null) {
            finish(null)
            return
        }

        try {
            val rotationDegrees = image.imageInfo.rotationDegrees
            val uprightWidth = if (rotationDegrees == 90 || rotationDegrees == 270) image.height else image.width
            val uprightHeight = if (rotationDegrees == 90 || rotationDegrees == 270) image.width else image.height
            val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)

            faceDetector.process(inputImage)
                .addOnCompleteListener { task ->
                    if (task.isCanceled) {
                        finish(null)
                        return@addOnCompleteListener
                    }
                    if (task.isSuccessful) {
                        val faces = task.result
                        val primaryFace = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                        if (primaryFace != null && (shotType == ShotType.CLOSE_UP || shotType == ShotType.MEDIUM || faces.size == 1)) {
                            val norm = normalizeRect(primaryFace.boundingBox, uprightWidth, uprightHeight, isFrontCamera)
                            finish(norm?.let { DetectedSubject(it, "Visage") })
                            return@addOnCompleteListener
                        }
                    }
                    runObjectDetection(inputImage, uprightWidth, uprightHeight, isFrontCamera, ::finish)
                }
        } catch (_: Exception) {
            finish(null)
        }
    }

    private fun runObjectDetection(
        inputImage: InputImage,
        uprightWidth: Int,
        uprightHeight: Int,
        isFrontCamera: Boolean,
        finish: (DetectedSubject?) -> Unit
    ) {
        try {
            objectDetector.process(inputImage)
                .addOnCompleteListener { task ->
                    if (task.isCanceled || !task.isSuccessful) {
                        finish(null)
                        return@addOnCompleteListener
                    }
                    val primaryObj = task.result.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                    val norm = primaryObj?.let {
                        normalizeRect(it.boundingBox, uprightWidth, uprightHeight, isFrontCamera)
                    }
                    finish(norm?.let { DetectedSubject(it, "Sujet") })
                }
        } catch (_: Exception) {
            finish(null)
        }
    }

    fun close() {
        runCatching { faceDetector.close() }
        runCatching { objectDetector.close() }
    }

    companion object {
        fun normalizeRect(
            rect: Rect,
            frameWidth: Int,
            frameHeight: Int,
            mirrorHorizontally: Boolean = false
        ): NormalizedBoundingBox? {
            if (frameWidth <= 0 || frameHeight <= 0) return null
            val rawLeft = (rect.left.toFloat() / frameWidth.toFloat()).coerceIn(0f, 1f)
            val rawTop = (rect.top.toFloat() / frameHeight.toFloat()).coerceIn(0f, 1f)
            val rawRight = (rect.right.toFloat() / frameWidth.toFloat()).coerceIn(0f, 1f)
            val rawBottom = (rect.bottom.toFloat() / frameHeight.toFloat()).coerceIn(0f, 1f)

            val (left, right) = if (mirrorHorizontally) {
                (1f - rawRight) to (1f - rawLeft)
            } else {
                rawLeft to rawRight
            }
            if (right - left <= 0.02f || rawBottom - rawTop <= 0.02f) return null
            return NormalizedBoundingBox(
                left = left,
                top = rawTop,
                right = right,
                bottom = rawBottom
            )
        }
    }
}
