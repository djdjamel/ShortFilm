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
        assertThat(previewSpecs).hasSize(18)
        assertThat(VideoAssetValidator.allExpectedSpecs()).hasSize(28)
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
                hasValidStartAndEndFrames = true,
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
                hasValidStartAndEndFrames = false,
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
                hasValidStartAndEndFrames = true,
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
                hasValidStartAndEndFrames = true,
                fileSizeBytes = 30L * 1024L * 1024L
            )
        )
        val budget = VideoAssetValidator.evaluateBundleBudget(listOf(oversizedReport))
        assertThat(budget.withinBudget).isFalse()
    }

    @Test
    fun rejectsLowResShortPlaceholderTemplatePreview() {
        val spec = VideoAssetValidator.templatePreviewSpecFor("travel_cinematic_001")
        val report = VideoAssetValidator.evaluateMetadata(
            spec = spec,
            metadata = VideoAssetMetadata(
                exists = true,
                decodable = true,
                videoCodecMime = "video/avc",
                width = 320,
                height = 180,
                durationMs = 3_000L,
                hasAudioTrack = false,
                hasValidStartAndEndFrames = true,
                fileSizeBytes = 25_000L
            )
        )
        assertThat(report.isValid).isFalse()
        assertThat(report.issues.size).isAtLeast(2)
    }

    @Test
    fun `complete catalog validation is false while any of the 23 assets is missing`() {
        val allSpecs = VideoAssetValidator.allExpectedSpecs()
        val presentPreviewsOnly = allSpecs.map { spec ->
            val exists = spec.role == VideoAssetRole.TEMPLATE_PREVIEW
            VideoAssetValidator.evaluateMetadata(
                spec = spec,
                metadata = VideoAssetMetadata(
                    exists = exists,
                    decodable = exists,
                    videoCodecMime = if (exists) "video/avc" else null,
                    width = if (exists) 960 else 0,
                    height = if (exists) 540 else 0,
                    durationMs = if (exists) 6_000L else 0L,
                    hasAudioTrack = false,
                    hasValidStartAndEndFrames = exists,
                    fileSizeBytes = if (exists) 450_000L else 0L
                )
            )
        }

        val partialCatalog = VideoAssetValidator.evaluateCatalogReports(presentPreviewsOnly)
        assertThat(partialCatalog.expectedCount).isEqualTo(28)
        assertThat(partialCatalog.presentCount).isEqualTo(18)
        assertThat(partialCatalog.missingAssetPaths).hasSize(10)
        assertThat(partialCatalog.validPresentReports).hasSize(18)
        assertThat(partialCatalog.invalidPresentReports).isEmpty()
        assertThat(partialCatalog.budget.withinBudget).isTrue()
        assertThat(partialCatalog.isCompleteCatalogValid).isFalse()

        val fullValidReports = allSpecs.map { spec ->
            VideoAssetValidator.evaluateMetadata(
                spec = spec,
                metadata = VideoAssetMetadata(
                    exists = true,
                    decodable = true,
                    videoCodecMime = "video/avc",
                    width = if (spec.role == VideoAssetRole.MOVEMENT_GUIDE) 512 else 960,
                    height = if (spec.role == VideoAssetRole.MOVEMENT_GUIDE) 512 else 540,
                    durationMs = if (spec.role == VideoAssetRole.MOVEMENT_GUIDE) 3_500L else 6_500L,
                    hasAudioTrack = false,
                    hasValidStartAndEndFrames = true,
                    fileSizeBytes = 500_000L
                )
            )
        }
        val completeCatalog = VideoAssetValidator.evaluateCatalogReports(fullValidReports)
        assertThat(completeCatalog.missingAssetPaths).isEmpty()
        assertThat(completeCatalog.presentCount).isEqualTo(28)
        assertThat(completeCatalog.isCompleteCatalogValid).isTrue()
    }
}
