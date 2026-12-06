package com.shortfilm.engine.effects

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure Kotlin reference math mirroring [TransitionShaders] so transition alpha curves,
 * midpoint frame blending, and directional whip blur weights can be unit-tested on JVM.
 */
object TransitionBlendMath {

    fun smoothstep01(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun mixChannel(a: Int, b: Int, alpha: Float): Int {
        val t = alpha.coerceIn(0f, 1f)
        return (a * (1f - t) + b * t).roundToInt().coerceIn(0, 255)
    }

    fun blendRgbFrames(
        frameA: IntArray,
        frameB: IntArray,
        progress: Float
    ): IntArray {
        require(frameA.size == frameB.size) { "Frame buffers must share identical dimensions" }
        val alpha = smoothstep01(progress)
        return IntArray(frameA.size) { idx ->
            val ca = frameA[idx]
            val cb = frameB[idx]
            val rA = (ca ushr 16) and 0xFF
            val gA = (ca ushr 8) and 0xFF
            val bA = ca and 0xFF
            val rB = (cb ushr 16) and 0xFF
            val gB = (cb ushr 8) and 0xFF
            val bB = cb and 0xFF
            val r = mixChannel(rA, rB, alpha)
            val g = mixChannel(gA, gB, alpha)
            val b = mixChannel(bA, bB, alpha)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    fun computeWhipBlurWeight(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return sin(p * PI).toFloat().coerceIn(0f, 1f)
    }
}
