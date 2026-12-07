package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.SpeedProfile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong

data class SpeedSegment(
    val sourceStartMs: Long,
    val sourceEndMs: Long,
    val speed: Float
)

/**
 * Calcule de manière déterministe les segments de vitesse fluides (ralenti 0.5x ou courbes
 * cosinus lissées pour `SPEED_RAMP`, `RAMP_SLOW_IN` et `RAMP_FAST_OUT`) et la durée résultante.
 */
object SpeedCurveCalculator {

    private const val MIN_STEP_DURATION_MS = 120L

    fun buildSegments(
        sourceClipDurationMs: Long,
        speedProfile: SpeedProfile
    ): List<SpeedSegment> {
        val dur = sourceClipDurationMs.coerceAtLeast(300L)
        return when (speedProfile) {
            SpeedProfile.NORMAL -> listOf(SpeedSegment(0L, dur, 1.0f))
            SpeedProfile.SLOW_MO -> listOf(SpeedSegment(0L, dur, 0.5f))
            SpeedProfile.SPEED_RAMP -> {
                if (dur < 1200L) {
                    listOf(SpeedSegment(0L, dur, 0.75f))
                } else {
                    val steps = (dur / 220L).toInt().coerceIn(5, 9).let {
                        if (it % 2 == 0) it - 1 else it
                    }
                    buildEasedSegments(dur, steps) { frac ->
                        val valley = 0.5 * (1.0 - cos(2.0 * PI * frac))
                        (1.60 - 1.10 * valley).toFloat()
                    }
                }
            }
            SpeedProfile.RAMP_SLOW_IN -> {
                if (dur < 1000L) {
                    listOf(SpeedSegment(0L, dur, 0.75f))
                } else {
                    val steps = (dur / 200L).toInt().coerceIn(5, 7)
                    buildEasedSegments(dur, steps) { frac ->
                        val ease = 0.5 * (1.0 - cos(PI * frac))
                        (1.60 - 1.10 * ease).toFloat()
                    }
                }
            }
            SpeedProfile.RAMP_FAST_OUT -> {
                if (dur < 1000L) {
                    listOf(SpeedSegment(0L, dur, 1.25f))
                } else {
                    val steps = (dur / 200L).toInt().coerceIn(5, 7)
                    buildEasedSegments(dur, steps) { frac ->
                        val ease = 0.5 * (1.0 - cos(PI * frac))
                        (0.50 + 1.20 * ease).toFloat()
                    }
                }
            }
        }
    }

    private inline fun buildEasedSegments(
        durMs: Long,
        requestedSteps: Int,
        speedAtFrac: (Double) -> Float
    ): List<SpeedSegment> {
        val steps = requestedSteps.coerceIn(1, (durMs / MIN_STEP_DURATION_MS).toInt().coerceAtLeast(1))
        if (steps <= 1) {
            return listOf(SpeedSegment(0L, durMs, speedAtFrac(0.5).coerceIn(0.45f, 1.80f)))
        }
        val out = ArrayList<SpeedSegment>(steps)
        for (i in 0 until steps) {
            val start = (durMs * i) / steps
            val end = if (i == steps - 1) durMs else (durMs * (i + 1)) / steps
            val frac = i.toDouble() / (steps - 1).toDouble()
            val quantizedSpeed = (kotlin.math.round(speedAtFrac(frac) * 100.0) / 100.0)
                .toFloat()
                .coerceIn(0.45f, 1.80f)
            if (end > start) {
                out += SpeedSegment(start, end, quantizedSpeed)
            }
        }
        return out
    }

    fun calculateOutputDurationMs(
        sourceClipDurationMs: Long,
        speedProfile: SpeedProfile
    ): Long {
        return integrateOutputDurationMs(sourceClipDurationMs, speedProfile)
            .roundToLong()
            .coerceAtLeast(300L)
    }

    fun integrateOutputDurationMs(
        sourceClipDurationMs: Long,
        speedProfile: SpeedProfile
    ): Double {
        val segments = buildSegments(sourceClipDurationMs, speedProfile)
        return segments.sumOf { seg ->
            val segLen = (seg.sourceEndMs - seg.sourceStartMs).coerceAtLeast(0L)
            segLen / seg.speed.toDouble()
        }
    }

    fun speedAtSourceTimeMs(
        sourceClipDurationMs: Long,
        speedProfile: SpeedProfile,
        timeMs: Long
    ): Float {
        val segments = buildSegments(sourceClipDurationMs, speedProfile)
        val clampedMs = timeMs.coerceAtLeast(0L)
        val seg = segments.firstOrNull { clampedMs < it.sourceEndMs } ?: segments.last()
        return seg.speed
    }

    fun nextSpeedChangeSourceTimeMs(
        sourceClipDurationMs: Long,
        speedProfile: SpeedProfile,
        timeMs: Long
    ): Long? {
        val segments = buildSegments(sourceClipDurationMs, speedProfile)
        val clampedMs = timeMs.coerceAtLeast(0L)
        for (i in 0 until segments.lastIndex) {
            val boundaryMs = segments[i].sourceEndMs
            if (boundaryMs > clampedMs) {
                return boundaryMs
            }
        }
        return null
    }

    /**
     * Calcule la durée source nécessaire pour atteindre environ [desiredOutputMs]
     * avec le profil de vitesse donné.
     */
    fun requiredSourceDurationMs(
        desiredOutputMs: Long,
        speedProfile: SpeedProfile
    ): Long {
        val target = desiredOutputMs.coerceAtLeast(500L)
        return when (speedProfile) {
            SpeedProfile.NORMAL -> target
            SpeedProfile.SLOW_MO -> (target * 0.5f).roundToLong().coerceAtLeast(500L)
            SpeedProfile.SPEED_RAMP,
            SpeedProfile.RAMP_SLOW_IN,
            SpeedProfile.RAMP_FAST_OUT -> solveSourceDurationBinarySearch(target, speedProfile)
        }
    }

    private fun solveSourceDurationBinarySearch(
        desiredOutputMs: Long,
        speedProfile: SpeedProfile
    ): Long {
        var lo = (desiredOutputMs * 0.40).roundToLong().coerceAtLeast(500L)
        var hi = (desiredOutputMs * 1.90).roundToLong().coerceAtLeast(lo + 500L)
        val target = desiredOutputMs.toDouble()
        for (_step in 0 until 24) {
            val mid = (lo + hi) / 2L
            val out = integrateOutputDurationMs(mid, speedProfile)
            if (out < target) {
                lo = mid + 1L
            } else {
                hi = mid
            }
            if (lo >= hi) break
        }
        return lo.coerceAtLeast(600L)
    }
}
