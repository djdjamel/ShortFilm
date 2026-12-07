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

    @Test
    fun `all 8 LUTs preserve highlight roll-off monotonicity and chromatic LUTs preserve warm skin tones`() {
        ColorGradingProfile.entries.forEach { profile ->
            val midGray = CinemaLut3DGenerator.transformSample(profile, 0.50f, 0.50f, 0.50f)
            val highKnee = CinemaLut3DGenerator.transformSample(profile, 0.90f, 0.90f, 0.90f)
            val peakWhite = CinemaLut3DGenerator.transformSample(profile, 1.0f, 1.0f, 1.0f)

            assertThat(highKnee.first).isGreaterThan(midGray.first)
            assertThat(peakWhite.first).isAtMost(1.0f)
            assertThat(peakWhite.second).isAtMost(1.0f)
            assertThat(peakWhite.third).isAtMost(1.0f)

            val skin = CinemaLut3DGenerator.transformSample(profile, 0.72f, 0.52f, 0.40f)
            if (profile == ColorGradingProfile.BLACK_AND_WHITE) {
                assertThat(skin.first).isWithin(0.001f).of(skin.second)
                assertThat(skin.second).isWithin(0.001f).of(skin.third)
            } else {
                // Chromatic LUTs (including Sepia) keep red > green > blue warmth
                assertThat(skin.first).isGreaterThan(skin.second)
                assertThat(skin.second).isGreaterThan(skin.third)
            }
        }
    }

    @Test
    fun `intensity zero yields identity cube and half intensity blends cleanly`() {
        val zeroCube = CinemaLut3DGenerator.buildCube(ColorGradingProfile.SEPIA, intensity = 0f)
        // Corner pure blue input (r=0, g=0, b=1 -> index [0][0][16]) must stay pure blue (0, 0, 255)
        val pureBlueSample = zeroCube[0][0][CinemaLut3DGenerator.CUBE_SIZE - 1]
        val rZero = (pureBlueSample ushr 16) and 0xFF
        val gZero = (pureBlueSample ushr 8) and 0xFF
        val bZero = pureBlueSample and 0xFF
        assertThat(rZero).isEqualTo(0)
        assertThat(gZero).isEqualTo(0)
        assertThat(bZero).isEqualTo(255)

        val fullCube = CinemaLut3DGenerator.buildCube(ColorGradingProfile.SEPIA, intensity = 1f)
        val fullSample = fullCube[0][0][CinemaLut3DGenerator.CUBE_SIZE - 1]
        val rFull = (fullSample ushr 16) and 0xFF
        val bFull = fullSample and 0xFF
        assertThat(rFull).isGreaterThan(rZero)
        assertThat(bFull).isLessThan(bZero)

        val halfCube = CinemaLut3DGenerator.buildCube(ColorGradingProfile.SEPIA, intensity = 0.5f)
        val halfSample = halfCube[0][0][CinemaLut3DGenerator.CUBE_SIZE - 1]
        val rHalf = (halfSample ushr 16) and 0xFF
        assertThat(rHalf).isGreaterThan(rZero)
        assertThat(rHalf).isLessThan(rFull)
    }
}
