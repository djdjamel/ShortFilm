package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.CameraMovement
import org.junit.Test

class VideoAssetValidatorTest {

    @Test
    fun catalogsCoverAll10MovementsAnd13Templates() {
        val movementSpecs = VideoAssetValidator.allMovementSpecs()
        val previewSpecs = VideoAssetValidator.allTemplatePreviewSpecs()

        assertThat(movementSpecs).hasSize(CameraMovement.entries.size)
        assertThat(movementSpecs.map { it.assetPath }).containsExactlyElementsIn(
            CameraMovement.entries.map { "guides/movements/${it.id}.mp4" }
        )
        assertThat(previewSpecs).hasSize(13)
        assertThat(VideoAssetValidator.allExpectedSpecs()).hasSize(23)
    }

    @Test
    fun validMovementMetadataPasses() {
        val spec = VideoAssetValidator.movementSpecFor(CameraMovement.ORBIT)
        val report = VideoAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = VideoAssetMetadata(
                exists = true,
                decodable = true,
                videoCodecMime = "video/avc",
                width = 512,
                height = 512,
                durationMs = 3_500L,
                hasAudioTrack = false,
                hasLoopBoundaryFrames = true,
                fileSizeBytes = 320_000L
            )
        )
        assertThat(report.isValid).isTrue()
        assertThat(report.issues).isEmpty()
    }

    @Test
    fun rejectsAudioWrongRatioAndNonH264ForMovementGuide() {
        val spec = VideoAssetValidator.movementSpecFor(CameraMovement.PAN_LEFT)
        val report = VideoAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = VideoAssetMetadata(
                exists = true,
                decodable = true,
                videoCodecMime = "video/x-vnd.on2.vp9",
                width = 1280,
                height = 720,
                durationMs = 1_200L,
                hasAudioTrack = true,
                hasLoopBoundaryFrames = false,
                fileSizeBytes = 120_000L
            )
        )
        assertThat(report.isValid).isFalse()
        assertThat(report.issues.size).isAtLeast(4)
    }

    @Test
    fun valid16By9TemplatePreviewPasses() {
        val spec = VideoAssetValidator.templatePreviewSpecFor("travel_cinematic_001")
        val report = VideoAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = VideoAssetMetadata(
                exists = true,
                decodable = true,
                videoCodecMime = "video/avc",
                width = 1280,
                height = 720,
                durationMs = 6_500L,
                hasAudioTrack = false,
                hasLoopBoundaryFrames = true,
                fileSizeBytes = 900_000L
            )
        )
        assertThat(report.isValid).isTrue()
    }

    @Test
    fun bundleBudgetReportFlagsExcessiveSize() {
        val spec = VideoAssetValidator.templatePreviewSpecFor("travel_cinematic_001")
        val oversizedReport = VideoAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = VideoAssetMetadata(
                exists = true,
                decodable = true,
                videoCodecMime = "video/avc",
                width = 1280,
                height = 720,
                durationMs = 6_000L,
                hasAudioTrack = false,
                hasLoopBoundaryFrames = true,
                fileSizeBytes = 30L * 1024L * 1024L
            )
        )
        val budget = VideoAssetValidator.evaluateBundleBudget(listOf(oversizedReport))
        assertThat(budget.withinBudget).isFalse()
    }
}
