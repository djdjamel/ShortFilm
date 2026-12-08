package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RhythmStyle
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec

data class TimelineClip(
    val projectShotId: String,
    val shotOrderIndex: Int,
    val shotTitle: String,
    val sceneTitle: String,
    val takeId: String,
    val takeNumber: Int,
    val localVideoPath: String,
    val sourceDurationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val timelineStartMs: Long,
    val timelineEndMs: Long,
    val isManualTrim: Boolean,
    val speedProfile: SpeedProfile = SpeedProfile.NORMAL,
    val allowSlowMotion: Boolean = false,
    val transitionIn: TransitionType = TransitionType.CUT,
    val transitionOut: TransitionType = TransitionType.CUT,
    val fadeInDurationMs: Long = 0L,
    val fadeOutDurationMs: Long = 0L,
    val requestedTransitionOut: TransitionType = transitionOut,
    val overlapInMs: Long = 0L,
    val overlapOutMs: Long = 0L,
    val whipPanAxisX: Float = 0f,
    val whipPanAxisY: Float = 0f,
    val audioFadeInMs: Long = fadeInDurationMs,
    val audioFadeOutMs: Long = fadeOutDurationMs,
    val analysisConfidence: AnalysisConfidence = AnalysisConfidence.HIGH,
    val isCutOnStrongBeat: Boolean = false
) {
    /** Durée du segment source sélectionné (avant application du speed profile). */
    val clipDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(100L)

    /** Durée réelle sur la timeline finale (après ralenti / speed ramping). */
    val outputDurationMs: Long
        get() = SpeedCurveCalculator.calculateOutputDurationMs(clipDurationMs, speedProfile)
}

data class TimelineTitleOverlay(
    val title: String,
    val subtitle: String,
    val startMs: Long,
    val endMs: Long
)

data class FilmTimeline(
    val projectId: String,
    val title: String,
    val renderProfile: RenderProfile,
    val aspectRatio: AspectRatio,
    val outputWidth: Int,
    val outputHeight: Int,
    val colorGrading: ColorGradingProfile,
    val lutIntensity: Float = 1.0f,
    val visualEffects: List<VisualEffectSpec> = emptyList(),
    val titleTypography: String = "",
    val keepOriginalAudio: Boolean,
    val showOpeningTitle: Boolean,
    val musicAssetPath: String,
    val musicTitle: String,
    val clips: List<TimelineClip>,
    val openingTitle: TimelineTitleOverlay?,
    val totalDurationMs: Long,
    val musicBpm: Int = 0,
    val beatGridMs: List<Long> = emptyList(),
    val beatSyncApplied: Boolean = false,
    val rhythmStyle: RhythmStyle = RhythmStyle.STEADY,
    val transitionSfxAssetPath: String? = null,
    val sfxVolume: Float = 0.35f,
    val showClosingTitle: Boolean = false,
    val closingTitle: TimelineTitleOverlay? = null
)
