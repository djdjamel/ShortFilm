package com.shortfilm.engine.renderer

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.shortfilm.domain.model.CameraMovement
import java.io.File
import kotlin.math.abs

enum class VideoAssetRole {
    MOVEMENT_GUIDE,
    TEMPLATE_PREVIEW
}

data class VideoAssetSpec(
    val assetPath: String,
    val role: VideoAssetRole,
    val expectedAspectRatio: Float,
    val aspectRatioTolerance: Float = 0.08f,
    val minDurationMs: Long,
    val maxDurationMs: Long,
    val minShortEdgePx: Int,
    val requireNoAudio: Boolean
)

data class VideoAssetMetadata(
    val exists: Boolean,
    val decodable: Boolean,
    val videoCodecMime: String?,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val hasAudioTrack: Boolean,
    val hasValidStartAndEndFrames: Boolean,
    val fileSizeBytes: Long
)

data class VideoAssetInspectionReport(
    val spec: VideoAssetSpec,
    val metadata: VideoAssetMetadata,
    val issues: List<String>
) {
    val isValid: Boolean
        get() = issues.isEmpty()
}

data class VideoBundleBudgetReport(
    val checkedAssetsCount: Int,
    val existingAssetsCount: Int,
    val totalBytes: Long,
    val maxBudgetBytes: Long
) {
    val withinBudget: Boolean
        get() = totalBytes <= maxBudgetBytes
}

data class VideoCatalogValidationReport(
    val reports: List<VideoAssetInspectionReport>,
    val budget: VideoBundleBudgetReport
) {
    val expectedCount: Int
        get() = reports.size

    val presentReports: List<VideoAssetInspectionReport>
        get() = reports.filter { it.metadata.exists }

    val presentCount: Int
        get() = presentReports.size

    val missingAssetPaths: List<String>
        get() = reports.filterNot { it.metadata.exists }.map { it.spec.assetPath }

    val validPresentReports: List<VideoAssetInspectionReport>
        get() = presentReports.filter { it.isValid }

    val invalidPresentReports: List<VideoAssetInspectionReport>
        get() = presentReports.filterNot { it.isValid }

    val isCompleteCatalogValid: Boolean
        get() = reports.isNotEmpty() &&
            missingAssetPaths.isEmpty() &&
            reports.all { it.isValid } &&
            budget.withinBudget
}

/**
 * Validateur automatisé des ressources vidéo intégrées (`guides/movements/{id}.mp4` et
 * `previews/{id}_preview.mp4`) : existence, décodabilité, codec H.264, dimensions/ratio,
 * durée, absence de piste audio pour les guides, frames de début et de fin décodables et budget APK.
 */
object VideoAssetValidator {

    const val DEFAULT_MAX_VIDEO_BUNDLE_BYTES: Long = 25L * 1024L * 1024L // 25 Mo max pour l'ensemble

    val bundledAndPackTemplateIds: List<String> = listOf(
        "travel_cinematic_001",
        "weekend_escape_001",
        "city_discovery_001",
        "day_in_my_life_001",
        "coffee_moments_001",
        "birthday_memories_001",
        "baby_memories_001",
        "product_showcase_001",
        "food_commercial_001",
        "gym_motivation_001",
        "cinematic_portrait_001",
        "velocity_flow_001",
        "glitch_hype_001",
        "vintage_vlog_001",
        "couple_memories_001",
        "cinematic_trailer_001",
        "alpine_roadtrip_001",
        "film_noir_001"
    )

    fun movementSpecFor(movement: CameraMovement): VideoAssetSpec = VideoAssetSpec(
        assetPath = "guides/movements/${movement.id}.mp4",
        role = VideoAssetRole.MOVEMENT_GUIDE,
        expectedAspectRatio = 1f,
        aspectRatioTolerance = 0.08f,
        minDurationMs = 2_500L,
        maxDurationMs = 5_000L,
        minShortEdgePx = 360,
        requireNoAudio = true
    )

    fun templatePreviewSpecFor(templateId: String): VideoAssetSpec = VideoAssetSpec(
        assetPath = "previews/${templateId}_preview.mp4",
        role = VideoAssetRole.TEMPLATE_PREVIEW,
        expectedAspectRatio = 16f / 9f,
        aspectRatioTolerance = 0.08f,
        minDurationMs = 4_000L,
        maxDurationMs = 12_000L,
        minShortEdgePx = 360,
        requireNoAudio = false
    )

    fun allMovementSpecs(): List<VideoAssetSpec> =
        CameraMovement.entries.map(::movementSpecFor)

    fun allTemplatePreviewSpecs(): List<VideoAssetSpec> =
        bundledAndPackTemplateIds.map(::templatePreviewSpecFor)

    fun allExpectedSpecs(): List<VideoAssetSpec> =
        allMovementSpecs() + allTemplatePreviewSpecs()

