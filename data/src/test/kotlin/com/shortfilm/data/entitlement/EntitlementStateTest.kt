package com.shortfilm.data.entitlement

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.EntitlementState
import com.shortfilm.domain.model.ExportResolution
import com.shortfilm.domain.model.SubscriptionTier
import org.junit.Test

class EntitlementStateTest {

    @Test
    fun `free tier enforces 4K, pro LUT, multi-version and active project limits`() {
        val free = EntitlementState(tier = SubscriptionTier.FREE)

        assertThat(free.canUseColorGrading(ColorGradingProfile.WARM_CINEMA)).isTrue()
        assertThat(free.canUseColorGrading(ColorGradingProfile.TEAL_AND_ORANGE)).isFalse()
        assertThat(free.canUseResolution(ExportResolution.FULL_HD_1080P)).isTrue()
        assertThat(free.canUseResolution(ExportResolution.UHD_4K)).isFalse()
        assertThat(free.canExportMultiVersion()).isFalse()
        assertThat(free.canCreateNewProject(2)).isTrue()
        assertThat(free.canCreateNewProject(3)).isFalse()
    }

    @Test
    fun `pro tier unlocks all premium capabilities`() {
        val pro = EntitlementState(tier = SubscriptionTier.PRO)

        assertThat(pro.canUseColorGrading(ColorGradingProfile.TEAL_AND_ORANGE)).isTrue()
        assertThat(pro.canUseColorGrading(ColorGradingProfile.MOODY_DARK)).isTrue()
        assertThat(pro.canUseResolution(ExportResolution.UHD_4K)).isTrue()
        assertThat(pro.canExportMultiVersion()).isTrue()
        assertThat(pro.canCreateNewProject(10)).isTrue()
    }
}
