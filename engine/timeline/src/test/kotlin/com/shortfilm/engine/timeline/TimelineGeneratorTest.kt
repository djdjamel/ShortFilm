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

class TimelineGeneratorTest {

    private val generator = TimelineGenerator()

    private fun sampleProject(
        profile: RenderProfile = RenderProfile.CINEMATIC,
        customTrimShot1: Pair<Long, Long>? = null
    ): FilmProject {
        val shot1 = TemplateShot(
            id = "s1",
            sceneId = "sc1",
            sceneTitle = "Intro",
            orderIndex = 0,
            title = "Wide",
            shotType = ShotType.WIDE,
            cameraMovement = CameraMovement.STATIC,
            framingGuide = FramingGuide.HORIZON_LEVEL,
            instruction = "Hold still",
            lightingOrSetupTip = "",
            targetDurationMs = 3000L,
            minSourceDurationMs = 5000L,
            stabilizationRequired = true,
            allowSlowMotion = false,
            transitionOut = TransitionType.CUT,
            scoringWeights = ScoringWeights()
        )
        val shot2 = shot1.copy(
            id = "s2",
            orderIndex = 1,
            title = "Tracking",
            cameraMovement = CameraMovement.TRACKING,
            targetDurationMs = 4000L,
            minSourceDurationMs = 6000L,
            transitionOut = TransitionType.FADE_BLACK
        )
        val template = FilmTemplate(
            id = "tpl_test",
            schemaVersion = 1,
            name = "Test Film",
            tagline = "Tag",
            description = "Desc",
            category = TemplateCategory.TRAVEL,
            difficulty = DifficultyLevel.BEGINNER,
            shootingConditions = emptyList(),
            defaultAspectRatio = AspectRatio.VERTICAL_9_16,
            supportedAspectRatios = listOf(AspectRatio.VERTICAL_9_16, AspectRatio.HORIZONTAL_16_9),
            defaultRenderProfile = RenderProfile.CINEMATIC,
            renderProfiles = mapOf(
                RenderProfile.CINEMATIC to RenderProfileSpec(
                    profile = RenderProfile.CINEMATIC,
                    durationScale = 1.0f,
                    targetDurationSec = 7,
                    colorGrading = ColorGradingProfile.WARM_CINEMA,
                    defaultTransition = TransitionType.CROSS_DISSOLVE,
                    musicTrackId = "m1",
                    musicTitle = "Ambient",
                    musicMood = "Calm",
                    musicAssetPath = "audio/travel_ambient_01.wav",
                    titleTypography = "Serif",
                    supportedRatios = listOf(AspectRatio.VERTICAL_9_16)
                ),
                RenderProfile.SOCIAL to RenderProfileSpec(
                    profile = RenderProfile.SOCIAL,
                    durationScale = 0.5f,
                    targetDurationSec = 4,
                    colorGrading = ColorGradingProfile.TEAL_AND_ORANGE,
                    defaultTransition = TransitionType.WHIP_PAN,
                    musicTrackId = "m2",
                    musicTitle = "Pulse",
                    musicMood = "Fast",
                    musicAssetPath = "audio/commercial_pulse_01.wav",
                    titleTypography = "Bold",
                    supportedRatios = listOf(AspectRatio.VERTICAL_9_16)
                )
            ),
            scenes = listOf(TemplateScene("sc1", 0, "Intro", "Open", listOf(shot1, shot2))),
            isPremium = false,
            accentHex = "#E8A838"
        )

        val take1 = VideoTake("t1", "ps1", 1, "/tmp/1.mp4", null, null, 6000L, 1080, 1920, 30f, 0, 90f, true, 1L)
        val take2 = VideoTake("t2", "ps2", 1, "/tmp/2.mp4", null, null, 8000L, 1080, 1920, 30f, 0, 88f, true, 2L)

        return FilmProject(
            id = "p1",
            title = "Mon Voyage",
            template = template,
            experienceMode = ExperienceMode.CREATOR,
            renderProfile = profile,
            aspectRatio = AspectRatio.VERTICAL_9_16,
            status = ProjectStatus.READY_TO_RENDER,
            currentShotIndex = 0,
            shots = listOf(
                ProjectShot("ps1", "p1", shot1, "t1", customTrimShot1?.first, customTrimShot1?.second, ShotCaptureStatus.CAPTURED, listOf(take1)),
                ProjectShot("ps2", "p1", shot2, "t2", null, null, ShotCaptureStatus.CAPTURED, listOf(take2))
            ),
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        )
    }

    @Test
    fun `generate produces identical timeline across repeated executions and adapts to RenderProfile`() {
        val projectCinematic = sampleProject(RenderProfile.CINEMATIC)
        val windows = mapOf("t1" to (1200L to 4200L), "t2" to (2000L to 6000L))

        val tl1 = generator.generate(projectCinematic, windows)
        val tl2 = generator.generate(projectCinematic, windows)

        assertThat(tl1).isEqualTo(tl2)
        assertThat(tl1.outputWidth).isEqualTo(1080)
        assertThat(tl1.outputHeight).isEqualTo(1920)
        assertThat(tl1.totalDurationMs).isEqualTo(7000L)
        assertThat(tl1.clips).hasSize(2)
        assertThat(tl1.clips[0].fadeInDurationMs).isGreaterThan(0L)
        assertThat(tl1.clips[1].fadeOutDurationMs).isGreaterThan(0L)

        // Social profile without precomputed windows scales target durations by 0.5x
        val tlSocial = generator.generate(sampleProject(RenderProfile.SOCIAL))
        assertThat(tlSocial.totalDurationMs).isEqualTo(3500L)
        assertThat(tlSocial.colorGrading).isEqualTo(ColorGradingProfile.TEAL_AND_ORANGE)
    }

