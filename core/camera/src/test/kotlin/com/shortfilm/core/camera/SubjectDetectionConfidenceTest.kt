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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SubjectDetectionConfidenceTest {

    private fun sampleWithStatus(
        status: SubjectDetectionStatus,
        presence: SubjectPresenceState = if (status == SubjectDetectionStatus.SUBJECT_FOUND) {
            SubjectPresenceState.RULE_OF_THIRDS
        } else {
            SubjectPresenceState.NOT_FOUND
        }
    ): LiveAssistanceTelemetry = LiveAssistanceTelemetry(
        stabilityState = StabilityState.STEADY,
        exposureState = ExposureState.OPTIMAL,
        sharpnessState = SharpnessState.SHARP,
        meanLuminance = 130f,
        sharpnessScore = 55f,
        subjectDetected = status == SubjectDetectionStatus.SUBJECT_FOUND,
        subjectPresenceState = presence,
        movementConsistencyOk = true,
        hasGyroscope = true,
        subjectDetectionStatus = status
    )

    @Test
    fun `1 detector ran and found subject yields HIGH confidence and GOOD_TAKE`() {
        val samples = List(6) { sampleWithStatus(SubjectDetectionStatus.SUBJECT_FOUND) }

        val confidence = SubjectFramingEvaluator.evaluateTakeConfidence(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            recordedDurationMs = 3_500L,
            hasGyroscope = true,
            expectSubject = true
        )
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            expectSubject = true,
            recordedDurationMs = 3_500L,
            hasGyroscope = true
        )

        assertEquals(AnalysisConfidence.HIGH, confidence)
        assertEquals(ShotRecommendation.GOOD_TAKE, rec)
    }

    @Test
    fun `2 detector ran cleanly with NO_SUBJECT_DETECTED on portrait triggers RETAKE_SUBJECT_MISSING`() {
        val samples = List(6) { sampleWithStatus(SubjectDetectionStatus.NO_SUBJECT_DETECTED) }

        val confidence = SubjectFramingEvaluator.evaluateTakeConfidence(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            recordedDurationMs = 3_500L,
            hasGyroscope = true,
            expectSubject = true
        )
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            expectSubject = true,
            recordedDurationMs = 3_500L,
            hasGyroscope = true
        )

        assertEquals(AnalysisConfidence.HIGH, confidence)
        assertEquals(ShotRecommendation.RETAKE_SUBJECT_MISSING, rec)
    }

    @Test
    fun `landscape without faces is not penalized when NO_SUBJECT_DETECTED`() {
        val samples = List(6) { sampleWithStatus(SubjectDetectionStatus.NO_SUBJECT_DETECTED) }

        val confidence = SubjectFramingEvaluator.evaluateTakeConfidence(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            recordedDurationMs = 4_000L,
            hasGyroscope = true,
            expectSubject = false
        )
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            expectSubject = false,
            recordedDurationMs = 4_000L,
            hasGyroscope = true
        )

        assertEquals(AnalysisConfidence.HIGH, confidence)
        assertEquals(ShotRecommendation.GOOD_TAKE, rec)
    }

    @Test
    fun `3 DETECTOR_UNAVAILABLE degrades confidence on subject shot and never recommends RETAKE_SUBJECT_MISSING`() {
        val samples = List(6) { sampleWithStatus(SubjectDetectionStatus.DETECTOR_UNAVAILABLE) }

        val confidence = SubjectFramingEvaluator.evaluateTakeConfidence(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            recordedDurationMs = 3_500L,
            hasGyroscope = true,
            expectSubject = true
        )
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            expectSubject = true,
            recordedDurationMs = 3_500L,
            hasGyroscope = true
        )

        assertEquals(AnalysisConfidence.LOW, confidence)
        assertNotEquals(ShotRecommendation.RETAKE_SUBJECT_MISSING, rec)
        assertEquals(ShotRecommendation.GOOD_TAKE, rec)
    }

    @Test
    fun `4 DETECTOR_ERROR_OR_INTERRUPTED degrades confidence and never recommends RETAKE_SUBJECT_MISSING`() {
        val samples = List(6) { sampleWithStatus(SubjectDetectionStatus.DETECTOR_ERROR_OR_INTERRUPTED) }

        val confidence = SubjectFramingEvaluator.evaluateTakeConfidence(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            recordedDurationMs = 3_500L,
            hasGyroscope = true,
            expectSubject = true
        )
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            expectSubject = true,
            recordedDurationMs = 3_500L,
            hasGyroscope = true
        )

        assertEquals(AnalysisConfidence.LOW, confidence)
        assertNotEquals(ShotRecommendation.RETAKE_SUBJECT_MISSING, rec)
    }

    @Test
    fun `5 NOT_EXECUTED on majority of frames prevents RETAKE_SUBJECT_MISSING`() {
        val samples = listOf(
            sampleWithStatus(SubjectDetectionStatus.NO_SUBJECT_DETECTED),
            sampleWithStatus(SubjectDetectionStatus.NOT_EXECUTED),
            sampleWithStatus(SubjectDetectionStatus.NOT_EXECUTED),
            sampleWithStatus(SubjectDetectionStatus.NOT_EXECUTED),
            sampleWithStatus(SubjectDetectionStatus.NOT_EXECUTED),
            sampleWithStatus(SubjectDetectionStatus.NOT_EXECUTED)
        )

        val confidence = SubjectFramingEvaluator.evaluateTakeConfidence(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            recordedDurationMs = 3_500L,
            hasGyroscope = true,
            expectSubject = true
        )
        val rec = SubjectFramingEvaluator.evaluateTakeRecommendation(
            samples = samples,
            expectedMovement = CameraMovement.STATIC,
            expectSubject = true,
            recordedDurationMs = 3_500L,
            hasGyroscope = true
        )

        assertEquals(AnalysisConfidence.LOW, confidence)
        assertNotEquals(ShotRecommendation.RETAKE_SUBJECT_MISSING, rec)
    }

    @Test
    fun `AssistanceEvaluator propagates all SubjectDetectionStatus values consistently`() {
        val wideNoSubject = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 0.5f,
            linearAccelerationMps2 = 0.05f,
            meanLuminance = 130f,
            laplacianVariance = 50f,
            expectedFraming = FramingGuide.HORIZON_LEVEL,
            shotType = ShotType.WIDE,
            subjectBox = null,
            subjectDetectionStatus = SubjectDetectionStatus.NO_SUBJECT_DETECTED
        )
        assertEquals(AnalysisConfidence.HIGH, wideNoSubject.analysisConfidence)
        assertEquals(SubjectDetectionStatus.NO_SUBJECT_DETECTED, wideNoSubject.subjectDetectionStatus)

        val portraitUnavailable = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 0.5f,
            linearAccelerationMps2 = 0.05f,
            meanLuminance = 130f,
            laplacianVariance = 50f,
            expectedFraming = FramingGuide.CENTER_SUBJECT,
            shotType = ShotType.CLOSE_UP,
            subjectBox = null,
            subjectDetectionStatus = SubjectDetectionStatus.DETECTOR_UNAVAILABLE
        )
        assertEquals(AnalysisConfidence.LOW, portraitUnavailable.analysisConfidence)
        assertEquals(SubjectDetectionStatus.DETECTOR_UNAVAILABLE, portraitUnavailable.subjectDetectionStatus)

        val portraitFound = AssistanceEvaluator.evaluate(
            expectedMovement = CameraMovement.STATIC,
            angularSpeedDegPerSec = 0.5f,
            linearAccelerationMps2 = 0.05f,
            meanLuminance = 130f,
            laplacianVariance = 50f,
            expectedFraming = FramingGuide.CENTER_SUBJECT,
            shotType = ShotType.CLOSE_UP,
            subjectBox = NormalizedBoundingBox(0.35f, 0.25f, 0.65f, 0.75f),
            subjectKindFr = "Visage",
            subjectDetectionStatus = SubjectDetectionStatus.NOT_EXECUTED
        )
        assertEquals(AnalysisConfidence.HIGH, portraitFound.analysisConfidence)
        assertEquals(SubjectDetectionStatus.SUBJECT_FOUND, portraitFound.subjectDetectionStatus)
    }
}
