package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ForegroundServiceTypeSelectorTest {

    @Test
    fun `API 29 to 34 resolves strictly to DATA_SYNC`() {
        listOf(29, 30, 31, 32, 33, 34).forEach { sdk ->
            val resolved = ForegroundServiceTypeSelector.resolveForegroundServiceType(sdk)
            assertThat(resolved).isEqualTo(ForegroundServiceTypeSelector.TYPE_DATA_SYNC)
        }
    }

    @Test
    fun `API 35 and 36 resolve strictly to MEDIA_PROCESSING`() {
        listOf(35, 36).forEach { sdk ->
            val resolved = ForegroundServiceTypeSelector.resolveForegroundServiceType(sdk)
            assertThat(resolved).isEqualTo(ForegroundServiceTypeSelector.TYPE_MEDIA_PROCESSING)
        }
    }
}
