package com.shortfilm.engine.template

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.DifficultyLevel
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RhythmStyle
import com.shortfilm.domain.model.ShotType
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TransitionType
import org.junit.Test

class TemplateValidatorTest {

    private fun valid(): TemplateJsonDto = TemplateJsonDto(
        id = "t1",
        name = "T",
        tagline = "x",
        description = "x",
        category = "travel",
        renderProfiles = mapOf(
            "cinematic" to RenderProfileJsonDto(
                durationScale = 1f,
                targetDurationSec = 30,
                colorGrading = "warm_cinema",
                defaultTransition = "cross_dissolve",
                musicTrackId = "m1",
                musicTitle = "m",
                musicMood = "m",
                musicAssetPath = "audio/m.wav",
                titleTypography = "Serif"
            )
        ),
        scenes = listOf(
            SceneJsonDto(
                id = "sc1", title = "S", narrativeRole = "r",
                shots = listOf(
                    ShotJsonDto(
                        id = "s1", title = "a", shotType = "wide", cameraMovement = "static",
                        instruction = "i", targetDurationMs = 3000, minSourceDurationMs = 5000
                    )
                )
            )
        )
    )

    private fun errorsOf(dto: TemplateJsonDto, tracks: Set<String>? = null): List<String> =
        (TemplateValidator.validate(dto, tracks) as? TemplateValidationResult.Invalid)?.errors.orEmpty()

    private fun withProfile(f: (RenderProfileJsonDto) -> RenderProfileJsonDto): TemplateJsonDto {
        val d = valid()
        return d.copy(renderProfiles = d.renderProfiles.mapValues { f(it.value) })
    }

    private fun withWeights(w: ScoringWeightsJsonDto): TemplateJsonDto {
        val d = valid()
        val scene = d.scenes[0]
        return d.copy(scenes = listOf(scene.copy(shots = listOf(scene.shots[0].copy(scoringWeights = w)))))
    }

    private fun withShot(f: (ShotJsonDto) -> ShotJsonDto): TemplateJsonDto {
        val d = valid()
        val scene = d.scenes[0]
        return d.copy(scenes = listOf(scene.copy(shots = scene.shots.map(f))))
    }

    @Test
    fun `valid template passes`() {
        assertThat(errorsOf(valid())).isEmpty()
    }

