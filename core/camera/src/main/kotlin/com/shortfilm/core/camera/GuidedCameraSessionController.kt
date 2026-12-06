package com.shortfilm.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal data class BoundCameraSpec(
    val useFrontCamera: Boolean,
    val prefer4K: Boolean,
    val enableVideoStabilization: Boolean
)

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
    private val bindMutex = Mutex()

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var previewUseCase: Preview? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageAnalysisUseCase: ImageAnalysis? = null
    private var activeRecording: Recording? = null

    private var activeBoundSpec: BoundCameraSpec? = null
    private var lastRequestedSpec: BoundCameraSpec? = null
    private var activeLifecycleOwner: LifecycleOwner? = null
    private var lastPreviewView: PreviewView? = null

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

    fun canSwitchLens(): Boolean =
        _recordingState.value !is RecordingSessionState.RecordingActive &&
            _recordingState.value !is RecordingSessionState.Saving

    /**
     * Demande un basculement avant/arrière via le flux d'état unique.
     * Refusé tant qu'un enregistrement ou une sauvegarde est en cours.
     */
    fun requestLensSwitch(): Boolean {
        if (!canSwitchLens()) return false
        _isUsingFrontCamera.value = !_isUsingFrontCamera.value
        return true
    }

    suspend fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        prefer4K: Boolean = false,
        enableVideoStabilization: Boolean = true,
        useFrontCamera: Boolean = _isUsingFrontCamera.value
    ) = bindMutex.withLock {
        if (!canSwitchLens()) return@withLock

        val provider = cameraProvider ?: DeviceCapabilityManager.awaitCameraProvider(context).also {
            cameraProvider = it
        }
        val spec = BoundCameraSpec(
            useFrontCamera = useFrontCamera,
            prefer4K = prefer4K,
            enableVideoStabilization = enableVideoStabilization
        )
        val prevSpec = activeBoundSpec
        val prevOwner = activeLifecycleOwner

        lastRequestedSpec = spec
        lastPreviewView = previewView
        activeLifecycleOwner = lifecycleOwner

        _isUsingFrontCamera.value = useFrontCamera
        assistanceTracker.isFrontCamera = useFrontCamera
        assistanceTracker.displayRotation = previewView.display?.rotation ?: Surface.ROTATION_0

        if (prevSpec == spec &&
            prevOwner === lifecycleOwner &&
            activeCamera != null &&
            previewUseCase != null &&
            videoCapture != null &&
            imageAnalysisUseCase != null
        ) {
            assistanceTracker.setPaused(false)
            return@withLock
        }

        val selector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        if (prevSpec != null &&
            prevOwner === lifecycleOwner &&
            prevSpec.useFrontCamera == useFrontCamera &&
            previewUseCase != null &&
            imageAnalysisUseCase != null
        ) {
            val replacementVideo = buildVideoCapture(useFrontCamera, prefer4K, enableVideoStabilization)
            val selectiveOk = runCatching {
                videoCapture?.let { provider.unbind(it) }
                val cam = provider.bindToLifecycle(lifecycleOwner, selector, replacementVideo)
                videoCapture = replacementVideo
                activeCamera = cam
                activeBoundSpec = spec
                _currentZoomRatio.value = cam.cameraInfo.zoomState.value?.zoomRatio ?: _currentZoomRatio.value
                assistanceTracker.setPaused(false)
            }.isSuccess
            if (selectiveOk) return@withLock
        }

        unbindOwnedUseCases(provider)

        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }
        val videoCaptureUseCase = buildVideoCapture(useFrontCamera, prefer4K, enableVideoStabilization)
        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(analysisExecutor, assistanceTracker) }

        val camera = try {
            provider.bindToLifecycle(
                lifecycleOwner,
                selector,
                preview,
                videoCaptureUseCase,
                imageAnalysis
            )
        } catch (_: Exception) {
            provider.unbindAll()
            provider.bindToLifecycle(
                lifecycleOwner,
                selector,
                preview,
                videoCaptureUseCase,
                imageAnalysis
            )
        }

        previewUseCase = preview
        videoCapture = videoCaptureUseCase
        imageAnalysisUseCase = imageAnalysis
        activeCamera = camera
        activeBoundSpec = spec
        _currentZoomRatio.value = camera.cameraInfo.zoomState.value?.zoomRatio ?: 1.0f
        assistanceTracker.setPaused(false)
    }

    private fun buildVideoCapture(
        useFrontCamera: Boolean,
        prefer4K: Boolean,
        enableVideoStabilization: Boolean
    ): VideoCapture<Recorder> {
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

        return VideoCapture.Builder(recorder)
            .setVideoStabilizationEnabled(enableVideoStabilization)
            .build()
    }

    private fun unbindOwnedUseCases(provider: ProcessCameraProvider) {
        val owned = listOfNotNull<UseCase>(previewUseCase, videoCapture, imageAnalysisUseCase)
        if (owned.isNotEmpty()) {
            runCatching { provider.unbind(*owned.toTypedArray()) }
        }
        previewUseCase = null
        videoCapture = null
        imageAnalysisUseCase = null
        activeCamera = null
        activeBoundSpec = null
    }

    fun onLifecyclePause() {
        if (activeRecording != null) {
            stopRecording()
        }
        assistanceTracker.setPaused(true)
    }

    fun onLifecycleStop() {
        if (activeRecording != null) {
            stopRecording()
        }
        assistanceTracker.setPaused(true)
        cameraProvider?.let(::unbindOwnedUseCases)
    }

    suspend fun onLifecycleResume(lifecycleOwner: LifecycleOwner) {
        assistanceTracker.setPaused(false)
        val spec = lastRequestedSpec
        val pv = lastPreviewView
        if (activeBoundSpec == null && spec != null && pv != null) {
            bindToLifecycle(
                lifecycleOwner = lifecycleOwner,
                previewView = pv,
                prefer4K = spec.prefer4K,
                enableVideoStabilization = spec.enableVideoStabilization,
                useFrontCamera = spec.useFrontCamera
            )
        }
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
        cameraProvider?.let(::unbindOwnedUseCases)
        lastPreviewView = null
        activeLifecycleOwner = null
        analysisExecutor.shutdown()
    }
}
