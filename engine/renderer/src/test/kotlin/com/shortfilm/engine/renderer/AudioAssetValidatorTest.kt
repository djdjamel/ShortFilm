package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AudioAssetValidatorTest {

    @Test
    fun validStereoAacMusicTrackPasses() {
        val spec = AudioAssetValidator.musicTrackSpecFor("audio/travel_ambient_01.m4a")
        val report = AudioAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = AudioAssetMetadata(
                exists = true,
                decodable = true,
                audioCodecMime = "audio/mp4a-latm",
                sampleRateHz = 44_100,
                channelCount = 2,
                durationMs = 24_600L,
                fileSizeBytes = 395_000L
            )
        )
        assertThat(report.isValid).isTrue()
        assertThat(report.issues).isEmpty()
    }

    @Test
    fun rejectsShortMonoUnsupportedCodecAndMissingAudio() {
        val spec = AudioAssetValidator.musicTrackSpecFor("audio/travel_ambient_01.m4a")
        val badReport = AudioAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = AudioAssetMetadata(
                exists = true,
                decodable = true,
                audioCodecMime = "audio/mpeg",
                sampleRateHz = 22_050,
                channelCount = 1,
                durationMs = 4_000L,
                fileSizeBytes = 64_000L
            )
        )
        assertThat(badReport.isValid).isFalse()
        assertThat(badReport.issues).hasSize(4)

        val missingReport = AudioAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = AudioAssetMetadata(
                exists = false,
                decodable = false,
                audioCodecMime = null,
                sampleRateHz = 0,
                channelCount = 0,
                durationMs = 0L,
                fileSizeBytes = 0L
            )
        )
        assertThat(missingReport.isValid).isFalse()
        assertThat(missingReport.issues).hasSize(1)
    }

    @Test
    fun validMonoOrStereoPcmSfxPasses() {
        val spec = AudioAssetValidator.sfxSpecFor("audio/sfx/sfx_whoosh.wav")
        val report = AudioAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = AudioAssetMetadata(
                exists = true,
                decodable = true,
                audioCodecMime = "audio/raw",
                sampleRateHz = 44_100,
                channelCount = 1,
                durationMs = 450L,
                fileSizeBytes = 39_000L
            )
        )
        assertThat(report.isValid).isTrue()
        assertThat(report.issues).isEmpty()
    }
}
