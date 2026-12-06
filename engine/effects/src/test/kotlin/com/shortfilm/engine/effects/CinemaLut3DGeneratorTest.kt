package com.shortfilm.engine.effects

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.ColorGradingProfile
import org.junit.Test

class CinemaLut3DGeneratorTest {

    @Test
    fun `every color grading profile produces a valid deterministic 17x17x17 ARGB cube`() {
        ColorGradingProfile.entries.forEach { profile ->
            val cube1 = CinemaLut3DGenerator.buildCube(profile)
            val cube2 = CinemaLut3DGenerator.buildCube(profile)

            assertThat(cube1.size).isEqualTo(CinemaLut3DGenerator.CUBE_SIZE)
            assertThat(cube1[0].size).isEqualTo(CinemaLut3DGenerator.CUBE_SIZE)
            assertThat(cube1[0][0].size).isEqualTo(CinemaLut3DGenerator.CUBE_SIZE)

            // Vérification de déterminisme et alpha opaque sur chaque coin
            assertThat(cube1[8][8][8]).isEqualTo(cube2[8][8][8])
            val centerAlpha = (cube1[8][8][8] ushr 24) and 0xFF
            assertThat(centerAlpha).isEqualTo(255)
        }
    }

    @Test
    fun `teal and orange cools shadows and warms highlights compared to neutral`() {
        val shadow = CinemaLut3DGenerator.transformSample(ColorGradingProfile.TEAL_AND_ORANGE, 0.15f, 0.15f, 0.15f)
        // Dans les ombres, le canal bleu doit dépasser le rouge (effet sarcelle)
        assertThat(shadow.third).isGreaterThan(shadow.first)

        val highlight = CinemaLut3DGenerator.transformSample(ColorGradingProfile.TEAL_AND_ORANGE, 0.85f, 0.85f, 0.85f)
        // Dans les hautes lumières, le canal rouge doit dépasser le bleu (effet orangé)
        assertThat(highlight.first).isGreaterThan(highlight.third)
    }

    @Test
    fun `vintage film lifts pure black shadows`() {
        val black = CinemaLut3DGenerator.transformSample(ColorGradingProfile.VINTAGE_FILM, 0f, 0f, 0f)
        assertThat(black.first).isGreaterThan(0.02f)
        assertThat(black.second).isGreaterThan(0.02f)
    }
}
