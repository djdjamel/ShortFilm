package com.shortfilm.engine.analyzer

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class VideoFrameSamplerPtsTest {

    private fun gradientGrid(offsetX: Int): IntArray {
        val n = FrameMotionAnalyzer.GRID_SIZE
        return IntArray(n * n) { idx ->
            val x = idx % n
            val y = idx / n
            val bar = if (((x + offsetX) / 8) % 2 == 0) 200 else 50
            (bar + (y % 8) * 3).coerceIn(0, 255)
        }
    }

    @Test
    fun `regular PTS across 24, 30 and 60 fps sources produce exact monotonic deltas`() {
        listOf(24, 30, 60).forEach { fps ->
            val stepUs = 1_000_000L / fps
            // Sample every ~8th..20th frame to simulate target sampling step (>= 50ms)
            val strideFrames = maxOf(2, fps / 4)
            val raw = (0 until 6).map { i ->
                DecodedRawFrame(
                    presentationTimeUs = 200_000L + i * strideFrames * stepUs,
                    lumaGrid64 = gradientGrid(i * 5),
                    meanLuma = 125f,
                    timestampSource = FrameTimestampSource.REAL_DECODER_PTS
                )
            }
            val normalized = FrameTimestampNormalizer.normalize(raw)
            assertThat(normalized).hasSize(6)
            assertThat(normalized[0].deltaTimeMs).isEqualTo(0L)
            for (k in 1 until normalized.size) {
                assertThat(normalized[k].actualTimestampMs).isGreaterThan(normalized[k - 1].actualTimestampMs)
                assertThat(normalized[k].deltaTimeMs)
                    .isEqualTo(normalized[k].actualTimestampMs - normalized[k - 1].actualTimestampMs)
                assertThat(normalized[k].timestampSource).isEqualTo(FrameTimestampSource.REAL_DECODER_PTS)
            }
        }
    }

    @Test
    fun `irregular PTS and missing frames preserve exact deltaTimeMs gaps`() {
        val ptsMsList = listOf(180L, 410L, 1_190L, 1_400L, 2_250L)
        val raw = ptsMsList.mapIndexed { idx, tsMs ->
            DecodedRawFrame(
                presentationTimeUs = tsMs * 1_000L,
                lumaGrid64 = gradientGrid(idx * 6),
                meanLuma = 120f
            )
        }
        val out = FrameTimestampNormalizer.normalize(raw)
        assertThat(out.map { it.actualTimestampMs }).containsExactlyElementsIn(ptsMsList).inOrder()
        assertThat(out.map { it.deltaTimeMs }).containsExactly(0L, 230L, 780L, 210L, 850L).inOrder()
    }

    @Test
    fun `duplicate frames, non-monotonic and negative invalid PTS are rejected`() {
        val gridA = gradientGrid(0)
        val gridB = gradientGrid(8)
        val raw = listOf(
            DecodedRawFrame(-50_000L, gridA, 120f),                  // negative PTS invalid
            DecodedRawFrame(200_000L, gridA.clone(), 120f),          // valid #0 (t=200ms)
            DecodedRawFrame(150_000L, gridB, 120f),                  // non-monotonic < 200ms
            DecodedRawFrame(200_000L, gridB, 120f),                  // non-monotonic == 200ms
            DecodedRawFrame(500_000L, gridA.clone(), 120f),          // visual duplicate of gridA
            DecodedRawFrame(520_000L, gridB, 120f),                  // valid #1 (t=520ms, dt=320ms)
            DecodedRawFrame(540_000L, gradientGrid(16), 120f),       // dt=20ms < 50ms -> rejected
            DecodedRawFrame(900_000L, gradientGrid(16), 120f)        // valid #2 (t=900ms, dt=380ms)
        )
        val out = FrameTimestampNormalizer.normalize(raw)
        assertThat(out.map { it.actualTimestampMs }).containsExactly(200L, 520L, 900L).inOrder()
        assertThat(out.map { it.deltaTimeMs }).containsExactly(0L, 320L, 380L).inOrder()
    }

    @Test
    fun `motion velocity remains consistent when sampling intervals vary`() {
        // 4 px/sec linear pan observed over 250ms (1 px) vs 750ms (3 px)
        val base = gradientGrid(0)
        val shiftedShort = gradientGrid(1)
        val shiftedLong = gradientGrid(3)

        val metricsShort = FrameMotionAnalyzer.computeBlockMotionMetrics(base, shiftedShort, deltaTimeMs = 250L)
        val metricsLong = FrameMotionAnalyzer.computeBlockMotionMetrics(base, shiftedLong, deltaTimeMs = 750L)

        val diff = abs(metricsShort.normalizedMotionRate - metricsLong.normalizedMotionRate)
        assertThat(diff).isLessThan(0.15f)
    }

    @Test
    fun `fallback timestamp source stays distinct from real decoder PTS`() {
        val raw = listOf(
            DecodedRawFrame(200_000L, gradientGrid(0), 120f, timestampSource = FrameTimestampSource.ESTIMATED_REQUESTED_FALLBACK),
            DecodedRawFrame(550_000L, gradientGrid(6), 120f, timestampSource = FrameTimestampSource.ESTIMATED_REQUESTED_FALLBACK)
        )
        val out = FrameTimestampNormalizer.normalize(raw)
        assertThat(out).hasSize(2)
        assertThat(out.all { it.timestampSource == FrameTimestampSource.ESTIMATED_REQUESTED_FALLBACK }).isTrue()
    }
}
