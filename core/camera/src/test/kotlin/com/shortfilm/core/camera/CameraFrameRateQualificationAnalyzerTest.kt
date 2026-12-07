package com.shortfilm.core.camera

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CameraFrameRateQualificationAnalyzerTest {

    @Test
    fun `steady 30 fps recording passes all strict thresholds`() {
        val stepUs = 33_333L
        val pts = (0 until 150).map { it * stepUs } // ~5s at 30 FPS

        val metrics = CameraFrameRateQualificationAnalyzer.evaluate(
            targetFps = 30,
            requestedDurationMs = 5_000L,
            ptsUsList = pts,
            meanLuma = 128.0,
            maxThermalStatus = 0
        )

        assertThat(metrics.verdict).isEqualTo(FrameRateQualificationVerdict.PASSED)
        assertThat(metrics.effectiveFps).isWithin(0.2).of(30.0)
        assertThat(metrics.droppedIntervalsCount).isEqualTo(0)
        assertThat(metrics.irregularIntervalsCount).isEqualTo(0)
    }

    @Test
    fun `steady 60 fps recording passes strict 60 fps thresholds`() {
        val stepUs = 16_667L
        val pts = (0 until 300).map { it * stepUs } // ~5s at 60 FPS

        val metrics = CameraFrameRateQualificationAnalyzer.evaluate(
            targetFps = 60,
            requestedDurationMs = 5_000L,
            ptsUsList = pts,
            meanLuma = 135.0,
            maxThermalStatus = 1
        )

        assertThat(metrics.verdict).isEqualTo(FrameRateQualificationVerdict.PASSED)
        assertThat(metrics.effectiveFps).isWithin(0.3).of(60.0)
        assertThat(metrics.thresholds.minEffectiveFps).isWithin(0.01).of(54.0)
    }

    @Test
    fun `dim-room steady 6 fps AE slowdown is marked INCONCLUSIVE_LOW_LIGHT_VFR not PASSED`() {
        val stepUs = 155_000L // ~6.45 FPS steady slow exposure
        val pts = (0 until 32).map { it * stepUs }

        val metrics = CameraFrameRateQualificationAnalyzer.evaluate(
            targetFps = 30,
            requestedDurationMs = 5_000L,
            ptsUsList = pts,
            meanLuma = 28.0,
            maxThermalStatus = 0
        )

        assertThat(metrics.verdict).isEqualTo(FrameRateQualificationVerdict.INCONCLUSIVE_LOW_LIGHT_VFR)
        assertThat(metrics.effectiveFps).isLessThan(10.0)
    }

    @Test
    fun `bright scene with excessive dropped frames and stalls fails as FAILED_RECORDING`() {
        val pts = mutableListOf<Long>()
        var t = 0L
        repeat(90) { idx ->
            pts += t
            t += if (idx % 5 == 0) 140_000L else 33_333L // periodic 140ms stall > 100ms limit & >5% drop
        }

        val metrics = CameraFrameRateQualificationAnalyzer.evaluate(
            targetFps = 30,
            requestedDurationMs = 5_000L,
            ptsUsList = pts,
            meanLuma = 140.0,
            maxThermalStatus = 0
        )

        assertThat(metrics.verdict).isEqualTo(FrameRateQualificationVerdict.FAILED_RECORDING)
        assertThat(metrics.maxIntervalMs).isGreaterThan(100.0)
        assertThat(metrics.droppedFrameRatio).isGreaterThan(0.05)
    }

    @Test
    fun `well-lit slow recording around 15 fps cannot pass 30 fps qualification`() {
        val stepUs = 66_667L // 15 FPS (> 5 FPS old threshold!)
        val pts = (0 until 75).map { it * stepUs }

        val metrics = CameraFrameRateQualificationAnalyzer.evaluate(
            targetFps = 30,
            requestedDurationMs = 5_000L,
            ptsUsList = pts,
            meanLuma = 150.0,
            maxThermalStatus = 0
        )

        assertThat(metrics.verdict).isEqualTo(FrameRateQualificationVerdict.FAILED_RECORDING)
        assertThat(metrics.effectiveFps).isWithin(0.2).of(15.0)
    }

    @Test
    fun `severe thermal status classifies under-performing recording as INCONCLUSIVE_THERMAL_THROTTLED`() {
        val stepUs = 50_000L // 20 FPS
        val pts = (0 until 100).map { it * stepUs }

        val metrics = CameraFrameRateQualificationAnalyzer.evaluate(
            targetFps = 30,
            requestedDurationMs = 5_000L,
            ptsUsList = pts,
            meanLuma = 140.0,
            maxThermalStatus = FrameRateQualificationThresholds.THERMAL_STATUS_SEVERE
        )

        assertThat(metrics.verdict).isEqualTo(FrameRateQualificationVerdict.INCONCLUSIVE_THERMAL_THROTTLED)
    }
}
