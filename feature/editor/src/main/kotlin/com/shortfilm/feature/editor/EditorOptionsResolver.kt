package com.shortfilm.feature.editor

import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.engine.renderer.RenderRequestOptions

data class ResolvedEditorTimelineParams(
    val colorGradingOverride: ColorGradingProfile? = null,
    val lutIntensityOverride: Float? = null,
    val visualEffectsOverride: List<VisualEffectSpec>? = null,
    val speedOverridesByShotId: Map<String, SpeedProfile> = emptyMap(),
    val transitionOverridesByShotId: Map<String, TransitionType> = emptyMap(),
    val transitionDurationOverridesMsByShotId: Map<String, Long> = emptyMap()
)

/**
 * Garantit la parité stricte entre la timeline prévisualisée dans l'éditeur
 * et les options transmises au moteur d'export (`FilmRenderEngine`).
 *
 * En `QUICK_CINEMA` ou en `CREATOR` sans modification manuelle, toutes les
 * surcharges restent `null`, préservant intégralement `RenderProfileSpec.lutIntensity`,
 * `RenderProfileSpec.visualEffects` et `defaultTransition`.
 */
object EditorOptionsResolver {

    fun resolveForTimeline(
        project: FilmProject,
        controls: EditorControlsState
    ): ResolvedEditorTimelineParams {
        if (project.experienceMode != ExperienceMode.CREATOR) {
            return ResolvedEditorTimelineParams()
        }
        val explicitEffects = controls.visualEffectsOverride?.entries
            ?.sortedBy { it.key.ordinal }
            ?.filter { it.value > 0.005f }
            ?.map { (type, intensity) -> VisualEffectSpec(type, intensity.coerceIn(0f, 1f)) }

        return ResolvedEditorTimelineParams(
            colorGradingOverride = controls.colorGradingOverride,
            lutIntensityOverride = controls.lutIntensityOverride?.coerceIn(0f, 1f),
            visualEffectsOverride = explicitEffects,
            speedOverridesByShotId = controls.speedOverridesByShotId,
            transitionOverridesByShotId = controls.transitionOverridesByShotId,
            transitionDurationOverridesMsByShotId = controls.transitionDurationOverridesMsByShotId
        )
    }

    fun buildExportRequest(
        project: FilmProject,
        controls: EditorControlsState,
        selectedShortEdgePx: Int
    ): EditorExportRequest {
        val resolved = resolveForTimeline(project, controls)
        return EditorExportRequest(
            projectId = project.id,
            colorGradingOverride = resolved.colorGradingOverride,
            lutIntensityOverride = resolved.lutIntensityOverride,
            visualEffectsOverride = resolved.visualEffectsOverride,
            speedOverridesByShotId = resolved.speedOverridesByShotId,
            transitionOverridesByShotId = resolved.transitionOverridesByShotId,
            transitionDurationOverridesMsByShotId = resolved.transitionDurationOverridesMsByShotId,
            keepOriginalAudio = controls.keepOriginalAudio,
            showOpeningTitle = controls.showOpeningTitle,
            openingTitleOverride = controls.customOpeningTitle?.trim()?.takeIf { it.isNotEmpty() },
            openingSubtitleOverride = controls.customOpeningSubtitle?.trim()?.takeIf { it.isNotEmpty() },
            showClosingTitle = controls.showClosingTitle,
            closingTitleOverride = controls.customClosingTitle?.trim()?.takeIf { it.isNotEmpty() },
            closingSubtitleOverride = controls.customClosingSubtitle?.trim()?.takeIf { it.isNotEmpty() },
            shortEdgePx = selectedShortEdgePx,
            multiVersion = controls.multiVersionExport
        )
    }

    fun buildRenderOptions(
        project: FilmProject,
        controls: EditorControlsState,
        shortEdgePx: Int
    ): RenderRequestOptions {
        val resolved = resolveForTimeline(project, controls)
        return RenderRequestOptions(
            colorGradingOverride = resolved.colorGradingOverride,
            lutIntensityOverride = resolved.lutIntensityOverride,
            visualEffectsOverride = resolved.visualEffectsOverride,
            speedOverridesByShotId = resolved.speedOverridesByShotId,
            transitionOverridesByShotId = resolved.transitionOverridesByShotId,
            transitionDurationOverridesMsByShotId = resolved.transitionDurationOverridesMsByShotId,
            keepOriginalAudio = controls.keepOriginalAudio,
            showOpeningTitle = controls.showOpeningTitle,
            openingTitleOverride = controls.customOpeningTitle?.trim()?.takeIf { it.isNotEmpty() },
            openingSubtitleOverride = controls.customOpeningSubtitle?.trim()?.takeIf { it.isNotEmpty() },
            showClosingTitle = controls.showClosingTitle,
            closingTitleOverride = controls.customClosingTitle?.trim()?.takeIf { it.isNotEmpty() },
            closingSubtitleOverride = controls.customClosingSubtitle?.trim()?.takeIf { it.isNotEmpty() },
            shortEdgePx = shortEdgePx,
            multiVersion = controls.multiVersionExport
        )
    }

    internal fun seedVisualEffectsMap(
        specEffects: List<VisualEffectSpec>,
        currentOverride: Map<VisualEffectType, Float>?
    ): MutableMap<VisualEffectType, Float> =
        (currentOverride ?: specEffects.associate { it.type to it.clampedIntensity }).toMutableMap()
}
