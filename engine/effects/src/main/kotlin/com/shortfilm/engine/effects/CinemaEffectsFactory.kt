package com.shortfilm.engine.effects

import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.OverlaySettings
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SpeedChangingAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.SingleColorLut
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import com.google.common.collect.ImmutableList
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.engine.timeline.SpeedCurveCalculator

/**
 * Presets typographiques visuels associés à `renderProfiles.*.titleTypography`.
 */
enum class TitleTypographyPreset {
    CINEMA_SERIF,
    MODERN_BOLD,
    EDITORIAL_CLEAN;

    companion object {
        fun fromName(raw: String): TitleTypographyPreset {
            val v = raw.trim().lowercase()
            return when {
                v.isEmpty() -> EDITORIAL_CLEAN
                v.contains("sans") || v.contains("bold") || v.contains("impact") ||
                    v.contains("reel") || v.contains("street") || v.contains("futura") ||
                    v.contains("condensed") || v.contains("kinetic") -> MODERN_BOLD
                v.contains("serif") || v.contains("classique") || v.contains("auteur") ||
                    v.contains("bistro") || v.contains("noir") || v.contains("album") ||
                    v.contains("souvenir") || v.contains("voyage") -> CINEMA_SERIF
                else -> EDITORIAL_CLEAN
            }
        }
    }
}

@OptIn(UnstableApi::class)
object CinemaEffectsFactory {

