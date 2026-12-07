package com.shortfilm.core.camera

import kotlin.math.sqrt

enum class FrameRateQualificationVerdict {
    PASSED,
    INCONCLUSIVE_LOW_LIGHT_VFR,
    INCONCLUSIVE_THERMAL_THROTTLED,
    FAILED_RECORDING
}

data class FrameRateQualificationThresholds(
    val minEffectiveFps: Double,
    val maxDroppedFrameRatio: Double,
    val maxIrregularIntervalRatio: Double,
    val maxAllowedIntervalMs: Double,
    val minSpanRatio: Double
) {
    companion object {
        const val THERMAL_STATUS_SEVERE = 4
        const val LOW_LIGHT_LUMA_THRESHOLD = 55.0

        fun forTargetFps(targetFps: Int): FrameRateQualificationThresholds {
            val safeTarget = targetFps.coerceAtLeast(1)
            val expectedPeriodMs = 1_000.0 / safeTarget.toDouble()
            return FrameRateQualificationThresholds(
                minEffectiveFps = safeTarget * 0.90,
                maxDroppedFrameRatio = 0.05,
                maxIrregularIntervalRatio = 0.10,
                maxAllowedIntervalMs = expectedPeriodMs * 3.0,
                minSpanRatio = 0.80
            )
        }
    }
}

data class CameraCaptureTimingMetrics(
    val targetFps: Int,
    val actualFrames: Int,
    val ptsSpanMs: Long,
    val effectiveFps: Double,
    val minIntervalMs: Double,
    val medianIntervalMs: Double,
    val p95IntervalMs: Double,
    val maxIntervalMs: Double,
    val droppedIntervalsCount: Int,
    val droppedFrameRatio: Double,
    val irregularIntervalsCount: Int,
    val irregularIntervalRatio: Double,
    val intervalCoefficientOfVariation: Double,
    val meanLuma: Double?,
    val maxThermalStatus: Int,
    val thresholds: FrameRateQualificationThresholds,
    val verdict: FrameRateQualificationVerdict,
    val reason: String
)

/**
 * Évaluateur pur Kotlin mesurant la cadence réelle obtenue à partir des `presentationTimeUs`
 * extraits d'un MP4 enregistré par CameraX, avec détection des drops, gigue d'intervalles,
 * limitation thermique et allongement d'exposition en basse lumière (VFR).
 */
object CameraFrameRateQualificationAnalyzer {

