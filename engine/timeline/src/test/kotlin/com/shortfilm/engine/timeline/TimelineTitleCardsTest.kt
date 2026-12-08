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

class TimelineTitleCardsTest {

    private val generator = TimelineGenerator()

    private fun sampleProject(): FilmProject {
        val shot1 = TemplateShot(
            id = "s1",
            sceneId = "sc1",
            sceneTitle = "Intro",
            orderIndex = 0,
            title = "Ouverture",
            shotType = ShotType.WIDE,
            cameraMovement = CameraMovement.STATIC,
            framingGuide = FramingGuide.HORIZON_LEVEL,
            instruction = "Cadre stable",
            lightingOrSetupTip = "",
            targetDurationMs = 2500L,
            minSourceDurationMs = 3000L,
            stabilizationRequired = true,
            allowSlowMotion = false,
            transitionOut = TransitionType.CUT,
            scoringWeights = ScoringWeights()
        )
        val shot2 = shot1.copy(id = "s2", orderIndex = 1, title = "Finale")
        val spec = RenderProfileSpec(
            profile = RenderProfile.CINEMATIC,
            durationScale = 1.0f,
            targetDurationSec = 5,
            colorGrading = ColorGradingProfile.WARM_CINEMA,
            defaultTransition = TransitionType.CUT,
            musicTrackId = "m1",
            musicTitle = "Horizon",
            musicMood = "Calme",
            musicAssetPath = "audio/travel_ambient_01.wav",
            titleTypography = "Serif Cinema",
            supportedRatios = listOf(AspectRatio.HORIZONTAL_16_9)
        )
        val template = FilmTemplate(
            id = "tpl_titles",
            schemaVersion = 3,
            name = "Titles Test",
            tagline = "Tag",
            description = "Desc",
            category = TemplateCategory.TRAVEL,
            difficulty = DifficultyLevel.BEGINNER,
            shootingConditions = emptyList(),
            defaultAspectRatio = AspectRatio.HORIZONTAL_16_9,
            supportedAspectRatios = listOf(AspectRatio.HORIZONTAL_16_9),
            defaultRenderProfile = RenderProfile.CINEMATIC,
            renderProfiles = mapOf(
                RenderProfile.CINEMATIC to spec,
                RenderProfile.SOCIAL to spec.copy(profile = RenderProfile.SOCIAL)
            ),
            scenes = listOf(TemplateScene("sc1", 0, "Intro", "Acte 1", listOf(shot1, shot2))),
            isPremium = false,
            accentHex = "#E8A838"
        )
        val take1 = VideoTake("t1", "ps1", 1, "/tmp/a.mp4", null, null, 4000L, 1920, 1080, 30f, 0, 90f, true, 1L)
        val take2 = VideoTake("t2", "ps2", 1, "/tmp/b.mp4", null, null, 4000L, 1920, 1080, 30f, 0, 88f, true, 2L)
        return FilmProject(
            id = "proj_titles",
            title = "Roadtrip Atlas",
            template = template,
            experienceMode = ExperienceMode.CREATOR,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9,
            status = ProjectStatus.READY_TO_RENDER,
            shots = listOf(
                ProjectShot("ps1", "proj_titles", shot1, "t1", null, null, ShotCaptureStatus.CAPTURED, listOf(take1)),
                ProjectShot("ps2", "proj_titles", shot2, "t2", null, null, ShotCaptureStatus.CAPTURED, listOf(take2))
            ),
            currentShotIndex = 0,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        )
    }

    @Test
    fun `custom opening title and subtitle override defaults cleanly`() {
        val project = sampleProject()
        val timeline = generator.generate(
            project = project,
            showOpeningTitle = true,
            openingTitleOverride = "  Été à Alger  ",
            openingSubtitleOverride = "Chapitre I · Juillet"
        )

        assertThat(timeline.openingTitle).isNotNull()
        assertThat(timeline.openingTitle!!.title).isEqualTo("ÉTÉ À ALGER")
        assertThat(timeline.openingTitle!!.subtitle).isEqualTo("Chapitre I · Juillet")
        assertThat(timeline.closingTitle).isNull()
        assertThat(timeline.showClosingTitle).isFalse()
    }

    @Test
    fun `blank overrides fall back to project title and template metadata`() {
        val project = sampleProject()
        val timeline = generator.generate(
            project = project,
            showOpeningTitle = true,
            openingTitleOverride = "   ",
            openingSubtitleOverride = ""
        )

        assertThat(timeline.openingTitle).isNotNull()
        assertThat(timeline.openingTitle!!.title).isEqualTo("ROADTRIP ATLAS")
        assertThat(timeline.openingTitle!!.subtitle).contains("Travel")
    }

    @Test
    fun `closing title card spans tail of final clip when enabled`() {
        val project = sampleProject()
        val timeline = generator.generate(
            project = project,
            showClosingTitle = true,
            closingTitleOverride = "Fin du voyage",
            closingSubtitleOverride = "Réalisé en 2026"
        )

        assertThat(timeline.showClosingTitle).isTrue()
        val closing = timeline.closingTitle
        assertThat(closing).isNotNull()
        assertThat(closing!!.title).isEqualTo("FIN DU VOYAGE")
        assertThat(closing.subtitle).isEqualTo("Réalisé en 2026")
        assertThat(closing.endMs).isEqualTo(timeline.totalDurationMs)
        assertThat(closing.startMs).isLessThan(closing.endMs)
    }
}
