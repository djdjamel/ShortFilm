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
import kotlin.math.roundToInt

object AssistanceEvaluator {

    fun evaluate(
        expectedMovement: CameraMovement,
        angularSpeedDegPerSec: Float,
        linearAccelerationMps2: Float,
        meanLuminance: Float,
        laplacianVariance: Float,
        expectedFraming: FramingGuide = FramingGuide.RULE_OF_THIRDS,
        subjectBox: NormalizedBoundingBox? = null,
        subjectKindFr: String? = null,
        yawRateRadPerSec: Float = 0f,
        pitchRateRadPerSec: Float = 0f,
        shotType: ShotType = ShotType.MEDIUM,
        horizonTiltDeg: Float? = null,
        hasGyroscope: Boolean = true,
        subjectDetectionStatus: SubjectDetectionStatus = if (subjectBox != null) {
            SubjectDetectionStatus.SUBJECT_FOUND
        } else {
            SubjectDetectionStatus.NOT_EXECUTED
        }
    ): LiveAssistanceTelemetry {
        val exposureState = when {
            meanLuminance < 36f -> ExposureState.UNDEREXPOSED
            meanLuminance > 235f -> ExposureState.OVEREXPOSED
            else -> ExposureState.OPTIMAL
        }

        val sharpnessState = if (laplacianVariance < 14f) {
            SharpnessState.SOFT_FOCUS
        } else {
            SharpnessState.SHARP
        }

        val stabilityState = when (expectedMovement) {
            CameraMovement.STATIC -> {
                if (angularSpeedDegPerSec > 14f || linearAccelerationMps2 > 1.8f) {
                    StabilityState.SHAKY
                } else {
                    StabilityState.STEADY
                }
            }
            CameraMovement.PAN_LEFT,
            CameraMovement.PAN_RIGHT,
            CameraMovement.TILT_UP,
            CameraMovement.TILT_DOWN,
            CameraMovement.ORBIT -> {
                when {
                    angularSpeedDegPerSec > 48f -> StabilityState.TOO_FAST
                    linearAccelerationMps2 > 2.6f -> StabilityState.SHAKY
                    angularSpeedDegPerSec >= 4f -> StabilityState.GOOD_MOTION
                    else -> StabilityState.STEADY
                }
            }
            CameraMovement.TRACKING,
            CameraMovement.PUSH_IN,
            CameraMovement.PULL_OUT,
            CameraMovement.REVEAL -> {
                when {
                    angularSpeedDegPerSec > 52f -> StabilityState.TOO_FAST
                    linearAccelerationMps2 > 3.2f -> StabilityState.SHAKY
                    angularSpeedDegPerSec >= 2f || linearAccelerationMps2 >= 0.25f -> StabilityState.GOOD_MOTION
                    else -> StabilityState.STEADY
                }
            }
        }

        val stabilitySubScore = when (stabilityState) {
            StabilityState.STEADY -> if (expectedMovement == CameraMovement.STATIC) 100f else 82f
            StabilityState.GOOD_MOTION -> 96f
            StabilityState.TOO_FAST -> 48f
            StabilityState.SHAKY -> 35f
        }
        val exposureSubScore = when (exposureState) {
            ExposureState.OPTIMAL -> 95f
            ExposureState.UNDEREXPOSED -> 45f
            ExposureState.OVEREXPOSED -> 50f
        }
        val sharpnessSubScore = when (sharpnessState) {
            SharpnessState.SHARP -> (65f + (laplacianVariance / 3f).coerceAtMost(35f))
            SharpnessState.SOFT_FOCUS -> 40f
        }

        val (subjectPresence, framingAlignmentScore) = SubjectFramingEvaluator.evaluateFraming(
            framingGuide = expectedFraming,
            subjectBox = subjectBox,
            shotType = shotType,
            horizonTiltDeg = horizonTiltDeg
        )
        val (movementConsistent, movementHint) = SubjectFramingEvaluator.evaluateMovementConsistency(
            expectedMovement = expectedMovement,
            angularSpeedDegPerSec = angularSpeedDegPerSec,
            yawRateRadPerSec = yawRateRadPerSec,
            pitchRateRadPerSec = pitchRateRadPerSec,
            linearAccelerationMps2 = linearAccelerationMps2
        )

        val baseQuality = stabilitySubScore * 0.40f +
            exposureSubScore * 0.25f +
            sharpnessSubScore * 0.20f +
            framingAlignmentScore * 0.15f
        val qualityScore = (if (movementConsistent) baseQuality else baseQuality - 12f).coerceIn(10f, 100f)

        val effectiveDetectionStatus = if (subjectBox != null) {
            SubjectDetectionStatus.SUBJECT_FOUND
        } else {
            subjectDetectionStatus
        }
        val expectSubject = SubjectFramingEvaluator.shouldExpectSubject(shotType, expectedFraming)

        val liveConfidence = when {
            meanLuminance < SubjectFramingEvaluator.MIN_USABLE_LUMA.toFloat() -> AnalysisConfidence.INSUFFICIENT_DATA
            !hasGyroscope && expectedMovement != CameraMovement.STATIC -> AnalysisConfidence.INSUFFICIENT_DATA
            expectSubject && !SubjectFramingEvaluator.isUsableSubjectDetection(effectiveDetectionStatus) -> AnalysisConfidence.LOW
            else -> AnalysisConfidence.HIGH
        }

        val horizonSkewed = expectedFraming == FramingGuide.HORIZON_LEVEL &&
            horizonTiltDeg != null &&
            abs(horizonTiltDeg) > SubjectFramingEvaluator.HORIZON_LEVEL_TOLERANCE_DEG

        val (message, isWarn) = when {
            liveConfidence == AnalysisConfidence.INSUFFICIENT_DATA ->
                "Analyse limitée : vérifiez votre cadrage visuellement" to false
            !movementConsistent && movementHint != null ->
                movementHint to true
            stabilityState == StabilityState.SHAKY && expectedMovement == CameraMovement.STATIC ->
                "Stabilisez le téléphone : ce plan doit rester fixe" to true
            stabilityState == StabilityState.SHAKY ->
                "Secousse détectée : gardez les coudes près du buste" to true
            stabilityState == StabilityState.TOO_FAST ->
                "Mouvement trop rapide : ralentissez pour un rendu cinéma" to true
            horizonSkewed ->
                "Redressez l'horizon (${abs(horizonTiltDeg!!).roundToInt()}°)" to true
            exposureState == ExposureState.UNDEREXPOSED ->
                "Scène sombre : orientez-vous vers une source lumineuse" to true
            exposureState == ExposureState.OVEREXPOSED ->
                "Surexposition : touchez la zone claire pour régler l'exposition" to true
            sharpnessState == SharpnessState.SOFT_FOCUS ->
                "Image un peu floue : touchez le sujet pour faire le point" to true
            subjectPresence == SubjectPresenceState.OFF_FRAME ->
                "Replacez le sujet dans la zone du guide (${expectedFraming.labelFr})" to true
            subjectPresence == SubjectPresenceState.RULE_OF_THIRDS ||
                subjectPresence == SubjectPresenceState.CENTERED ->
                "${subjectKindFr ?: "Sujet"} bien cadré · ${subjectPresence.labelFr}" to false
            stabilityState == StabilityState.GOOD_MOTION ->
                "Mouvement fluide — maintenez cette cadence" to false
            expectedMovement == CameraMovement.STATIC ->
                "Stabilité parfaite — cadre verrouillé" to false
            else ->
                expectedMovement.defaultGuidanceFr to false
        }

        val recommendation = if (liveConfidence == AnalysisConfidence.INSUFFICIENT_DATA) {
            ShotRecommendation.INSUFFICIENT_DATA
        } else {
            ShotRecommendation.GOOD_TAKE
        }

        return LiveAssistanceTelemetry(
            stabilityState = stabilityState,
            exposureState = exposureState,
            sharpnessState = sharpnessState,
            angularSpeedDegPerSec = angularSpeedDegPerSec,
            meanLuminance = meanLuminance,
            sharpnessScore = laplacianVariance,
            liveQualityScore = qualityScore,
            coachingMessageFr = message,
            isWarning = isWarn,
            subjectDetected = subjectBox != null,
            subjectKindFr = subjectKindFr,
            subjectNormalizedBox = subjectBox,
            framingAlignmentScore = framingAlignmentScore,
            subjectPresenceState = subjectPresence,
            movementConsistencyOk = movementConsistent,
            recommendation = recommendation,
            analysisConfidence = liveConfidence,
            horizonTiltDeg = horizonTiltDeg,
            hasGyroscope = hasGyroscope,
            subjectDetectionStatus = effectiveDetectionStatus
        )
    }
}
