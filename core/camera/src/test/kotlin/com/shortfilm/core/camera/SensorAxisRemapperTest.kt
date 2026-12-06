package com.shortfilm.core.camera

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SensorAxisRemapperTest {

    @Test
    fun `remapGyroscopeToDisplay maps pitch and yaw across rotations and mirrors front camera`() {
        val portraitBack = SensorAxisRemapper.remapGyroscopeToDisplay(
            wx = 0.2f,
            wy = 0.5f,
            wz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_0,
            isFrontCamera = false
        )
        assertThat(portraitBack.pitchRadPerSec).isWithin(0.001f).of(0.2f)
        assertThat(portraitBack.yawRadPerSec).isWithin(0.001f).of(0.5f)

        val portraitFront = SensorAxisRemapper.remapGyroscopeToDisplay(
            wx = 0.2f,
            wy = 0.5f,
            wz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_0,
            isFrontCamera = true
        )
        assertThat(portraitFront.pitchRadPerSec).isWithin(0.001f).of(0.2f)
        assertThat(portraitFront.yawRadPerSec).isWithin(0.001f).of(-0.5f)

        val landscape90 = SensorAxisRemapper.remapGyroscopeToDisplay(
            wx = 0.2f,
            wy = 0.5f,
            wz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_90,
            isFrontCamera = false
        )
        assertThat(landscape90.pitchRadPerSec).isWithin(0.001f).of(-0.5f)
        assertThat(landscape90.yawRadPerSec).isWithin(0.001f).of(0.2f)

        val upsideDown180 = SensorAxisRemapper.remapGyroscopeToDisplay(
            wx = 0.2f,
            wy = 0.5f,
            wz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_180,
            isFrontCamera = false
        )
        assertThat(upsideDown180.pitchRadPerSec).isWithin(0.001f).of(-0.2f)
        assertThat(upsideDown180.yawRadPerSec).isWithin(0.001f).of(-0.5f)

        val landscape270 = SensorAxisRemapper.remapGyroscopeToDisplay(
            wx = 0.2f,
            wy = 0.5f,
            wz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_270,
            isFrontCamera = false
        )
        assertThat(landscape270.pitchRadPerSec).isWithin(0.001f).of(0.5f)
        assertThat(landscape270.yawRadPerSec).isWithin(0.001f).of(-0.2f)
    }

    @Test
    fun `time-constant smoothing achieves comparable response at 50 Hz and 200 Hz`() {
        var valueAt50Hz = 0f
        repeat(6) { // 6 * 0.02s = 0.12s
            valueAt50Hz = SensorAxisRemapper.smooth(valueAt50Hz, 10f, dtSec = 0.02f, tauSec = 0.12f)
        }

        var valueAt200Hz = 0f
        repeat(24) { // 24 * 0.005s = 0.12s
            valueAt200Hz = SensorAxisRemapper.smooth(valueAt200Hz, 10f, dtSec = 0.005f, tauSec = 0.12f)
        }

        assertThat(valueAt50Hz).isWithin(0.25f).of(valueAt200Hz)
        assertThat(valueAt200Hz).isGreaterThan(5.5f)
        assertThat(valueAt200Hz).isLessThan(7.0f)
    }

    @Test
    fun `computeHorizonTiltDegreesOrNull returns exact roll across orientations and null when vertical`() {
        val levelPortrait = SensorAxisRemapper.computeHorizonTiltDegreesOrNull(
            gx = 0f,
            gy = 9.81f,
            gz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_0
        )
        assertThat(levelPortrait).isWithin(0.1f).of(0f)

        val tilted10Deg = SensorAxisRemapper.computeHorizonTiltDegreesOrNull(
            gx = (9.81 * kotlin.math.sin(Math.toRadians(10.0))).toFloat(),
            gy = (9.81 * kotlin.math.cos(Math.toRadians(10.0))).toFloat(),
            gz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_0
        )
        assertThat(tilted10Deg).isWithin(0.2f).of(10f)

        val levelLandscape90 = SensorAxisRemapper.computeHorizonTiltDegreesOrNull(
            gx = 9.81f,
            gy = 0f,
            gz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_90
        )
        assertThat(levelLandscape90).isWithin(0.1f).of(0f)

        val overheadFlat = SensorAxisRemapper.computeHorizonTiltDegreesOrNull(
            gx = 0f,
            gy = 0.5f,
            gz = 9.7f,
            displayRotation = SensorAxisRemapper.ROTATION_0
        )
        assertThat(overheadFlat).isNull()
    }
}
