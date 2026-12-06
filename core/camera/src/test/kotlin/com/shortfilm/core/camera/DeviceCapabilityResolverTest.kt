package com.shortfilm.core.camera

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.HardwareProfileTier
import org.junit.Test

class DeviceCapabilityResolverTest {

    @Test
    fun `resolveTier classifies standard, advanced and premium profiles`() {
        assertThat(
            DeviceCapabilityResolver.resolveTier(
                supports4K = false,
                supports60Fps = false,
                supportsVideoStabilization = false,
                minZoomRatio = 1.0f
            )
        ).isEqualTo(HardwareProfileTier.STANDARD)

        assertThat(
            DeviceCapabilityResolver.resolveTier(
                supports4K = true,
                supports60Fps = false,
                supportsVideoStabilization = true,
                minZoomRatio = 0.6f
            )
        ).isEqualTo(HardwareProfileTier.ADVANCED)

        assertThat(
            DeviceCapabilityResolver.resolveTier(
                supports4K = true,
                supports60Fps = true,
                supportsVideoStabilization = true,
                minZoomRatio = 0.6f
            )
        ).isEqualTo(HardwareProfileTier.PREMIUM)
    }

    @Test
    fun `buildZoomPresets detects multi-lens ultra-wide and telephoto presets`() {
        val multiLens = DeviceCapabilityResolver.buildZoomPresets(minZoom = 0.6f, maxZoom = 10f)
        assertThat(multiLens.map { it.label }).containsExactly("0.6x", "1x", "2x", "3.2x", "5x").inOrder()

        val basic = DeviceCapabilityResolver.buildZoomPresets(minZoom = 1.0f, maxZoom = 2.0f)
        assertThat(basic.map { it.label }).containsExactly("1x", "2x").inOrder()
    }

    @Test
    fun `supportsExact60Fps rejects variable AE ranges and accepts fixed 60-60 range only`() {
        assertThat(DeviceCapabilityResolver.supportsExact60Fps(listOf(60 to 60))).isTrue()
        assertThat(DeviceCapabilityResolver.supportsExact60Fps(listOf(24 to 60, 30 to 60))).isFalse()
        assertThat(DeviceCapabilityResolver.supportsExact60Fps(listOf(30 to 30))).isFalse()
        assertThat(DeviceCapabilityResolver.supportsExact60Fps(emptyList())).isFalse()
    }

    @Test
    fun `selectCaptureFrameRate enforces conservative 30 fps fallback unless exact pipeline 60 fps is verified`() {
        assertThat(
            DeviceCapabilityResolver.selectCaptureFrameRate(
                prefer4K = false,
                prefer60Fps = true,
                supports1080p60Fps = true,
                supports4K60Fps = false
            )
        ).isEqualTo(60)

        assertThat(
            DeviceCapabilityResolver.selectCaptureFrameRate(
                prefer4K = true,
                prefer60Fps = true,
                supports1080p60Fps = true,
                supports4K60Fps = false
            )
        ).isEqualTo(30)

        assertThat(
            DeviceCapabilityResolver.selectCaptureFrameRate(
                prefer4K = true,
                prefer60Fps = true,
                supports1080p60Fps = true,
                supports4K60Fps = true
            )
        ).isEqualTo(60)

        assertThat(
            DeviceCapabilityResolver.selectCaptureFrameRate(
                prefer4K = false,
                prefer60Fps = false,
                supports1080p60Fps = true,
                supports4K60Fps = true
            )
        ).isEqualTo(30)
    }
}
