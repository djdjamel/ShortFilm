package com.shortfilm.engine.timeline

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DifficultyLevel
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.ProjectStatus
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RenderProfileSpec
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotCaptureStatus
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TemplateScene
import com.shortfilm.domain.model.TemplateShot
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VideoTake
import org.junit.Test
import kotlin.math.abs

class BeatGridAndSyncTest {

    private val generator = TimelineGenerator()

    @Test
    fun `analytical beat grids are deterministic across 78 92 118 BPM and various film durations`() {
        listOf(78, 92, 118).forEach { bpm ->
            listOf(14_000L, 18_000L, 30_000L).forEach { durMs ->
                val grid1 = BeatGridGenerator.generateFromBpm(bpm, durMs, firstOnsetMs = 120L)
                val grid2 = BeatGridGenerator.generateFromBpm(bpm, durMs, firstOnsetMs = 120L)
                assertThat(grid1).isEqualTo(grid2)
                assertThat(grid1.source).isEqualTo(BeatGridSource.ANALYTICAL_BPM)
                assertThat(grid1.strongBeatTimestampsMs.first()).isEqualTo(120L)
                assertThat(grid1.beatTimestampsMs.last()).isAtMost(durMs)
            }
        }
    }

    @Test
    fun `SOCIAL snaps within 280ms to any beat whereas CINEMATIC preserves breathing room on strong beats within 180ms`() {
        // At 120 BPM (500ms/beat), beats at 0, 500, 1000, 1500, 2000(strong), 2500, 3000...
        val grid = BeatGridGenerator.generateFromBpm(bpm = 120, totalDurationMs = 10_000L)

        // Target 2750ms is 250ms from beat 2500 and 750ms from strong beat 2000
        val socialSnap = BeatGridGenerator.snapCutTimestampMs(
            targetCutMs = 2_750L,
            beatGrid = grid,
            renderProfile = RenderProfile.SOCIAL,
            minCutMs = 2_000L,
            maxCutMs = 3_200L
        )
        assertThat(socialSnap).isEqualTo(2_500L)

        // In CINEMATIC, 2750ms is > 180ms away from strong beat 2000 -> keeps target 2750ms (narrative freedom)
        val cinematicNoForce = BeatGridGenerator.snapCutTimestampMs(
            targetCutMs = 2_750L,
            beatGrid = grid,
            renderProfile = RenderProfile.CINEMATIC,
            minCutMs = 2_000L,
            maxCutMs = 3_200L
        )
        assertThat(cinematicNoForce).isEqualTo(2_750L)

        // Target 2140ms is within 180ms of strong beat 2000ms -> snaps in CINEMATIC
        val cinematicStrongSnap = BeatGridGenerator.snapCutTimestampMs(
            targetCutMs = 2_140L,
            beatGrid = grid,
            renderProfile = RenderProfile.CINEMATIC,
            minCutMs = 1_800L,
            maxCutMs = 2_500L
        )
        assertThat(cinematicStrongSnap).isEqualTo(2_000L)
    }

