package com.shortfilm.engine.analyzer

import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ScoringWeights
import kotlin.math.abs

data class FrameSampleMetrics(
    val timestampMs: Long,
    val sharpnessNorm: Float,     // 0..1
    val rawMotionNorm: Float,     // 0..1 (0 = immobile, 1 = mouvement très rapide)
    val exposureNorm: Float,      // 0..1 (1 = exposition équilibrée)
    val framingSalienceNorm: Float // 0..1 (contraste dans les zones d'intérêt du guide)
)

data class SelectedWindowResult(
    val startMs: Long,
    val endMs: Long,
    val windowScore: Float
)

/**
 * Sélecteur temporel 100% déterministe : identifie la sous-séquence [startMs, endMs]
 * maximisant Score = w1*S + w2*M + w3*E + w4*C selon le type de mouvement attendu.
 */
object OptimalWindowSelector {

    fun selectBestWindow(
        sourceDurationMs: Long,
        targetDurationMs: Long,
        weights: ScoringWeights,
        expectedMovement: CameraMovement,
        samples: List<FrameSampleMetrics>
    ): SelectedWindowResult {
        val safeSource = sourceDurationMs.coerceAtLeast(100L)
        val clipDuration = targetDurationMs.coerceAtLeast(500L).coerceAtMost(safeSource)

        if (safeSource <= clipDuration) {
            val avg = if (samples.isEmpty()) 0.80f else {
                samples.map { scoreSample(it, weights, expectedMovement) }.average().toFloat()
            }
            return SelectedWindowResult(
                startMs = 0L,
                endMs = safeSource,
                windowScore = avg
            )
        }

        // Ignore les 250 premières et dernières ms (tremblement d'appui sur REC/STOP) lorsque la marge le permet
        val marginMs = if (safeSource - clipDuration >= 600L) 250L else 0L
        val minStart = marginMs
        val maxStart = (safeSource - marginMs - clipDuration).coerceAtLeast(minStart)

        if (samples.isEmpty()) {
            // Centrage déterministe au milieu de la prise si aucune frame échantillonnée
            val centeredStart = ((safeSource - clipDuration) / 2L).coerceIn(minStart, maxStart)
            return SelectedWindowResult(
                startMs = centeredStart,
                endMs = centeredStart + clipDuration,
                windowScore = 0.80f
            )
        }

        val stepMs = 200L
        var bestStart = minStart
        var bestScore = -1f
        val idealCenterStart = (safeSource - clipDuration) / 2L

        var candidateStart = minStart
        while (candidateStart <= maxStart) {
            val candidateEnd = candidateStart + clipDuration
            val inWindow = samples.filter { it.timestampMs in candidateStart..candidateEnd }
            val rawMean = if (inWindow.isNotEmpty()) {
                inWindow.sumOf { scoreSample(it, weights, expectedMovement).toDouble() }.toFloat() / inWindow.size
            } else {
                val nearest = samples.minBy { abs(it.timestampMs - (candidateStart + clipDuration / 2L)) }
                scoreSample(nearest, weights, expectedMovement)
            }

            // Départage infinitésimal déterministe privilégiant le cœur de la prise en cas d'égalité stricte
            val centerBias = 1f - (abs(candidateStart - idealCenterStart).toFloat() / safeSource.toFloat()) * 0.005f
            val finalCandidateScore = rawMean * centerBias

            if (finalCandidateScore > bestScore) {
                bestScore = finalCandidateScore
                bestStart = candidateStart
            }
            candidateStart += stepMs
        }

        return SelectedWindowResult(
            startMs = bestStart,
            endMs = (bestStart + clipDuration).coerceAtMost(safeSource),
            windowScore = bestScore.coerceIn(0f, 1f)
        )
    }

    fun scoreSample(
        sample: FrameSampleMetrics,
        weights: ScoringWeights,
        expectedMovement: CameraMovement
    ): Float {
        val motionSuitability = when (expectedMovement) {
            CameraMovement.STATIC -> (1f - sample.rawMotionNorm * 1.4f).coerceIn(0f, 1f)
            else -> {
                // Courbe en cloche centrée sur un mouvement fluide (rawMotionNorm ~ 0.30)
                val diff = abs(sample.rawMotionNorm - 0.30f)
                (1f - diff * 1.45f).coerceIn(0.1f, 1f)
            }
        }

        val totalW = (weights.sharpness + weights.motion + weights.exposure + weights.framing)
            .coerceAtLeast(0.001f)

        val weighted = (
            weights.sharpness * sample.sharpnessNorm.coerceIn(0f, 1f) +
                weights.motion * motionSuitability +
                weights.exposure * sample.exposureNorm.coerceIn(0f, 1f) +
                weights.framing * sample.framingSalienceNorm.coerceIn(0f, 1f)
            ) / totalW

        return weighted.coerceIn(0f, 1f)
    }
}
