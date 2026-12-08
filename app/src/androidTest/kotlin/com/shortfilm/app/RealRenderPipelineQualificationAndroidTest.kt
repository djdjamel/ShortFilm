package com.shortfilm.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.DebugTraceUtil
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.engine.effects.GlTransitionRenderer
import com.shortfilm.engine.effects.TransitionRenderer
import com.shortfilm.engine.effects.TransitionRequest
import com.shortfilm.engine.effects.TransitionResult
import com.shortfilm.engine.renderer.FilmRenderEngine
import com.shortfilm.engine.renderer.Media3CompositionFactory
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
import com.shortfilm.engine.timeline.TimelineTitleOverlay
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class RealRenderPipelineQualificationAndroidTest {

    private lateinit var appContext: Context
    private lateinit var workDir: File
    private lateinit var outputFramesDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        workDir = File(appContext.cacheDir, "qual_render_work").apply {
            deleteRecursively()
            mkdirs()
        }
        outputFramesDir = (appContext.getExternalFilesDir("qualification_frames")
            ?: File(appContext.filesDir, "qualification_frames")).apply {
            mkdirs()
        }
    }

    @Test
    fun transitionFallbackReconcilesRealTransformerMp4Duration() = runBlocking {
        val clipA = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "src_fallback_a.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_000L,
            primaryColor = Color.rgb(185, 65, 25),
            secondaryColor = Color.rgb(245, 165, 45),
            label = "FALLBACK_A",
            toneHz = 220.0
        )
        val clipB = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "src_fallback_b.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_000L,
            primaryColor = Color.rgb(20, 95, 175),
            secondaryColor = Color.rgb(65, 200, 235),
            label = "FALLBACK_B",
            toneHz = 330.0
        )

        val initialTimeline = FilmTimeline(
            projectId = "qual_fallback_project",
            title = "Transition Fallback Qualification",
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9,
            outputWidth = 1280,
            outputHeight = 720,
            colorGrading = ColorGradingProfile.NATURAL_LANDSCAPE,
            keepOriginalAudio = true,
            showOpeningTitle = false,
            musicAssetPath = "",
            musicTitle = "",
            clips = listOf(
                TimelineClip(
                    projectShotId = "shot_a",
                    shotOrderIndex = 0,
                    shotTitle = "Clip A",
                    sceneTitle = "Qualification",
                    takeId = "take_a",
                    takeNumber = 1,
                    localVideoPath = clipA.absolutePath,
                    sourceDurationMs = 3_000L,
                    trimStartMs = 0L,
                    trimEndMs = 3_000L,
                    timelineStartMs = 0L,
                    timelineEndMs = 3_000L,
                    isManualTrim = false,
                    transitionOut = TransitionType.CROSS_DISSOLVE,
                    requestedTransitionOut = TransitionType.CROSS_DISSOLVE,
                    overlapOutMs = 450L,
                    audioFadeOutMs = 450L
                ),
                TimelineClip(
                    projectShotId = "shot_b",
                    shotOrderIndex = 1,
                    shotTitle = "Clip B",
                    sceneTitle = "Qualification",
                    takeId = "take_b",
                    takeNumber = 1,
                    localVideoPath = clipB.absolutePath,
                    sourceDurationMs = 3_000L,
                    trimStartMs = 0L,
                    trimEndMs = 3_000L,
                    timelineStartMs = 2_550L,
                    timelineEndMs = 5_550L,
                    isManualTrim = false,
                    transitionIn = TransitionType.CROSS_DISSOLVE,
                    overlapInMs = 450L,
                    audioFadeInMs = 450L
                )
            ),
            openingTitle = null,
            totalDurationMs = 5_550L
        )

        val transitionsDir = File(workDir, "transitions_fallback")
        val simulatedFailingRenderer = object : TransitionRenderer {
            override suspend fun renderTransition(request: TransitionRequest): TransitionResult {
                request.outputFile.parentFile?.mkdirs()
                request.outputFile.writeBytes(byteArrayOf(0x00, 0x01, 0x02))
                return TransitionResult.FallbackToCut("Simulated GL bridge failure for qualification")
            }
        }

        val (effectiveTimeline, bridges) = FilmRenderEngine.renderBridgesAndReconcileTimeline(
            timeline = initialTimeline,
            transitionsDir = transitionsDir,
            transitionRenderer = simulatedFailingRenderer
        )

        assertThat(bridges).isEmpty()
        assertThat(transitionsDir.listFiles()?.toList().orEmpty()).isEmpty()
        assertThat(effectiveTimeline.clips[0].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(effectiveTimeline.clips[0].overlapOutMs).isEqualTo(0L)
        assertThat(effectiveTimeline.clips[0].audioFadeOutMs).isEqualTo(0L)
        assertThat(effectiveTimeline.clips[1].transitionIn).isEqualTo(TransitionType.CUT)
        assertThat(effectiveTimeline.clips[1].overlapInMs).isEqualTo(0L)
        assertThat(effectiveTimeline.clips[1].audioFadeInMs).isEqualTo(0L)
        assertThat(effectiveTimeline.clips[1].timelineStartMs).isEqualTo(3_000L)
        assertThat(effectiveTimeline.totalDurationMs).isEqualTo(6_000L)

        val exportedMp4 = File(workDir, "exported_fallback_reconciled.mp4")
        val composition = Media3CompositionFactory.buildComposition(
            context = appContext,
            timeline = effectiveTimeline,
            preRenderedTransitions = bridges
        )
        runTransformerExport(composition, exportedMp4)

        val stats = inspectMp4(exportedMp4)
        Log.i(TAG, "[QUALIFICATION_RENDER] fallback_reconciled: expected=${effectiveTimeline.totalDurationMs}ms actualMetadata=${stats.metadataDurationMs}ms ptsSpan=${stats.ptsSpanMs}ms frames=${stats.videoFrameCount} size=${stats.width}x${stats.height}")

        assertThat(exportedMp4.exists()).isTrue()
        assertThat(exportedMp4.length()).isGreaterThan(10_000L)
        assertThat(stats.hasVideoTrack).isTrue()
        assertThat(stats.hasAudioTrack).isTrue()
        assertThat(stats.width).isEqualTo(1280)
        assertThat(stats.height).isEqualTo(720)
        // Tolérance max 1 frame à 30 fps (34 ms) entre timeline réconciliée et MP4 réel
        val deltaMs = abs(stats.metadataDurationMs - effectiveTimeline.totalDurationMs)
        assertThat(deltaMs).isAtMost(35L)

        saveReportLine(
            "fallback_reconciled|expectedMs=${effectiveTimeline.totalDurationMs}|actualMs=${stats.metadataDurationMs}|deltaMs=$deltaMs|frames=${stats.videoFrameCount}|res=${stats.width}x${stats.height}"
        )
    }

    @Test
    fun realReferenceRenderWithGlTransitionsLutSlowMoAndMusicExports16x9And9x16() = runBlocking {
        val clip0 = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "ref_clip0_warm_30fps.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 2_600L,
            primaryColor = Color.rgb(190, 55, 30),
            secondaryColor = Color.rgb(245, 175, 50),
            label = "CLIP0_WARM",
            toneHz = 220.0
        )
        val clip1 = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "ref_clip1_emerald_30fps.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 2_600L,
            primaryColor = Color.rgb(20, 130, 85),
            secondaryColor = Color.rgb(235, 200, 60),
            label = "CLIP1_EMERALD",
            toneHz = 277.18
        )
        val clip2SlowMo = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "ref_clip2_slowmo_60fps.mp4"),
            width = 1280,
            height = 720,
            fps = 60,
            durationMs = 1_600L,
            primaryColor = Color.rgb(20, 75, 195),
            secondaryColor = Color.rgb(55, 220, 235),
            label = "CLIP2_SLOWMO60",
            toneHz = 329.63
        )
        val clip3 = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "ref_clip3_finale_30fps.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 2_400L,
            primaryColor = Color.rgb(135, 25, 125),
            secondaryColor = Color.rgb(235, 115, 195),
            label = "CLIP3_FINALE",
            toneHz = 392.0
        )

        val realGl = GlTransitionRenderer()
        val mixedRenderer = object : TransitionRenderer {
            override suspend fun renderTransition(request: TransitionRequest): TransitionResult {
                // Scène 2->3 force un fallback CUT au milieu d'un rendu contenant de vraies transitions GL
                return if (request.outgoingVideoPath.contains("slowmo")) {
                    TransitionResult.FallbackToCut("Simulated fallback seam #2 in mixed pipeline")
                } else {
                    realGl.renderTransition(request)
                }
            }
        }

        val results = mutableListOf<String>()
        val profiles = listOf(
            Triple("cinematic_16_9", RenderProfile.CINEMATIC, AspectRatio.HORIZONTAL_16_9),
            Triple("social_9_16", RenderProfile.SOCIAL, AspectRatio.VERTICAL_9_16)
        )

        for ((tag, profile, aspect) in profiles) {
            val outW = if (aspect == AspectRatio.HORIZONTAL_16_9) 1920 else 1080
            val outH = if (aspect == AspectRatio.HORIZONTAL_16_9) 1080 else 1920
            val timeline = FilmTimeline(
                projectId = "qual_ref_$tag",
                title = "Reference $tag",
                renderProfile = profile,
                aspectRatio = aspect,
                outputWidth = outW,
                outputHeight = outH,
                colorGrading = ColorGradingProfile.WARM_CINEMA,
                keepOriginalAudio = true,
                showOpeningTitle = true,
                musicAssetPath = "audio/travel_ambient_01.m4a",
                musicTitle = "Travel Ambient",
                clips = listOf(
                    TimelineClip(
                        projectShotId = "s0",
                        shotOrderIndex = 0,
                        shotTitle = "Ouverture",
                        sceneTitle = "Acte 1",
                        takeId = "t0",
                        takeNumber = 1,
                        localVideoPath = clip0.absolutePath,
                        sourceDurationMs = 2_600L,
                        trimStartMs = 0L,
                        trimEndMs = 2_600L,
                        timelineStartMs = 0L,
                        timelineEndMs = 2_600L,
                        isManualTrim = false,
                        fadeInDurationMs = 450L,
                        transitionOut = TransitionType.CROSS_DISSOLVE,
                        requestedTransitionOut = TransitionType.CROSS_DISSOLVE,
                        overlapOutMs = 420L,
                        audioFadeInMs = 450L,
                        audioFadeOutMs = 420L
                    ),
                    TimelineClip(
                        projectShotId = "s1",
                        shotOrderIndex = 1,
                        shotTitle = "Mouvement",
                        sceneTitle = "Acte 1",
                        takeId = "t1",
                        takeNumber = 1,
                        localVideoPath = clip1.absolutePath,
                        sourceDurationMs = 2_600L,
                        trimStartMs = 0L,
                        trimEndMs = 2_600L,
                        timelineStartMs = 2_180L,
                        timelineEndMs = 4_780L,
                        isManualTrim = false,
                        transitionIn = TransitionType.CROSS_DISSOLVE,
                        transitionOut = TransitionType.WHIP_PAN,
                        requestedTransitionOut = TransitionType.WHIP_PAN,
                        overlapInMs = 420L,
                        overlapOutMs = 280L,
                        whipPanAxisX = 1.0f,
                        whipPanAxisY = 0f,
                        audioFadeInMs = 420L,
                        audioFadeOutMs = 280L
                    ),
                    TimelineClip(
                        projectShotId = "s2",
                        shotOrderIndex = 2,
                        shotTitle = "Slow Motion 60->30",
                        sceneTitle = "Acte 2",
                        takeId = "t2",
                        takeNumber = 1,
                        localVideoPath = clip2SlowMo.absolutePath,
                        sourceDurationMs = 1_600L,
                        trimStartMs = 0L,
                        trimEndMs = 1_600L,
                        timelineStartMs = 4_500L,
                        timelineEndMs = 7_700L,
                        isManualTrim = false,
                        speedProfile = SpeedProfile.SLOW_MO,
                        transitionIn = TransitionType.WHIP_PAN,
                        transitionOut = TransitionType.CROSS_DISSOLVE,
                        requestedTransitionOut = TransitionType.CROSS_DISSOLVE,
                        overlapInMs = 280L,
                        overlapOutMs = 420L,
                        audioFadeInMs = 280L,
                        audioFadeOutMs = 420L
                    ),
                    TimelineClip(
                        projectShotId = "s3",
                        shotOrderIndex = 3,
                        shotTitle = "Final",
                        sceneTitle = "Acte 2",
                        takeId = "t3",
                        takeNumber = 1,
                        localVideoPath = clip3.absolutePath,
                        sourceDurationMs = 2_400L,
                        trimStartMs = 0L,
                        trimEndMs = 2_400L,
                        timelineStartMs = 7_280L,
                        timelineEndMs = 9_680L,
                        isManualTrim = false,
                        transitionIn = TransitionType.CROSS_DISSOLVE,
                        fadeOutDurationMs = 600L,
                        overlapInMs = 420L,
                        audioFadeInMs = 420L,
                        audioFadeOutMs = 600L
                    )
                ),
                openingTitle = TimelineTitleOverlay(
                    title = "SHORT FILM",
                    subtitle = "QUALIFICATION REELLE",
                    startMs = 150L,
                    endMs = 1_800L
                ),
                totalDurationMs = 9_680L
            )

            val transitionsDir = File(workDir, "transitions_$tag")
            val (effectiveTimeline, bridges) = FilmRenderEngine.renderBridgesAndReconcileTimeline(
                timeline = timeline,
                transitionsDir = transitionsDir,
                transitionRenderer = mixedRenderer
            )

            // Transition 0 (CROSS_DISSOLVE) & 1 (WHIP_PAN) rendues en GL ; transition 2 (fallback) -> CUT
            assertThat(bridges.keys).containsExactly(0, 1)
            assertThat(effectiveTimeline.clips[0].transitionOut).isEqualTo(TransitionType.CROSS_DISSOLVE)
            assertThat(effectiveTimeline.clips[1].transitionOut).isEqualTo(TransitionType.WHIP_PAN)
            assertThat(effectiveTimeline.clips[2].transitionOut).isEqualTo(TransitionType.CUT)
            assertThat(effectiveTimeline.clips[2].overlapOutMs).isEqualTo(0L)
            assertThat(effectiveTimeline.clips[3].transitionIn).isEqualTo(TransitionType.CUT)
            assertThat(effectiveTimeline.clips[3].overlapInMs).isEqualTo(0L)
            assertThat(effectiveTimeline.totalDurationMs).isEqualTo(10_100L)

            val outMp4 = File(workDir, "ref_$tag.mp4")
            val composition = Media3CompositionFactory.buildComposition(
                context = appContext,
                timeline = effectiveTimeline,
                preRenderedTransitions = bridges
            )
            runTransformerExport(composition, outMp4)

            val stats = inspectMp4(outMp4)
            assertThat(outMp4.exists()).isTrue()
            assertThat(outMp4.length()).isGreaterThan(100_000L)
            assertThat(stats.hasVideoTrack).isTrue()
            assertThat(stats.hasAudioTrack).isTrue()
            assertThat(stats.displayWidth).isEqualTo(outW)
            assertThat(stats.displayHeight).isEqualTo(outH)
            assertThat(stats.videoFrameCount).isAtLeast(200)

            val deltaMs = abs(stats.metadataDurationMs - effectiveTimeline.totalDurationMs)
            assertThat(deltaMs).isAtMost(120L)

            // Extraction PNG de vérification visuelle (LUT + Dissolve + WhipPan + SlowMo)
            val lumaClip0 = captureAndMeasureFrame(
                outMp4,
                timeMs = 1_100L,
                pngFile = File(outputFramesDir, "${tag}_clip0_lut_title.png")
            )
            val lumaDissolve = captureAndMeasureFrame(
                outMp4,
                timeMs = 2_390L,
                pngFile = File(outputFramesDir, "${tag}_dissolve_mid.png")
            )
            val lumaWhip = captureAndMeasureFrame(
                outMp4,
                timeMs = 4_640L,
                pngFile = File(outputFramesDir, "${tag}_whippan_mid.png")
            )
            val lumaSlowMo = captureAndMeasureFrame(
                outMp4,
                timeMs = 6_200L,
                pngFile = File(outputFramesDir, "${tag}_slowmo.png")
            )
            assertThat(lumaClip0).isGreaterThan(20.0)
            assertThat(lumaDissolve).isGreaterThan(20.0)
            assertThat(lumaWhip).isGreaterThan(20.0)
            assertThat(lumaSlowMo).isGreaterThan(20.0)

            val line = "$tag|expectedMs=${effectiveTimeline.totalDurationMs}|actualMs=${stats.metadataDurationMs}|deltaMs=$deltaMs|frames=${stats.videoFrameCount}|coded=${stats.width}x${stats.height}@rot${stats.rotation}|display=${stats.displayWidth}x${stats.displayHeight}|luma=${"%.1f".format(lumaClip0)}/${"%.1f".format(lumaDissolve)}/${"%.1f".format(lumaWhip)}/${"%.1f".format(lumaSlowMo)}"
            Log.i(TAG, "[QUALIFICATION_RENDER] $line")
            results += line
        }
        saveReportLine(results.joinToString("\n"))
    }

    private fun runTransformerExport(composition: Composition, outputFile: File) {
        if (outputFile.exists()) outputFile.delete()
        DebugTraceUtil.enableTracing = true
        DebugTraceUtil.reset()
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        var traceSummary: String? = null
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val transformer = Transformer.Builder(appContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(
                    object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            latch.countDown()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            traceSummary = runCatching { DebugTraceUtil.generateTraceSummary() }
                                .getOrElse { "trace_err:${it.message}" }
                            Log.e(TAG, "[QUALIFICATION_RENDER_TRACE]\n$traceSummary")
                            runCatching {
                                File(outputFramesDir, "transformer_debug_trace.txt")
                                    .writeText(traceSummary.orEmpty())
                            }
                            failure = exportException
                            latch.countDown()
                        }
                    }
                )
                .build()
            transformer.start(composition, outputFile.absolutePath)
        }
        val finished = latch.await(150, TimeUnit.SECONDS)
        check(finished) { "Media3 Transformer timeout (>150s) for ${outputFile.name}" }
        failure?.let {
            throw AssertionError(
                "Transformer failed for ${outputFile.name}\nTrace:\n${traceSummary.orEmpty()}",
                it
            )
        }
    }

    private data class Mp4InspectionStats(
        val metadataDurationMs: Long,
        val ptsSpanMs: Long,
        val width: Int,
        val height: Int,
        val rotation: Int,
        val videoFrameCount: Int,
        val hasVideoTrack: Boolean,
        val hasAudioTrack: Boolean
    ) {
        val displayWidth: Int get() = if (rotation == 90 || rotation == 270) height else width
        val displayHeight: Int get() = if (rotation == 90 || rotation == 270) width else height
    }

    private fun inspectMp4(file: File): Mp4InspectionStats {
        val retriever = MediaMetadataRetriever()
        var metaDurationMs = 0L
        var width = 0
        var height = 0
        var rotation = 0
        try {
            retriever.setDataSource(file.absolutePath)
            metaDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        var hasVideo = false
        var hasAudio = false
        var videoTrack = -1
        var frameCount = 0
        var firstPts = -1L
        var lastPts = -1L
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && videoTrack == -1) {
                    hasVideo = true
                    videoTrack = i
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }
            if (videoTrack >= 0) {
                extractor.selectTrack(videoTrack)
                while (true) {
                    val sampleTime = extractor.sampleTime
                    if (sampleTime < 0L) break
                    if (firstPts < 0L) firstPts = sampleTime
                    lastPts = sampleTime
                    frameCount++
                    if (!extractor.advance()) break
                }
            }
        } finally {
            runCatching { extractor.release() }
        }
        val ptsSpanMs = if (firstPts >= 0L && lastPts >= firstPts) (lastPts - firstPts) / 1_000L else 0L
        return Mp4InspectionStats(
            metadataDurationMs = metaDurationMs,
            ptsSpanMs = ptsSpanMs,
            width = width,
            height = height,
            rotation = rotation,
            videoFrameCount = frameCount,
            hasVideoTrack = hasVideo,
            hasAudioTrack = hasAudio
        )
    }

    private fun captureAndMeasureFrame(mp4File: File, timeMs: Long, pngFile: File): Double {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(mp4File.absolutePath)
            val bmp = retriever.getFrameAtTime(timeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw AssertionError("Null frame extracted at ${timeMs}ms from ${mp4File.name}")
            FileOutputStream(pngFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 90, fos)
            }
            var sumLuma = 0.0
            var samples = 0
            val stepX = (bmp.width / 16).coerceAtLeast(1)
            val stepY = (bmp.height / 16).coerceAtLeast(1)
            for (y in 0 until bmp.height step stepY) {
                for (x in 0 until bmp.width step stepX) {
                    val px = bmp.getPixel(x, y)
                    val luma = 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
                    sumLuma += luma
                    samples++
                }
            }
            bmp.recycle()
            if (samples > 0) sumLuma / samples else 0.0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveReportLine(text: String) {
        val report = File(outputFramesDir, "render_qualification_report.txt")
        report.appendText(text + "\n")
    }

    companion object {
        private const val TAG = "ShortFilmQualRender"
    }
}
