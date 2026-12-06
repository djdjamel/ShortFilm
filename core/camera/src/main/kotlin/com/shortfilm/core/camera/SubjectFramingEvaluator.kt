package com.shortfilm.core.camera

import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ExposureState
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.LiveAssistanceTelemetry
import com.shortfilm.domain.model.NormalizedBoundingBox
import com.shortfilm.domain.model.SharpnessState
import com.shortfilm.domain.model.ShotRecommendation
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.StabilityState
import com.shortfilm.domain.model.SubjectDetectionStatus
import com.shortfilm.domain.model.SubjectPresenceState
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Évaluateur déterministe Niveau 3 : vérifie le cadrage en 5 dimensions (présence sujet ML Kit,
 * taille relative au [ShotType], placement [FramingGuide], composition scène sans sujet et
 * inclinaison réelle de l'horizon), la cohérence cinématique et l'état d'analyse insuffisante.
 */
object SubjectFramingEvaluator {

    const val HORIZON_LEVEL_TOLERANCE_DEG = 2.5f
    const val MIN_RELIABLE_DURATION_MS = 1_200L
    const val MIN_RELIABLE_SAMPLES = 3
    const val MIN_USABLE_LUMA = 8.0

    private val THIRDS_POWER_POINTS = listOf(
        1f / 3f to 1f / 3f,
        2f / 3f to 1f / 3f,
        1f / 3f to 2f / 3f,
        2f / 3f to 2f / 3f
    )

    fun evaluateFraming(
        framingGuide: FramingGuide,
        subjectBox: NormalizedBoundingBox?,
        shotType: ShotType = ShotType.MEDIUM,
        horizonTiltDeg: Float? = null
    ): Pair<SubjectPresenceState, Float> {
        if (framingGuide == FramingGuide.HORIZON_LEVEL && horizonTiltDeg != null) {
            val absTilt = abs(horizonTiltDeg)
            return when {
                absTilt <= HORIZON_LEVEL_TOLERANCE_DEG ->
                    SubjectPresenceState.CENTERED to (100f - absTilt * 4f).coerceIn(90f, 100f)
                absTilt <= 6.0f ->
                    SubjectPresenceState.CENTERED to (88f - (absTilt - HORIZON_LEVEL_TOLERANCE_DEG) * 5.2f).coerceIn(70f, 88f)
                else ->
                    SubjectPresenceState.OFF_FRAME to (60f - (absTilt - 6.0f) * 3.5f).coerceIn(28f, 60f)
            }
        }

        if (subjectBox == null) {
            // Pour un plan large / paysage sans sujet discret, composition neutre non pénalisante
            val fallbackScore = if (shotType == ShotType.WIDE || framingGuide == FramingGuide.HORIZON_LEVEL) {
                76f
            } else {
                60f
            }
            return SubjectPresenceState.NOT_FOUND to fallbackScore
        }

        val cx = subjectBox.centerX
        val cy = subjectBox.centerY
        val sizeScore = evaluateSubjectScaleScore(subjectBox.areaFraction, shotType)

        val (presence, placementScore) = when (framingGuide) {
            FramingGuide.CENTER_SUBJECT,
            FramingGuide.CLOSE_DETAIL -> {
                val dist = hypot(cx - 0.5f, cy - 0.5f)
                when {
                    dist <= 0.16f -> SubjectPresenceState.CENTERED to (100f - dist * 50f).coerceIn(88f, 100f)
                    dist <= 0.30f -> SubjectPresenceState.CENTERED to (90f - (dist - 0.16f) * 110f).coerceIn(72f, 90f)
                    else -> SubjectPresenceState.OFF_FRAME to (70f - (dist - 0.30f) * 90f).coerceIn(35f, 70f)
                }
            }

            FramingGuide.RULE_OF_THIRDS,
            FramingGuide.LEADING_LINES -> {
                val minThirdsDist = THIRDS_POWER_POINTS.minOf { (px, py) ->
                    hypot(cx - px, cy - py)
                }
                val inSafeInner = cx in 0.18f..0.82f && cy in 0.18f..0.82f
                when {
                    minThirdsDist <= 0.15f ->
                        SubjectPresenceState.RULE_OF_THIRDS to (100f - minThirdsDist * 55f).coerceIn(88f, 100f)
                    minThirdsDist <= 0.28f && inSafeInner ->
                        SubjectPresenceState.CENTERED to (88f - (minThirdsDist - 0.15f) * 100f).coerceIn(72f, 88f)
                    else ->
                        SubjectPresenceState.OFF_FRAME to (68f - (minThirdsDist - 0.28f) * 90f).coerceIn(35f, 68f)
                }
            }

            FramingGuide.HORIZON_LEVEL -> {
                val verticalBalanced = cy in 0.26f..0.76f
                val horizontalCentered = cx in 0.18f..0.82f
                when {
                    verticalBalanced && horizontalCentered -> SubjectPresenceState.CENTERED to 92f
                    verticalBalanced || horizontalCentered -> SubjectPresenceState.CENTERED to 76f
                    else -> SubjectPresenceState.OFF_FRAME to 54f
                }
            }
        }

        val combined = (placementScore * 0.72f + sizeScore * 0.28f).coerceIn(30f, 100f)
        return presence to combined
    }

    fun evaluateSubjectScaleScore(areaFraction: Float, shotType: ShotType): Float {
        val (idealMin, idealMax) = when (shotType) {
            ShotType.CLOSE_UP, ShotType.DETAIL -> 0.14f to 0.70f
            ShotType.MEDIUM -> 0.05f to 0.48f
            ShotType.WIDE -> 0.015f to 0.30f
        }
        return when {
            areaFraction in idealMin..idealMax -> 100f
            areaFraction < idealMin -> ((areaFraction / idealMin.coerceAtLeast(0.01f)) * 100f).coerceIn(35f, 95f)
            else -> (100f - (areaFraction - idealMax) * 110f).coerceIn(40f, 95f)
        }
    }

    /**
     * Vérifie si la cinématique inertielle mesurée contredit franchement l'instruction du plan.
     */
    fun evaluateMovementConsistency(
        expectedMovement: CameraMovement,
        angularSpeedDegPerSec: Float,
        yawRateRadPerSec: Float,
        pitchRateRadPerSec: Float,
        linearAccelerationMps2: Float
    ): Pair<Boolean, String?> {
        val absYaw = abs(yawRateRadPerSec)
        val absPitch = abs(pitchRateRadPerSec)

        return when (expectedMovement) {
            CameraMovement.STATIC -> {
                if (angularSpeedDegPerSec > 16f || linearAccelerationMps2 > 2.0f) {
                    false to "Mouvement détecté : ce plan exige un cadre immobile"
                } else {
                    true to null
                }
            }

            CameraMovement.PAN_LEFT -> {
                when {
                    absPitch > 0.30f && absPitch > absYaw * 1.8f ->
                        false to "Axe incorrect : pivotez horizontalement vers la gauche, pas verticalement"
                    yawRateRadPerSec < -0.35f ->
                        false to "Sens opposé : pivotez vers la gauche"
                    else -> true to null
                }
            }

            CameraMovement.PAN_RIGHT -> {
                when {
                    absPitch > 0.30f && absPitch > absYaw * 1.8f ->
                        false to "Axe incorrect : pivotez horizontalement vers la droite, pas verticalement"
                    yawRateRadPerSec > 0.35f ->
                        false to "Sens opposé : pivotez vers la droite"
                    else -> true to null
                }
            }

            CameraMovement.TILT_UP -> {
                when {
                    absYaw > 0.30f && absYaw > absPitch * 1.8f ->
                        false to "Axe incorrect : inclinez de bas en haut sans tourner latéralement"
                    pitchRateRadPerSec < -0.35f ->
                        false to "Sens opposé : inclinez vers le haut"
                    else -> true to null
                }
            }

            CameraMovement.TILT_DOWN -> {
                when {
                    absYaw > 0.30f && absYaw > absPitch * 1.8f ->
                        false to "Axe incorrect : inclinez de haut en bas sans tourner latéralement"
                    pitchRateRadPerSec > 0.35f ->
                        false to "Sens opposé : inclinez vers le bas"
                    else -> true to null
                }
            }

            CameraMovement.TRACKING,
            CameraMovement.PUSH_IN,
            CameraMovement.PULL_OUT,
            CameraMovement.REVEAL -> {
                if (angularSpeedDegPerSec > 40f && linearAccelerationMps2 < 0.25f) {
                    false to "Rotation excessive : déplacez le téléphone en translation plutôt que de pivoter"
                } else {
                    true to null
                }
            }

            CameraMovement.ORBIT -> true to null
        }
    }

    fun shouldExpectSubject(shotType: ShotType, framingGuide: FramingGuide): Boolean =
        shotType == ShotType.CLOSE_UP ||
            shotType == ShotType.MEDIUM ||
            framingGuide == FramingGuide.CENTER_SUBJECT ||
            framingGuide == FramingGuide.CLOSE_DETAIL

    fun isUsableSubjectDetection(status: SubjectDetectionStatus): Boolean =
        status == SubjectDetectionStatus.SUBJECT_FOUND ||
            status == SubjectDetectionStatus.NO_SUBJECT_DETECTED

    fun evaluateTakeConfidence(
        samples: List<LiveAssistanceTelemetry>,
        expectedMovement: CameraMovement,
        recordedDurationMs: Long = 3_000L,
        hasGyroscope: Boolean = true,
        expectSubject: Boolean = false
    ): AnalysisConfidence {
        if (recordedDurationMs < MIN_RELIABLE_DURATION_MS) return AnalysisConfidence.INSUFFICIENT_DATA
        if (samples.size < MIN_RELIABLE_SAMPLES) return AnalysisConfidence.INSUFFICIENT_DATA
        if (!hasGyroscope && expectedMovement != CameraMovement.STATIC) return AnalysisConfidence.INSUFFICIENT_DATA
        val meanLuma = samples.map { it.meanLuminance.toDouble() }.average()
        if (meanLuma < MIN_USABLE_LUMA) return AnalysisConfidence.INSUFFICIENT_DATA
        if (samples.size < 6) return AnalysisConfidence.LOW

        if (expectSubject) {
            val usableSubjectSamples = samples.count { isUsableSubjectDetection(it.subjectDetectionStatus) }
            val usableRatio = usableSubjectSamples / samples.size.toFloat()
            if (usableSubjectSamples < MIN_RELIABLE_SAMPLES || usableRatio < 0.50f) {
                return AnalysisConfidence.LOW
            }
        }
        return AnalysisConfidence.HIGH
    }

    fun evaluateTakeRecommendation(
        samples: List<LiveAssistanceTelemetry>,
        expectedMovement: CameraMovement,
        expectSubject: Boolean,
        recordedDurationMs: Long = 3_000L,
        hasGyroscope: Boolean = true
    ): ShotRecommendation {
        val confidence = evaluateTakeConfidence(
            samples = samples,
            expectedMovement = expectedMovement,
            recordedDurationMs = recordedDurationMs,
            hasGyroscope = hasGyroscope,
            expectSubject = expectSubject
        )
        if (confidence == AnalysisConfidence.INSUFFICIENT_DATA) {
            return ShotRecommendation.INSUFFICIENT_DATA
        }

        val total = samples.size.toFloat()
        val unstableRatio = samples.count {
            it.stabilityState == StabilityState.SHAKY || it.stabilityState == StabilityState.TOO_FAST
        } / total
        if (unstableRatio > 0.45f) {
            return ShotRecommendation.RETAKE_SHAKY
        }

        val mismatchRatio = samples.count { !it.movementConsistencyOk } / total
        if (mismatchRatio > 0.40f) {
            return ShotRecommendation.RETAKE_MOVEMENT_MISMATCH
        }

        val badExposureOrBlurRatio = samples.count {
            it.exposureState != ExposureState.OPTIMAL || it.sharpnessState == SharpnessState.SOFT_FOCUS
        } / total
        if (badExposureOrBlurRatio > 0.50f) {
            return ShotRecommendation.RETAKE_EXPOSURE_BLUR
        }

        if (confidence == AnalysisConfidence.HIGH && expectSubject) {
            val usableSubjectSamples = samples.filter { isUsableSubjectDetection(it.subjectDetectionStatus) }
            if (usableSubjectSamples.size >= MIN_RELIABLE_SAMPLES &&
                usableSubjectSamples.size / total >= 0.50f
            ) {
                val usableTotal = usableSubjectSamples.size.toFloat()
                val subjectDetectedRatio = usableSubjectSamples.count {
                    it.subjectDetectionStatus == SubjectDetectionStatus.SUBJECT_FOUND
                } / usableTotal
                val offFrameRatio = usableSubjectSamples.count {
                    it.subjectPresenceState == SubjectPresenceState.OFF_FRAME
                } / usableTotal
                if (subjectDetectedRatio < 0.20f || offFrameRatio > 0.65f) {
                    return ShotRecommendation.RETAKE_SUBJECT_MISSING
                }
            }
        }

        if (confidence == AnalysisConfidence.HIGH && expectedMovement != CameraMovement.STATIC && unstableRatio > 0.35f) {
            return ShotRecommendation.RETAKE_SHAKY
        }

        return ShotRecommendation.GOOD_TAKE
    }
}
