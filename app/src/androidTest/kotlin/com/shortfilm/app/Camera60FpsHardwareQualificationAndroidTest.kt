package com.shortfilm.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.util.Range
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SessionConfig
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.camera.CameraFrameRateQualificationAnalyzer
import com.shortfilm.core.camera.DeviceCapabilityManager
import com.shortfilm.core.camera.FrameRateQualificationVerdict
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
@PhysicalDeviceQualification(
    device = "Xiaomi 13 Ultra (2304FPN6DG)",
    reason = "Tests live multi-camera CameraX SessionConfig capability detection and real MP4 timing"
)
class Camera60FpsHardwareQualificationAndroidTest {

    private lateinit var appContext: Context
    private lateinit var outputDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        outputDir = (appContext.getExternalFilesDir("qualification_frames")
            ?: File(appContext.filesDir, "qualification_frames")).apply {
            mkdirs()
        }
    }

    private class HeadlessLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle
            get() = registry
    }

    private data class CaptureScenario(
        val label: String,
        val quality: Quality,
        val requestedFps: Int,
        val minExpectedShortEdge: Int,
        val includeImageAnalysis: Boolean = true,
        val recordDurationMs: Long = 5_000L
    )

    @Test
    @PhysicalDeviceQualification
    fun captureAndVerify1080pAnd4KAt30And60FpsWithStrictPtsThresholds() {
        val capabilities = runBlocking {
            DeviceCapabilityManager(appContext).queryCapabilities(forceRefresh = true)
        }
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val initialThermal = runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        val capsLine = "CAPS|model=${capabilities.deviceModel}|tier=${capabilities.tier}|supports4K=${capabilities.supports4K}|supports1080p=${capabilities.supports1080p}|supports60Fps=${capabilities.supports60Fps}|supports1080p60=${capabilities.supports1080p60Fps}|supports4K60=${capabilities.supports4K60Fps}|stab=${capabilities.supportsVideoStabilization}|initialThermal=$initialThermal"
        Log.i(TAG, "[QUALIFICATION_FPS] $capsLine")

        val reportLines = mutableListOf(capsLine)
        val (rawRangeLines, uhd3UseCasesSupported) = queryRawSessionFrameRates()
        reportLines += rawRangeLines

        val scenarios = mutableListOf(
            CaptureScenario("1080p_30fps", Quality.FHD, 30, 1000, includeImageAnalysis = true)
        )
        if (capabilities.supports1080p60Fps) {
            scenarios += CaptureScenario("1080p_60fps", Quality.FHD, 60, 1000, includeImageAnalysis = true)
        } else {
            reportLines += "CAPTURE|1080p_60fps|verdict=SKIPPED_UNSUPPORTED_BY_SESSION_CONFIG"
        }
        if (capabilities.supports4K) {
            scenarios += CaptureScenario(
                label = "4K_30fps",
                quality = Quality.UHD,
                requestedFps = 30,
                minExpectedShortEdge = 2000,
                includeImageAnalysis = uhd3UseCasesSupported
            )
        } else {
            reportLines += "CAPTURE|4K_30fps|verdict=SKIPPED_4K_NOT_SUPPORTED"
        }
        if (capabilities.supports4K60Fps) {
            scenarios += CaptureScenario(
                label = "4K_60fps",
                quality = Quality.UHD,
                requestedFps = 60,
                minExpectedShortEdge = 2000,
                includeImageAnalysis = uhd3UseCasesSupported
            )
        } else {
            reportLines += "CAPTURE|4K_60fps|verdict=SKIPPED_UNSUPPORTED_BY_SESSION_CONFIG"
        }

        val failedScenarios = mutableListOf<String>()
        try {
            for (scenario in scenarios) {
                val mp4File = File(appContext.cacheDir, "qual_cam_${scenario.label}.mp4").apply {
                    if (exists()) delete()
                }
                val recordingResult = recordWithProductionPipeline(
                    quality = scenario.quality,
                    targetFps = scenario.requestedFps,
                    enableStabilization = capabilities.supportsVideoStabilization,
                    outputFile = mp4File,
                    recordDurationMs = scenario.recordDurationMs,
                    includeImageAnalysis = scenario.includeImageAnalysis
                )
                val probe = analyzeRecordedMp4(mp4File)
                val timingMetrics = CameraFrameRateQualificationAnalyzer.evaluate(
                    targetFps = scenario.requestedFps,
                    requestedDurationMs = scenario.recordDurationMs,
                    ptsUsList = probe.ptsUsList,
                    meanLuma = probe.meanLuma,
                    maxThermalStatus = recordingResult.maxThermalStatus
                )
                val pipelineTag = if (scenario.includeImageAnalysis) "3usecases" else "2usecases_no_analysis"
                val line = "CAPTURE|${scenario.label}|pipeline=$pipelineTag|requestedFps=${scenario.requestedFps}|res=${probe.width}x${probe.height}|nominalMetaFps=${probe.nominalFps}|captureRateTag=${probe.captureFpsTag}|durationMs=${probe.durationMs}|ptsSpanMs=${timingMetrics.ptsSpanMs}|actualFrames=${timingMetrics.actualFrames}|effectiveFps=${"%.2f".format(timingMetrics.effectiveFps)}|droppedRatio=${"%.3f".format(timingMetrics.droppedFrameRatio)}|irregularRatio=${"%.3f".format(timingMetrics.irregularIntervalRatio)}|intervalsMs=${"%.1f".format(timingMetrics.minIntervalMs)}/${"%.1f".format(timingMetrics.medianIntervalMs)}/${"%.1f".format(timingMetrics.p95IntervalMs)}/${"%.1f".format(timingMetrics.maxIntervalMs)}|meanLuma=${"%.1f".format(probe.meanLuma)}|maxThermal=${recordingResult.maxThermalStatus}|analyzedPreviewFrames=${recordingResult.analyzedFrames}|verdict=${timingMetrics.verdict}|reason=${timingMetrics.reason}"
                Log.i(TAG, "[QUALIFICATION_FPS] $line")
                reportLines += line

                assertThat(mp4File.exists()).isTrue()
                assertThat(mp4File.length()).isGreaterThan(100_000L)
                assertThat(minOf(probe.width, probe.height)).isAtLeast(scenario.minExpectedShortEdge)
                if (timingMetrics.verdict != FrameRateQualificationVerdict.PASSED) {
                    failedScenarios += "${scenario.label}: ${timingMetrics.verdict} (${timingMetrics.reason})"
                }
            }
            assertThat(failedScenarios).isEmpty()
        } finally {
            File(outputDir, "camera_60fps_report.txt").writeText(reportLines.joinToString("\n") + "\n")
        }
    }

    private fun queryRawSessionFrameRates(): Pair<List<String>, Boolean> {
        val provider = runBlocking { DeviceCapabilityManager.awaitCameraProvider(appContext) }
        val backInfo = provider.availableCameraInfos.firstOrNull { info ->
            runCatching { info.lensFacing == CameraSelector.LENS_FACING_BACK }.getOrDefault(false)
        } ?: return listOf("RAW_RANGES|unavailable") to false
        val aspect16x9Selector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .build()
        val lines = mutableListOf<String>()
        var uhd3UseCasesSupported = false
        val hwRanges = runCatching { backInfo.supportedFrameRateRanges.joinToString { "${it.lower}-${it.upper}" } }
            .getOrElse { "err:${it.message}" }
        val generalLine = "RAW_RANGES|camera_general=[$hwRanges]"
        Log.i(TAG, "[QUALIFICATION_FPS] $generalLine")
        lines += generalLine
        for (q in listOf(Quality.FHD, Quality.UHD)) {
            val r = Recorder.Builder().setQualitySelector(QualitySelector.from(q)).build()
            val vc = VideoCapture.Builder(r).build()
            val pv = Preview.Builder().setResolutionSelector(aspect16x9Selector).build()
            val ia = ImageAnalysis.Builder()
                .setResolutionSelector(aspect16x9Selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            val qName = if (q == Quality.UHD) "UHD_4K" else "FHD_1080p"

            for ((pipeTag, cases) in listOf(
                "3usecases" to listOf<UseCase>(pv, vc, ia),
                "2usecases" to listOf<UseCase>(pv, vc)
            )) {
                val baseCfg = SessionConfig.Builder(cases).build()
                val rangesList = runCatching { backInfo.getSupportedFrameRateRanges(baseCfg) }.getOrNull()
                if (q == Quality.UHD && pipeTag == "3usecases" && !rangesList.isNullOrEmpty()) {
                    uhd3UseCasesSupported = backInfo.isSessionConfigSupported(baseCfg)
                }
                val ranges = rangesList?.joinToString { "${it.lower}-${it.upper}" } ?: "err_or_empty"
                val sup60 = runCatching {
                    val cfg60 = SessionConfig.Builder(cases).setFrameRateRange(Range(60, 60)).build()
                    backInfo.isSessionConfigSupported(cfg60)
                }.getOrElse { false }
                val l = "RAW_RANGES|$qName|$pipeTag|ranges=[$ranges]|isSessionConfig60Supported=$sup60"
                Log.i(TAG, "[QUALIFICATION_FPS] $l")
                lines += l
            }
        }
        return lines to uhd3UseCasesSupported
    }

    private data class PipelineRecordingOutcome(
        val analyzedFrames: Int,
        val maxThermalStatus: Int
    )

    @SuppressLint("MissingPermission")
    private fun recordWithProductionPipeline(
        quality: Quality,
        targetFps: Int,
        enableStabilization: Boolean,
        outputFile: File,
        recordDurationMs: Long,
        includeImageAnalysis: Boolean = true
    ): PipelineRecordingOutcome {
        val mainHandler = Handler(Looper.getMainLooper())
        val mainExecutor = ContextCompat.getMainExecutor(appContext)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val provider = runBlocking { DeviceCapabilityManager.awaitCameraProvider(appContext) }
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

        val lifecycleOwner = HeadlessLifecycleOwner()
        val analysisCounter = AtomicInteger(0)
        val maxThermal = AtomicInteger(runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0))
        val startedLatch = CountDownLatch(1)
        val finalizedLatch = CountDownLatch(1)
        var finalizeError: String? = null
        var surfaceTexture: SurfaceTexture? = null
        var previewSurface: Surface? = null
        var activeUseCases: List<UseCase> = emptyList()

        val thermalMonitorThread = thread(start = true, isDaemon = true) {
            while (finalizedLatch.count > 0) {
                val cur = runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
                maxThermal.updateAndGet { prev -> maxOf(prev, cur) }
                runCatching { Thread.sleep(400L) }
            }
        }

        try {
            mainHandler.post {
                try {
                    lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
                    val st = SurfaceTexture(0).apply { setDefaultBufferSize(1280, 720) }
                    val s = Surface(st)
                    surfaceTexture = st
                    previewSurface = s

                    val aspect16x9Selector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                        .build()
                    val preview = Preview.Builder()
                        .setResolutionSelector(aspect16x9Selector)
                        .build().apply {
                            setSurfaceProvider { request ->
                                request.provideSurface(s, mainExecutor) {
                                    runCatching { s.release() }
                                    runCatching { st.release() }
                                }
                            }
                        }
                    val analysis = if (includeImageAnalysis) {
                        ImageAnalysis.Builder()
                            .setResolutionSelector(aspect16x9Selector)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build().apply {
                                setAnalyzer(analysisExecutor) { img ->
                                    analysisCounter.incrementAndGet()
                                    img.close()
                                }
                            }
                    } else null
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(quality))
                        .build()
                    val videoCapture = VideoCapture.Builder(recorder)
                        .setTargetFrameRate(Range(targetFps, targetFps))
                        .setVideoStabilizationEnabled(enableStabilization)
                        .build()

                    activeUseCases = listOfNotNull<UseCase>(preview, videoCapture, analysis)
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        *activeUseCases.toTypedArray()
                    )

                    val rec = videoCapture.output
                        .prepareRecording(appContext, FileOutputOptions.Builder(outputFile).build())
                        .start(mainExecutor) { event ->
                            when (event) {
                                is VideoRecordEvent.Start -> startedLatch.countDown()
                                is VideoRecordEvent.Finalize -> {
                                    if (event.hasError()) {
                                        finalizeError = "VideoRecordEvent error=${event.error}"
                                    }
                                    finalizedLatch.countDown()
                                }
                            }
                        }

                    mainHandler.postDelayed({
                        runCatching { rec.stop() }
                    }, recordDurationMs + 400L)
                } catch (t: Throwable) {
                    finalizeError = "Bind/Record exception: ${t.javaClass.simpleName}: ${t.message}"
                    startedLatch.countDown()
                    finalizedLatch.countDown()
                }
            }

            check(startedLatch.await(15, TimeUnit.SECONDS)) {
                "Recording did not start within 15s for quality=$quality fps=$targetFps"
            }
            check(finalizedLatch.await(30, TimeUnit.SECONDS)) {
                "Recording did not finalize within 30s for quality=$quality fps=$targetFps"
            }
            finalizeError?.let { throw AssertionError(it) }
            return PipelineRecordingOutcome(
                analyzedFrames = analysisCounter.get(),
                maxThermalStatus = maxThermal.get()
            )
        } finally {
            val cleanupLatch = CountDownLatch(1)
            mainHandler.post {
                runCatching {
                    if (activeUseCases.isNotEmpty()) {
                        provider.unbind(*activeUseCases.toTypedArray())
                    }
                }
                runCatching { lifecycleOwner.registry.currentState = Lifecycle.State.DESTROYED }
                runCatching { previewSurface?.release() }
                runCatching { surfaceTexture?.release() }
                cleanupLatch.countDown()
            }
            cleanupLatch.await(5, TimeUnit.SECONDS)
            runCatching { thermalMonitorThread.join(1_000L) }
            analysisExecutor.shutdown()
        }
    }

    private data class RecordedMp4Stats(
        val width: Int,
        val height: Int,
        val durationMs: Long,
        val nominalFps: String,
        val captureFpsTag: String,
        val ptsUsList: List<Long>,
        val meanLuma: Double
    )

    private fun analyzeRecordedMp4(file: File): RecordedMp4Stats {
        val retriever = MediaMetadataRetriever()
        var width = 0
        var height = 0
        var durationMs = 0L
        var captureTag = "n/a"
        var lumaSum = 0.0
        var lumaSamples = 0
        try {
            retriever.setDataSource(file.absolutePath)
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            captureTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE) ?: "n/a"
            val probeFractions = listOf(0.2, 0.5, 0.8)
            for (f in probeFractions) {
                val tUs = (durationMs * 1_000.0 * f).toLong().coerceAtLeast(0L)
                val bmp = retriever.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) {
                    val stepX = (bmp.width / 16).coerceAtLeast(1)
                    val stepY = (bmp.height / 16).coerceAtLeast(1)
                    for (y in 0 until bmp.height step stepY) {
                        for (x in 0 until bmp.width step stepX) {
                            val px = bmp.getPixel(x, y)
                            lumaSum += 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
                            lumaSamples++
                        }
                    }
                    bmp.recycle()
                }
            }
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        var nominalFps = "n/a"
        val ptsList = mutableListOf<Long>()
        try {
            extractor.setDataSource(file.absolutePath)
            var videoTrack = -1
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrack = i
                    if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        nominalFps = fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toString()
                    }
                    break
                }
            }
            if (videoTrack >= 0) {
                extractor.selectTrack(videoTrack)
                while (true) {
                    val pts = extractor.sampleTime
                    if (pts < 0L) break
                    ptsList += pts
                    if (!extractor.advance()) break
                }
            }
        } finally {
            runCatching { extractor.release() }
        }

        return RecordedMp4Stats(
            width = width,
            height = height,
            durationMs = durationMs,
            nominalFps = nominalFps,
            captureFpsTag = captureTag,
            ptsUsList = ptsList,
            meanLuma = if (lumaSamples > 0) lumaSum / lumaSamples else 0.0
        )
    }

    companion object {
        private const val TAG = "ShortFilmQual60Fps"
    }
}
