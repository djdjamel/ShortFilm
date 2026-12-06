package com.shortfilm.engine.analyzer

import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.NormalizedBoundingBox
import com.shortfilm.domain.model.ShotType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

data class OfflineFramingReport(
    val framingScoreNorm: Float,
    val estimatedHorizonTiltDeg: Float?
)

/**
 * 5-dimension offline framing evaluator:
 * 1. Real ML Kit subject coordinates (never replaced or diluted by ROI contrast when detected)
 * 2. Relative subject scale adequacy for [ShotType]
 * 3. Rule-based composition alignment ([FramingGuide])
 * 4. Balanced tonal/structural scene composition fallback for landscapes & no-subject scenes
 * 5. Real dominant Sobel horizon tilt angle estimation (`HORIZON_LEVEL`)
 */
object OfflineFramingEvaluator {

    private val THIRDS_POINTS = listOf(
        1f / 3f to 1f / 3f,
        2f / 3f to 1f / 3f,
        1f / 3f to 2f / 3f,
        2f / 3f to 2f / 3f
    )

    fun evaluate(
        lumaGrid64: IntArray,
        framingGuide: FramingGuide,
        shotType: ShotType,
        detectedSubjectBox: NormalizedBoundingBox?
    ): OfflineFramingReport {
        val horizonTilt = if (framingGuide == FramingGuide.HORIZON_LEVEL) {
            estimateHorizonTiltDegrees(lumaGrid64)
        } else {
            null
        }

        if (framingGuide == FramingGuide.HORIZON_LEVEL && horizonTilt != null) {
            val tiltScore = scoreHorizonTilt(horizonTilt)
            val compositionScore = evaluateGeneralComposition(lumaGrid64)
            return OfflineFramingReport(
                framingScoreNorm = (tiltScore * 0.75f + compositionScore * 0.25f).coerceIn(0f, 1f),
                estimatedHorizonTiltDeg = horizonTilt
            )
        }

        if (detectedSubjectBox != null) {
            val placementScore = scoreSubjectPlacement(detectedSubjectBox, framingGuide)
            val sizeScore = scoreSubjectScaleForShotType(detectedSubjectBox.areaFraction, shotType)
            return OfflineFramingReport(
                framingScoreNorm = (placementScore * 0.65f + sizeScore * 0.35f).coerceIn(0f, 1f),
                estimatedHorizonTiltDeg = horizonTilt
            )
        }

        // No discrete ML Kit subject (landscape, architecture, abstract scene):
        // score general tonal/third balance instead of penalizing contrast outside central ROI.
        val compositionScore = evaluateGeneralComposition(lumaGrid64)
        return OfflineFramingReport(
            framingScoreNorm = compositionScore,
            estimatedHorizonTiltDeg = horizonTilt
        )
    }

    fun scoreSubjectPlacement(
        box: NormalizedBoundingBox,
        framingGuide: FramingGuide
    ): Float {
        val cx = box.centerX
        val cy = box.centerY
        return when (framingGuide) {
            FramingGuide.CENTER_SUBJECT,
            FramingGuide.CLOSE_DETAIL -> {
                val dist = hypot(cx - 0.5f, cy - 0.5f)
                (1f - dist * 1.6f).coerceIn(0.25f, 1f)
            }
            FramingGuide.RULE_OF_THIRDS,
            FramingGuide.LEADING_LINES -> {
                val minDist = THIRDS_POINTS.minOf { (px, py) -> hypot(cx - px, cy - py) }
                (1f - minDist * 1.55f).coerceIn(0.25f, 1f)
            }
            FramingGuide.HORIZON_LEVEL -> {
                val verticalBalanced = if (cy in 0.26f..0.76f) 0.92f else 0.55f
                val horizontalBalanced = (1f - abs(cx - 0.5f) * 0.9f).coerceIn(0.4f, 1f)
                (verticalBalanced * 0.6f + horizontalBalanced * 0.4f).coerceIn(0.3f, 1f)
            }
        }
    }

    fun scoreSubjectScaleForShotType(
        areaFraction: Float,
        shotType: ShotType
    ): Float {
        val (idealMin, idealMax) = when (shotType) {
            ShotType.CLOSE_UP, ShotType.DETAIL -> 0.14f to 0.70f
            ShotType.MEDIUM -> 0.06f to 0.48f
            ShotType.WIDE -> 0.015f to 0.30f
        }
        return when {
            areaFraction in idealMin..idealMax -> 1.0f
            areaFraction < idealMin -> (areaFraction / idealMin.coerceAtLeast(0.01f)).coerceIn(0.25f, 0.95f)
            else -> (1f - (areaFraction - idealMax) * 1.1f).coerceIn(0.35f, 0.95f)
        }
    }

