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

class TransitionQualifierAndOverlapTest {

    private val generator = TimelineGenerator()

    private fun makeTwoShotProject(
        transitionOut1: TransitionType,
        movement1: CameraMovement = CameraMovement.PAN_RIGHT,
        movement2: CameraMovement = CameraMovement.PAN_RIGHT,
        durationMs1: Long = 3_000L,
        durationMs2: Long = 3_000L
    ): FilmProject {
        val shot1 = TemplateShot(
            id = "s1",
            sceneId = "sc1",
            sceneTitle = "Intro",
            orderIndex = 0,
            title = "Shot 1",
            shotType = ShotType.WIDE,
            cameraMovement = movement1,
            framingGuide = FramingGuide.RULE_OF_THIRDS,
            instruction = "",
            lightingOrSetupTip = "",
            targetDurationMs = durationMs1,
            minSourceDurationMs = durationMs1,
            stabilizationRequired = false,
            allowSlowMotion = false,
            transitionOut = transitionOut1,
            scoringWeights = ScoringWeights()
        )
        val shot2 = shot1.copy(
            id = "s2",
            orderIndex = 1,
            title = "Shot 2",
            cameraMovement = movement2,
            targetDurationMs = durationMs2,
            minSourceDurationMs = durationMs2,
            transitionOut = TransitionType.FADE_BLACK
        )
        val template = FilmTemplate(
            id = "tpl",
            schemaVersion = 1,
            name = "Test",
            tagline = "Tag",
            description = "Desc",
            category = TemplateCategory.CINEMATIC,
            difficulty = DifficultyLevel.BEGINNER,
            shootingConditions = emptyList(),
            defaultAspectRatio = AspectRatio.VERTICAL_9_16,
            supportedAspectRatios = listOf(AspectRatio.VERTICAL_9_16),
            defaultRenderProfile = RenderProfile.CINEMATIC,
            renderProfiles = mapOf(
                RenderProfile.CINEMATIC to RenderProfileSpec(
                    profile = RenderProfile.CINEMATIC,
                    durationScale = 1.0f,
                    targetDurationSec = 6,
                    colorGrading = ColorGradingProfile.WARM_CINEMA,
                    defaultTransition = transitionOut1,
                    musicTrackId = "m1",
                    musicTitle = "Music",
                    musicMood = "Calm",
                    musicAssetPath = "audio/travel_ambient_01.wav",
                    titleTypography = "Serif",
                    supportedRatios = listOf(AspectRatio.VERTICAL_9_16)
                )
            ),
            scenes = listOf(TemplateScene("sc1", 0, "Intro", "Open", listOf(shot1, shot2))),
            isPremium = false,
            accentHex = "#D4AF37"
        )
        val t1 = VideoTake("t1", "ps1", 1, "/tmp/1.mp4", null, null, durationMs1 + 2_000L, 1080, 1920, 30f, 0, 90f, true, 1L)
        val t2 = VideoTake("t2", "ps2", 1, "/tmp/2.mp4", null, null, durationMs2 + 2_000L, 1080, 1920, 30f, 0, 90f, true, 2L)

        return FilmProject(
            id = "p1",
            title = "Film",
            template = template,
            experienceMode = ExperienceMode.CREATOR,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.VERTICAL_9_16,
            status = ProjectStatus.READY_TO_RENDER,
            currentShotIndex = 0,
            shots = listOf(
                ProjectShot("ps1", "p1", shot1, "t1", null, null, ShotCaptureStatus.CAPTURED, listOf(t1)),
                ProjectShot("ps2", "p1", shot2, "t2", null, null, ShotCaptureStatus.CAPTURED, listOf(t2))
            ),
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        )
    }

    @Test
    fun `CROSS_DISSOLVE subtracts overlap from totalDurationMs and removes black dip at bridged seam`() {
        val tl = generator.generate(makeTwoShotProject(TransitionType.CROSS_DISSOLVE))

        val c0 = tl.clips[0]
        val c1 = tl.clips[1]
        assertThat(c0.transitionOut).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(c0.overlapOutMs).isEqualTo(420L)
        assertThat(c1.overlapInMs).isEqualTo(420L)
        assertThat(c1.timelineStartMs).isEqualTo(c0.timelineEndMs - 420L)
        assertThat(tl.totalDurationMs).isEqualTo(3_000L + 3_000L - 420L)
        assertThat(c0.fadeOutDurationMs).isEqualTo(0L)
        assertThat(c1.fadeInDurationMs).isEqualTo(0L)
        assertThat(c0.audioFadeOutMs).isEqualTo(420L)
        assertThat(c1.audioFadeInMs).isEqualTo(420L)
    }