    /**
     * Crée la LUT 3D cubique (17x17x17) correspondant au profil d'étalonnage demandé et son intensité.
     * Retourne `null` lorsque [intensity] <= 0.005f pour éviter une passe inutile.
     */
    fun createLut3DEffect(
        profile: ColorGradingProfile,
        intensity: Float = 1.0f
    ): Effect? {
        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped <= 0.005f) return null
        val cube = CinemaLut3DGenerator.getOrBuildCube(profile, clamped)
        return SingleColorLut.createFromCube(cube)
    }

    /**
     * Construit l'effet GPU passe unique regroupant grain, vignettage, halo lumineux,
     * fuite de lumière, secousse légère, aberration RGB et scintillement,
     * ou `null` si aucun effet n'a d'intensité active.
     */
    fun createPostProcessEffect(effects: List<VisualEffectSpec>): Effect? {
        if (effects.isEmpty()) return null
        fun maxOfType(type: VisualEffectType): Float =
            effects.filter { it.type == type }.maxOfOrNull { it.clampedIntensity } ?: 0f

        val grain = maxOfType(VisualEffectType.FILM_GRAIN)
        val vignette = maxOfType(VisualEffectType.VIGNETTE)
        val glow = maxOfType(VisualEffectType.GLOW_HALATION)
        val lightLeak = maxOfType(VisualEffectType.LIGHT_LEAK)
        val cameraShake = maxOfType(VisualEffectType.CAMERA_SHAKE)
        val rgbSplit = maxOfType(VisualEffectType.RGB_SPLIT)
        val flicker = maxOfType(VisualEffectType.FLICKER)

        val effect = CinemaPostProcessGlEffect(
            grainIntensity = grain,
            vignetteIntensity = vignette,
            glowIntensity = glow,
            lightLeakIntensity = lightLeak,
            cameraShakeIntensity = cameraShake,
            rgbSplitIntensity = rgbSplit,
            flickerIntensity = flicker
        )
        return if (effect.isNoOp(1080, 1920)) null else effect
    }

    /**
     * Construit le SpeedProvider déterministe (ralenti 0.5x ou speed ramping 1.5x -> 0.5x -> 1.5x)
     * et retourne les effets vidéo (et audio si [keepOriginalAudio] est vrai).
     */
    fun createSpeedEffects(
        sourceClipDurationMs: Long,
        speedProfile: SpeedProfile,
        keepOriginalAudio: Boolean
    ): Pair<List<AudioProcessor>, List<Effect>> {
        if (speedProfile == SpeedProfile.NORMAL) {
            return emptyList<AudioProcessor>() to emptyList()
        }

        val provider = object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float {
                val timeMs = (timeUs / 1000L).coerceAtLeast(0L)
                return SpeedCurveCalculator.speedAtSourceTimeMs(sourceClipDurationMs, speedProfile, timeMs)
            }

            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
                val timeMs = (timeUs / 1000L).coerceAtLeast(0L)
                val nextMs = SpeedCurveCalculator.nextSpeedChangeSourceTimeMs(
                    sourceClipDurationMs,
                    speedProfile,
                    timeMs
                ) ?: return C.TIME_UNSET
                return nextMs * 1000L
            }
        }

        return if (keepOriginalAudio) {
            listOf(SpeedChangingAudioProcessor(provider)) to listOf(SpeedChangeEffect(provider))
        } else {
            emptyList<AudioProcessor>() to listOf(SpeedChangeEffect(provider))
        }
    }

    /**
     * Effet combiné de fondus (entrée / sortie) et de souffle lumineux sur transitions avancées
     * (Cross Dissolve, Whip Pan, Match Cut, Fade to Black) sans allocation mémoire par frame.
     */
    fun createClipFadeAndTransitionMatrixEffect(
        outputDurationMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long,
        transitionOut: TransitionType
    ): RgbMatrix {
        val identity = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        val scratch = FloatArray(16)
        val clipDurUs = (outputDurationMs * 1000L).coerceAtLeast(1_000L)
        val fadeInUs = fadeInMs * 1000L
        val fadeOutUs = fadeOutMs * 1000L
        val whipTailUs = if (transitionOut == TransitionType.WHIP_PAN) 160_000L.coerceAtMost(clipDurUs / 4L) else 0L
        var firstPtsUs = Long.MIN_VALUE

        return RgbMatrix { presentationTimeUs, _ ->
            if (firstPtsUs == Long.MIN_VALUE || presentationTimeUs < firstPtsUs) {
                firstPtsUs = presentationTimeUs
            }
            val localUs = (presentationTimeUs - firstPtsUs).coerceAtLeast(0L)

            val fadeFactor = when {
                fadeInUs > 0L && localUs < fadeInUs ->
                    (localUs.toFloat() / fadeInUs.toFloat()).coerceIn(0f, 1f)
                fadeOutUs > 0L && localUs > (clipDurUs - fadeOutUs) -> {
                    val rem = (clipDurUs - localUs).coerceAtLeast(0L)
                    (rem.toFloat() / fadeOutUs.toFloat()).coerceIn(0f, 1f)
                }
                else -> 1f
            }

            // Léger boost d'exposition sur la queue d'un Whip Pan pour accentuer l'effet de mouvement rapide
            val whipProgress = if (whipTailUs > 0L && localUs > (clipDurUs - whipTailUs)) {
                ((localUs - (clipDurUs - whipTailUs)).toFloat() / whipTailUs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            if (fadeFactor >= 0.999f && whipProgress <= 0.001f) {
                identity
            } else {
                val gain = fadeFactor * (1f + whipProgress * 0.25f)
                for (i in 0 until 15) {
                    scratch[i] = identity[i] * gain
                }
                if (whipProgress > 0.001f) {
                    val flash = whipProgress * 0.08f * fadeFactor
                    scratch[12] = flash
                    scratch[13] = flash
                    scratch[14] = flash
                }
                scratch[15] = 1f
                scratch
            }
        }
    }

    /**
     * Effet géométrique directionnel pour Whip Pan non ponté.
     * MATCH_CUT repose désormais exclusivement sur la qualification cadrage/luminance réelle
     * sans faux zoom générique.
     */
    fun createDynamicTransitionGeometryEffect(
        outputDurationMs: Long,
        transitionIn: TransitionType,
        transitionOut: TransitionType,
        whipPanAxisX: Float = -1f,
        whipPanAxisY: Float = 0f
    ): Effect? {
        val hasIn = transitionIn == TransitionType.WHIP_PAN
        val hasOut = transitionOut == TransitionType.WHIP_PAN
        if (!hasIn && !hasOut) return null

        val clipDurUs = (outputDurationMs * 1000L).coerceAtLeast(1_000L)
        val inWindowUs = 150_000L.coerceAtMost(clipDurUs / 4L)
        val outWindowUs = 160_000L.coerceAtMost(clipDurUs / 4L)
        val matrix = Matrix()
        var firstPtsUs = Long.MIN_VALUE

        return MatrixTransformation { presentationTimeUs ->
            if (firstPtsUs == Long.MIN_VALUE || presentationTimeUs < firstPtsUs) {
                firstPtsUs = presentationTimeUs
            }
            val localUs = (presentationTimeUs - firstPtsUs).coerceAtLeast(0L)
            matrix.reset()

            if (hasIn && localUs < inWindowUs) {
                val t = 1f - (localUs.toFloat() / inWindowUs.toFloat()).coerceIn(0f, 1f)
                val eased = t * t
                val scale = 1f + 0.14f * eased
                matrix.setScale(scale, scale)
                matrix.postTranslate(-whipPanAxisX * 0.18f * eased, -whipPanAxisY * 0.18f * eased)
            } else if (hasOut && localUs > clipDurUs - outWindowUs) {
                val t = ((localUs - (clipDurUs - outWindowUs)).toFloat() / outWindowUs.toFloat()).coerceIn(0f, 1f)
                val eased = t * t
                val scale = 1f + 0.16f * eased
                matrix.setScale(scale, scale)
                matrix.postTranslate(whipPanAxisX * 0.22f * eased, whipPanAxisY * 0.22f * eased)
            }
            matrix
        }
    }

    fun createPresentationCropEffect(outputWidth: Int, outputHeight: Int): Effect =
        Presentation.createForWidthAndHeight(
            outputWidth,
            outputHeight,
            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        )

    /**
     * Crée le titre d'ouverture.
     * IMPORTANT : TextOverlay.getText() ne doit JAMAIS retourner une chaîne vide (""),
     * sinon StaticLayout mesure width=0 et Bitmap.createBitmap(0, h) lève IllegalArgumentException.
     */
    fun createOpeningTitleOverlayEffect(
        titleText: String,
        subtitleText: String,
        visibleEndMs: Long,
        titleTypography: String = ""
    ): Effect {
        val spannable = buildTitleSpannable(titleText, subtitleText, titleTypography)
        val endUs = (visibleEndMs * 1000L).coerceAtLeast(600_000L)

        val hiddenSettings = StaticOverlaySettings.Builder()
            .setAlphaScale(0f)
            .setScale(0.75f, 0.75f)
            .setBackgroundFrameAnchor(0f, 0.58f)
            .build()

        var firstPtsUs = Long.MIN_VALUE

        val overlay = object : TextOverlay() {
            override fun getText(presentationTimeUs: Long): SpannableString = spannable

            override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                if (firstPtsUs == Long.MIN_VALUE || presentationTimeUs < firstPtsUs) {
                    firstPtsUs = presentationTimeUs
                }
                val localUs = (presentationTimeUs - firstPtsUs).coerceAtLeast(0L)

                if (localUs < 100_000L || localUs > endUs) {
                    return hiddenSettings
                }

                val alpha = when {
                    localUs < 450_000L -> (localUs - 100_000L) / 350_000f
                    localUs > endUs - 400_000L -> (endUs - localUs) / 400_000f
                    else -> 1f
                }.coerceIn(0f, 1f)

                return StaticOverlaySettings.Builder()
                    .setAlphaScale(alpha)
                    .setScale(0.75f, 0.75f)
                    .setBackgroundFrameAnchor(0f, 0.58f)
                    .build()
            }
        }

        return OverlayEffect(ImmutableList.of<TextureOverlay>(overlay))
    }

    /**
     * Crée un carton de fin discret centré dans les dernières secondes du dernier plan.
     */
    fun createClosingTitleOverlayEffect(
        titleText: String,
        subtitleText: String,
        clipDurationMs: Long,
        titleTypography: String = ""
    ): Effect {
        val spannable = buildTitleSpannable(titleText, subtitleText, titleTypography)
        val clipUs = (clipDurationMs * 1_000L).coerceAtLeast(800_000L)
        val startUs = (clipUs - 1_800_000L).coerceAtLeast(150_000L)
        val endUs = (clipUs - 100_000L).coerceAtLeast(startUs + 400_000L)

        val hiddenSettings = StaticOverlaySettings.Builder()
            .setAlphaScale(0f)
            .setScale(0.74f, 0.74f)
            .setBackgroundFrameAnchor(0f, 0f)
            .build()

        var firstPtsUs = Long.MIN_VALUE

        val overlay = object : TextOverlay() {
            override fun getText(presentationTimeUs: Long): SpannableString = spannable

            override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                if (firstPtsUs == Long.MIN_VALUE || presentationTimeUs < firstPtsUs) {
                    firstPtsUs = presentationTimeUs
                }
                val localUs = (presentationTimeUs - firstPtsUs).coerceAtLeast(0L)
                if (localUs < startUs || localUs > endUs) {
                    return hiddenSettings
                }

                val alpha = when {
                    localUs < startUs + 350_000L -> (localUs - startUs) / 350_000f
                    localUs > endUs - 250_000L -> (endUs - localUs) / 250_000f
                    else -> 1f
                }.coerceIn(0f, 1f)

                return StaticOverlaySettings.Builder()
                    .setAlphaScale(alpha)
                    .setScale(0.74f, 0.74f)
                    .setBackgroundFrameAnchor(0f, 0f)
                    .build()
            }
        }

        return OverlayEffect(ImmutableList.of<TextureOverlay>(overlay))
    }

    private fun buildTitleSpannable(
        titleText: String,
        subtitleText: String,
        titleTypography: String
    ): SpannableString {
        val preset = TitleTypographyPreset.fromName(titleTypography)
        val rawTitle = titleText.trim().ifEmpty { "SHORT FILM" }
        val formattedTitle = when (preset) {
            TitleTypographyPreset.CINEMA_SERIF ->
                if (rawTitle.length <= 20) rawTitle.uppercase().toCharArray().joinToString(" ") else rawTitle
            TitleTypographyPreset.MODERN_BOLD -> rawTitle.uppercase()
            TitleTypographyPreset.EDITORIAL_CLEAN -> rawTitle
        }
        val safeSub = subtitleText.trim()
        val fullText = if (safeSub.isNotEmpty()) "$formattedTitle\n$safeSub" else formattedTitle

        val (typefaceFamily, titleStyle, titleRelSize, subtitleColor) = when (preset) {
            TitleTypographyPreset.CINEMA_SERIF -> QuadStyle(
                family = "serif",
                style = Typeface.NORMAL,
                size = 0.56f,
                subtitleColor = Color.argb(235, 232, 168, 56) // Or cinéma
            )
            TitleTypographyPreset.MODERN_BOLD -> QuadStyle(
                family = "sans-serif-black",
                style = Typeface.BOLD,
                size = 0.66f,
                subtitleColor = Color.argb(235, 45, 212, 191) // Sarcelle dynamique
            )
            TitleTypographyPreset.EDITORIAL_CLEAN -> QuadStyle(
                family = "sans-serif",
                style = Typeface.BOLD,
                size = 0.60f,
                subtitleColor = Color.argb(225, 226, 232, 240)
            )
        }

        return SpannableString(fullText).apply {
            setSpan(
                TypefaceSpan(typefaceFamily),
                0,
                fullText.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                ForegroundColorSpan(Color.WHITE),
                0,
                formattedTitle.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                StyleSpan(titleStyle),
                0,
                formattedTitle.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                RelativeSizeSpan(titleRelSize),
                0,
                formattedTitle.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            if (safeSub.isNotEmpty()) {
                val subStart = formattedTitle.length + 1
                setSpan(
                    RelativeSizeSpan(0.34f),
                    subStart,
                    fullText.length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                setSpan(
                    ForegroundColorSpan(subtitleColor),
                    subStart,
                    fullText.length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
    }

    private data class QuadStyle(
        val family: String,
        val style: Int,
        val size: Float,
        val subtitleColor: Int
    )
}
