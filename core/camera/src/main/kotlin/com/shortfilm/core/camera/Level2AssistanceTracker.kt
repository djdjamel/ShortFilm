package com.shortfilm.core.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.LiveAssistanceTelemetry
import com.shortfilm.domain.model.ShotRecommendation
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.SubjectDetectionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

data class RecordingQualitySummary(
    val averageScore: Float,
    val recommendation: ShotRecommendation,
    val confidence: AnalysisConfidence = AnalysisConfidence.HIGH
)

/**
 * Capteur d'assistance Niveaux 2 & 3 : fusionne les données inertielles (gyroscope remappé
 * dans le repère d'affichage et lissé selon `dt`), l'analyse luminance/netteté sur le plan Y
 * et la détection sujet ML Kit sécurisée par bail [ImageProxyLease] et disjoncteur.
 */
class Level2AssistanceTracker(
    context: Context
) : SensorEventListener, ImageAnalysis.Analyzer {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val linearAccelSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gravitySensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val subjectDetector = Level3SubjectDetector()
    private val circuitBreaker = MlKitCircuitBreaker()

    @Volatile
    var expectedMovement: CameraMovement = CameraMovement.STATIC

    @Volatile
    var expectedFraming: FramingGuide = FramingGuide.RULE_OF_THIRDS

    @Volatile
    var expectedShotType: ShotType = ShotType.MEDIUM

    @Volatile
    var isFrontCamera: Boolean = false

    @Volatile
    var displayRotation: Int = SensorAxisRemapper.ROTATION_0

    @Volatile
    private var isPaused: Boolean = false

    private var lastGyroTimestampNs: Long = 0L
    private var lastAccelTimestampNs: Long = 0L
    private var lastGravityTimestampNs: Long = 0L
    private var recordingStartedAtMs: Long = 0L

    private var smoothedAngularDegPerSec = 0f
    private var smoothedYawRadPerSec = 0f
    private var smoothedPitchRadPerSec = 0f
    private var smoothedLinearAccel = 0f
    private var lastHorizonTiltDeg: Float? = null
    private var lastLuma = 120f
    private var lastLaplacianVar = 42f
    private var lastSubject: DetectedSubject? = null
    private var lastSubjectSeenMs = 0L
    private var lastSubjectDetectionStatus: SubjectDetectionStatus = SubjectDetectionStatus.NOT_EXECUTED
    private var lastSubjectStatusAtMs = 0L
    private var lastFrameAnalyzedMs = 0L

    private val recordedTelemetrySamples = mutableListOf<LiveAssistanceTelemetry>()

    private val _telemetry = MutableStateFlow(LiveAssistanceTelemetry())
    val telemetry: StateFlow<LiveAssistanceTelemetry> = _telemetry.asStateFlow()

    fun startSensors() {
        gyroSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        linearAccelSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        gravitySensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stopSensors() {
        sensorManager?.unregisterListener(this)
        lastGyroTimestampNs = 0L
        lastAccelTimestampNs = 0L
        lastGravityTimestampNs = 0L
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (paused) {
            stopSensors()
        } else {
            startSensors()
        }
    }

    fun release() {
        isPaused = true
        stopSensors()
        circuitBreaker.requestClose {
            subjectDetector.close()
        }
    }

    fun resetRecordingQualityAccumulator() {
        synchronized(this) {
            recordedTelemetrySamples.clear()
            recordingStartedAtMs = System.currentTimeMillis()
        }
    }

    fun consumeRecordingSummary(): RecordingQualitySummary = synchronized(this) {
        val elapsedMs = if (recordingStartedAtMs > 0L) {
            (System.currentTimeMillis() - recordingStartedAtMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val avg = if (recordedTelemetrySamples.isEmpty()) {
            _telemetry.value.liveQualityScore
        } else {
            recordedTelemetrySamples.map { it.liveQualityScore }.average().toFloat()
        }
        val hasGyro = gyroSensor != null
        val expectSubject = SubjectFramingEvaluator.shouldExpectSubject(expectedShotType, expectedFraming)
        val confidence = SubjectFramingEvaluator.evaluateTakeConfidence(
            samples = recordedTelemetrySamples,
            expectedMovement = expectedMovement,
            recordedDurationMs = elapsedMs,
            hasGyroscope = hasGyro,
            expectSubject = expectSubject
        )
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = recordedTelemetrySamples,
            expectedMovement = expectedMovement,
            expectSubject = expectSubject,
            recordedDurationMs = elapsedMs,
            hasGyroscope = hasGyro
        )
        RecordingQualitySummary(averageScore = avg, recommendation = rec, confidence = confidence)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (isPaused) return
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                val dtSec = if (lastGyroTimestampNs > 0L && event.timestamp > lastGyroTimestampNs) {
                    ((event.timestamp - lastGyroTimestampNs) * 1e-9f).coerceIn(0.001f, 0.2f)
                } else {
                    0.06f
                }
                lastGyroTimestampNs = event.timestamp

                val remapped = SensorAxisRemapper.remapGyroscopeToDisplay(
                    wx = event.values[0],
                    wy = event.values[1],
                    wz = event.values[2],
                    displayRotation = displayRotation,
                    isFrontCamera = isFrontCamera
                )
                smoothedAngularDegPerSec = SensorAxisRemapper.smooth(
                    smoothedAngularDegPerSec,
                    remapped.magnitudeDegPerSec,
                    dtSec
                )
                smoothedPitchRadPerSec = SensorAxisRemapper.smooth(
                    smoothedPitchRadPerSec,
                    remapped.pitchRadPerSec,
                    dtSec
                )
                smoothedYawRadPerSec = SensorAxisRemapper.smooth(
                    smoothedYawRadPerSec,
                    remapped.yawRadPerSec,
                    dtSec
                )
                publishEvaluation()
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val dtSec = if (lastAccelTimestampNs > 0L && event.timestamp > lastAccelTimestampNs) {
                    ((event.timestamp - lastAccelTimestampNs) * 1e-9f).coerceIn(0.001f, 0.2f)
                } else {
                    0.06f
                }
                lastAccelTimestampNs = event.timestamp

                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]
                val mag = sqrt(ax * ax + ay * ay + az * az)
                smoothedLinearAccel = SensorAxisRemapper.smooth(smoothedLinearAccel, mag, dtSec)
            }
            Sensor.TYPE_GRAVITY,
            Sensor.TYPE_ACCELEROMETER -> {
                val dtSec = if (lastGravityTimestampNs > 0L && event.timestamp > lastGravityTimestampNs) {
                    ((event.timestamp - lastGravityTimestampNs) * 1e-9f).coerceIn(0.001f, 0.2f)
                } else {
                    0.06f
                }
                lastGravityTimestampNs = event.timestamp
                val tiltDeg = SensorAxisRemapper.computeHorizonTiltDegreesOrNull(
                    gx = event.values[0],
                    gy = event.values[1],
                    gz = event.values[2],
                    displayRotation = displayRotation
                )
                lastHorizonTiltDeg = if (tiltDeg == null) {
                    null
                } else {
                    val prev = lastHorizonTiltDeg ?: tiltDeg
                    SensorAxisRemapper.smooth(prev, tiltDeg, dtSec, tauSec = 0.14f)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun analyze(image: ImageProxy) {
        val lease = ImageProxyLease { image.close() }
        try {
            val now = System.currentTimeMillis()
            if (isPaused || now - lastFrameAnalyzedMs < 200L) {
                return
            }
            lastFrameAnalyzedMs = now

            val plane = image.planes.firstOrNull()
            if (plane != null) {
                val buffer = plane.buffer
                val rowStride = plane.rowStride
                val pixelStride = plane.pixelStride
                val width = image.width
                val height = image.height

                // Analyse d'une fenêtre centrale 48x48 échantillonnée pour minimiser le coût CPU (<0.5 ms)
                val startX = (width * 0.25f).toInt().coerceAtLeast(2)
                val endX = (width * 0.75f).toInt().coerceAtMost(width - 3)
                val startY = (height * 0.25f).toInt().coerceAtLeast(2)
                val endY = (height * 0.75f).toInt().coerceAtMost(height - 3)
                val stepX = ((endX - startX) / 24).coerceAtLeast(2)
                val stepY = ((endY - startY) / 24).coerceAtLeast(2)

                var lumaSum = 0L
                var lapSum = 0.0
                var count = 0

                fun yAt(x: Int, y: Int): Int {
                    val idx = y * rowStride + x * pixelStride
                    return if (idx in 0 until buffer.limit()) {
                        buffer.get(idx).toInt() and 0xFF
                    } else {
                        128
                    }
                }

                var y = startY
                while (y < endY) {
                    var x = startX
                    while (x < endX) {
                        val center = yAt(x, y)
                        val left = yAt(x - 1, y)
                        val right = yAt(x + 1, y)
                        val up = yAt(x, y - 1)
                        val down = yAt(x, y + 1)
                        val lap = abs(4 * center - left - right - up - down)
                        lumaSum += center
                        lapSum += (lap * lap).toDouble()
                        count++
                        x += stepX
                    }
                    y += stepY
                }

                if (count > 0) {
                    lastLuma = lumaSum.toFloat() / count
                    lastLaplacianVar = sqrt(lapSum / count).toFloat()
                    publishEvaluation(recordSample = true)
                }
            }

            if (!isPaused) {
                when {
                    circuitBreaker.isDegraded -> {
                        lastSubjectDetectionStatus = SubjectDetectionStatus.DETECTOR_UNAVAILABLE
                        lastSubjectStatusAtMs = System.currentTimeMillis()
                    }
                    circuitBreaker.tryAcquire() -> {
                        if (lease.retain()) {
                            subjectDetector.analyzeImageProxy(
                                image = image,
                                lease = lease,
                                shotType = expectedShotType,
                                isFrontCamera = isFrontCamera
                            ) { outcome ->
                                val completedAtMs = System.currentTimeMillis()
                                lastSubjectStatusAtMs = completedAtMs
                                when (outcome) {
                                    is SubjectDetectionOutcome.SubjectFound -> {
                                        lastSubject = outcome.subject
                                        lastSubjectSeenMs = completedAtMs
                                        lastSubjectDetectionStatus = SubjectDetectionStatus.SUBJECT_FOUND
                                    }
                                    SubjectDetectionOutcome.NoSubjectDetected -> {
                                        if (completedAtMs - lastSubjectSeenMs > 900L) {
                                            lastSubject = null
                                        }
                                        lastSubjectDetectionStatus = SubjectDetectionStatus.NO_SUBJECT_DETECTED
                                    }
                                    SubjectDetectionOutcome.DetectorUnavailable -> {
                                        if (completedAtMs - lastSubjectSeenMs > 900L) {
                                            lastSubject = null
                                        }
                                        lastSubjectDetectionStatus = SubjectDetectionStatus.DETECTOR_UNAVAILABLE
                                    }
                                    is SubjectDetectionOutcome.ErrorOrInterrupted -> {
                                        if (completedAtMs - lastSubjectSeenMs > 900L) {
                                            lastSubject = null
                                        }
                                        lastSubjectDetectionStatus = SubjectDetectionStatus.DETECTOR_ERROR_OR_INTERRUPTED
                                    }
                                }
                                circuitBreaker.onTaskCompleted()
                                if (!isPaused) {
                                    publishEvaluation(recordSample = false)
                                }
                            }
                        } else {
                            circuitBreaker.onTaskCompleted()
                            if (System.currentTimeMillis() - lastSubjectStatusAtMs > 1_200L) {
                                lastSubjectDetectionStatus = SubjectDetectionStatus.NOT_EXECUTED
                            }
                        }
                    }
                    else -> {
                        if (System.currentTimeMillis() - lastSubjectStatusAtMs > 1_200L) {
                            lastSubjectDetectionStatus = SubjectDetectionStatus.NOT_EXECUTED
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore transient frame buffer issues; lease.release() in finally guarantees closing
        } finally {
            lease.release()
        }
    }

    private fun publishEvaluation(recordSample: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        val activeSubject = if (nowMs - lastSubjectSeenMs <= 1_200L) {
            lastSubject
        } else {
            null
        }
        val effectiveStatus = when {
            activeSubject != null -> SubjectDetectionStatus.SUBJECT_FOUND
            circuitBreaker.isDegraded -> SubjectDetectionStatus.DETECTOR_UNAVAILABLE
            nowMs - lastSubjectStatusAtMs > 1_200L -> SubjectDetectionStatus.NOT_EXECUTED
            lastSubjectDetectionStatus == SubjectDetectionStatus.SUBJECT_FOUND -> SubjectDetectionStatus.NOT_EXECUTED
            else -> lastSubjectDetectionStatus
        }
        val evaluated = AssistanceEvaluator.evaluate(
            expectedMovement = expectedMovement,
            angularSpeedDegPerSec = smoothedAngularDegPerSec,
            linearAccelerationMps2 = smoothedLinearAccel,
            meanLuminance = lastLuma,
            laplacianVariance = lastLaplacianVar,
            expectedFraming = expectedFraming,
            subjectBox = activeSubject?.normalizedBox,
            subjectKindFr = activeSubject?.kindFr,
            yawRateRadPerSec = smoothedYawRadPerSec,
            pitchRateRadPerSec = smoothedPitchRadPerSec,
            shotType = expectedShotType,
            horizonTiltDeg = lastHorizonTiltDeg,
            hasGyroscope = gyroSensor != null,
            subjectDetectionStatus = effectiveStatus
        )
        _telemetry.value = evaluated
        if (recordSample) {
            synchronized(this) {
                recordedTelemetrySamples += evaluated
                if (recordedTelemetrySamples.size > 600) {
                    recordedTelemetrySamples.removeAt(0)
                }
            }
        }
    }
}
