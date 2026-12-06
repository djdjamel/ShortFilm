package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.SpeedProfile
import kotlin.math.roundToLong

data class SpeedSegment(
    val sourceStartMs: Long,
    val sourceEndMs: Long,
    val speed: Float
)

/**
 * Calcule de manière déterministe les segments de vitesse (ralenti 0.5x ou speed ramping
 * 1.5x -> 0.5x -> 1.5x) et la durée résultante après application.
 */
object SpeedCurveCalculator {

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
                    val t1 = (dur * 0.25f).roundToLong()
                    val t2 = (dur * 0.75f).roundToLong()
                    listOf(
                        SpeedSegment(0L, t1, 1.5f),
                        SpeedSegment(t1, t2, 0.5f),
                        SpeedSegment(t2, dur, 1.5f)
                    )
                }
            }
        }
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
            SpeedProfile.SPEED_RAMP -> (target / 1.3333f).roundToLong().coerceAtLeast(600L)
        }
    }
}
