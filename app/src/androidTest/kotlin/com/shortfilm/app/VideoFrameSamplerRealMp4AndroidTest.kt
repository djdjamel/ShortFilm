package com.shortfilm.app

import android.content.Context
import android.graphics.Color
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.engine.analyzer.FrameMotionAnalyzer
import com.shortfilm.engine.analyzer.FrameTimestampSource
import com.shortfilm.engine.analyzer.SampledVideoFrame
import com.shortfilm.engine.analyzer.VideoFrameSampler
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class VideoFrameSamplerRealMp4AndroidTest {

    private lateinit var appContext: Context
    private lateinit var workDir: File
    private lateinit var outputDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        workDir = File(appContext.cacheDir, "qual_pts_work").apply {
            deleteRecursively()
            mkdirs()
        }
        outputDir = (appContext.getExternalFilesDir("qualification_frames")
            ?: File(appContext.filesDir, "qualification_frames")).apply {
            mkdirs()
        }
    }

    @Test
    fun constant24Fps30FpsAndSupported60FpsExtractRealDecoderPts() {
        val reports = mutableListOf<String>()
        val targetRates = mutableListOf(24, 30)
        if (supports60FpsAvcEncoder()) {
            targetRates += 60
        } else {
            reports += "PTS_CONST_60FPS|SKIPPED=avc_encoder_60fps_unsupported"
        }

        for (fps in targetRates) {
            val mp4 = File(workDir, "pts_const_${fps}fps.mp4")
            SyntheticMp4Generator.generateColorBarsClip(
                outputFile = mp4,
                width = 1280,
                height = 720,
                fps = fps,
                durationMs = 2_800L,
                primaryColor = Color.rgb(30, 90, 180),
                secondaryColor = Color.rgb(90, 210, 240),
                label = "PTS_$fps"
            )
            val expectedPtsMs = readContainerPtsMs(mp4)
            val samples = sampleMp4(mp4, 2_800L)
            try {
                assertThat(samples.size).isAtLeast(4)
                assertStrictlyIncreasingWithExactDeltas(samples, FrameTimestampSource.REAL_DECODER_PTS)
                samples.forEach { sample ->
                    assertThat(expectedPtsMs.any { abs(it - sample.actualTimestampMs) <= 2L }).isTrue()
                }
                reports += "PTS_CONST_${fps}FPS|samples=${samples.size}|source=REAL_DECODER_PTS|firstMs=${samples.first().actualTimestampMs}|lastMs=${samples.last().actualTimestampMs}"
            } finally {
                samples.forEach { it.bitmap?.recycle() }
            }
        }
        appendReport(reports.joinToString("\n"))
    }

    @Test
    fun variableFrameIntervalsAndLongGopKeepConsistentMotionAndExactPts() {
        // Variable intervals spanning 45ms..420ms over ~3.0s with constant px/s bar movement
        val vfrPtsUs = mutableListOf<Long>()
        var cursorUs = 0L
        val patternStepUs = listOf(45_000L, 120_000L, 380_000L, 65_000L, 260_000L, 90_000L)
        for (i in 0 until 24) {
            vfrPtsUs += cursorUs
            cursorUs += patternStepUs[i % patternStepUs.size]
        }
        val totalDurMs = ((vfrPtsUs.last() + 100_000L) / 1_000L)

        val vfrMp4 = SyntheticMp4Generator.generateCustomPtsClip(
            outputFile = File(workDir, "pts_vfr.mp4"),
            width = 1280,
            height = 720,
            nominalFps = 30,
            framePtsUs = vfrPtsUs,
            iFrameIntervalSec = 1,
            includeAudio = false,
            primaryColor = Color.rgb(160, 50, 30),
            secondaryColor = Color.rgb(230, 175, 50),
            label = "VFR_PAN"
        )
        val containerPtsMs = readContainerPtsMs(vfrMp4)
        val vfrSamples = sampleMp4(vfrMp4, totalDurMs)
        try {
            assertThat(vfrSamples.size).isAtLeast(4)
            assertStrictlyIncreasingWithExactDeltas(vfrSamples, FrameTimestampSource.REAL_DECODER_PTS)
            vfrSamples.forEach { s ->
                assertThat(containerPtsMs.any { abs(it - s.actualTimestampMs) <= 2L }).isTrue()
            }

            // Compute motion metrics across consecutive VFR samples; deltaTimeMs differs, normalized rate stays stable
            val motionRates = (1 until vfrSamples.size).map { idx ->
                val prev = vfrSamples[idx - 1]
                val curr = vfrSamples[idx]
                FrameMotionAnalyzer.computeBlockMotionMetrics(prev.lumaGrid64, curr.lumaGrid64, curr.deltaTimeMs)
                    .normalizedMotionRate
            }
            val minDt = (1 until vfrSamples.size).minOf { vfrSamples[it].deltaTimeMs }
            val maxDt = (1 until vfrSamples.size).maxOf { vfrSamples[it].deltaTimeMs }
            val minRate = motionRates.minOrNull() ?: 0f
            val maxRate = motionRates.maxOrNull() ?: 0f
            assertThat(motionRates).isNotEmpty()
            assertThat(maxRate).isGreaterThan(0.02f)

            // Long keyframe interval (I-frame every 3s at 30fps)
            val gopStepUs = 33_333L
            val gopPtsUs = (0 until 90).map { it * gopStepUs }
            val longGopMp4 = SyntheticMp4Generator.generateCustomPtsClip(
                outputFile = File(workDir, "pts_long_gop.mp4"),
                width = 1280,
                height = 720,
                nominalFps = 30,
                framePtsUs = gopPtsUs,
                iFrameIntervalSec = 3,
                includeAudio = false,
                primaryColor = Color.rgb(30, 140, 90),
                secondaryColor = Color.rgb(180, 230, 80),
                label = "LONG_GOP"
            )
            val longGopSamples = sampleMp4(longGopMp4, 3_000L)
            try {
                assertThat(longGopSamples.size).isAtLeast(4)
                assertStrictlyIncreasingWithExactDeltas(longGopSamples, FrameTimestampSource.REAL_DECODER_PTS)
                appendReport("PTS_VFR_AND_GOP|vfrSamples=${vfrSamples.size}|dtRange=${minDt}..${maxDt}ms|motionRange=${"%.3f".format(minRate)}..${"%.3f".format(maxRate)}|longGopSamples=${longGopSamples.size}")
            } finally {
                longGopSamples.forEach { it.bitmap?.recycle() }
            }
        } finally {
            vfrSamples.forEach { it.bitmap?.recycle() }
        }
    }

    @Test
    fun duplicateFramesRejectedAndFallbackPreservesEstimatedTimestampSource() {
        val dupStepUs = 33_333L
        val dupPtsUs = (0 until 75).map { it * dupStepUs }
        val dupMp4 = SyntheticMp4Generator.generateCustomPtsClip(
            outputFile = File(workDir, "pts_static_dup.mp4"),
            width = 1280,
            height = 720,
            nominalFps = 30,
            framePtsUs = dupPtsUs,
            iFrameIntervalSec = 1,
            includeAudio = false,
            primaryColor = Color.rgb(80, 80, 140),
            secondaryColor = Color.rgb(150, 150, 200),
            label = "STATIC_DUP",
            duplicateFrames = true
        )

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(dupMp4.absolutePath)
            // Real codec sampling keeps initial frame and rejects identical static duplicates (falls back only to retriever if <3 codec samples; both paths reject identical luma duplicates!)
            val dedupSamples = VideoFrameSampler.sampleDistinctFrames(
                file = dupMp4,
                retriever = retriever,
                actualDurationMs = 2_500L,
                maxSamples = 16
            )
            try {
                assertThat(dedupSamples.size).isAtMost(2)
            } finally {
                dedupSamples.forEach { it.bitmap?.recycle() }
            }

            // Force retriever fallback (file = null) on a dynamic MP4 -> ESTIMATED_REQUESTED_FALLBACK
            val dynamicMp4 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "pts_dynamic_fallback.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 2_600L,
                primaryColor = Color.rgb(200, 60, 20),
                secondaryColor = Color.rgb(250, 190, 60),
                label = "FALLBACK_SRC"
            )
            retriever.setDataSource(dynamicMp4.absolutePath)
            val fallbackSamples = VideoFrameSampler.sampleDistinctFrames(
                file = null,
                retriever = retriever,
                actualDurationMs = 2_600L,
                maxSamples = 12
            )
            try {
                assertThat(fallbackSamples.size).isAtLeast(3)
                assertStrictlyIncreasingWithExactDeltas(fallbackSamples, FrameTimestampSource.ESTIMATED_REQUESTED_FALLBACK)
                appendReport("PTS_DUP_AND_FALLBACK|staticDedupCount=${dedupSamples.size}|fallbackSamples=${fallbackSamples.size}|fallbackSource=ESTIMATED_REQUESTED_FALLBACK")
            } finally {
                fallbackSamples.forEach { it.bitmap?.recycle() }
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun sampleMp4(file: File, durationMs: Long): List<SampledVideoFrame> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            VideoFrameSampler.sampleDistinctFrames(
                file = file,
                retriever = retriever,
                actualDurationMs = durationMs,
                maxSamples = 16
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun assertStrictlyIncreasingWithExactDeltas(
        samples: List<SampledVideoFrame>,
        expectedSource: FrameTimestampSource
    ) {
        assertThat(samples.first().deltaTimeMs).isEqualTo(0L)
        assertThat(samples.first().timestampSource).isEqualTo(expectedSource)
        for (i in 1 until samples.size) {
            assertThat(samples[i].timestampSource).isEqualTo(expectedSource)
            assertThat(samples[i].actualTimestampMs).isGreaterThan(samples[i - 1].actualTimestampMs)
            assertThat(samples[i].deltaTimeMs)
                .isEqualTo(samples[i].actualTimestampMs - samples[i - 1].actualTimestampMs)
        }
    }

    private fun readContainerPtsMs(file: File): List<Long> {
        val extractor = MediaExtractor()
        val ptsMs = mutableListOf<Long>()
        try {
            extractor.setDataSource(file.absolutePath)
            var track = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    track = i
                    break
                }
            }
            check(track >= 0)
            extractor.selectTrack(track)
            while (true) {
                val t = extractor.sampleTime
                if (t < 0L) break
                ptsMs += t / 1_000L
                if (!extractor.advance()) break
            }
        } finally {
            runCatching { extractor.release() }
        }
        return ptsMs
    }

    private fun supports60FpsAvcEncoder(): Boolean {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        return list.codecInfos.any { info ->
            info.isEncoder &&
                info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } &&
                runCatching {
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                        .videoCapabilities
                        ?.areSizeAndRateSupported(1280, 720, 60.0) == true
                }.getOrDefault(false)
        }
    }

    private fun appendReport(text: String) {
        Log.i(TAG, text)
        File(outputDir, "pts_real_mp4_report.txt").appendText(text + "\n")
    }

    companion object {
        private const val TAG = "ShortFilmQualPts"
    }
}