    @Test
    fun `short clips automatically fall back from CROSS_DISSOLVE to hard CUT`() {
        val shortTl = generator.generate(
            makeTwoShotProject(
                transitionOut1 = TransitionType.CROSS_DISSOLVE,
                durationMs1 = 800L,
                durationMs2 = 800L
            )
        )
        // Custom 600ms manual trim leaves only 100ms reserve (< 180ms min overlap) -> falls back to CUT
        val baseVeryShort = makeTwoShotProject(
            transitionOut1 = TransitionType.CROSS_DISSOLVE,
            durationMs1 = 800L,
            durationMs2 = 800L
        )
        val veryShortProject = baseVeryShort.copy(
            shots = baseVeryShort.shots.mapIndexed { idx, ps ->
                if (idx == 0) ps.copy(customTrimStartMs = 0L, customTrimEndMs = 600L) else ps
            }
        )
        val veryShortTl = generator.generate(veryShortProject)
        assertThat(shortTl.clips[0].overlapOutMs).isAtMost(266L)
        assertThat(veryShortTl.clips[0].transitionOut).isEqualTo(TransitionType.CUT)
        assertThat(veryShortTl.clips[0].overlapOutMs).isEqualTo(0L)
        assertThat(veryShortTl.clips[1].timelineStartMs).isEqualTo(veryShortTl.clips[0].timelineEndMs)
    }

    @Test
    fun `WHIP_PAN qualifies compatible motion and falls back to CUT on static or opposing axes`() {
        val compatible = TransitionQualifier.qualifyWhipPan(
            CameraMovement.PAN_RIGHT,
            CameraMovement.PAN_RIGHT,
            maxAllowedOverlapMs = 400L
        )
        assertThat(compatible.effectiveType).isEqualTo(TransitionType.WHIP_PAN)
        assertThat(compatible.overlapMs).isEqualTo(240L)
        assertThat(compatible.whipPanAxis.dirX).isGreaterThan(0.5f)

        val opposing = TransitionQualifier.qualifyWhipPan(
            CameraMovement.PAN_LEFT,
            CameraMovement.PAN_RIGHT,
            maxAllowedOverlapMs = 400L
        )
        assertThat(opposing.effectiveType).isEqualTo(TransitionType.CUT)
        assertThat(opposing.overlapMs).isEqualTo(0L)

        val bothStatic = TransitionQualifier.qualifyWhipPan(
            CameraMovement.STATIC,
            CameraMovement.STATIC,
            maxAllowedOverlapMs = 400L
        )
        assertThat(bothStatic.effectiveType).isEqualTo(TransitionType.CUT)
    }

    @Test
    fun `MATCH_CUT accepts visually matching subject boundaries and falls back to CUT when diverging`() {
        val a = ShotBoundaryVisualProfile(subjectCenterX = 0.50f, subjectCenterY = 0.45f, subjectAreaFraction = 0.25f, meanLuma = 130f)
        val bMatching = ShotBoundaryVisualProfile(subjectCenterX = 0.52f, subjectCenterY = 0.47f, subjectAreaFraction = 0.24f, meanLuma = 135f)
        val cDiverging = ShotBoundaryVisualProfile(subjectCenterX = 0.12f, subjectCenterY = 0.88f, subjectAreaFraction = 0.04f, meanLuma = 25f)

        val matchRes = TransitionQualifier.qualifyMatchCut(a, bMatching)
        assertThat(matchRes.effectiveType).isEqualTo(TransitionType.MATCH_CUT)

        val divergedRes = TransitionQualifier.qualifyMatchCut(a, cDiverging)
        assertThat(divergedRes.effectiveType).isEqualTo(TransitionType.CUT)

        val missingSubjectRes = TransitionQualifier.qualifyMatchCut(
            a.copy(subjectCenterX = null, subjectCenterY = null),
            bMatching
        )
        assertThat(missingSubjectRes.effectiveType).isEqualTo(TransitionType.CUT)
    }
}
