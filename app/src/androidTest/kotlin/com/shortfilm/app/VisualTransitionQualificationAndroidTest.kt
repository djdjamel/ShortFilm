package com.shortfilm.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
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
import com.shortfilm.engine.effects.TransitionRenderer
import com.shortfilm.engine.effects.TransitionRequest
import com.shortfilm.engine.effects.TransitionResult
import com.shortfilm.engine.renderer.FilmRenderEngine
import com.shortfilm.engine.renderer.Media3CompositionFactory
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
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
class VisualTransitionQualificationAndroidTest {

    private lateinit var appContext: Context
    private lateinit var workDir: File
    private lateinit var outputFramesDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        workDir = File(appContext.cacheDir, "qual_visual_work").apply {
            deleteRecursively()
            mkdirs()
        }
        outputFramesDir = (appContext.getExternalFilesDir("qualification_frames")
            ?: File(appContext.filesDir, "qualification_frames")).apply {
            mkdirs()
        }
    }

    @Test
    fun verifyCrossDissolveBlendWhipPanMotionAndCleanCutFallbackFrames() = runBlocking<Unit> {
        // Clip 0: Red vertical stripes -> CROSS_DISSOLVE (600ms)
        val clipRed = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "vis_0_red.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 2_400L,
            primaryColor = Color.rgb(210, 25, 25),
            secondaryColor = Color.rgb(235, 65, 45),
            label = "VIS_RED",
            toneHz = 220.0,
            verticalStripes = true
        )
        // Clip 1: Blue vertical stripes -> WHIP_PAN (400ms horizontal)
        val clipBlue = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "vis_1_blue.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 2_600L,
            primaryColor = Color.rgb(20, 45, 215),
            secondaryColor = Color.rgb(55, 110, 240),
            label = "VIS_BLUE",
            toneHz = 277.0,
            verticalStripes = true
        )
        // Clip 2: Green vertical stripes -> WHIP_PAN simulated FallbackToCut -> CUT
        val clipGreen = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "vis_2_green.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 2_400L,
            primaryColor = Color.rgb(25, 185, 60),
            secondaryColor = Color.rgb(75, 225, 105),
            label = "VIS_GREEN",
            toneHz = 330.0,
            verticalStripes = true
        )
        // Clip 3: Magenta / Gold bars (post-CUT steady color target)
        val clipMagenta = SyntheticMp4Generator.generateColorBarsClip(
            outputFile = File(workDir, "vis_3_magenta.mp4"),
            width = 1280,
            height = 720,
            fps = 30,
            durationMs = 2_400L,
            primaryColor = Color.rgb(195, 30, 195),
            secondaryColor = Color.rgb(240, 200, 50),
            label = "VIS_MAGENTA",
            toneHz = 392.0,
            verticalStripes = false
        )

        // Effective timeline boundaries after bridge reconciliation:
        // Clip 0: 0..2400 (dissolve out 600 -> bridge [1800..2400], mid=2100)
        // Clip 1: 1800..4400 (whip pan out 400 -> bridge [4000..4400], mid=4200)
        // Clip 2: 4000..6400 (requested whip pan out 400 -> FALLBACK TO CUT -> clip2 ends 6400!)
        // Clip 3: 6400..8800 (CUT at 6400)
        val initialTimeline = FilmTimeline(
            projectId = "vis_qual_project",
            title = "Visual Transition Qualification",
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
                    projectShotId = "vs0",
                    shotOrderIndex = 0,
                    shotTitle = "Red",
                    sceneTitle = "Vis",
                    takeId = "vt0",
                    takeNumber = 1,
                    localVideoPath = clipRed.absolutePath,
                    sourceDurationMs = 2_400L,
                    trimStartMs = 0L,
                    trimEndMs = 2_400L,
                    timelineStartMs = 0L,
                    timelineEndMs = 2_400L,
                    isManualTrim = false,
                    transitionOut = TransitionType.CROSS_DISSOLVE,
                    requestedTransitionOut = TransitionType.CROSS_DISSOLVE,
                    overlapOutMs = 600L,
                    audioFadeOutMs = 600L
                ),
                TimelineClip(
                    projectShotId = "vs1",
                    shotOrderIndex = 1,
                    shotTitle = "Blue",
                    sceneTitle = "Vis",
                    takeId = "vt1",
                    takeNumber = 1,
                    localVideoPath = clipBlue.absolutePath,
                    sourceDurationMs = 2_600L,
                    trimStartMs = 0L,
                    trimEndMs = 2_600L,
                    timelineStartMs = 1_800L,
                    timelineEndMs = 4_400L,
                    isManualTrim = false,
                    transitionIn = TransitionType.CROSS_DISSOLVE,
                    transitionOut = TransitionType.WHIP_PAN,
                    requestedTransitionOut = TransitionType.WHIP_PAN,
                    overlapInMs = 600L,
                    overlapOutMs = 400L,
                    whipPanAxisX = 1.0f,
                    whipPanAxisY = 0f,
                    audioFadeInMs = 600L,
                    audioFadeOutMs = 400L
                ),
                TimelineClip(
                    projectShotId = "vs2",
                    shotOrderIndex = 2,
                    shotTitle = "Green",
                    sceneTitle = "Vis",
                    takeId = "vt2",
                    takeNumber = 1,
                    localVideoPath = clipGreen.absolutePath,
                    sourceDurationMs = 2_400L,
                    trimStartMs = 0L,
                    trimEndMs = 2_400L,
                    timelineStartMs = 4_000L,
                    timelineEndMs = 6_400L,
                    isManualTrim = false,
                    transitionIn = TransitionType.WHIP_PAN,
                    transitionOut = TransitionType.WHIP_PAN,
                    requestedTransitionOut = TransitionType.WHIP_PAN,
                    overlapInMs = 400L,
                    overlapOutMs = 400L,
                    whipPanAxisX = 1.0f,
                    whipPanAxisY = 0f,
                    audioFadeInMs = 400L,
                    audioFadeOutMs = 400L
                ),
                TimelineClip(
                    projectShotId = "vs3",
                    shotOrderIndex = 3,
                    shotTitle = "Magenta",
                    sceneTitle = "Vis",
                    takeId = "vt3",
                    takeNumber = 1,
                    localVideoPath = clipMagenta.absolutePath,
                    sourceDurationMs = 2_400L,
                    trimStartMs = 0L,
                    trimEndMs = 2_400L,
                    timelineStartMs = 6_000L,
                    timelineEndMs = 8_400L,
                    isManualTrim = false,
                    transitionIn = TransitionType.WHIP_PAN,
                    overlapInMs = 400L,
                    audioFadeInMs = 400L
                )
            ),
            openingTitle = null,
            totalDurationMs = 8_400L
        )

        val realGl = GlTransitionRenderer()
        val mixedRenderer = object : TransitionRenderer {
            override suspend fun renderTransition(request: TransitionRequest): TransitionResult {
                return if (request.outgoingVideoPath.contains("vis_2_green")) {
                    TransitionResult.FallbackToCut("Simulated CUT fallback on seam #2")
                } else {
                    realGl.renderTransition(request)
                }
            }
        }

        val (effectiveTimeline, bridges) = FilmRenderEngine.renderBridgesAndReconcileTimeline(
            timeline = initialTimeline,
            transitionsDir = File(workDir, "vis_bridges"),
            transitionRenderer = mixedRenderer
        )
        assertThat(bridges.keys).containsExactly(0, 1)
        assertThat(effectiveTimeline.clips[2].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(effectiveTimeline.clips[3].timelineStartMs).isEqualTo(6_400L)
        assertThat(effectiveTimeline.totalDurationMs).isEqualTo(8_800L)

        val outMp4 = File(workDir, "visual_transitions_export.mp4")
        val composition = Media3CompositionFactory.buildComposition(appContext, effectiveTimeline, bridges)
        runTransformerExport(composition, outMp4)

        val retriever = MediaMetadataRetriever()
        val lines = mutableListOf<String>()
        try {
            retriever.setDataSource(outMp4.absolutePath)

            // 1. Cross Dissolve (bridge 1800..2400ms, mid=2100ms)
            val beforeDissolve = extractFrame(retriever, 1_500L, "vis_dissolve_before.png")
            val midDissolve = extractFrame(retriever, 2_100L, "vis_dissolve_mid.png")
            val afterDissolve = extractFrame(retriever, 2_750L, "vis_dissolve_after.png")

            val sBefore = measureStats(beforeDissolve)
            val sMid = measureStats(midDissolve)
            val sAfter = measureStats(afterDissolve)
            val expectedMidR = (sBefore.meanR + sAfter.meanR) / 2.0
            val expectedMidB = (sBefore.meanB + sAfter.meanB) / 2.0

            lines += "CROSS_DISSOLVE|beforeRGB=(${sBefore.rgbStr()})|midRGB=(${sMid.rgbStr()})|afterRGB=(${sAfter.rgbStr()})|midLuma=${"%.1f".format(sMid.meanLuma)}"
            // Before is Red-dominant, After is Blue-dominant
            assertThat(sBefore.meanR).isGreaterThan(sBefore.meanB + 60.0)
            assertThat(sAfter.meanB).isGreaterThan(sAfter.meanR + 60.0)
            // Midpoint is NOT fade-to-black
            assertThat(sMid.meanLuma).isAtLeast(minOf(sBefore.meanLuma, sAfter.meanLuma) * 0.75)
            assertThat(sMid.meanLuma).isGreaterThan(45.0)
            // Midpoint blends both R and B proportionally close to 50/50 average
            assertThat(abs(sMid.meanR - expectedMidR)).isLessThan(40.0)
            assertThat(abs(sMid.meanB - expectedMidB)).isLessThan(40.0)

            // 2. Whip Pan (bridge 4000..4400ms, mid=4200ms)
            val beforeWhip = extractFrame(retriever, 3_750L, "vis_whip_before.png")
            val midWhip = extractFrame(retriever, 4_200L, "vis_whip_mid.png")
            val afterWhip = extractFrame(retriever, 4_700L, "vis_whip_after.png")

            val wBefore = measureStats(beforeWhip)
            val wMid = measureStats(midWhip)
            val wAfter = measureStats(afterWhip)
            val maeWhipFromBefore = meanAbsDiff(midWhip, beforeWhip)
            val maeWhipFromAfter = meanAbsDiff(midWhip, afterWhip)
            // Also sample extra points across bridge to prove absence of black frames
            val whipBridgeMinLuma = listOf(4_050L, 4_150L, 4_200L, 4_250L, 4_350L).minOf { ts ->
                val b = retriever.getFrameAtTime(ts * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)!!
                measureStats(b).meanLuma.also { b.recycle() }
            }

            lines += "WHIP_PAN|minBridgeLuma=${"%.1f".format(whipBridgeMinLuma)}|maeFromBefore=${"%.1f".format(maeWhipFromBefore)}|maeFromAfter=${"%.1f".format(maeWhipFromAfter)}|horizGradBefore=${"%.2f".format(wBefore.horizGradient)}|horizGradMid=${"%.2f".format(wMid.horizGradient)}|horizGradAfter=${"%.2f".format(wAfter.horizGradient)}"
            assertThat(whipBridgeMinLuma).isGreaterThan(45.0)
            assertThat(maeWhipFromBefore).isGreaterThan(15.0)
            assertThat(maeWhipFromAfter).isGreaterThan(15.0)
            assertThat(wMid.horizGradient).isLessThan(maxOf(wBefore.horizGradient, wAfter.horizGradient) * 0.85)

            // 3. CUT fallback at 6400ms (after clip 2 reconciled end = 6400ms)
            val beforeCut = extractFrame(retriever, 6_200L, "vis_cut_before.png")
            val firstAfterCut = extractFrame(retriever, 6_480L, "vis_cut_after_first.png")
            val steadyAfterCut = extractFrame(retriever, 7_500L, "vis_cut_steady_d.png")

            val cBefore = measureStats(beforeCut)
            val cFirstAfter = measureStats(firstAfterCut)
            val maeCutVsSteadyD = meanAbsDiff(firstAfterCut, steadyAfterCut)
            val maeCutVsBefore = meanAbsDiff(firstAfterCut, beforeCut)

            lines += "CUT_FALLBACK|beforeRGB=(${cBefore.rgbStr()})|afterFirstRGB=(${cFirstAfter.rgbStr()})|afterFirstLuma=${"%.1f".format(cFirstAfter.meanLuma)}|maeAfterVsSteadyD=${"%.1f".format(maeCutVsSteadyD)}|maeAfterVsBefore=${"%.1f".format(maeCutVsBefore)}"
            assertThat(cBefore.meanG).isGreaterThan(cBefore.meanR + 40.0)
            assertThat(cFirstAfter.meanLuma).isGreaterThan(60.0)
            assertThat(maeCutVsSteadyD).isLessThan(22.0)
            assertThat(maeCutVsBefore).isGreaterThan(40.0)

            beforeDissolve.recycle(); midDissolve.recycle(); afterDissolve.recycle()
            beforeWhip.recycle(); midWhip.recycle(); afterWhip.recycle()
            beforeCut.recycle(); firstAfterCut.recycle(); steadyAfterCut.recycle()
        } finally {
            runCatching { retriever.release() }
        }

        val reportFile = File(outputFramesDir, "visual_transition_report.txt")
        reportFile.writeText(lines.joinToString("\n") + "\n")
        Log.i(TAG, lines.joinToString("\n"))
    }

    private fun extractFrame(retriever: MediaMetadataRetriever, timeMs: Long, fileName: String): Bitmap {
        val bmp = retriever.getFrameAtTime(timeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: throw AssertionError("Failed to extract frame at ${timeMs}ms ($fileName)")
        FileOutputStream(File(outputFramesDir, fileName)).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 90, fos)
        }
        return bmp
    }

    private data class FrameVisualStats(
        val meanR: Double,
        val meanG: Double,
        val meanB: Double,
        val meanLuma: Double,
        val horizGradient: Double
    ) {
        fun rgbStr(): String = "${"%.0f".format(meanR)},${"%.0f".format(meanG)},${"%.0f".format(meanB)}"
    }

    private fun measureStats(bmp: Bitmap): FrameVisualStats {
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var lumaSum = 0.0
        var count = 0
        val y0 = (bmp.height * 0.25).toInt()
        val y1 = (bmp.height * 0.75).toInt()
        val x0 = (bmp.width * 0.20).toInt()
        val x1 = (bmp.width * 0.80).toInt()
        for (y in y0 until y1 step 6) {
            for (x in x0 until x1 step 6) {
                val px = bmp.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                rSum += r
                gSum += g
                bSum += b
                lumaSum += 0.299 * r + 0.587 * g + 0.114 * b
                count++
            }
        }
        var gradSum = 0.0
        var gradCount = 0
        val gy = bmp.height / 2
        for (row in (gy - 60)..(gy + 60) step 12) {
            var prevLuma = -1.0
            for (x in x0 until x1 step 4) {
                val px = bmp.getPixel(x, row)
                val luma = 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
                if (prevLuma >= 0.0) {
                    gradSum += abs(luma - prevLuma)
                    gradCount++
                }
                prevLuma = luma
            }
        }
        return FrameVisualStats(
            meanR = rSum / count.coerceAtLeast(1),
            meanG = gSum / count.coerceAtLeast(1),
            meanB = bSum / count.coerceAtLeast(1),
            meanLuma = lumaSum / count.coerceAtLeast(1),
            horizGradient = gradSum / gradCount.coerceAtLeast(1)
        )
    }

    private fun meanAbsDiff(a: Bitmap, b: Bitmap): Double {
        val w = minOf(a.width, b.width)
        val h = minOf(a.height, b.height)
        var sum = 0.0
        var count = 0
        for (y in (h / 5) until (h * 4 / 5) step 10) {
            for (x in (w / 6) until (w * 5 / 6) step 10) {
                val pa = a.getPixel(x, y)
                val pb = b.getPixel(x, y)
                sum += (abs(Color.red(pa) - Color.red(pb)) +
                    abs(Color.green(pa) - Color.green(pb)) +
                    abs(Color.blue(pa) - Color.blue(pb))) / 3.0
                count++
            }
        }
        return sum / count.coerceAtLeast(1)
    }

    private fun runTransformerExport(composition: Composition, outputFile: File) {
        if (outputFile.exists()) outputFile.delete()
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        Handler(Looper.getMainLooper()).post {
            val transformer = Transformer.Builder(appContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        latch.countDown()
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        failure = exportException
                        latch.countDown()
                    }
                })
                .build()
            transformer.start(composition, outputFile.absolutePath)
        }
        check(latch.await(90, TimeUnit.SECONDS)) { "Transformer timeout for ${outputFile.name}" }
        failure?.let { throw AssertionError("Transformer failed for ${outputFile.name}: ${it.message}", it) }
    }

    companion object {
        private const val TAG = "ShortFilmQualVisual"
    }
}
