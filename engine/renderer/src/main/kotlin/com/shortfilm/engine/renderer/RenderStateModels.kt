package com.shortfilm.engine.renderer

import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.engine.timeline.FilmTimeline

data class RenderRequestOptions(
    val colorGradingOverride: ColorGradingProfile? = null,
    val lutIntensityOverride: Float? = null,
    val visualEffectsOverride: List<VisualEffectSpec>? = null,
    val speedOverridesByShotId: Map<String, SpeedProfile> = emptyMap(),
    val transitionOverridesByShotId: Map<String, TransitionType> = emptyMap(),
    val transitionDurationOverridesMsByShotId: Map<String, Long> = emptyMap(),
    val keepOriginalAudio: Boolean = false,
    val showOpeningTitle: Boolean = true,
    val openingTitleOverride: String? = null,
    val openingSubtitleOverride: String? = null,
    val showClosingTitle: Boolean = false,
    val closingTitleOverride: String? = null,
    val closingSubtitleOverride: String? = null,
    val shortEdgePx: Int = 1080,
    val multiVersion: Boolean = false
)

data class ExportedFilmArtifact(
    val versionLabel: String,
    val renderProfile: RenderProfile,
    val aspectRatio: AspectRatio,
    val localMp4Path: String,
    val galleryContentUri: String?,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val resolutionLabel: String
)

sealed interface ActiveRenderState {
    data object Idle : ActiveRenderState
    data class PreparingTimeline(val projectId: String) : ActiveRenderState
    data class Rendering(
        val projectId: String,
        val progressPercent: Int,
        val timeline: FilmTimeline,
        val versionIndex: Int = 1,
        val totalVersions: Int = 1,
        val versionLabel: String = "",
        val thermalWarning: Boolean = false,
        val thermalDowngradedTo1080p: Boolean = false,
        val heavyEffectsFilteredForThermal: Boolean = false
    ) : ActiveRenderState
    data class PublishingToGallery(
        val projectId: String,
        val versionIndex: Int = 1,
        val totalVersions: Int = 1,
        val versionLabel: String = ""
    ) : ActiveRenderState
    data class Completed(
        val projectId: String,
        val outputs: List<ExportedFilmArtifact>,
        val thermalDowngradedTo1080p: Boolean = false,
        val heavyEffectsFilteredForThermal: Boolean = false
    ) : ActiveRenderState
    data class Failed(
        val projectId: String,
        val errorMessage: String
    ) : ActiveRenderState
    data class Interrupted(
        val projectId: String,
        val reason: String
    ) : ActiveRenderState
    data class Cancelled(val projectId: String) : ActiveRenderState
}
