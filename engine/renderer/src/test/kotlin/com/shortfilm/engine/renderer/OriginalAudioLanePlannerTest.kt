package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
import org.junit.Test
import kotlin.math.sqrt

class OriginalAudioLanePlannerTest {

    private fun clip(
        index: Int,
        startMs: Long,
        endMs: Long,
        overlapInMs: Long = 0L,
        overlapOutMs: Long = 0L,
        transitionIn: TransitionType = TransitionType.CUT,
        transitionOut: TransitionType = TransitionType.CUT
    ): TimelineClip {
        val duration = endMs - startMs
        return TimelineClip(
            projectShotId = "shot_$index",
            shotOrderIndex = index,
            shotTitle = "Clip $index",
            sceneTitle = "Scene",
            takeId = "take_$index",
            takeNumber = 1,
            localVideoPath = "/tmp/clip_$index.mp4",
            sourceDurationMs = duration,
            trimStartMs = 0L,
            trimEndMs = duration,
            timelineStartMs = startMs,
            timelineEndMs = endMs,
            isManualTrim = false,
            transitionIn = transitionIn,
            transitionOut = transitionOut,
            overlapInMs = overlapInMs,
            overlapOutMs = overlapOutMs,
            audioFadeInMs = overlapInMs,
            audioFadeOutMs = overlapOutMs
        )
    }

    private fun timelineOf(
        keepOriginalAudio: Boolean,
        clips: List<TimelineClip>
    ): FilmTimeline = FilmTimeline(
        projectId = "proj_audio",
        title = "Audio Continuity",
        renderProfile = RenderProfile.CINEMATIC,
        aspectRatio = AspectRatio.HORIZONTAL_16_9,
        outputWidth = 1280,
        outputHeight = 720,
        colorGrading = ColorGradingProfile.NATURAL_LANDSCAPE,
        keepOriginalAudio = keepOriginalAudio,
        showOpeningTitle = false,
        musicAssetPath = "",
        musicTitle = "",
        clips = clips,
        openingTitle = null,
        totalDurationMs = clips.lastOrNull()?.timelineEndMs ?: 0L
    )

    @Test
    fun `bridged cross dissolve splits overlapping clips across two audio lanes without silence gap`() {
        val timeline = timelineOf(
            keepOriginalAudio = true,
            clips = listOf(
                clip(0, 0L, 3_000L, overlapOutMs = 450L, transitionOut = TransitionType.CROSS_DISSOLVE),
                clip(1, 2_550L, 5_550L, overlapInMs = 450L, transitionIn = TransitionType.CROSS_DISSOLVE)
            )
        )

        val lanes = OriginalAudioLanePlanner.planAudioLanes(timeline)
        assertThat(lanes).hasSize(2)

        assertThat(lanes[0]).hasSize(1)
        val lane0Clip = lanes[0][0] as AudioLaneSegment.ClipAudio
        assertThat(lane0Clip.clipIndex).isEqualTo(0)
        assertThat(lane0Clip.clip.timelineStartMs).isEqualTo(0L)
        assertThat(lane0Clip.clip.timelineEndMs).isEqualTo(3_000L)

        assertThat(lanes[1]).hasSize(2)
        val lane1Gap = lanes[1][0] as AudioLaneSegment.Gap
        val lane1Clip = lanes[1][1] as AudioLaneSegment.ClipAudio
        assertThat(lane1Gap.durationMs).isEqualTo(2_550L)
        assertThat(lane1Clip.clipIndex).isEqualTo(1)
        assertThat(lane1Clip.clip.timelineStartMs).isEqualTo(2_550L)
        assertThat(lane1Clip.clip.timelineEndMs).isEqualTo(5_550L)
    }

    @Test
    fun `multi-transition timeline alternates lanes and reuses freed lane with positive gaps`() {
        // Clip 0: 0..2500 (dissolve out 500)
        // Clip 1: 2000..4500 (whip pan out 300)
        // Clip 2: 4200..6500 (CUT to Clip 3) -> Clip 2 >= 2500 (Lane 0 free, gap 1700ms!)
        // Clip 3: 6500..8500 -> Lane 0 free immediately (no gap!)
        val timeline = timelineOf(
            keepOriginalAudio = true,
            clips = listOf(
                clip(0, 0L, 2_500L, overlapOutMs = 500L, transitionOut = TransitionType.CROSS_DISSOLVE),
                clip(1, 2_000L, 4_500L, overlapInMs = 500L, overlapOutMs = 300L, transitionIn = TransitionType.CROSS_DISSOLVE, transitionOut = TransitionType.WHIP_PAN),
                clip(2, 4_200L, 6_500L, overlapInMs = 300L, transitionIn = TransitionType.WHIP_PAN, transitionOut = TransitionType.CUT),
                clip(3, 6_500L, 8_500L, transitionIn = TransitionType.CUT)
            )
        )

        val lanes = OriginalAudioLanePlanner.planAudioLanes(timeline)
        assertThat(lanes).hasSize(2)

        assertThat(lanes[0]).hasSize(4) // Clip0, Gap(1700), Clip2, Clip3
        assertThat((lanes[0][0] as AudioLaneSegment.ClipAudio).clipIndex).isEqualTo(0)
        assertThat((lanes[0][1] as AudioLaneSegment.Gap).durationMs).isEqualTo(1_700L)
        assertThat((lanes[0][2] as AudioLaneSegment.ClipAudio).clipIndex).isEqualTo(2)
        assertThat((lanes[0][3] as AudioLaneSegment.ClipAudio).clipIndex).isEqualTo(3)

        assertThat(lanes[1]).hasSize(2) // Gap(2000), Clip1
        assertThat((lanes[1][0] as AudioLaneSegment.Gap).durationMs).isEqualTo(2_000L)
        assertThat((lanes[1][1] as AudioLaneSegment.ClipAudio).clipIndex).isEqualTo(1)
    }

