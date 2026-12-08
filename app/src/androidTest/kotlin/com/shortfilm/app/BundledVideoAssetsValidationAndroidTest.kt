package com.shortfilm.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.shortfilm.engine.renderer.AudioAssetValidator
import com.shortfilm.engine.renderer.VideoAssetValidator
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BundledVideoAssetsValidationAndroidTest {

    @Test
    fun catalogValidatorInspectsAll28VideosAndAllAudioAssetsStrictly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = VideoAssetValidator.validateAllExpectedAssets(context)

        assertThat(catalog.expectedCount).isEqualTo(28)
        assertThat(catalog.reports.map { it.spec.assetPath })
            .containsExactlyElementsIn(VideoAssetValidator.allExpectedSpecs().map { it.assetPath })

        assertThat(catalog.missingAssetPaths).isEmpty()
        assertThat(catalog.presentCount).isEqualTo(28)
        catalog.reports.forEach { report ->
            assertWithMessage("Problème détecté sur l'asset vidéo ${report.spec.assetPath}: ${report.issues}")
                .that(report.issues)
                .isEmpty()
            assertThat(report.isValid).isTrue()
        }
        assertThat(catalog.budget.withinBudget).isTrue()
        assertThat(catalog.isCompleteCatalogValid).isTrue()

        val musicPaths = listOf(
            "audio/travel_ambient_01.m4a",
            "audio/coffee_acoustic_01.m4a",
            "audio/commercial_pulse_01.m4a",
            "audio/piano_romantic_01.m4a",
            "audio/lofi_chill_01.m4a",
            "audio/hype_trap_01.m4a",
            "audio/indie_pop_01.m4a",
            "audio/festive_celebration_01.m4a",
            "audio/trailer_orchestral_01.m4a",
            "audio/jazz_funk_01.m4a"
        )
        musicPaths.forEach { path ->
            val audioReport = AudioAssetValidator.validateAsset(
                context,
                AudioAssetValidator.musicTrackSpecFor(path)
            )
            assertWithMessage("Problème sur la piste musicale $path: ${audioReport.issues}")
                .that(audioReport.isValid)
                .isTrue()
        }

        val sfxPaths = listOf(
            "audio/sfx/sfx_whoosh.wav",
            "audio/sfx/sfx_impact.wav",
            "audio/sfx/sfx_bass_drop.wav",
            "audio/sfx/sfx_shutter.wav",
            "audio/sfx/sfx_projector.wav",
            "audio/sfx/sfx_cheer.wav"
        )
        sfxPaths.forEach { path ->
            val sfxReport = AudioAssetValidator.validateAsset(
                context,
                AudioAssetValidator.sfxSpecFor(path)
            )
            assertWithMessage("Problème sur le SFX $path: ${sfxReport.issues}")
                .that(sfxReport.isValid)
                .isTrue()
        }
    }
}
