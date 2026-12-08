package com.shortfilm.data.repository

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.shortfilm.core.common.AppResult
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

internal data class ValidatedImportedVideo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasVideoTrack: Boolean
)

/**
 * Validates and safely copies user-selected gallery videos before registering them as project takes.
 */
internal object ImportedVideoValidator {

    const val MIN_IMPORTED_VIDEO_DURATION_MS = 500L
    const val MAX_IMPORTED_FILE_BYTES = 1_500L * 1024L * 1024L
    private const val COPY_BUFFER_BYTES = 64 * 1024

    fun copyStreamToTarget(
        input: InputStream,
        targetFile: File,
        maxBytes: Long = MAX_IMPORTED_FILE_BYTES
    ): AppResult<Long> {
        return try {
            targetFile.parentFile?.mkdirs()
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            var totalBytes = 0L
            FileOutputStream(targetFile).use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    totalBytes += read
                    if (totalBytes > maxBytes) {
                        output.close()
                        runCatching { targetFile.delete() }
                        return AppResult.Error(
                            "La vidéo sélectionnée dépasse la taille maximale autorisée (${maxBytes / (1024L * 1024L)} Mo)."
                        )
                    }
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
            if (totalBytes <= 0L) {
                runCatching { targetFile.delete() }
                return AppResult.Error("Le fichier vidéo sélectionné est vide.")
            }
            AppResult.Success(totalBytes)
        } catch (e: Exception) {
            runCatching { targetFile.delete() }
            AppResult.Error("Impossible de copier la vidéo sélectionnée : ${e.message}", e)
        }
    }

    fun validateMetadata(
        hasVideoTrack: Boolean,
        durationMs: Long,
        width: Int,
        height: Int
    ): AppResult<Unit> {
        if (!hasVideoTrack) {
            return AppResult.Error("Le fichier sélectionné ne contient aucune piste vidéo lisible.")
        }
        if (durationMs < MIN_IMPORTED_VIDEO_DURATION_MS) {
            return AppResult.Error("La vidéo est trop courte (minimum 0,5 s).")
        }
        if (width <= 0 || height <= 0) {
            return AppResult.Error("Dimensions vidéo invalides ou fichier corrompu.")
        }
        return AppResult.Success(Unit)
    }

    fun inspectVideoFile(file: File): AppResult<ValidatedImportedVideo> {
        if (!file.exists() || file.length() <= 0L) {
            return AppResult.Error("Le fichier vidéo copié est introuvable ou vide.")
        }
        val extractor = MediaExtractor()
        val retriever = MediaMetadataRetriever()
        return try {
            extractor.setDataSource(file.absolutePath)
            var hasVideoTrack = false
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/", ignoreCase = true)) {
                    hasVideoTrack = true
                    break
                }
            }

            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()
                ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()
                ?: 0

            when (val validation = validateMetadata(hasVideoTrack, durationMs, width, height)) {
                is AppResult.Error -> validation
                is AppResult.Success -> AppResult.Success(
                    ValidatedImportedVideo(
                        durationMs = durationMs,
                        width = width,
                        height = height,
                        hasVideoTrack = hasVideoTrack
                    )
                )
            }
        } catch (e: Exception) {
            AppResult.Error("Impossible d'analyser la vidéo sélectionnée : ${e.message}", e)
        } finally {
            runCatching { extractor.release() }
            runCatching { retriever.release() }
        }
    }
}
