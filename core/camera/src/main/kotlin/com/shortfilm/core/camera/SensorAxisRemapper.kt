package com.shortfilm.core.camera

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

data class RemappedGyroRates(
    val pitchRadPerSec: Float,
    val yawRadPerSec: Float,
    val magnitudeDegPerSec: Float
)

/**
 * Projette les mesures gyroscopiques du repère matériel du capteur vers le repère
 * visuel de l'écran actif (selon `Surface.ROTATION_*` et le miroir selfie) et fournit
 * un filtrage exponentiel invariant à la fréquence réelle d'échantillonnage.
 */
object SensorAxisRemapper {

    const val ROTATION_0 = 0
    const val ROTATION_90 = 1
    const val ROTATION_180 = 2
    const val ROTATION_270 = 3

    fun remapGyroscopeToDisplay(
        wx: Float,
        wy: Float,
        wz: Float,
        displayRotation: Int,
        isFrontCamera: Boolean
    ): RemappedGyroRates {
        val (pitch, yaw) = when (displayRotation) {
            ROTATION_90 -> -wy to wx
            ROTATION_180 -> -wx to -wy
            ROTATION_270 -> wy to -wx
            else -> wx to wy
        }
        val finalYaw = if (isFrontCamera) -yaw else yaw
        val radPerSec = sqrt(wx * wx + wy * wy + wz * wz)
        val degPerSec = Math.toDegrees(radPerSec.toDouble()).toFloat()
        return RemappedGyroRates(
            pitchRadPerSec = pitch,
            yawRadPerSec = finalYaw,
            magnitudeDegPerSec = degPerSec
        )
    }

    fun exponentialAlpha(dtSec: Float, tauSec: Float = 0.12f): Float {
        val clampedDt = dtSec.coerceIn(0.001f, 0.2f)
        val safeTau = tauSec.coerceAtLeast(0.001f)
        return (clampedDt / (safeTau + clampedDt)).coerceIn(0.01f, 1f)
    }

    fun smooth(
        previous: Float,
        sample: Float,
        dtSec: Float,
        tauSec: Float = 0.12f
    ): Float {
        val alpha = exponentialAlpha(dtSec, tauSec)
        return previous * (1f - alpha) + sample * alpha
    }

    /**
     * Computes real horizon roll tilt angle in degrees (`0°` = flat horizon) from a gravity
     * or accelerometer vector `(gx, gy, gz)` remapped to the active display orientation.
     * Returns `null` when filming near straight up/down where screen-plane gravity `< 2.5 m/s²`.
     */
    fun computeHorizonTiltDegreesOrNull(
        gx: Float,
        gy: Float,
        gz: Float,
        displayRotation: Int
    ): Float? {
        val (screenRight, screenUp) = when (displayRotation) {
            ROTATION_90 -> -gy to gx
            ROTATION_180 -> -gx to -gy
            ROTATION_270 -> gy to -gx
            else -> gx to gy
        }
        if (hypot(screenRight, screenUp) < 2.5f) return null
        return Math.toDegrees(atan2(screenRight.toDouble(), screenUp.toDouble())).toFloat()
    }
}
