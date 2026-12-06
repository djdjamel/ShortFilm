package com.shortfilm.engine.renderer

import android.media.MediaMetadataRetriever
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ContainerValidationResult {
    data class Valid(val durationMs: Long, val sizeBytes: Long) : ContainerValidationResult
    data class Invalid(val reason: String) : ContainerValidationResult
}

interface MediaContainerValidator {
    fun validateMp4(file: File): ContainerValidationResult
}

@Singleton
class AndroidMediaContainerValidator @Inject constructor() : MediaContainerValidator {

    override fun validateMp4(file: File): ContainerValidationResult {
        if (!file.exists() || !file.isFile) {
            return ContainerValidationResult.Invalid("Fichier MP4 temporaire absent après encodage.")
        }
        val length = file.length()
        if (length <= 0L) {
            return ContainerValidationResult.Invalid("Fichier MP4 généré vide (0 octet).")
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            if (hasVideo != "yes") {
                return ContainerValidationResult.Invalid("Le conteneur MP4 ne contient aucune piste vidéo lisible.")
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) {
                return ContainerValidationResult.Invalid("Durée MP4 invalide ($durationMs ms) après encodage.")
            }
            ContainerValidationResult.Valid(durationMs = durationMs, sizeBytes = length)
        } catch (e: Exception) {
            ContainerValidationResult.Invalid(
                "Conteneur MP4 illisible : ${e.message ?: "erreur de validation"}"
            )
        } finally {
            runCatching { retriever.release() }
        }
    }
}