    fun evaluate(
        targetFps: Int,
        requestedDurationMs: Long,
        ptsUsList: List<Long>,
        meanLuma: Double?,
        maxThermalStatus: Int
    ): CameraCaptureTimingMetrics {
        val thresholds = FrameRateQualificationThresholds.forTargetFps(targetFps)
        val sortedPts = ptsUsList.filter { it >= 0L }.sorted()
        if (sortedPts.size < 2 || sortedPts.last() <= sortedPts.first()) {
            return CameraCaptureTimingMetrics(
                targetFps = targetFps,
                actualFrames = sortedPts.size,
                ptsSpanMs = 0L,
                effectiveFps = 0.0,
                minIntervalMs = 0.0,
                medianIntervalMs = 0.0,
                p95IntervalMs = 0.0,
                maxIntervalMs = 0.0,
                droppedIntervalsCount = 0,
                droppedFrameRatio = 1.0,
                irregularIntervalsCount = 0,
                irregularIntervalRatio = 1.0,
                intervalCoefficientOfVariation = 0.0,
                meanLuma = meanLuma,
                maxThermalStatus = maxThermalStatus,
                thresholds = thresholds,
                verdict = FrameRateQualificationVerdict.FAILED_RECORDING,
                reason = "Insufficient valid presentation timestamps (${sortedPts.size})"
            )
        }

        val spanUs = sortedPts.last() - sortedPts.first()
        val ptsSpanMs = spanUs / 1_000L
        val effectiveFps = ((sortedPts.size - 1) * 1_000_000.0) / spanUs.toDouble()

        val intervalsMs = DoubleArray(sortedPts.size - 1) { i ->
            (sortedPts[i + 1] - sortedPts[i]) / 1_000.0
        }
        val sortedIntervals = intervalsMs.sortedArray()
        val minInterval = sortedIntervals.first()
        val medianInterval = sortedIntervals[sortedIntervals.size / 2]
        val p95Idx = ((sortedIntervals.size - 1) * 0.95).toInt().coerceIn(0, sortedIntervals.lastIndex)
        val p95Interval = sortedIntervals[p95Idx]
        val maxInterval = sortedIntervals.last()

        val expectedPeriodMs = 1_000.0 / targetFps.coerceAtLeast(1).toDouble()
        val droppedCount = intervalsMs.count { it > expectedPeriodMs * 1.5 }
        val irregularCount = intervalsMs.count { it < expectedPeriodMs * 0.65 || it > expectedPeriodMs * 1.35 }
        val droppedRatio = droppedCount.toDouble() / intervalsMs.size.toDouble()
        val irregularRatio = irregularCount.toDouble() / intervalsMs.size.toDouble()

        val meanInterval = intervalsMs.average()
        var sqSum = 0.0
        for (dt in intervalsMs) {
            val d = dt - meanInterval
            sqSum += d * d
        }
        val stdInterval = sqrt(sqSum / intervalsMs.size.toDouble())
        val cv = if (meanInterval > 0.0) stdInterval / meanInterval else 0.0

        val minRequiredSpanMs = (requestedDurationMs * thresholds.minSpanRatio).toLong()
        val failures = buildList {
            if (effectiveFps < thresholds.minEffectiveFps) {
                add("effectiveFps=${"%.2f".format(effectiveFps)} < ${"%.1f".format(thresholds.minEffectiveFps)}")
            }
            if (droppedRatio > thresholds.maxDroppedFrameRatio) {
                add("droppedRatio=${"%.3f".format(droppedRatio)} > ${thresholds.maxDroppedFrameRatio}")
            }
            if (irregularRatio > thresholds.maxIrregularIntervalRatio) {
                add("irregularRatio=${"%.3f".format(irregularRatio)} > ${thresholds.maxIrregularIntervalRatio}")
            }
            if (maxInterval > thresholds.maxAllowedIntervalMs) {
                add("maxIntervalMs=${"%.1f".format(maxInterval)} > ${"%.1f".format(thresholds.maxAllowedIntervalMs)}")
            }
            if (ptsSpanMs < minRequiredSpanMs) {
                add("ptsSpanMs=$ptsSpanMs < $minRequiredSpanMs")
            }
        }

        val (verdict, reason) = if (failures.isEmpty()) {
            FrameRateQualificationVerdict.PASSED to "All $targetFps FPS timing & drop criteria met"
        } else {
            val summary = failures.joinToString("; ")
            when {
                maxThermalStatus >= FrameRateQualificationThresholds.THERMAL_STATUS_SEVERE ->
                    FrameRateQualificationVerdict.INCONCLUSIVE_THERMAL_THROTTLED to
                        "Thermal throttling (status=$maxThermalStatus): $summary"
                meanLuma != null &&
                    meanLuma < FrameRateQualificationThresholds.LOW_LIGHT_LUMA_THRESHOLD &&
                    cv < 0.25 &&
                    maxInterval < 350.0 &&
                    effectiveFps >= 4.0 ->
                    FrameRateQualificationVerdict.INCONCLUSIVE_LOW_LIGHT_VFR to
                        "Low-light auto-exposure VFR (luma=${"%.1f".format(meanLuma)}, cv=${"%.2f".format(cv)}): $summary"
                else ->
                    FrameRateQualificationVerdict.FAILED_RECORDING to summary
            }
        }

        return CameraCaptureTimingMetrics(
            targetFps = targetFps,
            actualFrames = sortedPts.size,
            ptsSpanMs = ptsSpanMs,
            effectiveFps = effectiveFps,
            minIntervalMs = minInterval,
            medianIntervalMs = medianInterval,
            p95IntervalMs = p95Interval,
            maxIntervalMs = maxInterval,
            droppedIntervalsCount = droppedCount,
            droppedFrameRatio = droppedRatio,
            irregularIntervalsCount = irregularCount,
            irregularIntervalRatio = irregularRatio,
            intervalCoefficientOfVariation = cv,
            meanLuma = meanLuma,
            maxThermalStatus = maxThermalStatus,
            thresholds = thresholds,
            verdict = verdict,
            reason = reason
        )
    }
}