    @Test
    fun `generate prioritizes Creator Mode manual trim over automatic window`() {
        val project = sampleProject(customTrimShot1 = 500L to 2700L)
        val tl = generator.generate(project, mapOf("t1" to (1500L to 4500L)))

        assertThat(tl.clips[0].isManualTrim).isTrue()
        assertThat(tl.clips[0].trimStartMs).isEqualTo(500L)
        assertThat(tl.clips[0].trimEndMs).isEqualTo(2700L)
    }

    @Test
    fun `generate supports 4K dimensions and Multi-Version overrides`() {
        val project = sampleProject(RenderProfile.CINEMATIC)

        val cinema4K = generator.generate(
            project = project,
            renderProfileOverride = RenderProfile.CINEMATIC,
            aspectRatioOverride = AspectRatio.HORIZONTAL_16_9,
            shortEdgePx = 2160
        )
        assertThat(cinema4K.outputWidth).isEqualTo(3840)
        assertThat(cinema4K.outputHeight).isEqualTo(2160)
        assertThat(cinema4K.renderProfile).isEqualTo(RenderProfile.CINEMATIC)

        val social1080 = generator.generate(
            project = project,
            renderProfileOverride = RenderProfile.SOCIAL,
            aspectRatioOverride = AspectRatio.VERTICAL_9_16,
            shortEdgePx = 1080
        )
        assertThat(social1080.outputWidth).isEqualTo(1080)
        assertThat(social1080.outputHeight).isEqualTo(1920)
        assertThat(social1080.renderProfile).isEqualTo(RenderProfile.SOCIAL)
    }

    @Test
    fun `omitted shot transitionOut inherits defaultTransition per profile while explicit overrides win`() {
        val base = sampleProject(RenderProfile.CINEMATIC)
        val inheritedShot1 = base.shots[0].templateShot.copy(
            transitionOut = null,
            cameraMovement = CameraMovement.PAN_RIGHT
        )
        val explicitShot2 = base.shots[1].templateShot.copy(transitionOut = TransitionType.FADE_BLACK)
        val updatedTemplate = base.template.copy(
            scenes = listOf(base.template.scenes[0].copy(shots = listOf(inheritedShot1, explicitShot2)))
        )
        val project = base.copy(
            template = updatedTemplate,
            shots = listOf(
                base.shots[0].copy(templateShot = inheritedShot1),
                base.shots[1].copy(templateShot = explicitShot2)
            )
        )

        val cinematicTimeline = generator.generate(project = project, renderProfileOverride = RenderProfile.CINEMATIC)
        assertThat(cinematicTimeline.clips[0].transitionOut).isEqualTo(TransitionType.CROSS_DISSOLVE)
        assertThat(cinematicTimeline.clips[1].transitionOut).isEqualTo(TransitionType.FADE_BLACK)

        val socialTimeline = generator.generate(project = project, renderProfileOverride = RenderProfile.SOCIAL)
        assertThat(socialTimeline.clips[0].transitionOut).isEqualTo(TransitionType.WHIP_PAN)
        assertThat(socialTimeline.clips[1].transitionOut).isEqualTo(TransitionType.FADE_BLACK)
    }

    @Test
    fun `profile shotSpeedProfiles and DYNAMIC_ALTERNATING rhythm apply deterministically`() {
        val base = sampleProject(RenderProfile.SOCIAL)
        val socialSpec = base.template.profileSpec(RenderProfile.SOCIAL).copy(
            rhythmStyle = com.shortfilm.domain.model.RhythmStyle.DYNAMIC_ALTERNATING,
            shotSpeedProfiles = mapOf("s1" to com.shortfilm.domain.model.SpeedProfile.RAMP_FAST_OUT),
            transitionSfxAssetPath = "audio/sfx/sfx_whoosh.wav",
            sfxVolume = 0.30f
        )
        val tpl = base.template.copy(
            renderProfiles = base.template.renderProfiles + (RenderProfile.SOCIAL to socialSpec)
        )
        val project = base.copy(template = tpl)

        val tl = generator.generate(project = project)
        assertThat(tl.clips[0].speedProfile).isEqualTo(com.shortfilm.domain.model.SpeedProfile.RAMP_FAST_OUT)
        assertThat(tl.rhythmStyle).isEqualTo(com.shortfilm.domain.model.RhythmStyle.DYNAMIC_ALTERNATING)
        assertThat(tl.transitionSfxAssetPath).isEqualTo("audio/sfx/sfx_whoosh.wav")
        assertThat(tl.sfxVolume).isWithin(0.001f).of(0.30f)
    }
}
