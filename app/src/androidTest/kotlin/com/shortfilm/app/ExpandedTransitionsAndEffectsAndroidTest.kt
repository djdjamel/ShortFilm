package com.shortfilm.app

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.engine.effects.CinemaEffectsFactory
import com.shortfilm.engine.effects.GlTransitionRenderer
import com.shortfilm.engine.effects.TransitionRequest
import com.shortfilm.engine.effects.TransitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Qualification instrumentée sur décodeur/encodeur Android réel validant par extraction de frames MP4 :
 * - les 5 nouvelles transitions GPU (`FADE_WHITE`, `SLIDE_LEFT`, `SLIDE_RIGHT`, `ZOOM_BLUR`, `LUMA_WIPE`),
 * - les filtres `BLACK_AND_WHITE`, `SEPIA` et leur curseur d'intensité (0% vs 100%),
 * - les post-traitements GPU `VIGNETTE`, `FILM_GRAIN` et `GLOW_HALATION`.
 */
@RunWith(AndroidJUnit4::class)
class ExpandedTransitionsAndEffectsAndroidTest {

    @Test
    fun newGpuTransitionsRenderDistinctVisualFramesInExportedMp4() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "expanded_transitions_test").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            // Clip A : rouge vif saturé ; Clip B : bleu vif saturé
            val clipA = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(dir, "clip_red.mp4"),
                width = 480,
                height = 270,
                fps = 24,
                durationMs = 1_500L,
                primaryColor = Color.rgb(220, 28, 28),
                secondaryColor = Color.rgb(200, 35, 35),
                label = "RED",
                verticalStripes = false
            )
            val clipB = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(dir, "clip_blue.mp4"),
                width = 480,
                height = 270,
                fps = 24,
                durationMs = 1_500L,
                primaryColor = Color.rgb(28, 45, 225),
                secondaryColor = Color.rgb(35, 65, 210),
                label = "BLUE",
                verticalStripes = false
            )

            val renderer = GlTransitionRenderer(Dispatchers.Default)

            // 1. FADE_WHITE : frame médiane nettement éclaircie vers le blanc
            val fadeWhiteOut = File(dir, "fade_white.mp4")
            val fadeWhiteRes = renderer.renderTransition(
                TransitionRequest(
                    transitionType = TransitionType.FADE_WHITE,
                    outgoingVideoPath = clipA.absolutePath,
                    outgoingStartMs = 900L,
                    outgoingEndMs = 1300L,
                    incomingVideoPath = clipB.absolutePath,
                    incomingStartMs = 100L,
                    incomingEndMs = 500L,
                    overlapDurationMs = 400L,
                    outputWidth = 480,
                    outputHeight = 270,
                    outputFile = fadeWhiteOut,
                    fps = 24
                )
            )
            assertThat(fadeWhiteRes).isInstanceOf(TransitionResult.Rendered::class.java)
            val fadeMid = extractFrame(fadeWhiteOut, 200L)
            try {
                val midRgb = sampleRegionRgb(fadeMid, 0.35f, 0.35f, 0.65f, 0.65f)
                assertThat(midRgb.luma).isGreaterThan(200f)
            } finally {
                fadeMid.recycle()
            }

            // 2. SLIDE_LEFT vs SLIDE_RIGHT : quadrants opposés à mi-parcours
            val slideLeftOut = File(dir, "slide_left.mp4")
            val slideLeftRes = renderer.renderTransition(
                TransitionRequest(
                    transitionType = TransitionType.SLIDE_LEFT,
                    outgoingVideoPath = clipA.absolutePath,
                    outgoingStartMs = 900L,
                    outgoingEndMs = 1300L,
                    incomingVideoPath = clipB.absolutePath,
                    incomingStartMs = 100L,
                    incomingEndMs = 500L,
                    overlapDurationMs = 400L,
                    outputWidth = 480,
                    outputHeight = 270,
                    outputFile = slideLeftOut,
                    fps = 24
                )
            )
            assertThat(slideLeftRes).isInstanceOf(TransitionResult.Rendered::class.java)
            val slideLeftMid = extractFrame(slideLeftOut, 200L)
            try {
                val leftRgb = sampleRegionRgb(slideLeftMid, 0.15f, 0.25f, 0.35f, 0.75f)
                val rightRgb = sampleRegionRgb(slideLeftMid, 0.65f, 0.25f, 0.85f, 0.75f)
                assertThat(leftRgb.r).isGreaterThan(leftRgb.b + 40f)
                assertThat(rightRgb.b).isGreaterThan(rightRgb.r + 40f)
            } finally {
                slideLeftMid.recycle()
            }

            val slideRightOut = File(dir, "slide_right.mp4")
            val slideRightRes = renderer.renderTransition(
                TransitionRequest(
                    transitionType = TransitionType.SLIDE_RIGHT,
                    outgoingVideoPath = clipA.absolutePath,
                    outgoingStartMs = 900L,
                    outgoingEndMs = 1300L,
                    incomingVideoPath = clipB.absolutePath,
                    incomingStartMs = 100L,
                    incomingEndMs = 500L,
                    overlapDurationMs = 400L,
                    outputWidth = 480,
                    outputHeight = 270,
                    outputFile = slideRightOut,
                    fps = 24
                )
            )
            assertThat(slideRightRes).isInstanceOf(TransitionResult.Rendered::class.java)
            val slideRightMid = extractFrame(slideRightOut, 200L)
            try {
                val leftRgb = sampleRegionRgb(slideRightMid, 0.15f, 0.25f, 0.35f, 0.75f)
                val rightRgb = sampleRegionRgb(slideRightMid, 0.65f, 0.25f, 0.85f, 0.75f)
                assertThat(leftRgb.b).isGreaterThan(leftRgb.r + 40f)
                assertThat(rightRgb.r).isGreaterThan(rightRgb.b + 40f)
            } finally {
                slideRightMid.recycle()
            }

            // 3. ZOOM_BLUR et LUMA_WIPE produisent des transitions mixtes mesurables entre A et B
            for (tr in listOf(TransitionType.ZOOM_BLUR, TransitionType.LUMA_WIPE)) {
                val outFile = File(dir, "${tr.id}.mp4")
                val res = renderer.renderTransition(
                    TransitionRequest(
                        transitionType = tr,
                        outgoingVideoPath = clipA.absolutePath,
                        outgoingStartMs = 900L,
                        outgoingEndMs = 1300L,
                        incomingVideoPath = clipB.absolutePath,
                        incomingStartMs = 100L,
                        incomingEndMs = 500L,
                        overlapDurationMs = 400L,
                        outputWidth = 480,
                        outputHeight = 270,
                        outputFile = outFile,
                        fps = 24
                    )
                )
                assertThat(res).isInstanceOf(TransitionResult.Rendered::class.java)
                val startFrame = extractFrame(outFile, 20L)
                val endFrame = extractFrame(outFile, 370L)
                try {
                    val startRgb = sampleRegionRgb(startFrame, 0.2f, 0.2f, 0.8f, 0.8f)
                    val endRgb = sampleRegionRgb(endFrame, 0.2f, 0.2f, 0.8f, 0.8f)
                    assertThat(startRgb.r).isGreaterThan(startRgb.b + 30f)
                    assertThat(endRgb.b).isGreaterThan(endRgb.r + 30f)
                } finally {
                    startFrame.recycle()
                    endFrame.recycle()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun filtersIntensityAndGpuPostEffectsProduceMeasurablePixelChangesInExportedMp4() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "expanded_effects_test").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            // Source bleu uniforme avec barre blanche centrale (utile à la fois pour LUT, Vignette, Grain et Glow)
            val blueSource = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(dir, "src_blue_highlight.mp4"),
                width = 480,
                height = 270,
                fps = 24,
                durationMs = 1_200L,
                primaryColor = Color.rgb(30, 75, 220),
                secondaryColor = Color.rgb(32, 80, 220),
                label = "FX"
            )
            val neutralGraySource = SyntheticMp4Generator.generateCustomPtsClip(
                outputFile = File(dir, "src_gray.mp4"),
                width = 480,
                height = 270,
                nominalFps = 24,
                framePtsUs = List(28) { idx -> idx * (1_000_000L / 24L) },
                includeAudio = false,
                primaryColor = Color.rgb(125, 125, 125),
                secondaryColor = Color.rgb(125, 125, 125),
                label = "GRAY",
                duplicateFrames = true
            )

            // 1. BLACK_AND_WHITE : désaturation complète du bleu vif
            val bwFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = blueSource,
                outFile = File(dir, "out_bw.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createLut3DEffect(ColorGradingProfile.BLACK_AND_WHITE, 1.0f)
                )
            )
            val bwFrame = extractFrame(bwFile, 400L)
            try {
                val rgb = sampleRegionRgb(bwFrame, 0.25f, 0.25f, 0.45f, 0.75f)
                assertThat(abs(rgb.r - rgb.g)).isLessThan(10f)
                assertThat(abs(rgb.g - rgb.b)).isLessThan(10f)
            } finally {
                bwFrame.recycle()
            }

            // 2. SEPIA 100% vs SEPIA 0% (intensité)
            val sepiaFullFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = blueSource,
                outFile = File(dir, "out_sepia_full.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createLut3DEffect(ColorGradingProfile.SEPIA, 1.0f)
                )
            )
            val sepiaZeroFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = blueSource,
                outFile = File(dir, "out_sepia_zero.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createLut3DEffect(ColorGradingProfile.SEPIA, 0.0f)
                )
            )
            val fSepiaFull = extractFrame(sepiaFullFile, 400L)
            val fSepiaZero = extractFrame(sepiaZeroFile, 400L)
            try {
                val rgbFull = sampleRegionRgb(fSepiaFull, 0.2f, 0.25f, 0.4f, 0.75f)
                val rgbZero = sampleRegionRgb(fSepiaZero, 0.2f, 0.25f, 0.4f, 0.75f)
                assertThat(rgbFull.r).isGreaterThan(rgbFull.g)
                assertThat(rgbFull.g).isGreaterThan(rgbFull.b)
                assertThat(rgbZero.b).isGreaterThan(rgbZero.r + 50f)
            } finally {
                fSepiaFull.recycle()
                fSepiaZero.recycle()
            }

            // 3. VIGNETTE : coins nettement plus sombres que sans vignette
            val vigFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = neutralGraySource,
                outFile = File(dir, "out_vignette.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createPostProcessEffect(
                        listOf(VisualEffectSpec(VisualEffectType.VIGNETTE, 1.0f))
                    )
                )
            )
            val fVig = extractFrame(vigFile, 400L)
            val fNoVig = extractFrame(neutralGraySource, 400L)
            try {
                val cornerVig = sampleRegionRgb(fVig, 0.02f, 0.02f, 0.08f, 0.08f).luma
                val centerVig = sampleRegionRgb(fVig, 0.35f, 0.62f, 0.45f, 0.72f).luma
                val cornerOrig = sampleRegionRgb(fNoVig, 0.02f, 0.02f, 0.08f, 0.08f).luma
                assertThat(cornerVig).isLessThan(cornerOrig - 30f)
                assertThat(centerVig).isGreaterThan(cornerVig + 25f)
            } finally {
                fVig.recycle()
                fNoVig.recycle()
            }

            // 4. FILM_GRAIN : variance spatiale dans une zone uniforme plus élevée avec grain
            val grainFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = neutralGraySource,
                outFile = File(dir, "out_grain.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createPostProcessEffect(
                        listOf(VisualEffectSpec(VisualEffectType.FILM_GRAIN, 1.0f))
                    )
                )
            )
            val fGrain = extractFrame(grainFile, 400L)
            val fFlat = extractFrame(neutralGraySource, 400L)
            try {
                val stdGrain = sampleLumaStdDev(fGrain, 0.62f, 0.18f, 0.84f, 0.40f)
                val stdFlat = sampleLumaStdDev(fFlat, 0.62f, 0.18f, 0.84f, 0.40f)
                assertThat(stdGrain).isGreaterThan(stdFlat + 3.0f)
            } finally {
                fGrain.recycle()
                fFlat.recycle()
            }

            // 5. GLOW_HALATION : pixels adjacents au bandeau blanc plus lumineux qu'à l'origine
            val glowFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = neutralGraySource,
                outFile = File(dir, "out_glow.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createPostProcessEffect(
                        listOf(VisualEffectSpec(VisualEffectType.GLOW_HALATION, 1.0f))
                    )
                )
            )
            val fGlow = extractFrame(glowFile, 400L)
            val fBase = extractFrame(neutralGraySource, 400L)
            try {
                // La barre blanche statique occupe x=[0.48..0.52] ; zone juste à droite = [0.525..0.54]
                val haloGlow = sampleRegionRgb(fGlow, 0.523f, 0.30f, 0.540f, 0.45f).luma
                val haloBase = sampleRegionRgb(fBase, 0.523f, 0.30f, 0.540f, 0.45f).luma
                assertThat(haloGlow).isGreaterThan(haloBase + 4.0f)
            } finally {
                fGlow.recycle()
                fBase.recycle()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun exportSingleClipWithEffects(
        context: android.content.Context,
        sourceFile: File,
        outFile: File,
        width: Int,
        height: Int,
        videoEffects: List<Effect>
    ): File = withContext(Dispatchers.Main) {
        val allEffects = buildList {
            add(CinemaEffectsFactory.createPresentationCropEffect(width, height))
            addAll(videoEffects)
        }
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(sourceFile.toURI().toString()))
            .setEffects(Effects(emptyList(), allEffects))
            .setRemoveAudio(true)
            .build()
        val composition = Composition.Builder(
            listOf(EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO)).addItem(edited).build())
        )
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()

        suspendCancellableCoroutine { cont ->
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(outFile)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()
            transformer.start(composition, outFile.absolutePath)
        }
    }

    private fun extractFrame(mp4: File, timeMs: Long): Bitmap {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(mp4.absolutePath)
            retriever.getFrameAtTime(timeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(timeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: error("Impossible d'extraire la frame à ${timeMs}ms dans ${mp4.name}")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private data class RegionRgb(val r: Float, val g: Float, val b: Float) {
        val luma: Float get() = 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun sampleRegionRgb(
        bmp: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): RegionRgb {
        val x0 = (bmp.width * leftFrac).toInt().coerceIn(0, bmp.width - 1)
        val x1 = (bmp.width * rightFrac).toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = (bmp.height * topFrac).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (bmp.height * bottomFrac).toInt().coerceIn(y0 + 1, bmp.height)
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var count = 0
        for (y in y0 until y1 step 2) {
            for (x in x0 until x1 step 2) {
                val p = bmp.getPixel(x, y)
                rSum += Color.red(p)
                gSum += Color.green(p)
                bSum += Color.blue(p)
                count++
            }
        }
        val n = count.coerceAtLeast(1).toFloat()
        return RegionRgb((rSum / n).toFloat(), (gSum / n).toFloat(), (bSum / n).toFloat())
    }

    private fun sampleLumaStdDev(
        bmp: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Float {
        val x0 = (bmp.width * leftFrac).toInt().coerceIn(0, bmp.width - 1)
        val x1 = (bmp.width * rightFrac).toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = (bmp.height * topFrac).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (bmp.height * bottomFrac).toInt().coerceIn(y0 + 1, bmp.height)
        val values = mutableListOf<Float>()
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val p = bmp.getPixel(x, y)
                val luma = 0.2126f * Color.red(p) + 0.7152f * Color.green(p) + 0.0722f * Color.blue(p)
                values += luma
            }
        }
        val mean = values.average().toFloat()
        val variance = values.map { (it - mean) * (it - mean) }.average().toFloat()
        return sqrt(variance)
    }
}
