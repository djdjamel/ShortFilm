package com.shortfilm.engine.renderer

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File

data class AudioAssetSpec(
    val assetPath: String,
    val minDurationMs: Long,
    val maxDurationMs: Long,
    val minSampleRateHz: Int,
    val minChannels: Int,
    val allowedMimes: Set<String> = DEFAULT_ALLOWED_MIMES
) {
    companion object {
        val DEFAULT_ALLOWED_MIMES: Set<String> = setOf(
            "audio/mp4a-latm",
            "audio/aac",
            "audio/vorbis",
            "audio/opus",
            "audio/raw"
        )
    }
}

data class AudioAssetMetadata(
    val exists: Boolean,
    val decodable: Boolean,
    val audioCodecMime: String?,
    val sampleRateHz: Int,
    val channelCount: Int,
    val durationMs: Long,
    val fileSizeBytes: Long
)

data class AudioAssetInspectionReport(
    val spec: AudioAssetSpec,
    val metadata: AudioAssetMetadata,
    val issues: List<String>
) {
    val isValid: Boolean
        get() = issues.isEmpty()
}

/**
 * Validateur automatisé multi-codecs (`.m4a`/AAC, `.ogg`/Vorbis/Opus, `.wav`/PCM) des pistes
 * musicales et effets sonores intégrés.
 */
object AudioAssetValidator {

    fun musicTrackSpecFor(assetPath: String): AudioAssetSpec = AudioAssetSpec(
        assetPath = assetPath,
        minDurationMs = 10_000L,
        maxDurationMs = 600_000L,
        minSampleRateHz = 44_100,
        minChannels = 2,
        allowedMimes = setOf("audio/mp4a-latm", "audio/aac", "audio/vorbis", "audio/opus", "audio/raw")
    )

    fun sfxSpecFor(assetPath: String): AudioAssetSpec = AudioAssetSpec(
        assetPath = assetPath,
        minDurationMs = 150L,
        maxDurationMs = 5_000L,
        minSampleRateHz = 22_050,
        minChannels = 1,
        allowedMimes = AudioAssetSpec.DEFAULT_ALLOWED_MIMES
    )

    fun evaluateMetadata(spec: AudioAssetSpec, metadata: AudioAssetMetadata): AudioAssetInspectionReport {
        val issues = mutableListOf<String>()
        if (!metadata.exists) {
            issues += "Fichier audio absent: ${spec.assetPath}"
            return AudioAssetInspectionReport(spec, metadata, issues)
        }
        if (metadata.fileSizeBytes <= 0L) {
            issues += "Fichier audio vide (0 octet)"
        }
        if (!metadata.decodable) {
            issues += "Flux audio non décodable: ${spec.assetPath}"
        }
        val mime = metadata.audioCodecMime?.lowercase().orEmpty()
        if (mime.isEmpty() || mime !in spec.allowedMimes) {
            issues += "Codec audio non supporté '${metadata.audioCodecMime ?: "inconnu"}' (attendu: ${spec.allowedMimes.joinToString()})"
        }
        if (metadata.sampleRateHz < spec.minSampleRateHz) {
            issues += "Fréquence d'échantillonnage insuffisante: ${metadata.sampleRateHz}Hz (< ${spec.minSampleRateHz}Hz)"
        }
        if (metadata.channelCount < spec.minChannels) {
            issues += "Nombre de canaux insuffisant: ${metadata.channelCount} (< ${spec.minChannels})"
        }
        if (metadata.durationMs !in spec.minDurationMs..spec.maxDurationMs) {
            issues += "Durée audio hors plage: ${metadata.durationMs}ms (attendu ${spec.minDurationMs}..${spec.maxDurationMs}ms)"
        }
        return AudioAssetInspectionReport(spec, metadata, issues)
    }

    fun validateFile(file: File, spec: AudioAssetSpec): AudioAssetInspectionReport {
        if (!file.exists() || !file.isFile) {
            return evaluateMetadata(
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
        }

        val extractor = MediaExtractor()
        val retriever = MediaMetadataRetriever()
        var audioMime: String? = null
        var sampleRate = 0
        var channels = 0
        var durationMs = 0L
        var decodable = false

        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioMime = mime
                    sampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    } else 0
                    channels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else 0
                    if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1_000L
                    }
                    decodable = true
                    break
                }
            }
            if (durationMs <= 0L) {
                retriever.setDataSource(file.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            }
        } catch (_: Exception) {
            decodable = false
        } finally {
            runCatching { extractor.release() }
            runCatching { retriever.release() }
        }

        return evaluateMetadata(
            spec = spec,
            metadata = AudioAssetMetadata(
                exists = true,
                decodable = decodable,
                audioCodecMime = audioMime,
                sampleRateHz = sampleRate,
                channelCount = channels,
                durationMs = durationMs,
                fileSizeBytes = file.length()
            )
        )
    }

    fun validateAsset(context: Context, spec: AudioAssetSpec): AudioAssetInspectionReport {
        val tempFile = File(
            context.cacheDir,
            "audio_inspect_${spec.assetPath.replace('/', '_')}"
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
        }

        return try {
            validateFile(tempFile, spec)
        } finally {
            runCatching { tempFile.delete() }
        }
    }
}
