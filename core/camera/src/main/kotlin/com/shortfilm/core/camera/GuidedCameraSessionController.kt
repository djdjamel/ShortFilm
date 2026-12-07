package com.shortfilm.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.util.Range
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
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
    val prefer60Fps: Boolean = false,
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

    private val bindingCoordinator = CameraBindingCoordinator<BoundCameraSpec, Camera, UseCase>()

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeRecording: Recording? = null

    private var lastRequestedSpec: BoundCameraSpec? = null
    private var activeLifecycleOwner: LifecycleOwner? = null
    private var lastPreviewView: PreviewView? = null

    internal val activeBoundSpecSnapshot: BoundCameraSpec?
        get() = bindingCoordinator.activeBoundSpec
    internal val activeCameraSnapshot: Camera?
        get() = bindingCoordinator.activeCamera
    internal val previewUseCaseSnapshot: UseCase?
        get() = bindingCoordinator.previewUseCase
    internal val videoCaptureSnapshot: UseCase?
        get() = bindingCoordinator.videoCaptureUseCase
    internal val imageAnalysisUseCaseSnapshot: UseCase?
        get() = bindingCoordinator.imageAnalysisUseCase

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
        prefer60Fps: Boolean = false,
        enableVideoStabilization: Boolean = true,
        useFrontCamera: Boolean = _isUsingFrontCamera.value
    ) = bindMutex.withLock {
        if (!canSwitchLens()) return@withLock

        val provider = cameraProvider ?: DeviceCapabilityManager.awaitCameraProvider(context).also {
            cameraProvider = it
        }
        val effectivePrefer60 = prefer60Fps && !useFrontCamera
        val spec = BoundCameraSpec(
            useFrontCamera = useFrontCamera,
            prefer4K = prefer4K,
            prefer60Fps = effectivePrefer60,
            enableVideoStabilization = enableVideoStabilization
        )
        val prevSpec = bindingCoordinator.activeBoundSpec
        val prevOwner = activeLifecycleOwner

        lastRequestedSpec = spec
        lastPreviewView = previewView
        activeLifecycleOwner = lifecycleOwner

        _isUsingFrontCamera.value = useFrontCamera
        assistanceTracker.isFrontCamera = useFrontCamera
        assistanceTracker.displayRotation = previewView.display?.rotation ?: Surface.ROTATION_0

        if (prevOwner === lifecycleOwner && bindingCoordinator.isBoundTo(spec)) {
            assistanceTracker.setPaused(false)
            return@withLock
        }

        val selector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        val binder = object : CameraBinderPort<Camera, UseCase> {
            override fun unbind(useCases: List<UseCase>) {
                if (useCases.isNotEmpty()) {
                    provider.unbind(*useCases.toTypedArray())
                }
            }

            override fun bind(useCases: List<UseCase>): Camera =
                provider.bindToLifecycle(lifecycleOwner, selector, *useCases.toTypedArray())
        }

        if (prevSpec != null &&
            prevOwner === lifecycleOwner &&
            prevSpec.useFrontCamera == useFrontCamera &&
            bindingCoordinator.previewUseCase != null &&
            bindingCoordinator.imageAnalysisUseCase != null
        ) {
            val replacementVideo = buildVideoCapture(useFrontCamera, prefer4K, effectivePrefer60, enableVideoStabilization)
            val selectiveCam = bindingCoordinator.trySelectiveVideoRebind(
                binder = binder,
                targetSpec = spec,
                replacementVideo = replacementVideo
            )
            if (selectiveCam != null) {
                _currentZoomRatio.value = selectiveCam.cameraInfo.zoomState.value?.zoomRatio ?: _currentZoomRatio.value
                assistanceTracker.setPaused(false)
                return@withLock
            }
        }

        val safeFallbackSpec = BoundCameraSpec(
            useFrontCamera = useFrontCamera,
            prefer4K = false,
            prefer60Fps = false,
            enableVideoStabilization = false
        )

        val boundCamera = try {
            bindingCoordinator.bindWithTargetedRecovery(
                binder = binder,
                primarySpec = spec,
                primaryBundleBuilder = {
                    CoordinatorBundle(
                        preview = buildPreview(previewView),
                        videoCapture = buildVideoCapture(useFrontCamera, prefer4K, effectivePrefer60, enableVideoStabilization),
                        imageAnalysis = buildImageAnalysis()
                    )
                },
                fallbackSpec = safeFallbackSpec,
                fallbackBundleBuilder = {
                    CoordinatorBundle(
                        preview = buildPreview(previewView),
                        videoCapture = buildVideoCapture(
                            useFrontCamera = useFrontCamera,
                            prefer4K = false,
                            prefer60Fps = false,
                            enableVideoStabilization = false
                        ),
                        imageAnalysis = buildImageAnalysis()
                    )
                }
            )
        } catch (t: Throwable) {
            _currentZoomRatio.value = 1.0f
            assistanceTracker.setPaused(true)
            throw t
        }

        _currentZoomRatio.value = boundCamera.cameraInfo.zoomState.value?.zoomRatio ?: 1.0f
        assistanceTracker.setPaused(false)
    }

    private val aspect16x9Selector: ResolutionSelector = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
        .build()

    private fun buildPreview(previewView: PreviewView): Preview =
        Preview.Builder()
            .setResolutionSelector(aspect16x9Selector)
            .build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

    private fun buildImageAnalysis(): ImageAnalysis =
        ImageAnalysis.Builder()
            .setResolutionSelector(aspect16x9Selector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(analysisExecutor, assistanceTracker) }

    private fun buildVideoCapture(
        useFrontCamera: Boolean,
        prefer4K: Boolean,
        prefer60Fps: Boolean,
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

        val targetFps = if (prefer60Fps && !useFrontCamera) Range(60, 60) else Range(30, 30)
        return VideoCapture.Builder(recorder)
            .setTargetFrameRate(targetFps)
            .setVideoStabilizationEnabled(enableVideoStabilization)
            .build()
    }

    private fun unbindOwnedUseCases(provider: ProcessCameraProvider) {
        val binder = object : CameraBinderPort<Camera, UseCase> {
            override fun unbind(useCases: List<UseCase>) {
                if (useCases.isNotEmpty()) {
                    provider.unbind(*useCases.toTypedArray())
                }
            }

            override fun bind(useCases: List<UseCase>): Camera {
                error("unbindOwnedUseCases ne doit jamais appeler bind()")
            }
        }
        bindingCoordinator.unbindOwned(binder)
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
        if (bindingCoordinator.activeBoundSpec == null && spec != null && pv != null) {
            bindToLifecycle(
                lifecycleOwner = lifecycleOwner,
                previewView = pv,
                prefer4K = spec.prefer4K,
                prefer60Fps = spec.prefer60Fps,
                enableVideoStabilization = spec.enableVideoStabilization,
                useFrontCamera = spec.useFrontCamera
            )
        }
    }

    fun setZoomRatio(ratio: Float) {
        val cam = bindingCoordinator.activeCamera ?: return
        val zs = cam.cameraInfo.zoomState.value
        val clamped = if (zs != null) ratio.coerceIn(zs.minZoomRatio, zs.maxZoomRatio) else ratio
        cam.cameraControl.setZoomRatio(clamped)
        _currentZoomRatio.value = clamped
    }

    fun tapToFocus(previewView: PreviewView, x: Float, y: Float) {
        val cam = bindingCoordinator.activeCamera ?: return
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
        @Suppress("UNCHECKED_CAST")
        val capture = bindingCoordinator.videoCaptureUseCase as? VideoCapture<Recorder> ?: run {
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
                        runCatching {
                            if (outputFile.exists()) outputFile.delete()
                        }
                        val msg = "Erreur d'enregistrement (${event.error})"
                        _recordingState.value = RecordingSessionState.Error(msg)
                        onError(msg)
                    } else if (!outputFile.isFile || outputFile.length() <= 0L) {
                        runCatching {
                            if (outputFile.exists()) outputFile.delete()
                        }
                        val msg = "Enregistrement incomplet ou fichier vide"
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
