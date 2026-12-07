package com.shortfilm.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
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
 * Qualification instrumentée sur décodeur/encodeur Android réel validant par extraction multi-points (0/25/50/75/100%) :
 * - les 5 nouvelles transitions GPU (`FADE_WHITE`, `SLIDE_LEFT`, `SLIDE_RIGHT`, `ZOOM_BLUR`, `LUMA_WIPE`)
 *   comparées à une référence `CROSS_DISSOLVE`,
 * - les filtres `BLACK_AND_WHITE`, `SEPIA` et leur curseur d'intensité (0% vs 100%),
 * - les post-traitements GPU `VIGNETTE`, `FILM_GRAIN` (variance spatiale + temporelle bornée) et `GLOW_HALATION`.
 */
@RunWith(AndroidJUnit4::class)
class ExpandedTransitionsAndEffectsAndroidTest {

    @Test
    fun newGpuTransitionsRenderDistinctMultiPointAndMaskFramesComparedToDissolve() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "expanded_transitions_test").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val pts = List(36) { i -> i * (1_000_000L / 24L) } // 1.5s @ 24fps

            // Clip A : rouge vif uniforme ; Clip B : bleu vif uniforme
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

            // Clip damier haute fréquence pour différencier ZOOM_BLUR de CROSS_DISSOLVE
            val checkerClip = SyntheticMp4Generator.generateCustomPtsClip(
                outputFile = File(dir, "clip_checker.mp4"),
                width = 480,
                height = 270,
                nominalFps = 24,
                framePtsUs = pts,
                includeAudio = false,
                primaryColor = Color.BLACK,
                secondaryColor = Color.WHITE,
                label = "CHECKER",
                customFrameDrawer = { canvas, w, h ->
                    val paint = Paint()
                    val cell = 24
                    for (y in 0 until h step cell) {
                        for (x in 0 until w step cell) {
                            val isLight = ((x / cell) + (y / cell)) % 2 == 0
                            paint.color = if (isLight) Color.rgb(245, 215, 45) else Color.rgb(20, 20, 25)
                            canvas.drawRect(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat(), paint)
                        }
                    }
                }
            )

            // Clip divisé verticalement (haut très lumineux cyan-blanc, bas bleu sombre) pour LUMA_WIPE
            val lumaSplitClip = SyntheticMp4Generator.generateCustomPtsClip(
                outputFile = File(dir, "clip_luma_split.mp4"),
                width = 480,
                height = 270,
                nominalFps = 24,
                framePtsUs = pts,
                includeAudio = false,
                primaryColor = Color.WHITE,
                secondaryColor = Color.BLUE,
                label = "SPLIT",
                customFrameDrawer = { canvas, w, h ->
                    val paint = Paint()
                    paint.color = Color.rgb(230, 248, 255) // Haut : très clair (~243 luma)
                    canvas.drawRect(0f, 0f, w.toFloat(), h * 0.5f, paint)
                    paint.color = Color.rgb(18, 36, 98) // Bas : sombre (~40 luma)
                    canvas.drawRect(0f, h * 0.5f, w.toFloat(), h.toFloat(), paint)
                }
            )

            val renderer = GlTransitionRenderer(Dispatchers.Default)
            val timestamps5Pts = listOf(20L, 100L, 200L, 300L, 370L) // ~0%, 25%, 50%, 75%, 100% sur 400ms

            suspend fun renderTransition(
                type: TransitionType,
                outFile: File,
                srcA: File = clipA,
                srcB: File = clipB
            ) {
                val res = renderer.renderTransition(
                    TransitionRequest(
                        transitionType = type,
                        outgoingVideoPath = srcA.absolutePath,
                        outgoingStartMs = 900L,
                        outgoingEndMs = 1300L,
                        incomingVideoPath = srcB.absolutePath,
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
            }

            // 1. FADE_WHITE multi-points (0%, 25%, 50%, 75%, 100%) : A rouge -> pic blanc à 50% -> B bleu
            val fadeWhiteOut = File(dir, "fade_white.mp4")
            renderTransition(TransitionType.FADE_WHITE, fadeWhiteOut)
            val fadeFrames = timestamps5Pts.map { t -> extractFrame(fadeWhiteOut, t) }
            try {
                val lumas = fadeFrames.map { sampleRegionRgb(it, 0.35f, 0.35f, 0.65f, 0.65f).luma }
                val rgbStart = sampleRegionRgb(fadeFrames.first(), 0.35f, 0.35f, 0.65f, 0.65f)
                val rgbEnd = sampleRegionRgb(fadeFrames.last(), 0.35f, 0.35f, 0.65f, 0.65f)
                assertThat(rgbStart.r).isGreaterThan(rgbStart.b + 40f)
                assertThat(lumas[2]).isGreaterThan(200f) // Pic blanc à 50%
                assertThat(lumas[2]).isGreaterThan(lumas[1] + 20f)
                assertThat(lumas[2]).isGreaterThan(lumas[3] + 20f)
                assertThat(rgbEnd.b).isGreaterThan(rgbEnd.r + 40f)
            } finally {
                fadeFrames.forEach { it.recycle() }
            }

            // 2. SLIDE_LEFT vs SLIDE_RIGHT multi-points (25%, 50%, 75%) : frontière mobile opposée
            val slideLeftOut = File(dir, "slide_left.mp4")
            val slideRightOut = File(dir, "slide_right.mp4")
            renderTransition(TransitionType.SLIDE_LEFT, slideLeftOut)
            renderTransition(TransitionType.SLIDE_RIGHT, slideRightOut)

            val sl25 = extractFrame(slideLeftOut, 100L)
            val sl50 = extractFrame(slideLeftOut, 200L)
            val sl75 = extractFrame(slideLeftOut, 300L)
            val sr25 = extractFrame(slideRightOut, 100L)
            val sr50 = extractFrame(slideRightOut, 200L)
            val sr75 = extractFrame(slideRightOut, 300L)
            try {
                // À 25%, le quart gauche de SLIDE_LEFT est encore A (rouge), à 75% le centre-gauche est devenu B (bleu)
                assertThat(sampleRegionRgb(sl25, 0.10f, 0.25f, 0.25f, 0.75f).r)
                    .isGreaterThan(sampleRegionRgb(sl25, 0.10f, 0.25f, 0.25f, 0.75f).b + 40f)
                assertThat(sampleRegionRgb(sl50, 0.15f, 0.25f, 0.35f, 0.75f).r)
                    .isGreaterThan(sampleRegionRgb(sl50, 0.15f, 0.25f, 0.35f, 0.75f).b + 40f)
                assertThat(sampleRegionRgb(sl50, 0.65f, 0.25f, 0.85f, 0.75f).b)
                    .isGreaterThan(sampleRegionRgb(sl50, 0.65f, 0.25f, 0.85f, 0.75f).r + 40f)
                assertThat(sampleRegionRgb(sl75, 0.60f, 0.25f, 0.85f, 0.75f).b)
                    .isGreaterThan(sampleRegionRgb(sl75, 0.60f, 0.25f, 0.85f, 0.75f).r + 40f)

                // SLIDE_RIGHT inverse la direction : bleu entre par la gauche
                assertThat(sampleRegionRgb(sr25, 0.70f, 0.25f, 0.90f, 0.75f).r)
                    .isGreaterThan(sampleRegionRgb(sr25, 0.70f, 0.25f, 0.90f, 0.75f).b + 40f)
                assertThat(sampleRegionRgb(sr50, 0.15f, 0.25f, 0.35f, 0.75f).b)
                    .isGreaterThan(sampleRegionRgb(sr50, 0.15f, 0.25f, 0.35f, 0.75f).r + 40f)
                assertThat(sampleRegionRgb(sr50, 0.65f, 0.25f, 0.85f, 0.75f).r)
                    .isGreaterThan(sampleRegionRgb(sr50, 0.65f, 0.25f, 0.85f, 0.75f).b + 40f)
                assertThat(sampleRegionRgb(sr75, 0.15f, 0.25f, 0.45f, 0.75f).b)
                    .isGreaterThan(sampleRegionRgb(sr75, 0.15f, 0.25f, 0.45f, 0.75f).r + 40f)
            } finally {
                listOf(sl25, sl50, sl75, sr25, sr50, sr75).forEach { it.recycle() }
            }

            // 3. ZOOM_BLUR vs CROSS_DISSOLVE sur damier haute fréquence : zoom + flou radial mesurable
            val zoomBlurOut = File(dir, "zoom_blur_checker.mp4")
            val dissolveCheckerRef = File(dir, "dissolve_checker_ref.mp4")
            renderTransition(TransitionType.ZOOM_BLUR, zoomBlurOut, srcA = checkerClip, srcB = clipB)
            renderTransition(TransitionType.CROSS_DISSOLVE, dissolveCheckerRef, srcA = checkerClip, srcB = clipB)

            val zbStart = extractFrame(zoomBlurOut, 20L)
            val zbMid = extractFrame(zoomBlurOut, 200L)
            val zbEnd = extractFrame(zoomBlurOut, 370L)
            val cdMid = extractFrame(dissolveCheckerRef, 200L)
            try {
                val zbStartEdge = sampleEdgeGradientEnergy(zbStart, 0.08f, 0.10f, 0.35f, 0.45f)
                val zbMidEdge = sampleEdgeGradientEnergy(zbMid, 0.08f, 0.10f, 0.35f, 0.45f)
                val cdMidEdge = sampleEdgeGradientEnergy(cdMid, 0.08f, 0.10f, 0.35f, 0.45f)
                val diffVsDissolve = meanAbsPixelDiff(zbMid, cdMid, 0.05f, 0.05f, 0.95f, 0.95f)
                val endRgb = sampleRegionRgb(zbEnd, 0.2f, 0.2f, 0.8f, 0.8f)

                // Le flou radial + zoom modifie nettement les pixels par rapport au fondu simple et atténue la netteté des bords périphériques
                assertThat(diffVsDissolve).isGreaterThan(10f)
                assertThat(zbMidEdge).isLessThan(cdMidEdge * 0.88f)
                assertThat(zbMidEdge).isLessThan(zbStartEdge * 0.75f)
                assertThat(endRgb.b).isGreaterThan(endRgb.r + 40f)
            } finally {
                listOf(zbStart, zbMid, zbEnd, cdMid).forEach { it.recycle() }
            }

            // 4. LUMA_WIPE vs CROSS_DISSOLVE sur clip entrant divisé verticalement (haut très clair, bas sombre)
            val lumaWipeOut = File(dir, "luma_wipe_split.mp4")
            val dissolveSplitRef = File(dir, "dissolve_split_ref.mp4")
            renderTransition(TransitionType.LUMA_WIPE, lumaWipeOut, srcA = clipA, srcB = lumaSplitClip)
            renderTransition(TransitionType.CROSS_DISSOLVE, dissolveSplitRef, srcA = clipA, srcB = lumaSplitClip)

            val lwMid = extractFrame(lumaWipeOut, 140L) // p ~ 0.35 : zones sombres déjà révélées, zones claires encore en A rouge
            val cdSplitMid = extractFrame(dissolveSplitRef, 140L)
            val lwEnd = extractFrame(lumaWipeOut, 370L)
            try {
                // Au même intervalle horizontal X=[0.35..0.55], le haut clair reste rouge (A) alors que le bas sombre montre déjà B
                val lwTop = sampleRegionRgb(lwMid, 0.35f, 0.12f, 0.55f, 0.38f)
                val lwBottom = sampleRegionRgb(lwMid, 0.35f, 0.62f, 0.55f, 0.88f)
                val cdTop = sampleRegionRgb(cdSplitMid, 0.35f, 0.12f, 0.55f, 0.38f)

                assertThat(lwTop.r).isGreaterThan(lwTop.b + 100f)
                assertThat(lwBottom.r).isLessThan(lwTop.r - 70f)
                // Dans CROSS_DISSOLVE au même instant 35%, le haut mélange déjà ~35% du cyan clair entrant (bleu bien plus élevé que lwTop)
                assertThat(cdTop.b).isGreaterThan(lwTop.b + 35f)

                val endTopLuma = sampleRegionRgb(lwEnd, 0.3f, 0.15f, 0.7f, 0.35f).luma
                val endBottomLuma = sampleRegionRgb(lwEnd, 0.3f, 0.65f, 0.7f, 0.85f).luma
                assertThat(endTopLuma).isGreaterThan(170f)
                assertThat(endBottomLuma).isLessThan(90f)
            } finally {
                listOf(lwMid, cdSplitMid, lwEnd).forEach { it.recycle() }
            }

            // 5. GLITCH vs CROSS_DISSOLVE sur damier haute fréquence : décalage de bandes & RGB mesurable à mi-parcours
            val glitchOut = File(dir, "glitch_checker.mp4")
            renderTransition(TransitionType.GLITCH, glitchOut, srcA = checkerClip, srcB = clipB)
            val glStart = extractFrame(glitchOut, 20L)
            val glMid = extractFrame(glitchOut, 200L)
            val glEnd = extractFrame(glitchOut, 370L)
            val cdRefMid = extractFrame(dissolveCheckerRef, 200L)
            try {
                val diffVsDissolve = meanAbsPixelDiff(glMid, cdRefMid, 0.05f, 0.05f, 0.95f, 0.95f)
                assertThat(diffVsDissolve).isGreaterThan(8f)
                val endRgb = sampleRegionRgb(glEnd, 0.2f, 0.2f, 0.8f, 0.8f)
                assertThat(endRgb.b).isGreaterThan(endRgb.r + 40f)
            } finally {
                listOf(glStart, glMid, glEnd, cdRefMid).forEach { it.recycle() }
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

            // 4. FILM_GRAIN : variance spatiale + variation temporelle bornée sur source statique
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
            val fGrainT1 = extractFrame(grainFile, 200L)
            val fGrainT2 = extractFrame(grainFile, 500L)
            val fFlatT1 = extractFrame(neutralGraySource, 200L)
            val fFlatT2 = extractFrame(neutralGraySource, 500L)
            try {
                val stdGrain = sampleLumaStdDev(fGrainT1, 0.62f, 0.18f, 0.84f, 0.40f)
                val stdFlat = sampleLumaStdDev(fFlatT1, 0.62f, 0.18f, 0.84f, 0.40f)
                val temporalDiffGrain = meanAbsPixelDiff(fGrainT1, fGrainT2, 0.62f, 0.18f, 0.84f, 0.40f)
                val temporalDiffBase = meanAbsPixelDiff(fFlatT1, fFlatT2, 0.62f, 0.18f, 0.84f, 0.40f)

                assertThat(stdGrain).isGreaterThan(stdFlat + 3.0f)
                assertThat(temporalDiffBase).isLessThan(1.0f)
                assertThat(temporalDiffGrain).isGreaterThan(1.5f)
                assertThat(temporalDiffGrain).isLessThan(35.0f)
            } finally {
                fGrainT1.recycle()
                fGrainT2.recycle()
                fFlatT1.recycle()
                fFlatT2.recycle()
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

            // 6. LIGHT_LEAK : coin supérieur droit réchauffé (rouge/orange plus élevé que la source neutre)
            val lightLeakFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = neutralGraySource,
                outFile = File(dir, "out_light_leak.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createPostProcessEffect(
                        listOf(VisualEffectSpec(VisualEffectType.LIGHT_LEAK, 1.0f))
                    )
                )
            )
            val fLeak = extractFrame(lightLeakFile, 350L)
            val fLeakBase = extractFrame(neutralGraySource, 350L)
            try {
                val topRightLeak = sampleRegionRgb(fLeak, 0.72f, 0.06f, 0.94f, 0.28f)
                val topRightBase = sampleRegionRgb(fLeakBase, 0.72f, 0.06f, 0.94f, 0.28f)
                assertThat(topRightLeak.r).isGreaterThan(topRightBase.r + 25f)
                assertThat(topRightLeak.r).isGreaterThan(topRightLeak.b + 20f)
            } finally {
                fLeak.recycle()
                fLeakBase.recycle()
            }

            // 7. RGB_SPLIT : coloration chromatique (canaux R/B décalés sur les bords de la barre blanche)
            val rgbSplitFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = neutralGraySource,
                outFile = File(dir, "out_rgb_split.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createPostProcessEffect(
                        listOf(VisualEffectSpec(VisualEffectType.RGB_SPLIT, 1.0f))
                    )
                )
            )
            val fSplit = extractFrame(rgbSplitFile, 300L)
            val fSplitBase = extractFrame(neutralGraySource, 300L)
            try {
                val edgeDiff = meanAbsPixelDiff(fSplit, fSplitBase, 0.44f, 0.25f, 0.56f, 0.75f)
                assertThat(edgeDiff).isGreaterThan(5f)
            } finally {
                fSplit.recycle()
                fSplitBase.recycle()
            }

            // 8. CAMERA_SHAKE : variation temporelle visible sans bords noirs sur source statique
            val shakeFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = neutralGraySource,
                outFile = File(dir, "out_camera_shake.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createPostProcessEffect(
                        listOf(VisualEffectSpec(VisualEffectType.CAMERA_SHAKE, 1.0f))
                    )
                )
            )
            val fShake1 = extractFrame(shakeFile, 200L)
            val fShake2 = extractFrame(shakeFile, 450L)
            try {
                val shakeTemporalDiff = meanAbsPixelDiff(fShake1, fShake2, 0.40f, 0.20f, 0.60f, 0.80f)
                val borderLuma = sampleRegionRgb(fShake1, 0.01f, 0.01f, 0.05f, 0.05f).luma
                assertThat(shakeTemporalDiff).isGreaterThan(2.5f)
                assertThat(borderLuma).isGreaterThan(60f) // Pas de bordure noire accidentelle
            } finally {
                fShake1.recycle()
                fShake2.recycle()
            }

            // 9. FLICKER : modulation lumineuse globale temporelle entre deux instants
            val flickerFile = exportSingleClipWithEffects(
                context = context,
                sourceFile = neutralGraySource,
                outFile = File(dir, "out_flicker.mp4"),
                width = 480,
                height = 270,
                videoEffects = listOfNotNull(
                    CinemaEffectsFactory.createPostProcessEffect(
                        listOf(VisualEffectSpec(VisualEffectType.FLICKER, 1.0f))
                    )
                )
            )
            val fFlicker1 = extractFrame(flickerFile, 200L)
            val fFlicker2 = extractFrame(flickerFile, 260L)
            try {
                val lumaDiff = meanAbsPixelDiff(fFlicker1, fFlicker2, 0.62f, 0.18f, 0.84f, 0.40f)
                assertThat(lumaDiff).isGreaterThan(2.0f)
            } finally {
                fFlicker1.recycle()
                fFlicker2.recycle()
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

    private fun sampleEdgeGradientEnergy(
        bmp: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Float {
        val x0 = (bmp.width * leftFrac).toInt().coerceIn(0, bmp.width - 2)
        val x1 = (bmp.width * rightFrac).toInt().coerceIn(x0 + 1, bmp.width - 1)
        val y0 = (bmp.height * topFrac).toInt().coerceIn(0, bmp.height - 2)
        val y1 = (bmp.height * bottomFrac).toInt().coerceIn(y0 + 1, bmp.height - 1)
        var energySum = 0.0
        var count = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val c = bmp.getPixel(x, y)
                val r = bmp.getPixel(x + 1, y)
                val d = bmp.getPixel(x, y + 1)
                val lc = 0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)
                val lr = 0.2126f * Color.red(r) + 0.7152f * Color.green(r) + 0.0722f * Color.blue(r)
                val ld = 0.2126f * Color.red(d) + 0.7152f * Color.green(d) + 0.0722f * Color.blue(d)
                energySum += abs(lc - lr) + abs(lc - ld)
                count++
            }
        }
        return (energySum / count.coerceAtLeast(1)).toFloat()
    }

    private fun meanAbsPixelDiff(
        a: Bitmap,
        b: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Float {
        val x0 = (a.width * leftFrac).toInt().coerceIn(0, a.width - 1)
        val x1 = (a.width * rightFrac).toInt().coerceIn(x0 + 1, a.width)
        val y0 = (a.height * topFrac).toInt().coerceIn(0, a.height - 1)
        val y1 = (a.height * bottomFrac).toInt().coerceIn(y0 + 1, a.height)
        var diffSum = 0.0
        var count = 0
        for (y in y0 until y1 step 2) {
            for (x in x0 until x1 step 2) {
                val pa = a.getPixel(x, y)
                val pb = b.getPixel(x, y)
                diffSum += (
                    abs(Color.red(pa) - Color.red(pb)) +
                        abs(Color.green(pa) - Color.green(pb)) +
                        abs(Color.blue(pa) - Color.blue(pb))
                    ) / 3.0
                count++
            }
        }
        return (diffSum / count.coerceAtLeast(1)).toFloat()
    }
}
