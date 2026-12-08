package com.shortfilm.feature.editor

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
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import com.shortfilm.engine.timeline.TimelineGenerator
import org.junit.Test

class EditorLutAndEffectsResolutionTest {

    private val timelineGenerator = TimelineGenerator()

    private fun sampleProject(
        experienceMode: ExperienceMode,
        renderProfile: RenderProfile = RenderProfile.CINEMATIC
    ): FilmProject {
        val shot1 = TemplateShot(
            id = "shot_1",
            sceneId = "sc_1",
            sceneTitle = "Ouverture",
            orderIndex = 0,
            title = "Plan large",
            shotType = ShotType.WIDE,
            cameraMovement = CameraMovement.STATIC,
            framingGuide = FramingGuide.HORIZON_LEVEL,
            instruction = "Cadre stable",
            lightingOrSetupTip = "",
            targetDurationMs = 3000L,
            minSourceDurationMs = 4000L,
            stabilizationRequired = true,
            allowSlowMotion = false,
            transitionOut = null,
            scoringWeights = ScoringWeights()
        )
        val shot2 = shot1.copy(id = "shot_2", orderIndex = 1, title = "Plan final")
        val cinematicSpec = RenderProfileSpec(
            profile = RenderProfile.CINEMATIC,
            durationScale = 1.0f,
            targetDurationSec = 6,
            colorGrading = ColorGradingProfile.WARM_CINEMA,
            defaultTransition = TransitionType.FADE_BLACK,
            musicTrackId = "m1",
            musicTitle = "Horizon",
            musicMood = "Calme",
            musicAssetPath = "audio/travel_ambient_01.wav",
            titleTypography = "Serif Cinema",
            supportedRatios = listOf(AspectRatio.HORIZONTAL_16_9, AspectRatio.VERTICAL_9_16),
            lutIntensity = 0.65f,
            visualEffects = listOf(
                VisualEffectSpec(VisualEffectType.VIGNETTE, 0.45f),
                VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.30f)
            )
        )
        val socialSpec = RenderProfileSpec(
            profile = RenderProfile.SOCIAL,
            durationScale = 0.7f,
            targetDurationSec = 4,
            colorGrading = ColorGradingProfile.TEAL_AND_ORANGE,
            defaultTransition = TransitionType.ZOOM_BLUR,
            musicTrackId = "m2",
            musicTitle = "Pulse",
            musicMood = "Dynamique",
            musicAssetPath = "audio/commercial_pulse_01.wav",
            titleTypography = "Bold Kinetic",
            supportedRatios = listOf(AspectRatio.VERTICAL_9_16),
            lutIntensity = 0.80f,
            visualEffects = listOf(
                VisualEffectSpec(VisualEffectType.GLOW_HALATION, 0.50f)
            )
        )
        val template = FilmTemplate(
            id = "tpl_lut",
            schemaVersion = 3,
            name = "Test LUT Parity",
            tagline = "Tag",
            description = "Desc",
            category = TemplateCategory.TRAVEL,
            difficulty = DifficultyLevel.BEGINNER,
            shootingConditions = emptyList(),
            defaultAspectRatio = AspectRatio.HORIZONTAL_16_9,
            supportedAspectRatios = listOf(AspectRatio.HORIZONTAL_16_9, AspectRatio.VERTICAL_9_16),
            defaultRenderProfile = RenderProfile.CINEMATIC,
            renderProfiles = mapOf(
                RenderProfile.CINEMATIC to cinematicSpec,
                RenderProfile.SOCIAL to socialSpec
            ),
            scenes = listOf(TemplateScene("sc_1", 0, "Ouverture", "Poser le décor", listOf(shot1, shot2))),
            isPremium = false,
            accentHex = "#E8A838"
        )
        val take1 = VideoTake("t1", "ps1", 1, "/tmp/1.mp4", null, null, 5000L, 1920, 1080, 30f, 0, 90f, true, 1L)
        val take2 = VideoTake("t2", "ps2", 1, "/tmp/2.mp4", null, null, 5000L, 1920, 1080, 30f, 0, 88f, true, 2L)
        return FilmProject(
            id = "proj_lut",
            title = "Voyage LUT",
            template = template,
            experienceMode = experienceMode,
            renderProfile = renderProfile,
            aspectRatio = AspectRatio.HORIZONTAL_16_9,
            status = ProjectStatus.READY_TO_RENDER,
            currentShotIndex = 0,
            shots = listOf(
                ProjectShot("ps1", "proj_lut", shot1, "t1", null, null, ShotCaptureStatus.CAPTURED, listOf(take1)),
                ProjectShot("ps2", "proj_lut", shot2, "t2", null, null, ShotCaptureStatus.CAPTURED, listOf(take2))
            ),
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        )
    }

    private fun generatePreviewAndExportTimelines(
        project: FilmProject,
        controls: EditorControlsState
    ): Pair<com.shortfilm.engine.timeline.FilmTimeline, com.shortfilm.engine.timeline.FilmTimeline> {
        val resolved = EditorOptionsResolver.resolveForTimeline(project, controls)
        val previewTimeline = timelineGenerator.generate(
            project = project,
            colorGradingOverride = resolved.colorGradingOverride,
            lutIntensityOverride = resolved.lutIntensityOverride,
            visualEffectsOverride = resolved.visualEffectsOverride,
            speedOverridesByShotId = resolved.speedOverridesByShotId,
            transitionOverridesByShotId = resolved.transitionOverridesByShotId,
            transitionDurationOverridesMsByShotId = resolved.transitionDurationOverridesMsByShotId
        )
        val exportRequest = EditorOptionsResolver.buildExportRequest(project, controls, 1080)
        // Reproduit la résolution exacte de FilmRenderEngine.buildAnalyzedTimeline
        val exportTimeline = timelineGenerator.generate(
            project = project,
            colorGradingOverride = exportRequest.colorGradingOverride,
            lutIntensityOverride = exportRequest.lutIntensityOverride,
            visualEffectsOverride = exportRequest.visualEffectsOverride,
            speedOverridesByShotId = exportRequest.speedOverridesByShotId,
            transitionOverridesByShotId = exportRequest.transitionOverridesByShotId,
            transitionDurationOverridesMsByShotId = exportRequest.transitionDurationOverridesMsByShotId
        )
        return previewTimeline to exportTimeline
    }

    @Test
    fun `1 - Quick Cinema preserves template lutIntensity 0_65 and template visualEffects`() {
        val project = sampleProject(ExperienceMode.QUICK_CINEMA, RenderProfile.CINEMATIC)
        // Même si des contrôles Creator traînaient en mémoire, Quick Cinema les ignore
        val controls = EditorControlsState(
            lutIntensityOverride = 0.25f,
            visualEffectsOverride = emptyMap()
        )
        val (preview, export) = generatePreviewAndExportTimelines(project, controls)
        assertThat(preview.lutIntensity).isWithin(0.0001f).of(0.65f)
        assertThat(preview.colorGrading).isEqualTo(ColorGradingProfile.WARM_CINEMA)
        assertThat(preview.visualEffects).containsExactly(
            VisualEffectSpec(VisualEffectType.VIGNETTE, 0.45f),
            VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.30f)
        ).inOrder()
        assertThat(export).isEqualTo(preview)
    }

    @Test
    fun `2 - Creator Mode without user interaction preserves template lutIntensity 0_65 instead of 1_0`() {
        val project = sampleProject(ExperienceMode.CREATOR, RenderProfile.CINEMATIC)
        val initialControls = EditorControlsState()

        val resolved = EditorOptionsResolver.resolveForTimeline(project, initialControls)
        assertThat(resolved.lutIntensityOverride).isNull()
        assertThat(resolved.visualEffectsOverride).isNull()

        val (preview, export) = generatePreviewAndExportTimelines(project, initialControls)
        assertThat(preview.lutIntensity).isWithin(0.0001f).of(0.65f)
        assertThat(preview.visualEffects).containsExactly(
            VisualEffectSpec(VisualEffectType.VIGNETTE, 0.45f),
            VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.30f)
        ).inOrder()
        assertThat(export).isEqualTo(preview)
    }

    @Test
    fun `3 - Creator Mode slider set to 0_40 and explicit effects edit override template cleanly`() {
        val project = sampleProject(ExperienceMode.CREATOR, RenderProfile.CINEMATIC)
        val seededEffects = EditorOptionsResolver.seedVisualEffectsMap(
            specEffects = project.activeProfileSpec.visualEffects,
            currentOverride = null
        ).apply {
            remove(VisualEffectType.FILM_GRAIN)
            put(VisualEffectType.GLOW_HALATION, 0.40f)
        }
        val controls = EditorControlsState(
            lutIntensityOverride = 0.40f,
            visualEffectsOverride = seededEffects
        )

        val (preview, export) = generatePreviewAndExportTimelines(project, controls)
        assertThat(preview.lutIntensity).isWithin(0.0001f).of(0.40f)
        assertThat(preview.visualEffects).containsExactly(
            VisualEffectSpec(VisualEffectType.VIGNETTE, 0.45f),
            VisualEffectSpec(VisualEffectType.GLOW_HALATION, 0.40f)
        )
        assertThat(export).isEqualTo(preview)

        // L'utilisateur peut également désactiver explicitement TOUS les effets sans retomber sur ceux du JSON
        val clearedControls = controls.copy(visualEffectsOverride = emptyMap())
        val (clearedPreview, clearedExport) = generatePreviewAndExportTimelines(project, clearedControls)
        assertThat(clearedPreview.visualEffects).isEmpty()
        assertThat(clearedExport.visualEffects).isEmpty()
    }

    @Test
    fun `4 - Reset Auto restores exact template lutIntensity and visualEffects`() {
        val project = sampleProject(ExperienceMode.CREATOR, RenderProfile.CINEMATIC)
        val customized = EditorControlsState(
            colorGradingOverride = ColorGradingProfile.SEPIA,
            lutIntensityOverride = 0.40f,
            visualEffectsOverride = emptyMap()
        )
        val resetToAuto = customized.copy(
            colorGradingOverride = null,
            lutIntensityOverride = null,
            visualEffectsOverride = null
        )

        val (preview, export) = generatePreviewAndExportTimelines(project, resetToAuto)
        assertThat(preview.colorGrading).isEqualTo(ColorGradingProfile.WARM_CINEMA)
        assertThat(preview.lutIntensity).isWithin(0.0001f).of(0.65f)
        assertThat(preview.visualEffects).containsExactly(
            VisualEffectSpec(VisualEffectType.VIGNETTE, 0.45f),
            VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.30f)
        ).inOrder()
        assertThat(export).isEqualTo(preview)
    }

    @Test
    fun `5 - Switching Cinematic to Social recalculates Auto values and preserves explicit overrides`() {
        val socialProject = sampleProject(ExperienceMode.CREATOR, RenderProfile.SOCIAL)

        // Sans surcharge explicite -> les valeurs Auto passent à 0.80f + GLOW_HALATION
        val autoControls = EditorControlsState(colorGradingOverride = null)
        val (autoPreview, autoExport) = generatePreviewAndExportTimelines(socialProject, autoControls)
        assertThat(autoPreview.colorGrading).isEqualTo(ColorGradingProfile.TEAL_AND_ORANGE)
        assertThat(autoPreview.lutIntensity).isWithin(0.0001f).of(0.80f)
        assertThat(autoPreview.visualEffects).containsExactly(
            VisualEffectSpec(VisualEffectType.GLOW_HALATION, 0.50f)
        )
        assertThat(autoExport).isEqualTo(autoPreview)

        // Avec surcharge explicite de l'utilisateur -> 0.40f est préservé après bascule
        val manualControls = EditorControlsState(
            colorGradingOverride = null,
            lutIntensityOverride = 0.40f,
            visualEffectsOverride = mapOf(VisualEffectType.VIGNETTE to 0.70f)
        )
        val (manualPreview, manualExport) = generatePreviewAndExportTimelines(socialProject, manualControls)
        assertThat(manualPreview.colorGrading).isEqualTo(ColorGradingProfile.TEAL_AND_ORANGE)
        assertThat(manualPreview.lutIntensity).isWithin(0.0001f).of(0.40f)
        assertThat(manualPreview.visualEffects).containsExactly(
            VisualEffectSpec(VisualEffectType.VIGNETTE, 0.70f)
        )
        assertThat(manualExport).isEqualTo(manualPreview)
    }

    @Test
    fun `6 - ExportRequest strictly mirrors Creator controls for all overrides`() {
        val project = sampleProject(ExperienceMode.CREATOR, RenderProfile.CINEMATIC)
        val controls = EditorControlsState(
            colorGradingOverride = ColorGradingProfile.MOODY_DARK,
            lutIntensityOverride = 0.52f,
            visualEffectsOverride = mapOf(VisualEffectType.FILM_GRAIN to 0.35f),
            keepOriginalAudio = true,
            showOpeningTitle = false
        )
        val exportRequest = EditorOptionsResolver.buildExportRequest(project, controls, 2160)
        assertThat(exportRequest.colorGradingOverride).isEqualTo(ColorGradingProfile.MOODY_DARK)
        assertThat(exportRequest.lutIntensityOverride).isWithin(0.0001f).of(0.52f)
        assertThat(exportRequest.visualEffectsOverride).containsExactly(
            VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.35f)
        )
        assertThat(exportRequest.keepOriginalAudio).isTrue()
        assertThat(exportRequest.showOpeningTitle).isFalse()
        assertThat(exportRequest.shortEdgePx).isEqualTo(2160)
    }

    @Test
    fun `7 - Opening and closing title overrides stay identical between preview timeline, draft options and export request`() {
        val project = sampleProject(ExperienceMode.CREATOR, RenderProfile.CINEMATIC)
        val controls = EditorControlsState(
            showOpeningTitle = true,
            customOpeningTitle = "Souvenirs du Sud",
            customOpeningSubtitle = "Décembre 2026",
            showClosingTitle = true,
            customClosingTitle = "Merci",
            customClosingSubtitle = "Réalisé avec Short Film Maker"
        )
        val timeline = timelineGenerator.generate(
            project = project,
            showOpeningTitle = controls.showOpeningTitle,
            openingTitleOverride = controls.customOpeningTitle,
            openingSubtitleOverride = controls.customOpeningSubtitle,
            showClosingTitle = controls.showClosingTitle,
            closingTitleOverride = controls.customClosingTitle,
            closingSubtitleOverride = controls.customClosingSubtitle
        )
        val exportRequest = EditorOptionsResolver.buildExportRequest(project, controls, 1080)
        val draftOptions = EditorOptionsResolver.buildRenderOptions(project, controls, 540)

        assertThat(timeline.openingTitle?.title).isEqualTo("SOUVENIRS DU SUD")
        assertThat(timeline.openingTitle?.subtitle).isEqualTo("Décembre 2026")
        assertThat(timeline.showClosingTitle).isTrue()
        assertThat(timeline.closingTitle?.title).isEqualTo("MERCI")

        assertThat(exportRequest.openingTitleOverride).isEqualTo("Souvenirs du Sud")
        assertThat(exportRequest.openingSubtitleOverride).isEqualTo("Décembre 2026")
        assertThat(exportRequest.showClosingTitle).isTrue()
        assertThat(exportRequest.closingTitleOverride).isEqualTo("Merci")
        assertThat(exportRequest.closingSubtitleOverride).isEqualTo("Réalisé avec Short Film Maker")

        assertThat(draftOptions.openingTitleOverride).isEqualTo(exportRequest.openingTitleOverride)
        assertThat(draftOptions.openingSubtitleOverride).isEqualTo(exportRequest.openingSubtitleOverride)
        assertThat(draftOptions.showClosingTitle).isEqualTo(exportRequest.showClosingTitle)
        assertThat(draftOptions.closingTitleOverride).isEqualTo(exportRequest.closingTitleOverride)
        assertThat(draftOptions.closingSubtitleOverride).isEqualTo(exportRequest.closingSubtitleOverride)
        assertThat(draftOptions.shortEdgePx).isEqualTo(540)
    }
}