    @Test
    fun `TimelineGenerator aligns non-manual cuts to beat grid without overriding manual trim or source bounds`() {
        val shot1 = TemplateShot(
            id = "s1",
            sceneId = "sc1",
            sceneTitle = "Scene",
            orderIndex = 0,
            title = "Manual Shot",
            shotType = ShotType.WIDE,
            cameraMovement = CameraMovement.STATIC,
            framingGuide = FramingGuide.HORIZON_LEVEL,
            instruction = "",
            lightingOrSetupTip = "",
            targetDurationMs = 2_200L,
            minSourceDurationMs = 2_000L,
            stabilizationRequired = false,
            allowSlowMotion = false,
            transitionOut = TransitionType.CUT,
            scoringWeights = ScoringWeights()
        )
        val shot2 = shot1.copy(id = "s2", orderIndex = 1, title = "Auto Snapped Shot", targetDurationMs = 2_180L)
        val shot3 = shot1.copy(id = "s3", orderIndex = 2, title = "Final Shot", targetDurationMs = 3_000L)
        val template = FilmTemplate(
            id = "tpl",
            schemaVersion = 1,
            name = "Beat Sync",
            tagline = "Tag",
            description = "Desc",
            category = TemplateCategory.COMMERCIAL,
            difficulty = DifficultyLevel.BEGINNER,
            shootingConditions = emptyList(),
            defaultAspectRatio = AspectRatio.VERTICAL_9_16,
            supportedAspectRatios = listOf(AspectRatio.VERTICAL_9_16),
            defaultRenderProfile = RenderProfile.SOCIAL,
            renderProfiles = mapOf(
                RenderProfile.SOCIAL to RenderProfileSpec(
                    profile = RenderProfile.SOCIAL,
                    durationScale = 1.0f,
                    targetDurationSec = 14,
                    colorGrading = ColorGradingProfile.CLEAN_COMMERCIAL,
                    defaultTransition = TransitionType.CUT,
                    musicTrackId = "m1",
                    musicTitle = "Pulse",
                    musicMood = "Fast",
                    musicAssetPath = "audio/commercial_pulse_01.wav",
                    titleTypography = "Bold",
                    supportedRatios = listOf(AspectRatio.VERTICAL_9_16)
                )
            ),
            scenes = listOf(TemplateScene("sc1", 0, "Scene", "Narrative", listOf(shot1, shot2, shot3))),
            isPremium = false,
            accentHex = "#FFFFFF"
        )

        val t1 = VideoTake("t1", "ps1", 1, "/tmp/1.mp4", null, null, 5_000L, 1080, 1920, 30f, 0, 90f, true, 1L)
        val t2 = VideoTake("t2", "ps2", 1, "/tmp/2.mp4", null, null, 3_000L, 1080, 1920, 30f, 0, 90f, true, 2L)
        val t3 = VideoTake("t3", "ps3", 1, "/tmp/3.mp4", null, null, 5_000L, 1080, 1920, 30f, 0, 90f, true, 3L)

        val project = FilmProject(
            id = "p1",
            title = "Beat Test",
            template = template,
            experienceMode = ExperienceMode.CREATOR,
            renderProfile = RenderProfile.SOCIAL,
            aspectRatio = AspectRatio.VERTICAL_9_16,
            status = ProjectStatus.READY_TO_RENDER,
            currentShotIndex = 0,
            shots = listOf(
                ProjectShot("ps1", "p1", shot1, "t1", 100L, 2_300L, ShotCaptureStatus.CAPTURED, listOf(t1)),
                ProjectShot("ps2", "p1", shot2, "t2", null, null, ShotCaptureStatus.CAPTURED, listOf(t2)),
                ProjectShot("ps3", "p1", shot3, "t3", null, null, ShotCaptureStatus.CAPTURED, listOf(t3))
            ),
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        )

        val beatGrid = BeatGridGenerator.generateFromBpm(118, 20_000L)
        val tl = generator.generate(project = project, beatGrid = beatGrid)

        // Manual trim untouched!
        assertThat(tl.clips[0].isManualTrim).isTrue()
        assertThat(tl.clips[0].trimStartMs).isEqualTo(100L)
        assertThat(tl.clips[0].trimEndMs).isEqualTo(2_300L)

        // Auto-snapped clip 1 ends on a beat and never exceeds take duration
        assertThat(tl.beatSyncApplied).isTrue()
        assertThat(tl.clips[1].trimEndMs).isAtMost(tl.clips[1].sourceDurationMs)
        val cutEndMs = tl.clips[1].timelineEndMs
        val closestBeatDist = beatGrid.beatTimestampsMs.minOf { abs(it - cutEndMs) }
        assertThat(closestBeatDist).isAtMost(5L)
    }

    @Test
    fun `generateFromOnsets builds grid when BPM metadata is absent`() {
        val grid = BeatGridGenerator.generateFromOnsets(
            onsetTimestampsMs = listOf(100L, 120L, 600L, 1_100L, 1_600L, 2_100L),
            totalDurationMs = 5_000L
        )
        assertThat(grid.source).isEqualTo(BeatGridSource.AUDIO_ONSET_DETECTION)
        // Deduplicates 100ms/120ms (< 200ms) -> 5 beats at 500ms (~120 BPM)
        assertThat(grid.beatTimestampsMs).containsExactly(100L, 600L, 1_100L, 1_600L, 2_100L).inOrder()
        assertThat(grid.bpm).isEqualTo(120)
    }
}
