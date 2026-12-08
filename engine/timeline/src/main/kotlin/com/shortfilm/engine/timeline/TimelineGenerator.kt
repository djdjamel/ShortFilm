package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RhythmStyle
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToLong

class TimelineGenerator @Inject constructor() {

    private data class DraftClip(
        val shot: ProjectShot,
        val sourceDurationMs: Long,
        val trimStartMs: Long,
        val trimEndMs: Long,
        val isManualTrim: Boolean,
        val speedProfile: SpeedProfile,
        val outputDurationMs: Long
    )

    /**
     * Génère de façon strictement déterministe la timeline complète d'un projet à partir
     * des prises sélectionnées, des fenêtres optimales analysées, des profils de vitesse,
     * de la grille rythmique musicale ([beatGrid]) et des transitions qualifiées avec chevauchement.
     */
    fun generate(
        project: FilmProject,
        autoWindowsByTakeId: Map<String, Pair<Long, Long>> = emptyMap(),
        colorGradingOverride: ColorGradingProfile? = null,
        lutIntensityOverride: Float? = null,
        visualEffectsOverride: List<VisualEffectSpec>? = null,
        speedOverridesByShotId: Map<String, SpeedProfile> = emptyMap(),
        transitionOverridesByShotId: Map<String, TransitionType> = emptyMap(),
        transitionDurationOverridesMsByShotId: Map<String, Long> = emptyMap(),
        renderProfileOverride: RenderProfile? = null,
        aspectRatioOverride: AspectRatio? = null,
        keepOriginalAudio: Boolean = false,
        showOpeningTitle: Boolean = true,
        openingTitleOverride: String? = null,
        openingSubtitleOverride: String? = null,
        showClosingTitle: Boolean = false,
        closingTitleOverride: String? = null,
        closingSubtitleOverride: String? = null,
        shortEdgePx: Int = 1080,
        beatGrid: BeatGrid? = null,
        boundaryProfilesByShotId: Map<String, Pair<ShotBoundaryVisualProfile, ShotBoundaryVisualProfile>> = emptyMap(),
        analysisConfidenceByTakeId: Map<String, AnalysisConfidence> = emptyMap()
    ): FilmTimeline {
        val effectiveRenderProfile = renderProfileOverride ?: project.renderProfile
        val effectiveAspectRatio = aspectRatioOverride ?: project.aspectRatio
        val spec = project.template.profileSpec(effectiveRenderProfile)
        val effectiveGrading = colorGradingOverride ?: spec.colorGrading
        val effectiveLutIntensity = (lutIntensityOverride ?: spec.lutIntensity).coerceIn(0f, 1f)
        val effectiveVisualEffects = visualEffectsOverride ?: spec.visualEffects

        val (outW, outH) = resolveDimensions(effectiveAspectRatio, shortEdgePx)

        val capturedShots = project.shots
            .sortedBy { it.templateShot.orderIndex }
            .filter { it.selectedTake != null }

        if (capturedShots.isEmpty()) {
            return FilmTimeline(
                projectId = project.id,
                title = project.title,
                renderProfile = effectiveRenderProfile,
                aspectRatio = effectiveAspectRatio,
                outputWidth = outW,
                outputHeight = outH,
                colorGrading = effectiveGrading,
                lutIntensity = effectiveLutIntensity,
                visualEffects = effectiveVisualEffects,
                titleTypography = spec.titleTypography,
                keepOriginalAudio = keepOriginalAudio,
                showOpeningTitle = showOpeningTitle,
                musicAssetPath = spec.musicAssetPath,
                musicTitle = spec.musicTitle,
                clips = emptyList(),
                openingTitle = null,
                totalDurationMs = 0L,
                musicBpm = beatGrid?.bpm ?: 0,
                beatGridMs = beatGrid?.beatTimestampsMs ?: emptyList(),
                beatSyncApplied = false
            )
        }

        // Phase 1 : calcul initial des bornes de découpe et vitesses par plan
        val totalShotCount = capturedShots.size
        val drafts = capturedShots.mapIndexed { shotIdx, pShot ->
            val take = checkNotNull(pShot.selectedTake)
            val sourceDur = take.durationMs.coerceAtLeast(500L)
            val baseTargetOutputDur = pShot.templateShot.effectiveDurationMs(spec)
            val rhythmFactor = rhythmDurationMultiplier(
                rhythmStyle = spec.rhythmStyle,
                shotIndex = shotIdx,
                totalShots = totalShotCount
            )
            val targetOutputDur = (baseTargetOutputDur * rhythmFactor)
                .roundToLong()
                .coerceIn(750L, 25_000L)

            val defaultSpeedProfile = resolveDefaultSpeedProfile(
                allowSlowMotion = pShot.templateShot.allowSlowMotion,
                renderProfile = effectiveRenderProfile,
                sourceDurationMs = sourceDur,
                takeFps = take.fps
            )
            val effectiveSpeedProfile = speedOverridesByShotId[pShot.id]
                ?: spec.shotSpeedProfiles[pShot.templateShot.id]
                ?: defaultSpeedProfile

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
            DraftClip(
                shot = pShot,
                sourceDurationMs = sourceDur,
                trimStartMs = rawStart,
                trimEndMs = rawEnd,
                isManualTrim = hasValidManual,
                speedProfile = effectiveSpeedProfile,
                outputDurationMs = outputLen
            )
        }.toMutableList()

        // Phase 2 : recalage rythmique narratif des coupes sur la grille musicale
        var beatSyncApplied = false
        if (beatGrid != null && beatGrid.beatTimestampsMs.isNotEmpty() && drafts.size > 1) {
            var beatCursorMs = 0L
            for (i in 0 until drafts.lastIndex) {
                val cur = drafts[i]
                val nominalCutMs = beatCursorMs + cur.outputDurationMs
                if (!cur.isManualTrim) {
                    val windowTolerance = when {
                        spec.rhythmStyle == RhythmStyle.BEAT_LOCKED -> BeatGridGenerator.BEAT_LOCKED_SNAP_WINDOW_MS
                        effectiveRenderProfile == RenderProfile.SOCIAL -> BeatGridGenerator.SOCIAL_SNAP_WINDOW_MS
                        else -> BeatGridGenerator.CINEMATIC_SNAP_WINDOW_MS
                    }
                    val maxPossibleFromSource = SpeedCurveCalculator.calculateOutputDurationMs(
                        cur.sourceDurationMs,
                        cur.speedProfile
                    )
                    val minOutput = (cur.outputDurationMs - windowTolerance).coerceAtLeast(650L)
                    val maxOutput = (cur.outputDurationMs + windowTolerance).coerceAtMost(maxPossibleFromSource)
                    if (maxOutput > minOutput) {
                        val snappedCutMs = BeatGridGenerator.snapCutTimestampMs(
                            targetCutMs = nominalCutMs,
                            beatGrid = beatGrid,
                            renderProfile = effectiveRenderProfile,
                            minCutMs = beatCursorMs + minOutput,
                            maxCutMs = beatCursorMs + maxOutput,
                            rhythmStyle = spec.rhythmStyle
                        )
                        if (snappedCutMs != nominalCutMs) {
                            val newDesiredOutput = (snappedCutMs - beatCursorMs).coerceAtLeast(650L)
                            val newSourceLen = SpeedCurveCalculator.requiredSourceDurationMs(
                                desiredOutputMs = newDesiredOutput,
                                speedProfile = cur.speedProfile
                            ).coerceIn(300L, cur.sourceDurationMs)

                            var adjustedEnd = (cur.trimStartMs + newSourceLen).coerceAtMost(cur.sourceDurationMs)
                            var adjustedStart = cur.trimStartMs
                            if (adjustedEnd - adjustedStart < newSourceLen) {
                                adjustedStart = (adjustedEnd - newSourceLen).coerceAtLeast(0L)
                            }
                            adjustedEnd = adjustedEnd.coerceAtLeast(adjustedStart + 300L)
                            val updatedOutput = SpeedCurveCalculator.calculateOutputDurationMs(
                                adjustedEnd - adjustedStart,
                                cur.speedProfile
                            )
                            drafts[i] = cur.copy(
                                trimStartMs = adjustedStart,
                                trimEndMs = adjustedEnd,
                                outputDurationMs = updatedOutput
                            )
                            beatSyncApplied = true
                        }
                    }
                }
                beatCursorMs += drafts[i].outputDurationMs
            }
        }

        // Phase 3 : qualification des transitions inter-plans & réserve de chevauchement
        val seamTransitions = ArrayList<QualifiedTransition>(drafts.size)
        val minBodyReserveMs = 500L
        var prevOverlapMs = 0L

        for (i in 0 until drafts.lastIndex) {
            val outDraft = drafts[i]
            val inDraft = drafts[i + 1]
            val availableOutReserve = (outDraft.outputDurationMs - minBodyReserveMs - prevOverlapMs).coerceAtLeast(0L)
            val availableInReserve = (inDraft.outputDurationMs - minBodyReserveMs).coerceAtLeast(0L)
            val maxAllowedOverlap = minOf(
                availableOutReserve,
                availableInReserve,
                minOf(outDraft.outputDurationMs, inDraft.outputDurationMs) / 3L
            ).coerceAtLeast(0L)

            val outVisual = boundaryProfilesByShotId[outDraft.shot.id]?.second
            val inVisual = boundaryProfilesByShotId[inDraft.shot.id]?.first
            val requestedTransition = transitionOverridesByShotId[outDraft.shot.id]
                ?: outDraft.shot.templateShot.effectiveTransitionOut(spec)
            val requestedDurationMs = transitionDurationOverridesMsByShotId[outDraft.shot.id]
                ?: spec.transitionDurationMs
            val qualified = TransitionQualifier.qualifyTransition(
                requestedType = requestedTransition,
                renderProfile = effectiveRenderProfile,
                outgoingMovement = outDraft.shot.templateShot.cameraMovement,
                incomingMovement = inDraft.shot.templateShot.cameraMovement,
                outgoingVisual = outVisual,
                incomingVisual = inVisual,
                maxAllowedOverlapMs = maxAllowedOverlap,
                requestedDurationMs = requestedDurationMs
            )
            seamTransitions += qualified
            prevOverlapMs = qualified.overlapMs
        }
        // Dernière sortie (transition finale vers le noir / fin du film)
        val lastRequested = transitionOverridesByShotId[drafts.last().shot.id]
            ?: drafts.last().shot.templateShot.effectiveTransitionOut(spec)
        seamTransitions += QualifiedTransition(
            effectiveType = lastRequested,
            overlapMs = 0L
        )

        // Phase 4 : assemblage final avec timelineStartMs/timelineEndMs chevauchés & audio sync
        var cursorMs = 0L
        val builtClips = drafts.mapIndexed { idx, draft ->
            val pShot = draft.shot
            val take = checkNotNull(pShot.selectedTake)
            val isFirst = idx == 0
            val isLast = idx == drafts.lastIndex

            val inSeam = if (isFirst) null else seamTransitions[idx - 1]
            val outSeam = seamTransitions[idx]
            val overlapIn = inSeam?.overlapMs ?: 0L
            val overlapOut = if (isLast) 0L else outSeam.overlapMs

            if (overlapIn > 0L) {
                cursorMs = (cursorMs - overlapIn).coerceAtLeast(0L)
            }
            val startOnTimeline = cursorMs
            val endOnTimeline = cursorMs + draft.outputDurationMs
            cursorMs = endOnTimeline

            val transitionIn = inSeam?.effectiveType ?: TransitionType.CUT
            val transitionOut = outSeam.effectiveType

            val fadeIn = when {
                isFirst -> 450L.coerceAtMost(draft.outputDurationMs / 3L)
                overlapIn > 0L -> 0L // Fondu vidéo géré par le pont GL bi-texture sans coupure noire
                transitionIn == TransitionType.FADE_BLACK -> 220L.coerceAtMost(draft.outputDurationMs / 4L)
                else -> 0L
            }
            val fadeOut = when {
                isLast -> 650L.coerceAtMost(draft.outputDurationMs / 2L)
                overlapOut > 0L -> 0L // Fondu vidéo géré par le pont GL bi-texture sans coupure noire
                transitionOut == TransitionType.FADE_BLACK -> 280L.coerceAtMost(draft.outputDurationMs / 4L)
                else -> 0L
            }

            val audioFadeIn = when {
                overlapIn > 0L -> overlapIn
                isFirst -> 320L.coerceAtMost(draft.outputDurationMs / 3L)
                else -> fadeIn
            }
            val audioFadeOut = when {
                overlapOut > 0L -> overlapOut
                isLast -> fadeOut
                else -> fadeOut
            }

            TimelineClip(
                projectShotId = pShot.id,
                shotOrderIndex = pShot.templateShot.orderIndex,
                shotTitle = pShot.templateShot.title,
                sceneTitle = pShot.templateShot.sceneTitle,
                takeId = take.id,
                takeNumber = take.takeNumber,
                localVideoPath = take.localUri,
                sourceDurationMs = draft.sourceDurationMs,
                trimStartMs = draft.trimStartMs,
                trimEndMs = draft.trimEndMs,
                timelineStartMs = startOnTimeline,
                timelineEndMs = endOnTimeline,
                isManualTrim = draft.isManualTrim,
                speedProfile = draft.speedProfile,
                allowSlowMotion = pShot.templateShot.allowSlowMotion,
                transitionIn = transitionIn,
                transitionOut = transitionOut,
                fadeInDurationMs = fadeIn,
                fadeOutDurationMs = fadeOut,
                requestedTransitionOut = transitionOverridesByShotId[pShot.id]
                    ?: pShot.templateShot.effectiveTransitionOut(spec),
                overlapInMs = overlapIn,
                overlapOutMs = overlapOut,
                whipPanAxisX = outSeam.whipPanAxis.dirX,
                whipPanAxisY = outSeam.whipPanAxis.dirY,
                audioFadeInMs = audioFadeIn,
                audioFadeOutMs = audioFadeOut,
                analysisConfidence = analysisConfidenceByTakeId[take.id] ?: AnalysisConfidence.HIGH,
                isCutOnStrongBeat = !isLast && beatGrid?.strongBeatTimestampsMs?.any {
                    abs(it - endOnTimeline) <= 65L
                } == true
            )
        }

        val totalDurationMs = builtClips.lastOrNull()?.timelineEndMs ?: 0L
        val titleCard = if (showOpeningTitle && totalDurationMs >= 1500L) {
            val resolvedTitle = openingTitleOverride?.trim()?.takeIf { it.isNotEmpty() } ?: project.title
            val resolvedSubtitle = openingSubtitleOverride?.trim()?.takeIf { it.isNotEmpty() }
                ?: "${project.template.category.labelFr} · ${effectiveRenderProfile.labelFr}"
            TimelineTitleOverlay(
                title = resolvedTitle.uppercase(),
                subtitle = resolvedSubtitle,
                startMs = 150L,
                endMs = 2350L.coerceAtMost(totalDurationMs - 100L)
            )
        } else {
            null
        }
        val closingCard = if (showClosingTitle && builtClips.isNotEmpty() && totalDurationMs >= 1500L) {
            val lastClip = builtClips.last()
            val cardDurMs = 1_800L.coerceAtMost((lastClip.outputDurationMs - 200L).coerceAtLeast(600L))
            val resolvedClosingTitle = closingTitleOverride?.trim()?.takeIf { it.isNotEmpty() } ?: project.title
            val resolvedClosingSubtitle = closingSubtitleOverride?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Réalisé avec Short Film Maker"
            TimelineTitleOverlay(
                title = resolvedClosingTitle.uppercase(),
                subtitle = resolvedClosingSubtitle,
                startMs = (totalDurationMs - cardDurMs).coerceAtLeast(0L),
                endMs = totalDurationMs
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
            lutIntensity = effectiveLutIntensity,
            visualEffects = effectiveVisualEffects,
            titleTypography = spec.titleTypography,
            keepOriginalAudio = keepOriginalAudio,
            showOpeningTitle = showOpeningTitle,
            musicAssetPath = spec.musicAssetPath,
            musicTitle = spec.musicTitle,
            clips = builtClips,
            openingTitle = titleCard,
            totalDurationMs = totalDurationMs,
            musicBpm = beatGrid?.bpm ?: 0,
            beatGridMs = beatGrid?.beatTimestampsMs ?: emptyList(),
            beatSyncApplied = beatSyncApplied,
            rhythmStyle = spec.rhythmStyle,
            transitionSfxAssetPath = spec.transitionSfxAssetPath,
            sfxVolume = spec.sfxVolume.coerceIn(0f, 1f),
            showClosingTitle = showClosingTitle && closingCard != null,
            closingTitle = closingCard
        )
    }

    private fun rhythmDurationMultiplier(
        rhythmStyle: RhythmStyle,
        shotIndex: Int,
        totalShots: Int
    ): Float = when (rhythmStyle) {
        RhythmStyle.STEADY,
        RhythmStyle.BEAT_LOCKED -> 1.0f
        RhythmStyle.PROGRESSIVE_BUILD -> {
            if (totalShots <= 2) {
                1.0f
            } else if (shotIndex == totalShots - 1) {
                // Dernier plan respiratoire (climax/résolution)
                1.0f
            } else {
                val frac = shotIndex.toFloat() / (totalShots - 2).coerceAtLeast(1).toFloat()
                1.20f - 0.58f * frac.coerceIn(0f, 1f)
            }
        }
        RhythmStyle.DYNAMIC_ALTERNATING -> {
            if (totalShots <= 2 || shotIndex == 0 || shotIndex == totalShots - 1) {
                1.0f
            } else if (shotIndex % 2 == 1) {
                0.80f
            } else {
                1.18f
            }
        }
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
