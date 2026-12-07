package com.shortfilm.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.shortfilm.engine.renderer.VideoAssetValidator
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BundledVideoAssetsValidationAndroidTest {

    @Test
    fun all13BundledTemplatePreviewsPassCodecAspectAndBudgetChecks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reports = VideoAssetValidator.allTemplatePreviewSpecs().map { spec ->
            VideoAssetValidator.validateAsset(context, spec)
        }
        reports.forEach { report ->
            assertWithMessage("Issues for ${report.spec.assetPath}")
                .that(report.issues)
                .isEmpty()
            assertThat(report.isValid).isTrue()
        }
        val budget = VideoAssetValidator.evaluateBundleBudget(reports)
        assertThat(budget.withinBudget).isTrue()
    }
}
