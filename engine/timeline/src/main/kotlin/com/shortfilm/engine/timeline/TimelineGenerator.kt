package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import javax.inject.Inject

class TimelineGenerator @Inject constructor() {

    /**
     * Génère de façon strictement déterministe la timeline complète d'un projet à partir
     * des prises sélectionnées, des fenêtres optimales analysées, des profils de vitesse
     * et du profil de rendu actif.
     */
    fun generate(
        project: FilmProject,
        autoWindowsByTakeId: Map<String, Pair<Long, Long>> = emptyMap(),
        colorGradingOverride: ColorGradingProfile? = null,
        speedOverridesByShotId: Map<String, SpeedProfile> = emptyMap(),
        renderProfileOverride: RenderProfile? = null,
        aspectRatioOverride: AspectRatio? = null,
        keepOriginalAudio: Boolean = false,
        showOpeningTitle: Boolean = true,
        shortEdgePx: Int = 1080
    ): FilmTimeline {
        val effectiveRenderProfile = renderProfileOverride ?: project.renderProfile
        val effectiveAspectRatio = aspectRatioOverride ?: project.aspectRatio
        val spec = project.template.profileSpec(effectiveRenderProfile)
        val effectiveGrading = colorGradingOverride ?: spec.colorGrading

        val (outW, outH) = resolveDimensions(effectiveAspectRatio, shortEdgePx)

        val capturedShots = project.shots
            .sortedBy { it.templateShot.orderIndex }
            .filter { it.selectedTake != null }

        var cursorMs = 0L
        var prevTransitionOut = TransitionType.CUT

        val builtClips = capturedShots.mapIndexed { idx, pShot ->
            val take = checkNotNull(pShot.selectedTake)
            val sourceDur = take.durationMs.coerceAtLeast(500L)
            val targetOutputDur = pShot.templateShot.effectiveDurationMs(spec)

            val defaultSpeedProfile = resolveDefaultSpeedProfile(
                allowSlowMotion = pShot.templateShot.allowSlowMotion,
                renderProfile = effectiveRenderProfile,
                sourceDurationMs = sourceDur,
                takeFps = take.fps
            )
            val effectiveSpeedProfile = speedOverridesByShotId[pShot.id] ?: defaultSpeedProfile

            val desiredSourceLen = SpeedCurveCalculator.requiredSourceDurationMs(
                desiredOutputMs = targetOutputDur,
                speedProfile = effectiveSpeedProfile
            ).coerceAtMost(sourceDur)

            val manualStart = pShot.customTrimStartMs
            val manualEnd = pShot.customTrimEndMs
            val hasValidManual = manualStart != null && manualEnd != null &&
                manualEnd > manualStart + 300L && manualStart >= 0L

            val (rawStart, rawEnd) = when {
                hasValidManual -> {
                    val s = manualStart!!.coerceIn(0L, (sourceDur - 300L).coerceAtLeast(0L))
                    val e = manualEnd!!.coerceIn(s + 300L, sourceDur)
                    s to e
                }
                autoWindowsByTakeId.containsKey(take.id) && effectiveSpeedProfile == SpeedProfile.NORMAL -> {
                    val (autoS, autoE) = autoWindowsByTakeId.getValue(take.id)
                    val s = autoS.coerceIn(0L, (sourceDur - 300L).coerceAtLeast(0L))
                    val e = autoE.coerceIn(s + 300L, sourceDur)
                    s to e
                }
                autoWindowsByTakeId.containsKey(take.id) -> {
                    // Centre la durée source adaptée à la courbe de vitesse autour du point fort détecté
                    val (autoS, autoE) = autoWindowsByTakeId.getValue(take.id)
                    val autoCenter = (autoS + autoE) / 2L
                    val s = (autoCenter - desiredSourceLen / 2L)
                        .coerceIn(0L, (sourceDur - desiredSourceLen).coerceAtLeast(0L))
                    val e = (s + desiredSourceLen).coerceAtMost(sourceDur)
                    s to e
                }
                else -> {
                    val centeredStart = ((sourceDur - desiredSourceLen) / 2L).coerceAtLeast(0L)
                    centeredStart to (centeredStart + desiredSourceLen).coerceAtMost(sourceDur)
                }
            }

            val sourceClipLen = (rawEnd - rawStart).coerceAtLeast(300L)
            val outputLen = SpeedCurveCalculator.calculateOutputDurationMs(sourceClipLen, effectiveSpeedProfile)
            val startOnTimeline = cursorMs
            val endOnTimeline = cursorMs + outputLen
            cursorMs = endOnTimeline

            val isFirst = idx == 0
            val isLast = idx == capturedShots.lastIndex
            val transitionIn = if (isFirst) TransitionType.CUT else prevTransitionOut
            val transitionOut = pShot.templateShot.transitionOut
            prevTransitionOut = transitionOut

            val fadeIn = when {
                isFirst -> 450L.coerceAtMost(outputLen / 3L)
                transitionIn == TransitionType.CROSS_DISSOLVE ||
                    transitionIn == TransitionType.FADE_BLACK -> 220L.coerceAtMost(outputLen / 4L)
                transitionIn == TransitionType.WHIP_PAN -> 140L.coerceAtMost(outputLen / 5L)
                else -> 0L
            }
            val fadeOut = when {
                isLast -> 650L.coerceAtMost(outputLen / 2L)
                transitionOut == TransitionType.FADE_BLACK -> 280L.coerceAtMost(outputLen / 4L)
                transitionOut == TransitionType.CROSS_DISSOLVE -> 220L.coerceAtMost(outputLen / 4L)
                else -> 0L
            }

            TimelineClip(
                projectShotId = pShot.id,
                shotOrderIndex = pShot.templateShot.orderIndex,
                shotTitle = pShot.templateShot.title,
                sceneTitle = pShot.templateShot.sceneTitle,
                takeId = take.id,
                takeNumber = take.takeNumber,
                localVideoPath = take.localUri,
                sourceDurationMs = sourceDur,
                trimStartMs = rawStart,
                trimEndMs = rawEnd,
                timelineStartMs = startOnTimeline,
                timelineEndMs = endOnTimeline,
                isManualTrim = hasValidManual,
                speedProfile = effectiveSpeedProfile,
                allowSlowMotion = pShot.templateShot.allowSlowMotion,
                transitionIn = transitionIn,
                transitionOut = transitionOut,
                fadeInDurationMs = fadeIn,
                fadeOutDurationMs = fadeOut
            )
        }

        val titleCard = if (showOpeningTitle && cursorMs >= 1500L) {
            TimelineTitleOverlay(
                title = project.title.uppercase(),
                subtitle = "${project.template.category.labelFr} · ${effectiveRenderProfile.labelFr}",
                startMs = 150L,
                endMs = 2350L.coerceAtMost(cursorMs - 100L)
            )
        } else {
            null
        }

        return FilmTimeline(
            projectId = project.id,
            title = project.title,
            renderProfile = effectiveRenderProfile,
            aspectRatio = effectiveAspectRatio,
            outputWidth = outW,
            outputHeight = outH,
            colorGrading = effectiveGrading,
            keepOriginalAudio = keepOriginalAudio,
            showOpeningTitle = showOpeningTitle,
            musicAssetPath = spec.musicAssetPath,
            musicTitle = spec.musicTitle,
            clips = builtClips,
            openingTitle = titleCard,
            totalDurationMs = cursorMs
        )
    }

