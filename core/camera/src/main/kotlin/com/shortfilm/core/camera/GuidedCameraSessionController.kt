package com.shortfilm.core.camera

import android.annotation.SuppressLint
import android.content.Context
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.LiveAssistanceTelemetry
import com.shortfilm.domain.model.ShotRecommendation
import com.shortfilm.domain.model.ShotType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

sealed interface RecordingSessionState {
    data object Idle : RecordingSessionState
    data class RecordingActive(val elapsedMs: Long) : RecordingSessionState
    data object Saving : RecordingSessionState
    data class Error(val message: String) : RecordingSessionState
}

class GuidedCameraSessionController(
    private val context: Context
) {
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val assistanceTracker = Level2AssistanceTracker(context.applicationContext)

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    private val _recordingState = MutableStateFlow<RecordingSessionState>(RecordingSessionState.Idle)
    val recordingState: StateFlow<RecordingSessionState> = _recordingState.asStateFlow()

    private val _currentZoomRatio = MutableStateFlow(1.0f)
    val currentZoomRatio: StateFlow<Float> = _currentZoomRatio.asStateFlow()

    private val _isUsingFrontCamera = MutableStateFlow(false)
    val isUsingFrontCamera: StateFlow<Boolean> = _isUsingFrontCamera.asStateFlow()

    val telemetry: StateFlow<LiveAssistanceTelemetry> = assistanceTracker.telemetry

    fun setExpectedMovement(movement: CameraMovement) {
        assistanceTracker.expectedMovement = movement
    }

    fun setShotGuidance(
        movement: CameraMovement,
        framingGuide: FramingGuide,
        shotType: ShotType
    ) {
        assistanceTracker.expectedMovement = movement
        assistanceTracker.expectedFraming = framingGuide
        assistanceTracker.expectedShotType = shotType
    }

    suspend fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        prefer4K: Boolean = false,
        enableVideoStabilization: Boolean = true,
        useFrontCamera: Boolean = _isUsingFrontCamera.value
    ) {
        val provider = cameraProvider ?: DeviceCapabilityManager.awaitCameraProvider(context).also {
            cameraProvider = it
        }

        val selector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        _isUsingFrontCamera.value = useFrontCamera
        assistanceTracker.isFrontCamera = useFrontCamera

        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }

        val desiredQualities = if (prefer4K && !useFrontCamera) {
            listOf(Quality.UHD, Quality.FHD, Quality.HD)
        } else {
            listOf(Quality.FHD, Quality.HD)
        }

        val qualitySelector = QualitySelector.fromOrderedList(
            desiredQualities,
            FallbackStrategy.higherQualityOrLowerThan(Quality.FHD)
        )

        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .build()

        val videoCaptureUseCase = VideoCapture.Builder(recorder)
            .setVideoStabilizationEnabled(enableVideoStabilization)
            .build()
        videoCapture = videoCaptureUseCase

        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(analysisExecutor, assistanceTracker) }

        provider.unbindAll()
        val camera = provider.bindToLifecycle(
            lifecycleOwner,
            selector,
            preview,
            videoCaptureUseCase,
            imageAnalysis
        )
        activeCamera = camera
        _currentZoomRatio.value = camera.cameraInfo.zoomState.value?.zoomRatio ?: 1.0f
        assistanceTracker.startSensors()
    }

    fun setZoomRatio(ratio: Float) {
        val cam = activeCamera ?: return
        val zs = cam.cameraInfo.zoomState.value
        val clamped = if (zs != null) ratio.coerceIn(zs.minZoomRatio, zs.maxZoomRatio) else ratio
        cam.cameraControl.setZoomRatio(clamped)
        _currentZoomRatio.value = clamped
    }

    fun tapToFocus(previewView: PreviewView, x: Float, y: Float) {
        val cam = activeCamera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        outputFile: File,
        withAudio: Boolean,
        onCompleted: (File, Float, ShotRecommendation) -> Unit,
        onError: (String) -> Unit
    ) {
        val capture = videoCapture ?: run {
            onError("Caméra non initialisée")
            return
        }
        if (activeRecording != null) return

        outputFile.parentFile?.mkdirs()
        assistanceTracker.resetRecordingQualityAccumulator()

        val outputOptions = FileOutputOptions.Builder(outputFile).build()
        var pending = capture.output.prepareRecording(context, outputOptions)
        if (withAudio) {
            pending = pending.withAudioEnabled()
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    _recordingState.value = RecordingSessionState.RecordingActive(0L)
                }
                is VideoRecordEvent.Status -> {
                    val elapsedMs = event.recordingStats.recordedDurationNanos / 1_000_000L
                    _recordingState.value = RecordingSessionState.RecordingActive(elapsedMs)
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (event.hasError()) {
                        val msg = "Erreur d'enregistrement (${event.error})"
                        _recordingState.value = RecordingSessionState.Error(msg)
                        onError(msg)
                    } else {
                        _recordingState.value = RecordingSessionState.Idle
                        val summary = assistanceTracker.consumeRecordingSummary()
                        onCompleted(outputFile, summary.averageScore, summary.recommendation)
                    }
                }
            }
        }
    }

    fun stopRecording() {
        val rec = activeRecording ?: return
        _recordingState.value = RecordingSessionState.Saving
        rec.stop()
    }

    fun release() {
        runCatching { activeRecording?.stop() }
        activeRecording = null
        assistanceTracker.release()
        runCatching { cameraProvider?.unbindAll() }
        analysisExecutor.shutdown()
    }
}
