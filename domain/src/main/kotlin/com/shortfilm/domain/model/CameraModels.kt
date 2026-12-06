package com.shortfilm.domain.model

enum class HardwareProfileTier(val id: String, val labelFr: String, val captureSpecFr: String) {
    STANDARD("standard", "Standard", "Capture 1080p · 30 fps"),
    ADVANCED("advanced", "Advanced", "Capture 1080p 60 fps / 4K 30 fps"),
    PREMIUM("premium", "Premium", "Multi-optiques · 4K · Stabilisation matérielle")
}

data class LensZoomPreset(
    val label: String,
    val zoomRatio: Float
)

data class DeviceCapabilities(
    val deviceModel: String,
    val tier: HardwareProfileTier,
    val supports4K: Boolean,
    val supports1080p: Boolean,
    val supports60Fps: Boolean,
    val supportsVideoStabilization: Boolean,
    val hasFrontCamera: Boolean,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val zoomPresets: List<LensZoomPreset>,
    val availableStorageMb: Long,
    val isThermalNominal: Boolean,
    val supportsHdr: Boolean = false,
    val supports1080p60Fps: Boolean = supports60Fps,
    val supports4K60Fps: Boolean = false
)

enum class StabilityState(val labelFr: String) {
    STEADY("Stable"),
    GOOD_MOTION("Mouvement fluide"),
    TOO_FAST("Trop rapide"),
    SHAKY("Instable")
}

enum class ExposureState(val labelFr: String) {
    OPTIMAL("Exposition OK"),
    UNDEREXPOSED("Sous-exposé"),
    OVEREXPOSED("Surexposé")
}

enum class SharpnessState(val labelFr: String) {
    SHARP("Net"),
    SOFT_FOCUS("Flou détecté")
}

data class NormalizedBoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float
        get() = ((left + right) * 0.5f).coerceIn(0f, 1f)

    val centerY: Float
        get() = ((top + bottom) * 0.5f).coerceIn(0f, 1f)

    val areaFraction: Float
        get() = ((right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)).coerceIn(0f, 1f)
}

enum class SubjectDetectionStatus {
    SUBJECT_FOUND,
    NO_SUBJECT_DETECTED,
    DETECTOR_UNAVAILABLE,
    DETECTOR_ERROR_OR_INTERRUPTED,
    NOT_EXECUTED
}

data class LiveAssistanceTelemetry(
    val stabilityState: StabilityState = StabilityState.STEADY,
    val exposureState: ExposureState = ExposureState.OPTIMAL,
    val sharpnessState: SharpnessState = SharpnessState.SHARP,
    val angularSpeedDegPerSec: Float = 0f,
    val meanLuminance: Float = 120f,
    val sharpnessScore: Float = 50f,
    val liveQualityScore: Float = 88f,
    val coachingMessageFr: String = "Cadrez votre plan et lancez l'enregistrement",
    val isWarning: Boolean = false,
    val subjectDetected: Boolean = false,
    val subjectKindFr: String? = null,
    val subjectNormalizedBox: NormalizedBoundingBox? = null,
    val framingAlignmentScore: Float = 85f,
    val subjectPresenceState: SubjectPresenceState = SubjectPresenceState.NOT_FOUND,
    val movementConsistencyOk: Boolean = true,
    val recommendation: ShotRecommendation = ShotRecommendation.GOOD_TAKE,
    val analysisConfidence: AnalysisConfidence = AnalysisConfidence.HIGH,
    val horizonTiltDeg: Float? = null,
    val hasGyroscope: Boolean = true,
    val subjectDetectionStatus: SubjectDetectionStatus = if (subjectDetected) {
        SubjectDetectionStatus.SUBJECT_FOUND
    } else {
        SubjectDetectionStatus.NOT_EXECUTED
    }
)