    fun evaluateMetadata(spec: VideoAssetSpec, metadata: VideoAssetMetadata): VideoAssetInspectionReport {
        val issues = mutableListOf<String>()
        if (!metadata.exists) {
            issues += "Fichier absent: ${spec.assetPath}"
            return VideoAssetInspectionReport(spec, metadata, issues)
        }
        if (metadata.fileSizeBytes <= 0L) {
            issues += "Fichier vide (0 octet)"
        }
        if (!metadata.decodable) {
            issues += "Flux vidéo non décodable"
        }
        val mime = metadata.videoCodecMime?.lowercase().orEmpty()
        if (mime != "video/avc" && mime != "video/h264") {
            issues += "Codec vidéo attendu video/avc (H.264), détecté: ${metadata.videoCodecMime ?: "inconnu"}"
        }
        if (metadata.width <= 0 || metadata.height <= 0) {
            issues += "Dimensions invalides: ${metadata.width}x${metadata.height}"
        } else {
            val shortEdge = minOf(metadata.width, metadata.height)
            if (shortEdge < spec.minShortEdgePx) {
                issues += "Définition trop faible: ${metadata.width}x${metadata.height} (< ${spec.minShortEdgePx}px)"
            }
            val actualRatio = metadata.width.toFloat() / metadata.height.toFloat()
            if (abs(actualRatio - spec.expectedAspectRatio) > spec.aspectRatioTolerance) {
                issues += "Ratio inattendu %.2f (attendu %.2f ± %.2f)".format(
                    actualRatio,
                    spec.expectedAspectRatio,
                    spec.aspectRatioTolerance
                )
            }
        }
        if (metadata.durationMs !in spec.minDurationMs..spec.maxDurationMs) {
            issues += "Durée hors plage: ${metadata.durationMs}ms (attendu ${spec.minDurationMs}..${spec.maxDurationMs}ms)"
        }
        if (spec.requireNoAudio && metadata.hasAudioTrack) {
            issues += "Piste audio détectée alors que les guides de mouvement doivent être muets"
        }
        if (!metadata.hasValidStartAndEndFrames) {
            issues += "Frames de début ou de fin non décodables"
        }
        return VideoAssetInspectionReport(spec, metadata, issues)
    }

    fun evaluateBundleBudget(
        reports: List<VideoAssetInspectionReport>,
        maxBudgetBytes: Long = DEFAULT_MAX_VIDEO_BUNDLE_BYTES
    ): VideoBundleBudgetReport {
        val existing = reports.count { it.metadata.exists }
        val total = reports.sumOf { it.metadata.fileSizeBytes.coerceAtLeast(0L) }
        return VideoBundleBudgetReport(
            checkedAssetsCount = reports.size,
            existingAssetsCount = existing,
            totalBytes = total,
            maxBudgetBytes = maxBudgetBytes
        )
    }

    fun evaluateCatalogReports(
        reports: List<VideoAssetInspectionReport>,
        maxBudgetBytes: Long = DEFAULT_MAX_VIDEO_BUNDLE_BYTES
    ): VideoCatalogValidationReport = VideoCatalogValidationReport(
        reports = reports,
        budget = evaluateBundleBudget(reports, maxBudgetBytes)
    )

    fun validateAllExpectedAssets(
        context: Context,
        maxBudgetBytes: Long = DEFAULT_MAX_VIDEO_BUNDLE_BYTES
    ): VideoCatalogValidationReport {
        val reports = allExpectedSpecs().map { spec -> validateAsset(context, spec) }
        return evaluateCatalogReports(reports, maxBudgetBytes)
    }

    fun validateFile(file: File, spec: VideoAssetSpec): VideoAssetInspectionReport {
        if (!file.exists() || !file.isFile) {
            return evaluateMetadata(
                spec = spec,
                metadata = VideoAssetMetadata(
                    exists = false,
                    decodable = false,
                    videoCodecMime = null,
                    width = 0,
                    height = 0,
                    durationMs = 0L,
                    hasAudioTrack = false,
                    hasValidStartAndEndFrames = false,
                    fileSizeBytes = 0L
                )
            )
        }

        val extractor = MediaExtractor()
        val retriever = MediaMetadataRetriever()
        var videoMime: String? = null
        var hasAudio = false
        var width = 0
        var height = 0
        var durationMs = 0L
        var decodable = false
        var loopFramesOk = false

        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                    width = fmt.getIntegerOrDefault(MediaFormat.KEY_WIDTH, 0)
                    height = fmt.getIntegerOrDefault(MediaFormat.KEY_HEIGHT, 0)
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }

            retriever.setDataSource(file.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (width <= 0 || height <= 0) {
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
            }

            val firstFrame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            val endUs = ((durationMs - 100L).coerceAtLeast(0L)) * 1_000L
            val lastFrame = retriever.getFrameAtTime(endUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            decodable = firstFrame != null
            val boundaryFramesOk = firstFrame != null && lastFrame != null
            firstFrame?.recycle()
            lastFrame?.recycle()
            loopFramesOk = boundaryFramesOk
        } catch (_: Exception) {
            decodable = false
            loopFramesOk = false
        } finally {
            runCatching { extractor.release() }
            runCatching { retriever.release() }
        }

        return evaluateMetadata(
            spec = spec,
            metadata = VideoAssetMetadata(
                exists = true,
                decodable = decodable,
                videoCodecMime = videoMime,
                width = width,
                height = height,
                durationMs = durationMs,
                hasAudioTrack = hasAudio,
                hasValidStartAndEndFrames = loopFramesOk,
                fileSizeBytes = file.length()
            )
        )
    }

    fun validateAsset(context: Context, spec: VideoAssetSpec): VideoAssetInspectionReport {
        val tempFile = File(
            context.cacheDir,
            "asset_inspect_${spec.assetPath.replace('/', '_')}"
        )
        val copied = runCatching {
            context.assets.open(spec.assetPath).use { input ->
                tempFile.outputStream().use { out -> input.copyTo(out) }
            }
            true
        }.getOrDefault(false)

        if (!copied) {
            runCatching { tempFile.delete() }
            return evaluateMetadata(
                spec = spec,
                metadata = VideoAssetMetadata(
                    exists = false,
                    decodable = false,
                    videoCodecMime = null,
                    width = 0,
                    height = 0,
                    durationMs = 0L,
                    hasAudioTrack = false,
                    hasValidStartAndEndFrames = false,
                    fileSizeBytes = 0L
                )
            )
        }

        return try {
            validateFile(tempFile, spec)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) getInteger(key) else default
}
