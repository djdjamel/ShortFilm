package com.shortfilm.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.shortfilm.engine.renderer.VideoAssetRole
import com.shortfilm.engine.renderer.VideoAssetValidator
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BundledVideoAssetsValidationAndroidTest {

    @Test
    fun catalogValidatorInspectsAll28ExpectedAssetsAndReportsMissingExplicitly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = VideoAssetValidator.validateAllExpectedAssets(context)

        assertThat(catalog.expectedCount).isEqualTo(28)
        assertThat(catalog.reports.map { it.spec.assetPath })
            .containsExactlyElementsIn(VideoAssetValidator.allExpectedSpecs().map { it.assetPath })

        // Toutes les ressources effectivement embarquées (les 18 aperçus de modèles) doivent être valides
        val presentPreviewPaths = catalog.presentReports
            .filter { it.spec.role == VideoAssetRole.TEMPLATE_PREVIEW }
            .map { it.spec.assetPath }
        assertThat(presentPreviewPaths).hasSize(18)
        catalog.presentReports.forEach { report ->
            assertWithMessage("Problème détecté sur l'asset présent ${report.spec.assetPath}")
                .that(report.issues)
                .isEmpty()
            assertThat(report.isValid).isTrue()
        }

        // Les assets manquants doivent rester explicitement invalides et bloquer isCompleteCatalogValid
        val missingReports = catalog.reports.filterNot { it.metadata.exists }
        missingReports.forEach { missing ->
            assertThat(missing.isValid).isFalse()
            assertThat(missing.issues).isNotEmpty()
        }
        assertThat(catalog.isCompleteCatalogValid).isEqualTo(missingReports.isEmpty() && catalog.budget.withinBudget)
        assertThat(catalog.budget.withinBudget).isTrue()
    }
}
