package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.TransitionType

/**
 * Réconcilie de manière déterministe la [FilmTimeline] après l'étape de rendu des ponts
 * bi-textures (`TransitionRenderer`).
 *
 * Toute transition éligible au pont (`CROSS_DISSOLVE` / `WHIP_PAN` avec `overlapOutMs > 0`) qui
 * ne possède pas de pont rendu valide dans [renderedBridgeDurationsMs] est convertie symétriquement
 * en coupe franche (`TransitionType.CUT`) : les chevauchements entrant/sortant, les fondus audio
 * liés au chevauchement et l'axe `whipPanAxisX/Y` sont remis à zéro, puis `timelineStartMs`,
 * `timelineEndMs` et `totalDurationMs` sont intégralement recalculés.
 */
object TransitionTimelineReconciler {

    fun reconcileAfterBridgeRender(
        timeline: FilmTimeline,
        renderedBridgeDurationsMs: Map<Int, Long>
    ): FilmTimeline {
        if (timeline.clips.isEmpty()) return timeline

        val working = timeline.clips.map { it }.toMutableList()

        for (i in 0 until working.lastIndex) {
            val outClip = working[i]
            val inClip = working[i + 1]
            val expectsBridge = outClip.overlapOutMs > 0L &&
                (outClip.transitionOut == TransitionType.CROSS_DISSOLVE ||
                    outClip.transitionOut == TransitionType.WHIP_PAN)

            if (!expectsBridge) continue

            val renderedDurationMs = renderedBridgeDurationsMs[i]?.takeIf { it > 0L }
            if (renderedDurationMs == null) {
                // Fallback symétrique vers CUT : suppression de l'overlap et des fondus/effets liés
                working[i] = outClip.copy(
                    transitionOut = TransitionType.CUT,
                    overlapOutMs = 0L,
                    fadeOutDurationMs = 0L,
                    audioFadeOutMs = 0L,
                    whipPanAxisX = 0f,
                    whipPanAxisY = 0f
                )
                working[i + 1] = inClip.copy(
                    transitionIn = TransitionType.CUT,
                    overlapInMs = 0L,
                    fadeInDurationMs = 0L,
                    audioFadeInMs = 0L
                )
            } else {
                // Aligne exactement les overlaps et fondus audio sur la durée réelle du pont encodé
                val effectiveOverlap = minOf(renderedDurationMs, outClip.overlapOutMs, inClip.overlapInMs.coerceAtLeast(outClip.overlapOutMs))
                working[i] = outClip.copy(
                    overlapOutMs = effectiveOverlap,
                    audioFadeOutMs = effectiveOverlap
                )
                working[i + 1] = inClip.copy(
                    overlapInMs = effectiveOverlap,
                    audioFadeInMs = effectiveOverlap
                )
            }
        }

        // Recalcul séquentiel complet des bornes timelineStartMs / timelineEndMs
        var cursorMs = 0L
        val recalculated = working.mapIndexed { idx, clip ->
            val startMs = if (idx == 0) {
                0L
            } else {
                (cursorMs - clip.overlapInMs).coerceAtLeast(0L)
            }
            val endMs = startMs + clip.outputDurationMs
            cursorMs = endMs
            clip.copy(
                timelineStartMs = startMs,
                timelineEndMs = endMs
            )
        }

        val totalDurationMs = recalculated.lastOrNull()?.timelineEndMs ?: 0L
        val updatedTitle = timeline.openingTitle?.let { title ->
            if (totalDurationMs >= 1_500L) {
                title.copy(endMs = title.endMs.coerceAtMost(totalDurationMs - 100L))
            } else {
                null
            }
        }

        return timeline.copy(
            clips = recalculated,
            totalDurationMs = totalDurationMs,
            openingTitle = updatedTitle
        )
    }
}