    private fun resolveDefaultSpeedProfile(
        allowSlowMotion: Boolean,
        renderProfile: RenderProfile,
        sourceDurationMs: Long,
        takeFps: Float
    ): SpeedProfile {
        if (!allowSlowMotion || sourceDurationMs < 1500L) return SpeedProfile.NORMAL
        return when (renderProfile) {
            RenderProfile.CINEMATIC -> if (takeFps >= 48f || sourceDurationMs >= 3000L) {
                SpeedProfile.SLOW_MO
            } else {
                SpeedProfile.NORMAL
            }
            RenderProfile.SOCIAL -> if (sourceDurationMs >= 2200L) {
                SpeedProfile.SPEED_RAMP
            } else {
                SpeedProfile.NORMAL
            }
        }
    }

    private fun resolveDimensions(ratio: AspectRatio, shortEdge: Int): Pair<Int, Int> {
        val evenShort = (shortEdge / 2) * 2
        val longEdge = ((evenShort * 16) / 9 / 2) * 2
        return when (ratio) {
            AspectRatio.VERTICAL_9_16 -> evenShort to longEdge
            AspectRatio.HORIZONTAL_16_9 -> longEdge to evenShort
            AspectRatio.SQUARE_1_1 -> evenShort to evenShort
        }
    }
}
