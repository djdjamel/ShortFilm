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
}