    @Test
    fun `disabled original audio or video-only sources yield no source audio lanes`() {
        val timeline = timelineOf(
            keepOriginalAudio = false,
            clips = listOf(clip(0, 0L, 2_000L), clip(1, 2_000L, 4_000L))
        )
        assertThat(OriginalAudioLanePlanner.planAudioLanes(timeline)).isEmpty()

        val enabledTimeline = timeline.copy(keepOriginalAudio = true)
        val partial = OriginalAudioLanePlanner.planAudioLanes(enabledTimeline) { it.shotOrderIndex == 1 }
        assertThat(partial).hasSize(1)
        assertThat((partial[0][0] as AudioLaneSegment.Gap).durationMs).isEqualTo(2_000L)
        assertThat((partial[0][1] as AudioLaneSegment.ClipAudio).clipIndex).isEqualTo(1)
    }

    @Test
    fun `mix gain matrix prevents digital clipping across scenarios A, B and C`() {
        val gainsA = OriginalAudioLanePlanner.computeMixGains(hasOriginalAudioLanes = true, hasMusic = false)
        val gainsB = OriginalAudioLanePlanner.computeMixGains(hasOriginalAudioLanes = false, hasMusic = true)
        val gainsC = OriginalAudioLanePlanner.computeMixGains(hasOriginalAudioLanes = true, hasMusic = true)

        assertThat(gainsA.sourceMasterGain * sqrt(2.0f)).isLessThan(1.0f)
        assertThat(gainsA.musicMasterGain).isEqualTo(0f)

        assertThat(gainsB.sourceMasterGain).isEqualTo(0f)
        assertThat(gainsB.musicMasterGain).isGreaterThan(0.5f)
        assertThat(gainsB.musicMasterGain).isLessThan(1.0f)

        assertThat(gainsC.sourceMasterGain).isGreaterThan(0f)
        assertThat(gainsC.musicMasterGain).isGreaterThan(0f)
        assertThat(gainsC.sourceMasterGain * sqrt(2.0f) + gainsC.musicMasterGain).isLessThan(1.0f)

        val gainsWithSfx = OriginalAudioLanePlanner.computeMixGains(
            hasOriginalAudioLanes = true,
            hasMusic = true,
            hasSfx = true,
            requestedSfxVolume = 0.50f
        )
        assertThat(gainsWithSfx.sfxMasterGain).isGreaterThan(0f)
        assertThat(
            gainsWithSfx.sourceMasterGain + gainsWithSfx.musicMasterGain + gainsWithSfx.sfxMasterGain
        ).isAtMost(0.95f)
        assertThat(
            gainsWithSfx.sourceMasterGain * sqrt(2.0f) + gainsWithSfx.musicMasterGain + gainsWithSfx.sfxMasterGain
        ).isAtMost(0.98f)
    }

    @Test
    fun `planSfxCues places discreet non-overlapping cues at bridged transitions or strong beat cuts`() {
        val clips = listOf(
            clip(0, 0L, 1_500L, overlapOutMs = 350L, transitionOut = TransitionType.GLITCH),
            clip(1, 1_150L, 1_800L, overlapInMs = 350L, overlapOutMs = 300L, transitionOut = TransitionType.WHIP_PAN),
            clip(2, 1_500L, 4_000L, overlapInMs = 300L, transitionOut = TransitionType.CUT).copy(isCutOnStrongBeat = true),
            clip(3, 4_000L, 6_000L, transitionOut = TransitionType.CUT)
        )
        val timeline = timelineOf(keepOriginalAudio = false, clips = clips)
        val cues = OriginalAudioLanePlanner.planSfxCues(timeline, sfxDurationMs = 500L)

        // Le clip 1 (fin 1800ms) est trop proche de clip 0 (~1150ms) -> filtré pour éviter toute superposition
        // Clip 0 (bridge ~1025ms) et Clip 2 (strong beat ~3833ms) sont conservés avec espacement sûr
        assertThat(cues.map { it.clipIndex }).containsExactly(0, 2).inOrder()
        val gapBetweenCues = cues[1].startTimelineMs - (cues[0].startTimelineMs + cues[0].playDurationMs)
        assertThat(gapBetweenCues).isAtLeast(450L)
    }
}