    @Test
    fun `durationScale NaN and infinities and out of range are rejected`() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, -1f, 9f).forEach { v ->
            assertThat(errorsOf(withProfile { it.copy(durationScale = v) })).isNotEmpty()
        }
    }

    @Test
    fun `scoring weights NaN infinity negative and oversized are rejected`() {
        listOf(
            ScoringWeightsJsonDto(sharpness = Float.NaN),
            ScoringWeightsJsonDto(motion = Float.POSITIVE_INFINITY),
            ScoringWeightsJsonDto(exposure = Float.NEGATIVE_INFINITY),
            ScoringWeightsJsonDto(framing = -0.5f),
            ScoringWeightsJsonDto(sharpness = 50f),
            ScoringWeightsJsonDto(0f, 0f, 0f, 0f)
        ).forEach { w -> assertThat(errorsOf(withWeights(w))).isNotEmpty() }
    }

    @Test
    fun `durations out of bounds are rejected`() {
        assertThat(errorsOf(withProfile { it.copy(targetDurationSec = 0) })).isNotEmpty()
        assertThat(errorsOf(withProfile { it.copy(targetDurationSec = 1000) })).isNotEmpty()
        assertThat(errorsOf(withShot { it.copy(targetDurationMs = -5) })).isNotEmpty()
        assertThat(errorsOf(withShot { it.copy(targetDurationMs = 99_000) })).isNotEmpty()
        assertThat(errorsOf(withShot { it.copy(minSourceDurationMs = 100_000) })).isNotEmpty()
    }

    @Test
    fun `unknown enums are rejected with explicit messages`() {
        assertThat(errorsOf(withShot { it.copy(cameraMovement = "teleport") }).joinToString()).contains("cameraMovement")
        assertThat(errorsOf(withShot { it.copy(shotType = "huge") }).joinToString()).contains("shotType")
        assertThat(errorsOf(withShot { it.copy(transitionOut = "wipe") }).joinToString()).contains("transitionOut")
        assertThat(errorsOf(valid().copy(category = "nope")).joinToString()).contains("category")
        assertThat(errorsOf(withProfile { it.copy(colorGrading = "neon") }).joinToString()).contains("colorGrading")
    }

    @Test
    fun `duplicate scene ids, bad accentHex and unknown music track are rejected`() {
        val d = valid()
        val dupScenes = d.copy(
            scenes = listOf(d.scenes[0], d.scenes[0].copy(shots = listOf(d.scenes[0].shots[0].copy(id = "s2"))))
        )
        assertThat(errorsOf(dupScenes).joinToString()).contains("Duplicate scene id")
        assertThat(errorsOf(d.copy(accentHex = "red")).joinToString()).contains("accentHex")
        assertThat(errorsOf(d, setOf("other")).joinToString()).contains("unknown musicTrackId")
        assertThat(errorsOf(d, setOf("m1"))).isEmpty()
    }

    @Test
    fun `music track bpm and duration bounds`() {
        val ok = MusicTrackJsonDto("m", "t", "m", 90, 5000, "a.wav")
        assertThat(TemplateValidator.validateMusicTrack(ok)).isEmpty()
        assertThat(TemplateValidator.validateMusicTrack(ok.copy(bpm = 999))).isNotEmpty()
        assertThat(TemplateValidator.validateMusicTrack(ok.copy(durationMs = 10))).isNotEmpty()
    }

    @Test
    fun `invalid rhythmStyle, sfxVolume, traversal transitionSfxAssetPath and bad speedProfile are rejected`() {
        assertThat(RhythmStyle.fromIdStrict("progressive_build")).isEqualTo(RhythmStyle.PROGRESSIVE_BUILD)
        assertThat(RhythmStyle.fromIdStrict("unknown_rhythm")).isNull()

        assertThat(errorsOf(withProfile { it.copy(rhythmStyle = "chaotic") }).joinToString()).contains("rhythmStyle")
        assertThat(errorsOf(withProfile { it.copy(sfxVolume = Float.NaN) }).joinToString()).contains("sfxVolume")
        assertThat(errorsOf(withProfile { it.copy(sfxVolume = 1.8f) }).joinToString()).contains("sfxVolume")
        assertThat(errorsOf(withProfile { it.copy(transitionSfxAssetPath = "../secret.wav") }).joinToString())
            .contains("transitionSfxAssetPath")
        assertThat(errorsOf(withShot { it.copy(speedProfile = "warp_10x") }).joinToString()).contains("speedProfile")
        assertThat(
            errorsOf(withProfile { it.copy(shotSpeedProfiles = mapOf("s1" to "turbo")) }).joinToString()
        ).contains("shotSpeedProfiles")

        val validExtended = withProfile {
            it.copy(
                rhythmStyle = "dynamic_alternating",
                sfxVolume = 0.4f,
                transitionSfxAssetPath = "audio/sfx/sfx_whoosh.wav",
                shotSpeedProfiles = mapOf("s1" to "ramp_fast_out")
            )
        }
        assertThat(errorsOf(validExtended)).isEmpty()
    }

    @Test
    fun `fromIdStrict and fromCodeStrict reject unknown identifiers`() {
        assertThat(TemplateCategory.fromIdStrict("travel")).isEqualTo(TemplateCategory.TRAVEL)
        assertThat(TemplateCategory.fromIdStrict("unknown")).isNull()
        assertThat(DifficultyLevel.fromIdStrict("pro")).isEqualTo(DifficultyLevel.PRO)
        assertThat(DifficultyLevel.fromIdStrict("x")).isNull()
        assertThat(AspectRatio.fromCodeStrict("16:9")).isEqualTo(AspectRatio.HORIZONTAL_16_9)
        assertThat(AspectRatio.fromCodeStrict("4:3")).isNull()
        assertThat(RenderProfile.fromIdStrict("social")).isEqualTo(RenderProfile.SOCIAL)
        assertThat(RenderProfile.fromIdStrict("x")).isNull()
        assertThat(ColorGradingProfile.fromIdStrict("teal_orange")).isEqualTo(ColorGradingProfile.TEAL_AND_ORANGE)
        assertThat(ColorGradingProfile.fromIdStrict("x")).isNull()
        assertThat(CameraMovement.fromIdStrict("whip")).isNull()
        assertThat(ShotType.fromIdStrict("wide")).isEqualTo(ShotType.WIDE)
        assertThat(ShotType.fromIdStrict("x")).isNull()
        assertThat(FramingGuide.fromIdStrict("leading_lines")).isEqualTo(FramingGuide.LEADING_LINES)
        assertThat(FramingGuide.fromIdStrict("x")).isNull()
        assertThat(TransitionType.fromIdStrict("match_cut")).isEqualTo(TransitionType.MATCH_CUT)
        assertThat(TransitionType.fromIdStrict("x")).isNull()
        assertThat(SpeedProfile.fromIdStrict("speed_ramp")).isEqualTo(SpeedProfile.SPEED_RAMP)
        assertThat(SpeedProfile.fromIdStrict("x")).isNull()
    }

    @Test
    fun `schema migrator upgrades v1 to v2 and rejects unsupported versions`() {
        val v1 = valid().copy(schemaVersion = 1)
        val upgraded = TemplateSchemaMigrator.migrateToLatest(v1)
        assertThat(upgraded).isInstanceOf(AppResult.Success::class.java)
        assertThat((upgraded as AppResult.Success).data.schemaVersion)
            .isEqualTo(TemplateSchemaMigrator.CURRENT_SCHEMA_VERSION)

        assertThat(TemplateSchemaMigrator.migrateToLatest(valid().copy(schemaVersion = 0)))
            .isInstanceOf(AppResult.Error::class.java)
        assertThat(TemplateSchemaMigrator.migrateToLatest(valid().copy(schemaVersion = 99)))
            .isInstanceOf(AppResult.Error::class.java)
    }

    @Test
    fun `parseIndex validates music tracks and rejects duplicates or out of range bpm`() {
        val parser = TemplateParser()
        val badIndex = """
            {
              "version": 2,
              "templateFiles": ["templates/travel_cinematic_001.json"],
              "musicTracks": [
                {"id": "m1", "title": "A", "mood": "calm", "bpm": 400, "durationMs": 5000, "assetPath": "audio/a.wav"}
              ]
            }
        """.trimIndent()
        assertThat(parser.parseIndex(badIndex)).isInstanceOf(AppResult.Error::class.java)

        val dupIndex = """
            {
              "version": 2,
              "templateFiles": ["templates/travel_cinematic_001.json"],
              "musicTracks": [
                {"id": "m1", "title": "A", "mood": "calm", "bpm": 90, "durationMs": 5000, "assetPath": "audio/a.wav"},
                {"id": "m1", "title": "B", "mood": "calm", "bpm": 95, "durationMs": 5000, "assetPath": "audio/b.wav"}
              ]
            }
        """.trimIndent()
        val dupRes = parser.parseIndex(dupIndex)
        assertThat(dupRes).isInstanceOf(AppResult.Error::class.java)
        assertThat((dupRes as AppResult.Error).message).contains("Duplicate music track id")
    }

    @Test
    fun `preview and thumbnail uris reject path traversal or blank strings`() {
        val d = valid()
        assertThat(errorsOf(d.copy(thumbnailUri = "../secret.png"))).isNotEmpty()
        assertThat(errorsOf(d.copy(previewVideoUri = ""))).isNotEmpty()
        assertThat(errorsOf(d.copy(thumbnailUri = "previews/t1_thumb.png", previewVideoUri = "previews/t1_preview.mp4"))).isEmpty()
    }

    @Test
    fun `v3 profile effect and transition bounds are validated strictly`() {
        assertThat(errorsOf(withProfile { it.copy(lutIntensity = 1.5f) })).isNotEmpty()
        assertThat(errorsOf(withProfile { it.copy(lutIntensity = Float.NaN) })).isNotEmpty()
        assertThat(errorsOf(withProfile { it.copy(transitionDurationMs = 50L) })).isNotEmpty()
        assertThat(errorsOf(withProfile { it.copy(transitionDurationMs = 1500L) })).isNotEmpty()
        assertThat(
            errorsOf(withProfile { it.copy(visualEffects = listOf(VisualEffectJsonDto("laser", 0.5f))) })
        ).isNotEmpty()
        assertThat(
            errorsOf(withProfile { it.copy(visualEffects = listOf(VisualEffectJsonDto("vignette", 2.0f))) })
        ).isNotEmpty()
        assertThat(
            errorsOf(
                withProfile {
                    it.copy(
                        lutIntensity = 0.7f,
                        transitionDurationMs = 450L,
                        visualEffects = listOf(VisualEffectJsonDto("vignette", 0.6f))
                    )
                }
            )
        ).isEmpty()
    }
}