    fun evaluateGeneralComposition(lumaGrid64: IntArray): Float {
        val n = FrameMotionAnalyzer.GRID_SIZE
        if (lumaGrid64.size != n * n) return 0.70f
        val oneThirdRows = n / 3
        val twoThirdRows = (2 * n) / 3
        var upperSum = 0L
        var midSum = 0L
        var lowerSum = 0L
        var upperCount = 0
        var midCount = 0
        var lowerCount = 0

        for (y in 0 until n) {
            for (x in 0 until n) {
                val v = lumaGrid64[y * n + x]
                when {
                    y < oneThirdRows -> { upperSum += v; upperCount++ }
                    y < twoThirdRows -> { midSum += v; midCount++ }
                    else -> { lowerSum += v; lowerCount++ }
                }
            }
        }
        val upperMean = upperSum.toFloat() / upperCount.coerceAtLeast(1)
        val midMean = midSum.toFloat() / midCount.coerceAtLeast(1)
        val lowerMean = lowerSum.toFloat() / lowerCount.coerceAtLeast(1)
        // Reward scenes with natural tonal depth between sky/midground/foreground without extremes
        val separation = abs(upperMean - lowerMean) / 140f
        val midPresence = (1f - abs(midMean - 122f) / 150f).coerceIn(0.3f, 1f)
        return (0.55f + 0.25f * separation.coerceIn(0f, 1f) + 0.20f * midPresence).coerceIn(0.35f, 0.95f)
    }

    /**
     * Estimates the dominant near-horizontal line inclination in degrees (`-35°..+35°`) using 3×3
     * Sobel gradients on the `64×64` luma grid (`0°` = flat level horizon).
     */
    fun estimateHorizonTiltDegrees(lumaGrid64: IntArray): Float? {
        val n = FrameMotionAnalyzer.GRID_SIZE
        if (lumaGrid64.size != n * n) return null

        var weightedSin = 0.0
        var weightedCos = 0.0
        var totalWeight = 0.0

        for (y in 4 until n - 4) {
            for (x in 4 until n - 4) {
                val gx = (
                    -lumaGrid64[(y - 1) * n + x - 1] + lumaGrid64[(y - 1) * n + x + 1] -
                        2 * lumaGrid64[y * n + x - 1] + 2 * lumaGrid64[y * n + x + 1] -
                        lumaGrid64[(y + 1) * n + x - 1] + lumaGrid64[(y + 1) * n + x + 1]
                    ).toDouble()
                val gy = (
                    -lumaGrid64[(y - 1) * n + x - 1] - 2 * lumaGrid64[(y - 1) * n + x] - lumaGrid64[(y - 1) * n + x + 1] +
                        lumaGrid64[(y + 1) * n + x - 1] + 2 * lumaGrid64[(y + 1) * n + x] + lumaGrid64[(y + 1) * n + x + 1]
                    ).toDouble()

                val mag = hypot(gx, gy)
                if (mag < 40.0) continue

                // Edge tangent is perpendicular to gradient; for a near-horizontal edge |gy| > |gx|
                var edgeAngleDeg = Math.toDegrees(atan2(-gx, gy))
                if (edgeAngleDeg > 90.0) edgeAngleDeg -= 180.0
                if (edgeAngleDeg < -90.0) edgeAngleDeg += 180.0
                if (abs(edgeAngleDeg) <= 30.0) {
                    val rad = Math.toRadians(edgeAngleDeg)
                    weightedSin += mag * kotlin.math.sin(rad)
                    weightedCos += mag * kotlin.math.cos(rad)
                    totalWeight += mag
                }
            }
        }
        if (totalWeight <= 0.0) return null
        return Math.toDegrees(atan2(weightedSin, weightedCos)).toFloat()
    }

    fun scoreHorizonTilt(tiltDeg: Float): Float {
        val absTilt = abs(tiltDeg)
        return when {
            absTilt <= 2.5f -> (1.0f - (absTilt / 2.5f) * 0.10f).coerceIn(0.90f, 1.0f)
            absTilt <= 6.0f -> (0.88f - ((absTilt - 2.5f) / 3.5f) * 0.25f).coerceIn(0.60f, 0.88f)
            else -> (0.58f - ((absTilt - 6.0f) / 14.0f) * 0.40f).coerceIn(0.18f, 0.58f)
        }
    }
}
