package com.shortfilm.core.camera

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ExposureState
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.LiveAssistanceTelemetry
import com.shortfilm.domain.model.NormalizedBoundingBox
import com.shortfilm.domain.model.SharpnessState
import com.shortfilm.domain.model.ShotRecommendation
import com.shortfilm.domain.model.StabilityState
import com.shortfilm.domain.model.SubjectPresenceState
import org.junit.Test

class AssistanceEvaluatorTest {

    @Test
    fun `static shot flags shaky warning when angular speed exceeds threshold`() {
        val result = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 22f,
            linearAccelerationMps2 = 0.5f,
            meanLuminance = 130f,
            laplacianVariance = 45f
        )
        assertThat(result.stabilityState).isEqualTo(StabilityState.SHAKY)
        assertThat(result.isWarning).isTrue()
    }

    @Test
    fun `pan shot rewards smooth moderate rotation and flags excessive speed`() {
        val smooth = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.PAN_RIGHT,
            angularSpeedDegPerSec = 15f,
            linearAccelerationMps2 = 0.3f,
            meanLuminance = 125f,
            laplacianVariance = 40f
        )
        assertThat(smooth.stabilityState).isEqualTo(StabilityState.GOOD_MOTION)
        assertThat(smooth.isWarning).isFalse()

        val tooFast = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.PAN_RIGHT,
            angularSpeedDegPerSec = 62f,
            linearAccelerationMps2 = 0.4f,
            meanLuminance = 125f,
            laplacianVariance = 40f
        )
        assertThat(tooFast.stabilityState).isEqualTo(StabilityState.TOO_FAST)
        assertThat(tooFast.isWarning).isTrue()
    }

    @Test
    fun `underexposure and soft focus are accurately classified`() {
        val darkAndBlurry = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 1f,
            linearAccelerationMps2 = 0.1f,
            meanLuminance = 18f,
            laplacianVariance = 6f
        )
        assertThat(darkAndBlurry.exposureState).isEqualTo(ExposureState.UNDEREXPOSED)
        assertThat(darkAndBlurry.sharpnessState).isEqualTo(SharpnessState.SOFT_FOCUS)
        assertThat(darkAndBlurry.isWarning).isTrue()
    }

    @Test
    fun `subject framing evaluator detects rule of thirds and center alignment`() {
        val thirdsSubject = NormalizedBoundingBox(left = 0.22f, top = 0.22f, right = 0.44f, bottom = 0.44f)
        val (thirdsState, thirdsScore) = SubjectFramingEvaluator.evaluateFraming(
            framingGuide = FramingGuide.RULE_OF_THIRDS,
            subjectBox = thirdsSubject
        )
        assertThat(thirdsState).isEqualTo(SubjectPresenceState.RULE_OF_THIRDS)
        assertThat(thirdsScore).isAtLeast(88f)

        val offFrameSubject = NormalizedBoundingBox(left = 0.85f, top = 0.02f, right = 0.99f, bottom = 0.16f)
        val (offState, offScore) = SubjectFramingEvaluator.evaluateFraming(
            framingGuide = FramingGuide.CENTER_SUBJECT,
            subjectBox = offFrameSubject
        )
        assertThat(offState).isEqualTo(SubjectPresenceState.OFF_FRAME)
        assertThat(offScore).isLessThan(65f)
    }

    @Test
    fun `smart shot assistant detects movement axis mismatch and recommends retake`() {
        val (consistent, _) = SubjectFramingEvaluator.evaluateMovementConsistency(
            expectedMovement = CameraMovement.PAN_LEFT,
            angularSpeedDegPerSec = 14f,
            yawRateRadPerSec = 0.24f,
            pitchRateRadPerSec = 0.02f,
            linearAccelerationMps2 = 0.2f
        )
        assertThat(consistent).isTrue()

        val (verticalMismatch, hint) = SubjectFramingEvaluator.evaluateMovementConsistency(
            expectedMovement = CameraMovement.PAN_LEFT,
            angularSpeedDegPerSec = 26f,
            yawRateRadPerSec = 0.04f,
            pitchRateRadPerSec = 0.45f,
            linearAccelerationMps2 = 0.2f
        )
        assertThat(verticalMismatch).isFalse()
        assertThat(hint).contains("horizontalement")

        val badSamples = List(6) {
            LiveAssistanceTelemetry(
                stabilityState = StabilityState.GOOD_MOTION,
                movementConsistencyOk = false,
                subjectDetected = true
            )
        }
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = badSamples,
            expectedMovement = CameraMovement.PAN_LEFT,
            expectSubject = true
        )
        assertThat(rec).isEqualTo(ShotRecommendation.RETAKE_MOVEMENT_MISMATCH)
    }

    @Test
    fun `HORIZON_LEVEL evaluates real tilt angle independently of bounding box`() {
        val level = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 0.5f,
            linearAccelerationMps2 = 0.1f,
            meanLuminance = 130f,
            laplacianVariance = 45f,
            expectedFraming = FramingGuide.HORIZON_LEVEL,
            subjectBox = null,
            horizonTiltDeg = 1.2f
        )
        assertThat(level.isWarning).isFalse()
        assertThat(level.framingAlignmentScore).isAtLeast(90f)

        val skewed = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 0.5f,
            linearAccelerationMps2 = 0.1f,
            meanLuminance = 130f,
            laplacianVariance = 45f,
            expectedFraming = FramingGuide.HORIZON_LEVEL,
            subjectBox = null,
            horizonTiltDeg = 8.4f
        )
        assertThat(skewed.isWarning).isTrue()
        assertThat(skewed.coachingMessageFr).contains("horizon")
        assertThat(skewed.framingAlignmentScore).isLessThan(60f)
    }

    @Test
    fun `INSUFFICIENT_DATA prevents false GOOD_TAKE or RETAKE on scarce samples, short clips, missing gyro or night black scenes`() {
        val twoSamples = List(2) { LiveAssistanceTelemetry(meanLuminance = 120f) }
        assertThat(
            SubjectFramingEvaluator.evaluateTakeRecommendation(
                samples = twoSamples,
                expectedMovement = CameraMovement.STATIC,
                expectSubject = true
            )
        ).isEqualTo(ShotRecommendation.INSUFFICIENT_DATA)

        val validSamples = List(8) { LiveAssistanceTelemetry(meanLuminance = 120f, subjectDetected = true) }
        assertThat(
            SubjectFramingEvaluator.evaluateTakeRecommendation(
                samples = validSamples,
                expectedMovement = CameraMovement.PAN_RIGHT,
                expectSubject = false,
                recordedDurationMs = 900L
            )
        ).isEqualTo(ShotRecommendation.INSUFFICIENT_DATA)

        assertThat(
            SubjectFramingEvaluator.evaluateTakeRecommendation(
                samples = validSamples,
                expectedMovement = CameraMovement.PAN_RIGHT,
                expectSubject = false,
                recordedDurationMs = 4_000L,
                hasGyroscope = false
            )
        ).isEqualTo(ShotRecommendation.INSUFFICIENT_DATA)

        val darkSamples = List(8) { LiveAssistanceTelemetry(meanLuminance = 3f) }
        assertThat(
            SubjectFramingEvaluator.evaluateTakeRecommendation(
                samples = darkSamples,
                expectedMovement = CameraMovement.STATIC,
                expectSubject = false
            )
        ).isEqualTo(ShotRecommendation.INSUFFICIENT_DATA)

        val darkLive = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 0.5f,
            linearAccelerationMps2 = 0.1f,
            meanLuminance = 4f,
            laplacianVariance = 2f
        )
        assertThat(darkLive.recommendation).isEqualTo(ShotRecommendation.INSUFFICIENT_DATA)
    }
}
