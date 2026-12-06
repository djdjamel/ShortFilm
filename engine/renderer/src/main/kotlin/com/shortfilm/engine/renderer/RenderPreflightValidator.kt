package com.shortfilm.engine.renderer

import android.os.StatFs
import com.shortfilm.domain.model.FilmProject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

interface StorageSpaceProvider {
    fun availableBytes(directory: File): Long
}

@Singleton
class StatFsStorageSpaceProvider @Inject constructor() : StorageSpaceProvider {
    override fun availableBytes(directory: File): Long {
        val target = if (directory.exists()) directory else (directory.parentFile ?: directory)
        val statFs = StatFs(target.absolutePath)
        return statFs.availableBytes
    }
}

sealed interface PreflightResult {
    data object Valid : PreflightResult
    data class Invalid(val errorMessage: String) : PreflightResult
}

/**
 * Validates source take files and free disk space before spinning up Media3 [androidx.media3.transformer.Transformer].
 */
object RenderPreflightValidator {

    const val MIN_SAFETY_MARGIN_BYTES: Long = 150L * 1024L * 1024L
    private const val BITRATE_1080P_BPS: Long = 16_000_000L
    private const val BITRATE_4K_BPS: Long = 45_000_000L

    fun estimateRequiredBytes(
        totalDurationMs: Long,
        shortEdgePx: Int,
        passCount: Int
    ): Long {
        val safePasses = passCount.coerceAtLeast(1)
        val durationSec = (totalDurationMs.coerceAtLeast(1_000L)) / 1000.0
        val bitrateBps = if (shortEdgePx >= 2160) BITRATE_4K_BPS else BITRATE_1080P_BPS
        val estimatedVideoBytes = ceil((bitrateBps / 8.0) * durationSec * safePasses).toLong()
        return estimatedVideoBytes + MIN_SAFETY_MARGIN_BYTES
    }

    fun validateSources(project: FilmProject): PreflightResult {
        val selectedTakes = project.shots.mapNotNull { shot ->
            shot.selectedTake?.let { take -> shot.templateShot.title to take }
        }
        if (selectedTakes.isEmpty()) {
            return PreflightResult.Invalid(
                "Aucune prise vidéo disponible à assembler. Filmez au moins un plan."
            )
        }
        for ((shotTitle, take) in selectedTakes) {
            val file = File(take.localUri)
            if (!file.exists() || !file.isFile) {
                return PreflightResult.Invalid(
                    "Fichier source introuvable pour le plan « $shotTitle ». Refilmez ce plan."
                )
            }
            if (file.length() <= 0L) {
                return PreflightResult.Invalid(
                    "Fichier vidéo vide ou corrompu pour le plan « $shotTitle ». Refilmez ce plan."
                )
            }
        }
        return PreflightResult.Valid
    }

    fun validateStorage(
        exportsDir: File,
        totalDurationMs: Long,
        shortEdgePx: Int,
        passCount: Int,
        storageProvider: StorageSpaceProvider
    ): PreflightResult {
        val requiredBytes = estimateRequiredBytes(totalDurationMs, shortEdgePx, passCount)
        val availableBytes = runCatching { storageProvider.availableBytes(exportsDir) }.getOrDefault(0L)
        if (availableBytes < requiredBytes) {
            val requiredMb = ceil(requiredBytes / (1024.0 * 1024.0)).toLong()
            val availableMb = (availableBytes / (1024L * 1024L)).coerceAtLeast(0L)
            return PreflightResult.Invalid(
                "Espace de stockage insuffisant ($availableMb Mo libres, $requiredMb Mo requis dont 150 Mo de marge)."
            )
        }
        return PreflightResult.Valid
    }
}
