package com.shortfilm.engine.analyzer

import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ScoringWeights
import kotlin.math.abs

data class FrameSampleMetrics(
    val timestampMs: Long,
    val sharpnessNorm: Float,       // 0..1
    val rawMotionNorm: Float,       // 0..1 (0 = immobile, 1 = mouvement très rapide)
    val exposureNorm: Float,        // 0..1 (1 = exposition équilibrée)
    val framingSalienceNorm: Float, // 0..1 (score 5D ou composition scène)
    val deltaTimeMs: Long = 400L,
    val meanLuma: Float = 120f,
    val motionCoherence: Float = 0.70f
)

data class SelectedWindowResult(
    val startMs: Long,
    val endMs: Long,
    val windowScore: Float,
    val confidence: AnalysisConfidence = AnalysisConfidence.HIGH
)

/**
 * Sélecteur temporel 100% déterministe : identifie la sous-séquence [startMs, endMs]
 * maximisant Score = w1*S + w2*M + w3*E + w4*C selon le type de mouvement attendu, et émet
 * explicitement [AnalysisConfidence.INSUFFICIENT_DATA] lorsque les mesures sont trop pauvres.
 */
object OptimalWindowSelector {

    const val MIN_RELIABLE_SOURCE_MS = 1_200L
    const val MIN_SAMPLES_REQUIRED = 3
    const val MIN_USABLE_MEAN_LUMA = 8.0

    fun selectBestWindow(
        sourceDurationMs: Long,
        targetDurationMs: Long,
        weights: ScoringWeights,
        expectedMovement: CameraMovement,
        samples: List<FrameSampleMetrics>
    ): SelectedWindowResult {
        val safeSource = sourceDurationMs.coerceAtLeast(100L)
        val clipDuration = targetDurationMs.coerceAtLeast(500L).coerceAtMost(safeSource)

        val avgLuma = if (samples.isNotEmpty()) samples.map { it.meanLuma.toDouble() }.average() else 0.0
        val confidence = when {
            safeSource < MIN_RELIABLE_SOURCE_MS -> AnalysisConfidence.INSUFFICIENT_DATA
            samples.size < MIN_SAMPLES_REQUIRED -> AnalysisConfidence.INSUFFICIENT_DATA
            avgLuma < MIN_USABLE_MEAN_LUMA -> AnalysisConfidence.INSUFFICIENT_DATA
            samples.size < 6 -> AnalysisConfidence.LOW
            else -> AnalysisConfidence.HIGH
        }

        if (safeSource <= clipDuration) {
            val avg = if (samples.isEmpty()) 0.80f else {
                samples.map { scoreSample(it, weights, expectedMovement) }.average().toFloat()
            }
            return SelectedWindowResult(
                startMs = 0L,
                endMs = safeSource,
                windowScore = avg,
                confidence = confidence
            )
        }

        // Ignore les 250 premières et dernières ms (tremblement d'appui sur REC/STOP) lorsque la marge le permet
        val marginMs = if (safeSource - clipDuration >= 600L) 250L else 0L
        val minStart = marginMs
        val maxStart = (safeSource - marginMs - clipDuration).coerceAtLeast(minStart)

        if (samples.isEmpty() || confidence == AnalysisConfidence.INSUFFICIENT_DATA) {
            // Centrage neutre déterministe sans verdict trompeur lorsque l'analyse est insuffisante
            val centeredStart = ((safeSource - clipDuration) / 2L).coerceIn(minStart, maxStart)
            return SelectedWindowResult(
                startMs = centeredStart,
                endMs = centeredStart + clipDuration,
                windowScore = if (samples.isEmpty()) 0.80f else {
                    samples.map { scoreSample(it, weights, expectedMovement) }.average().toFloat()
                },
                confidence = confidence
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
            windowScore = bestScore.coerceIn(0f, 1f),
            confidence = confidence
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
                // Courbe en cloche centrée sur un mouvement fluide (0.30) pondérée par la cohérence spatiale
                val diff = abs(sample.rawMotionNorm - 0.30f)
                val baseSpeedScore = (1f - diff * 1.45f).coerceIn(0.1f, 1f)
                (baseSpeedScore * (0.65f + 0.35f * sample.motionCoherence.coerceIn(0f, 1f))).coerceIn(0.1f, 1f)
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
