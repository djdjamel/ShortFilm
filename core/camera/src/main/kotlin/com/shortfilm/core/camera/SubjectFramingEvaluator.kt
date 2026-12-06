package com.shortfilm.core.camera

import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ExposureState
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.LiveAssistanceTelemetry
import com.shortfilm.domain.model.NormalizedBoundingBox
import com.shortfilm.domain.model.SharpnessState
import com.shortfilm.domain.model.ShotRecommendation
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.StabilityState
import com.shortfilm.domain.model.SubjectPresenceState
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Évaluateur déterministe Niveau 3 : vérifie la conformité de positionnement du sujet
 * face au guide de cadrage, la cohérence directionnelle du mouvement caméra et la
 * recommandation proactive de reprise en fin de prise.
 */
object SubjectFramingEvaluator {

    private val THIRDS_POWER_POINTS = listOf(
        1f / 3f to 1f / 3f,
        2f / 3f to 1f / 3f,
        1f / 3f to 2f / 3f,
        2f / 3f to 2f / 3f
    )

    fun evaluateFraming(
        framingGuide: FramingGuide,
        subjectBox: NormalizedBoundingBox?
    ): Pair<SubjectPresenceState, Float> {
        if (subjectBox == null) {
            return SubjectPresenceState.NOT_FOUND to 60f
        }
        val cx = subjectBox.centerX
        val cy = subjectBox.centerY

        return when (framingGuide) {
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
    }

    /**
     * Vérifie si la cinématique inertielle mesurée contredit franchement l'instruction du plan
     * (ex. bascule verticale au lieu d'un panoramique horizontal, rotation rapide sur un plan fixe
     * ou travelling, ou sens opposé marqué).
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

    fun evaluateTakeRecommendation(
        samples: List<LiveAssistanceTelemetry>,
        expectedMovement: CameraMovement,
        expectSubject: Boolean
    ): ShotRecommendation {
        if (samples.isEmpty()) return ShotRecommendation.GOOD_TAKE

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

        if (expectSubject) {
            val subjectDetectedRatio = samples.count { it.subjectDetected } / total
            val offFrameRatio = samples.count { it.subjectPresenceState == SubjectPresenceState.OFF_FRAME } / total
            if (subjectDetectedRatio < 0.20f || offFrameRatio > 0.65f) {
                return ShotRecommendation.RETAKE_SUBJECT_MISSING
            }
        }

        if (expectedMovement != CameraMovement.STATIC && unstableRatio > 0.35f) {
            return ShotRecommendation.RETAKE_SHAKY
        }

        return ShotRecommendation.GOOD_TAKE
    }
}
