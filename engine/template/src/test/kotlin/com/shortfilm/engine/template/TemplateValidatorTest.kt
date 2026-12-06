package com.shortfilm.engine.template

import com.google.common.truth.Truth.assertThat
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
}
