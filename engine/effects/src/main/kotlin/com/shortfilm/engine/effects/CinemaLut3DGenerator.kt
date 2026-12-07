package com.shortfilm.engine.effects

import com.shortfilm.domain.model.ColorGradingProfile
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Générateur déterministe de LUTs 3D cubiques (17x17x17) au format ARGB_8888
 * consommé par Media3 SingleColorLut.createFromCube().
 */
object CinemaLut3DGenerator {

    const val CUBE_SIZE = 17

    private data class LutCacheKey(
        val profile: ColorGradingProfile,
        val intensityPct: Int
    )

    private val cubeCache = HashMap<LutCacheKey, Array<Array<IntArray>>>()

    @Synchronized
    fun getOrBuildCube(
        profile: ColorGradingProfile,
        intensity: Float = 1.0f
    ): Array<Array<IntArray>> {
        val pct = (intensity.coerceIn(0f, 1f) * 100f).roundToInt()
        return cubeCache.getOrPut(LutCacheKey(profile, pct)) {
            buildCube(profile, pct / 100f)
        }
    }

    internal fun buildCube(
        profile: ColorGradingProfile,
        intensity: Float = 1.0f
    ): Array<Array<IntArray>> {
        val alpha = intensity.coerceIn(0f, 1f)
        val n = CUBE_SIZE
        val maxIdx = (n - 1).toFloat()
        return Array(n) { rIdx ->
            val rIn = rIdx / maxIdx
            Array(n) { gIdx ->
                val gIn = gIdx / maxIdx
                IntArray(n) { bIdx ->
                    val bIn = bIdx / maxIdx
                    val (rGraded, gGraded, bGraded) = transformSample(profile, rIn, gIn, bIn)
                    val rOut = rIn + (rGraded - rIn) * alpha
                    val gOut = gIn + (gGraded - gIn) * alpha
                    val bOut = bIn + (bGraded - bIn) * alpha
                    val ri = (rOut * 255f).roundToInt().coerceIn(0, 255)
                    val gi = (gOut * 255f).roundToInt().coerceIn(0, 255)
                    val bi = (bOut * 255f).roundToInt().coerceIn(0, 255)
                    (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }
        }
    }

    fun transformSample(
        profile: ColorGradingProfile,
        r: Float,
        g: Float,
        b: Float
    ): Triple<Float, Float, Float> {
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val shadowWeight = (1f - luma).pow(1.6f)
        val highlightWeight = luma.pow(1.6f)
        val skinProtect = computeSkinToneProtection(r, g, b, luma)

        val graded = when (profile) {
            ColorGradingProfile.WARM_CINEMA -> {
                val cr = sCurve(r, 1.12f)
                val cg = sCurve(g, 1.08f)
                val cb = sCurve(b, 1.05f)
                // Tons moyens dorés, ombres chaudes profondes
                val rr = cr + 0.045f * highlightWeight + 0.015f * shadowWeight
                val gg = cg + 0.015f * highlightWeight
                val bb = cb - 0.055f * (0.4f + 0.6f * highlightWeight)
                adjustSaturation(rr, gg, bb, 1.08f)
            }
            ColorGradingProfile.TEAL_AND_ORANGE -> {
                val cr = sCurve(r, 1.18f)
                val cg = sCurve(g, 1.12f)
                val cb = sCurve(b, 1.10f)
                // Ombres sarcelle (Teal) + hautes lumières orangées, avec protection des tons chair
                val tealMix = 1f - skinProtect * 0.65f
                val rr = cr - 0.06f * shadowWeight * tealMix + 0.08f * highlightWeight * tealMix
                val gg = cg + 0.02f * shadowWeight * tealMix + 0.015f * highlightWeight
                val bb = cb + 0.09f * shadowWeight * tealMix - 0.07f * highlightWeight * tealMix
                adjustSaturation(rr, gg, bb, 1.14f - skinProtect * 0.08f)
            }
            ColorGradingProfile.VINTAGE_FILM -> {
                // Lift des noirs (noirs délavés argentiques) + chaleur sépia douce
                val liftedR = 0.05f + r * 0.90f
                val liftedG = 0.04f + g * 0.89f
                val liftedB = 0.03f + b * 0.82f
                val cr = sCurve(liftedR, 0.96f)
                val cg = sCurve(liftedG, 0.96f)
                val cb = sCurve(liftedB, 0.92f)
                val rr = cr + 0.04f * highlightWeight
                val gg = cg + 0.02f * shadowWeight
                val bb = cb - 0.03f * highlightWeight
                adjustSaturation(rr, gg, bb, 0.84f)
            }
            ColorGradingProfile.NATURAL_LANDSCAPE -> {
                val cr = sCurve(r, 1.08f)
                val cg = sCurve(g, 1.10f)
                val cb = sCurve(b, 1.10f)
                // Renforcement subtil des verts et bleus naturels sans dénaturer
                val rr = cr
                val gg = cg + 0.025f * (1f - kotlin.math.abs(luma - 0.5f))
                val bb = cb + 0.02f * highlightWeight
                adjustSaturation(rr, gg, bb, 1.12f)
            }
            ColorGradingProfile.MOODY_DARK -> {
                val cr = sCurve(r * 0.92f, 1.24f)
                val cg = sCurve(g * 0.93f, 1.24f)
                val cb = sCurve(b * 0.96f, 1.22f)
                // Contraste élevé, ombres froides ardoise, préservation des chairs
                val coldMix = 1f - skinProtect * 0.6f
                val rr = cr - 0.025f * shadowWeight * coldMix
                val gg = cg - 0.010f * shadowWeight * coldMix
                val bb = cb + 0.035f * shadowWeight * coldMix
                adjustSaturation(rr, gg, bb, 0.82f + skinProtect * 0.12f)
            }
            ColorGradingProfile.CLEAN_COMMERCIAL -> {
                val cr = sCurve(r * 1.02f, 1.09f)
                val cg = sCurve(g * 1.02f, 1.09f)
                val cb = sCurve(b * 1.03f, 1.09f)
                adjustSaturation(cr, cg, cb, 1.06f)
            }
            ColorGradingProfile.BLACK_AND_WHITE -> {
                val contrasted = sCurve(luma, 1.18f)
                Triple(contrasted, contrasted, contrasted)
            }
            ColorGradingProfile.SEPIA -> {
                val mono = sCurve(luma, 1.08f)
                val sr = (mono * 1.14f + 0.045f).coerceIn(0f, 1f)
                val sg = (mono * 0.93f + 0.020f).coerceIn(0f, 1f)
                val sb = (mono * 0.68f).coerceIn(0f, 1f)
                Triple(sr, sg, sb)
            }
        }
        return applyHighlightRollOff(graded.first, graded.second, graded.third)
    }

    /** Protège les teintes chaudes naturelles des visages (r > g > b en luminance moyenne). */
    private fun computeSkinToneProtection(r: Float, g: Float, b: Float, luma: Float): Float {
        if (r <= g || g <= b || luma !in 0.18f..0.82f) return 0f
        val redGreenDelta = (r - g).coerceIn(0f, 0.35f) / 0.35f
        val greenBlueDelta = (g - b).coerceIn(0f, 0.35f) / 0.35f
        return (redGreenDelta * greenBlueDelta * 2.2f).coerceIn(0f, 1f)
    }

    /** Soft-knee roll-off préservant les détails au-dessus de 0.85 après conversion HDR -> SDR. */
    private fun applyHighlightRollOff(r: Float, g: Float, b: Float): Triple<Float, Float, Float> =
        Triple(rollOffChannel(r), rollOffChannel(g), rollOffChannel(b))

    private fun rollOffChannel(v: Float): Float {
        val c = v.coerceIn(0f, 1f)
        val knee = 0.86f
        if (c <= knee) return c
        val excess = (c - knee) / (1f - knee)
        return (knee + (1f - knee) * (excess / (1f + 0.25f * excess))).coerceIn(0f, 1f)
    }

    private fun sCurve(x: Float, contrast: Float): Float {
        val c = x.coerceIn(0f, 1f)
        val centered = (c - 0.5f) * contrast + 0.5f
        // Courbe sigmoïde douce mélangée
        val smooth = c * c * (3f - 2f * c)
        return (centered * 0.7f + smooth * 0.3f).coerceIn(0f, 1f)
    }

    private fun adjustSaturation(
        r: Float,
        g: Float,
        b: Float,
        sat: Float
    ): Triple<Float, Float, Float> {
        val rc = r.coerceIn(0f, 1f)
        val gc = g.coerceIn(0f, 1f)
        val bc = b.coerceIn(0f, 1f)
        val lum = 0.2126f * rc + 0.7152f * gc + 0.0722f * bc
        return Triple(
            (lum + (rc - lum) * sat).coerceIn(0f, 1f),
            (lum + (gc - lum) * sat).coerceIn(0f, 1f),
            (lum + (bc - lum) * sat).coerceIn(0f, 1f)
        )
    }
}
