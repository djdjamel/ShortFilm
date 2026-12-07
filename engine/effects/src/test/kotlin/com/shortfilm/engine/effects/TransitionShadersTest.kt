package com.shortfilm.engine.effects

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import org.junit.Test

class TransitionShadersTest {

    @Test
    fun everyBridgedTransitionHasFragmentShaderWithExpectedUniforms() {
        val bridged = TransitionType.entries.filter { it.isBridgedTransition }
        assertThat(bridged).containsExactly(
            TransitionType.CROSS_DISSOLVE,
            TransitionType.WHIP_PAN,
            TransitionType.FADE_WHITE,
            TransitionType.SLIDE_LEFT,
            TransitionType.SLIDE_RIGHT,
            TransitionType.ZOOM_BLUR,
            TransitionType.LUMA_WIPE,
            TransitionType.GLITCH
        )
        bridged.forEach { tr ->
            val frag = TransitionShaders.fragmentShaderFor(tr)
            assertThat(frag).isNotNull()
            assertThat(frag).contains("uTexA")
            assertThat(frag).contains("uTexB")
            assertThat(frag).contains("uProgress")
        }
    }

    @Test
    fun nonBridgedTransitionsReturnNullShader() {
        assertThat(TransitionShaders.fragmentShaderFor(TransitionType.CUT)).isNull()
        assertThat(TransitionShaders.fragmentShaderFor(TransitionType.MATCH_CUT)).isNull()
        assertThat(TransitionShaders.fragmentShaderFor(TransitionType.FADE_BLACK)).isNull()
    }

    @Test
    fun postProcessEffectAndLutIntensityZeroReturnNullEffects() {
        assertThat(CinemaEffectsFactory.createLut3DEffect(ColorGradingProfile.SEPIA, 0f)).isNull()
        assertThat(CinemaEffectsFactory.createPostProcessEffect(emptyList())).isNull()
        assertThat(
            CinemaEffectsFactory.createPostProcessEffect(
                listOf(VisualEffectSpec(VisualEffectType.VIGNETTE, 0f))
            )
        ).isNull()
        assertThat(
            CinemaEffectsFactory.createPostProcessEffect(
                listOf(VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.4f))
            )
        ).isNotNull()
    }

    @Test
    fun titleTypographyMapsDistinctPresetsAcrossTemplateStyles() {
        assertThat(TitleTypographyPreset.fromName("Serif Cinéma Espacé")).isEqualTo(TitleTypographyPreset.CINEMA_SERIF)
        assertThat(TitleTypographyPreset.fromName("Noir Classique")).isEqualTo(TitleTypographyPreset.CINEMA_SERIF)
        assertThat(TitleTypographyPreset.fromName("Sans-Serif Animé")).isEqualTo(TitleTypographyPreset.MODERN_BOLD)
        assertThat(TitleTypographyPreset.fromName("Bold Impact")).isEqualTo(TitleTypographyPreset.MODERN_BOLD)
        assertThat(TitleTypographyPreset.fromName("Futura Studio")).isEqualTo(TitleTypographyPreset.MODERN_BOLD)
        assertThat(TitleTypographyPreset.fromName("Éditorial Minimal")).isEqualTo(TitleTypographyPreset.EDITORIAL_CLEAN)
        assertThat(TitleTypographyPreset.fromName("")).isEqualTo(TitleTypographyPreset.EDITORIAL_CLEAN)
    }
}
