package com.shortfilm.app

import android.content.Context
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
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
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.engine.effects.GlTransitionRenderer
import com.shortfilm.engine.renderer.FilmRenderEngine
import com.shortfilm.engine.renderer.Media3CompositionFactory
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class AudioTransitionContinuityAndroidTest {

    private lateinit var appContext: Context
    private lateinit var workDir: File
    private lateinit var outputDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        workDir = File(appContext.cacheDir, "qual_audio_work").apply {
            deleteRecursively()
            mkdirs()
        }
        outputDir = (appContext.getExternalFilesDir("qualification_frames")
            ?: File(appContext.filesDir, "qualification_frames")).apply {
            mkdirs()
        }
    }

    @Test
    fun scenarioA_originalAudioOnlyRemainsContinuousAcrossCrossDissolveBridge() = runBlocking<Unit> {
        val clipA = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "audio_a_440.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_000L,
            primaryColor = Color.rgb(180, 40, 40),
            secondaryColor = Color.rgb(240, 120, 80),
            label = "TONE_440HZ",
            toneHz = 440.0
        )
        val clipB = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "audio_b_660.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_000L,
            primaryColor = Color.rgb(30, 80, 190),
            secondaryColor = Color.rgb(90, 180, 240),
            label = "TONE_660HZ",
            toneHz = 660.0
        )

        val timeline = buildTwoClipCrossDissolveTimeline(
            projectId = "audio_scenario_a",
            clipA = clipA,
            clipB = clipB,
            keepOriginalAudio = true,
            musicAssetPath = ""
        )
        val (effectiveTimeline, bridges) = FilmRenderEngine.renderBridgesAndReconcileTimeline(
            timeline = timeline,
            transitionsDir = File(workDir, "bridges_a"),
            transitionRenderer = GlTransitionRenderer()
        )
        assertThat(bridges).containsKey(0)

        val outMp4 = File(workDir, "exported_audio_a.mp4")
        val comp = Media3CompositionFactory.buildComposition(appContext, effectiveTimeline, bridges)
        runTransformerExport(comp, outMp4)

        val pcm = decodePcm16Mono(outMp4)
        val rmsWindows = computeWindowRms(pcm.samples, pcm.sampleRate, pcm.channelCount, windowMs = 50)
        // Inspect steady+bridge body (skip first 450ms fade-in & last 450ms tail)
        val bodyWindows = rmsWindows.filter { it.startMs in 450L..4_950L }
        val bridgeWindows = rmsWindows.filter { it.startMs in 2_450L..2_950L }
        val minBridgeRms = bridgeWindows.minOf { it.rms }
        val minBodyRms = bodyWindows.minOf { it.rms }
        val ratio440Mid = goertzelNormalizedMagnitude(pcm.samples, pcm.sampleRate, pcm.channelCount, 2_550L, 2_900L, 440.0)
        val ratio660Mid = goertzelNormalizedMagnitude(pcm.samples, pcm.sampleRate, pcm.channelCount, 2_550L, 2_900L, 660.0)

        val line = "SCENARIO_A_ORIGINAL_ONLY|durMs=${pcm.durationMs}|videoDurMs=${readVideoDurationMs(outMp4)}|minBodyRms=${"%.4f".format(minBodyRms)}|minBridgeRms=${"%.4f".format(minBridgeRms)}|peak=${"%.4f".format(pcm.peakNormalized)}|clipped=${pcm.clippedSampleRatio}|goertzel440=${"%.4f".format(ratio440Mid)}|goertzel660=${"%.4f".format(ratio660Mid)}"
        Log.i(TAG, line)
        appendReport(line)

        assertThat(bodyWindows).isNotEmpty()
        assertThat(bridgeWindows).isNotEmpty()
        assertThat(minBodyRms).isGreaterThan(0.025)
        assertThat(minBridgeRms).isGreaterThan(0.025)
        assertThat(ratio440Mid).isGreaterThan(0.015)
        assertThat(ratio660Mid).isGreaterThan(0.015)
        assertThat(pcm.clippedSampleRatio).isLessThan(0.005)
        assertThat(abs(pcm.durationMs - readVideoDurationMs(outMp4))).isAtMost(250L)
    }

    @Test
    fun scenarioB_backgroundMusicOnlyPlaysContinuouslyWithoutGapsOrClipping() = runBlocking<Unit> {
        val clipA = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "music_a.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_500L,
            primaryColor = Color.rgb(40, 120, 70),
            secondaryColor = Color.rgb(120, 210, 140),
            label = "MUSIC_A",
            toneHz = 220.0
        )
        val clipB = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "music_b.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_500L,
            primaryColor = Color.rgb(90, 40, 160),
            secondaryColor = Color.rgb(170, 110, 230),
            label = "MUSIC_B",
            toneHz = 330.0
        )

        val timeline = buildTwoClipCrossDissolveTimeline(
            projectId = "audio_scenario_b",
            clipA = clipA,
            clipB = clipB,
            clipDurationMs = 3_500L,
            keepOriginalAudio = false,
            musicAssetPath = "audio/travel_ambient_01.m4a"
        )
        val (effectiveTimeline, bridges) = FilmRenderEngine.renderBridgesAndReconcileTimeline(
            timeline = timeline,
            transitionsDir = File(workDir, "bridges_b"),
            transitionRenderer = GlTransitionRenderer()
        )
        assertThat(bridges).containsKey(0)

        val outMp4 = File(workDir, "exported_audio_b.mp4")
        val comp = Media3CompositionFactory.buildComposition(appContext, effectiveTimeline, bridges)
        runTransformerExport(comp, outMp4)

        val pcm = decodePcm16Mono(outMp4)
        val rmsWindows = computeWindowRms(pcm.samples, pcm.sampleRate, pcm.channelCount, windowMs = 50)
        // Crosses the video transition bridge (2950..3550ms); normalized -14 LUFS ambient music has natural dynamic troughs around 0.03 RMS
        val activeBody = rmsWindows.filter { it.startMs in 500L..5_600L }
        val transitionWindows = rmsWindows.filter { it.startMs in 2_950L..3_550L }
        val minBodyRms = activeBody.minOf { it.rms }
        val minTransitionRms = transitionWindows.minOf { it.rms }
        val meanBodyRms = activeBody.map { it.rms }.average()

        val line = "SCENARIO_B_MUSIC_ONLY|durMs=${pcm.durationMs}|videoDurMs=${readVideoDurationMs(outMp4)}|minBodyRms=${"%.4f".format(minBodyRms)}|minTransitionRms=${"%.4f".format(minTransitionRms)}|meanBodyRms=${"%.4f".format(meanBodyRms)}|peak=${"%.4f".format(pcm.peakNormalized)}|clipped=${pcm.clippedSampleRatio}"
        Log.i(TAG, line)
        appendReport(line)

        assertThat(activeBody).isNotEmpty()
        assertThat(transitionWindows).isNotEmpty()
        assertThat(minTransitionRms).isGreaterThan(0.02)
        assertThat(meanBodyRms).isGreaterThan(0.05)
        assertThat(minBodyRms).isGreaterThan(0.002)
        assertThat(pcm.clippedSampleRatio).isLessThan(0.005)
        assertThat(abs(pcm.durationMs - readVideoDurationMs(outMp4))).isAtMost(250L)
    }

    @Test
    fun scenarioC_originalAudioPlusBackgroundMusicMixCleanlyWithoutClipping() = runBlocking<Unit> {
        val clipA = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "mix_a.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_000L,
            primaryColor = Color.rgb(180, 90, 20),
            secondaryColor = Color.rgb(245, 190, 70),
            label = "MIX_440",
            toneHz = 440.0
        )
        val clipB = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "mix_b.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 3_000L,
            primaryColor = Color.rgb(20, 120, 180),
            secondaryColor = Color.rgb(80, 210, 240),
            label = "MIX_660",
            toneHz = 660.0
        )

        val timeline = buildTwoClipCrossDissolveTimeline(
            projectId = "audio_scenario_c",
            clipA = clipA,
            clipB = clipB,
            keepOriginalAudio = true,
            musicAssetPath = "audio/travel_ambient_01.m4a"
        )
        val (effectiveTimeline, bridges) = FilmRenderEngine.renderBridgesAndReconcileTimeline(
            timeline = timeline,
            transitionsDir = File(workDir, "bridges_c"),
            transitionRenderer = GlTransitionRenderer()
        )
        assertThat(bridges).containsKey(0)

        val outMp4 = File(workDir, "exported_audio_c.mp4")
        val comp = Media3CompositionFactory.buildComposition(appContext, effectiveTimeline, bridges)
        runTransformerExport(comp, outMp4)

        val pcm = decodePcm16Mono(outMp4)
        val rmsWindows = computeWindowRms(pcm.samples, pcm.sampleRate, pcm.channelCount, windowMs = 50)
        val bodyWindows = rmsWindows.filter { it.startMs in 450L..4_900L }
        val bridgeWindows = rmsWindows.filter { it.startMs in 2_500L..2_950L }
        val ratio440Early = goertzelNormalizedMagnitude(pcm.samples, pcm.sampleRate, pcm.channelCount, 700L, 1_500L, 440.0)
        val ratio660Late = goertzelNormalizedMagnitude(pcm.samples, pcm.sampleRate, pcm.channelCount, 3_600L, 4_400L, 660.0)

        val line = "SCENARIO_C_MIX_BOTH|durMs=${pcm.durationMs}|videoDurMs=${readVideoDurationMs(outMp4)}|minBodyRms=${"%.4f".format(bodyWindows.minOf { it.rms })}|minBridgeRms=${"%.4f".format(bridgeWindows.minOf { it.rms })}|peak=${"%.4f".format(pcm.peakNormalized)}|clipped=${pcm.clippedSampleRatio}|early440=${"%.4f".format(ratio440Early)}|late660=${"%.4f".format(ratio660Late)}"
        Log.i(TAG, line)
        appendReport(line)

        assertThat(bodyWindows.minOf { it.rms }).isGreaterThan(0.025)
        assertThat(bridgeWindows.minOf { it.rms }).isGreaterThan(0.025)
        assertThat(ratio440Early).isGreaterThan(0.02)
        assertThat(ratio660Late).isGreaterThan(0.02)
        assertThat(pcm.clippedSampleRatio).isLessThan(0.005)
        assertThat(abs(pcm.durationMs - readVideoDurationMs(outMp4))).isAtMost(250L)
    }

    private fun buildTwoClipCrossDissolveTimeline(
        projectId: String,
        clipA: File,
        clipB: File,
        clipDurationMs: Long = 3_000L,
        keepOriginalAudio: Boolean,
        musicAssetPath: String
    ): FilmTimeline {
        val overlapMs = 500L
        return FilmTimeline(
            projectId = projectId,
            title = projectId,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9,
            outputWidth = 1280,
            outputHeight = 720,
            colorGrading = ColorGradingProfile.NATURAL_LANDSCAPE,
            keepOriginalAudio = keepOriginalAudio,
            showOpeningTitle = false,
            musicAssetPath = musicAssetPath,
            musicTitle = if (musicAssetPath.isBlank()) "" else "Travel Ambient",
            clips = listOf(
                TimelineClip(
                    projectShotId = "s0",
                    shotOrderIndex = 0,
                    shotTitle = "Clip A",
                    sceneTitle = "Scene",
                    takeId = "t0",
                    takeNumber = 1,
                    localVideoPath = clipA.absolutePath,
                    sourceDurationMs = clipDurationMs,
                    trimStartMs = 0L,
                    trimEndMs = clipDurationMs,
                    timelineStartMs = 0L,
                    timelineEndMs = clipDurationMs,
                    isManualTrim = false,
                    fadeInDurationMs = 350L,
                    transitionOut = TransitionType.CROSS_DISSOLVE,
                    requestedTransitionOut = TransitionType.CROSS_DISSOLVE,
                    overlapOutMs = overlapMs,
                    audioFadeInMs = 350L,
                    audioFadeOutMs = overlapMs
                ),
                TimelineClip(
                    projectShotId = "s1",
                    shotOrderIndex = 1,
                    shotTitle = "Clip B",
                    sceneTitle = "Scene",
                    takeId = "t1",
                    takeNumber = 1,
                    localVideoPath = clipB.absolutePath,
                    sourceDurationMs = clipDurationMs,
                    trimStartMs = 0L,
                    trimEndMs = clipDurationMs,
                    timelineStartMs = clipDurationMs - overlapMs,
                    timelineEndMs = clipDurationMs * 2L - overlapMs,
                    isManualTrim = false,
                    transitionIn = TransitionType.CROSS_DISSOLVE,
                    fadeOutDurationMs = 450L,
                    overlapInMs = overlapMs,
                    audioFadeInMs = overlapMs,
                    audioFadeOutMs = 450L
                )
            ),
            openingTitle = null,
            totalDurationMs = clipDurationMs * 2L - overlapMs
        )
    }

    private fun runTransformerExport(composition: Composition, outputFile: File) {
        if (outputFile.exists()) outputFile.delete()
        val latch = CountDownLatch(1)
        var error: Throwable? = null
        Handler(Looper.getMainLooper()).post {
            val transformer = Transformer.Builder(appContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        latch.countDown()
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        error = exportException
                        latch.countDown()
                    }
                })
                .build()
            transformer.start(composition, outputFile.absolutePath)
        }
        check(latch.await(90, TimeUnit.SECONDS)) { "Transformer timeout for ${outputFile.name}" }
        error?.let { throw AssertionError("Transformer failed for ${outputFile.name}: ${it.message}", it) }
    }

    private data class DecodedPcmAudio(
        val samples: ShortArray,
        val sampleRate: Int,
        val channelCount: Int,
        val durationMs: Long,
        val peakNormalized: Double,
        val clippedSampleRatio: Double
    )

    private data class RmsWindow(
        val startMs: Long,
        val rms: Double
    )

    private fun decodePcm16Mono(mp4File: File): DecodedPcmAudio {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val byteOut = ByteArrayOutputStream()
        var sampleRate = 48_000
        var channelCount = 2
        try {
            extractor.setDataSource(mp4File.absolutePath)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = fmt
                    break
                }
            }
            check(audioTrack >= 0 && format != null) { "No audio track in ${mp4File.name}" }
            extractor.selectTrack(audioTrack)
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val sz = extractor.readSampleData(buf, 0)
                        if (sz < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        if (info.size > 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)!!
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)
                            byteOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
        }

        val rawBytes = byteOut.toByteArray()
        val shortBuf = java.nio.ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val shorts = ShortArray(shortBuf.remaining())
        shortBuf.get(shorts)

        var maxAbs = 0
        var clipped = 0
        for (s in shorts) {
            val a = abs(s.toInt())
            if (a > maxAbs) maxAbs = a
            if (a >= 32_760) clipped++
        }
        val frameCount = shorts.size / channelCount.coerceAtLeast(1)
        val durationMs = (frameCount * 1_000L) / sampleRate.coerceAtLeast(1)
        return DecodedPcmAudio(
            samples = shorts,
            sampleRate = sampleRate,
            channelCount = channelCount,
            durationMs = durationMs,
            peakNormalized = maxAbs / 32_767.0,
            clippedSampleRatio = if (shorts.isNotEmpty()) clipped.toDouble() / shorts.size else 0.0
        )
    }

    private fun computeWindowRms(
        samples: ShortArray,
        sampleRate: Int,
        channelCount: Int,
        windowMs: Int
    ): List<RmsWindow> {
        val framesPerWin = ((sampleRate.toLong() * windowMs) / 1_000L).toInt().coerceAtLeast(1)
        val totalFrames = samples.size / channelCount.coerceAtLeast(1)
        val out = mutableListOf<RmsWindow>()
        var frameStart = 0
        while (frameStart + framesPerWin <= totalFrames) {
            var sumSq = 0.0
            var count = 0
            for (f in frameStart until (frameStart + framesPerWin)) {
                val base = f * channelCount
                var mono = 0.0
                for (c in 0 until channelCount) {
                    mono += samples[base + c] / 32_768.0
                }
                mono /= channelCount.toDouble()
                sumSq += mono * mono
                count++
            }
            val startMs = (frameStart * 1_000L) / sampleRate
            out += RmsWindow(startMs = startMs, rms = sqrt(sumSq / count.coerceAtLeast(1)))
            frameStart += framesPerWin
        }
        return out
    }

    private fun goertzelNormalizedMagnitude(
        samples: ShortArray,
        sampleRate: Int,
        channelCount: Int,
        startMs: Long,
        endMs: Long,
        targetFreqHz: Double
    ): Double {
        val startFrame = ((startMs * sampleRate) / 1_000L).toInt().coerceAtLeast(0)
        val totalFrames = samples.size / channelCount.coerceAtLeast(1)
        val endFrame = ((endMs * sampleRate) / 1_000L).toInt().coerceAtMost(totalFrames)
        val n = endFrame - startFrame
        if (n <= 16) return 0.0

        val omega = 2.0 * PI * targetFreqHz / sampleRate.toDouble()
        val coeff = 2.0 * cos(omega)
        var sPrev = 0.0
        var sPrev2 = 0.0
        for (f in startFrame until endFrame) {
            val base = f * channelCount
            var mono = 0.0
            for (c in 0 until channelCount) {
                mono += samples[base + c] / 32_768.0
            }
            mono /= channelCount.toDouble()
            val s = mono + coeff * sPrev - sPrev2
            sPrev2 = sPrev
            sPrev = s
        }
        val power = sPrev2 * sPrev2 + sPrev * sPrev - coeff * sPrev * sPrev2
        return sqrt(power.coerceAtLeast(0.0)) / (n / 2.0)
    }

    private fun readVideoDurationMs(mp4File: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(mp4File.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            runCatching { r.release() }
        }
    }

    private fun appendReport(line: String) {
        File(outputDir, "audio_continuity_report.txt").appendText(line + "\n")
    }

    companion object {
        private const val TAG = "ShortFilmQualAudio"
    }
}
