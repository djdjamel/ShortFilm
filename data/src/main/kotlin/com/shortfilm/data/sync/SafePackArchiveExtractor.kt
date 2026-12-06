package com.shortfilm.data.sync

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class PackArchiveException(message: String) : IOException(message)

data class PackExtractionLimits(
    val maxEntries: Int = 64,
    val maxEntryBytes: Long = 25L * 1024 * 1024,
    val maxTotalBytes: Long = 80L * 1024 * 1024,
    val maxCompressionRatio: Int = 50
)

/**
 * Extraction ZIP durcie : anti Zip Slip (chemin normalisé + canonicalPath), quotas comptés sur le
 * flux réel (jamais ZipEntry.size), ratio de compression borné, vérification SHA-256 préalable.
 * Écrit exclusivement dans [stagingDir] ; supprime tout en cas d'échec.
 */
object SafePackArchiveExtractor {

    fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyIntegrity(archive: File, expectedSizeBytes: Long?, expectedSha256: String) {
        if (!archive.isFile) throw PackArchiveException("Archive absente")
        if (expectedSizeBytes != null && archive.length() != expectedSizeBytes) {
            throw PackArchiveException("Taille inattendue (${archive.length()} != $expectedSizeBytes)")
        }
        if (!sha256Of(archive).equals(expectedSha256, ignoreCase = true)) {
            throw PackArchiveException("SHA-256 invalide")
        }
    }

    fun validateEntryName(name: String): String {
        if (name.isBlank()) throw PackArchiveException("Nom d'entrée vide")
        if (name.any { it.code < 32 }) throw PackArchiveException("Caractère de contrôle dans '$name'")
        val unified = name.replace('\\', '/')
        if (unified.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(unified)) {
            throw PackArchiveException("Chemin absolu refusé: '$name'")
        }
        val parts = unified.split('/').filter { it.isNotEmpty() }
        if (parts.any { it == ".." || it == "." }) {
            throw PackArchiveException("Traversée de répertoire refusée: '$name'")
        }
        return parts.joinToString("/")
    }

    fun extract(
        archive: File,
        stagingDir: File,
        limits: PackExtractionLimits = PackExtractionLimits()
    ): List<File> {
        stagingDir.mkdirs()
        val rootCanonical = stagingDir.canonicalPath
        val extracted = mutableListOf<File>()
        try {
            var entries = 0
            var totalBytes = 0L
            val archiveSize = archive.length().coerceAtLeast(1L)
            ZipInputStream(archive.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    if (entries > limits.maxEntries) {
                        throw PackArchiveException("Trop d'entrées (> ${limits.maxEntries})")
                    }
                    val safeName = validateEntryName(entry.name)
                    val target = File(stagingDir, safeName)
                    val canonical = target.canonicalPath
                    if (canonical != rootCanonical && !canonical.startsWith(rootCanonical + File.separator)) {
                        throw PackArchiveException("Sortie hors staging refusée: '${entry.name}'")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                        continue
                    }
                    target.parentFile?.mkdirs()
                    val written = target.outputStream().buffered().use { out ->
                        copyBounded(zip, out, limits.maxEntryBytes, limits.maxTotalBytes - totalBytes)
                    }
                    totalBytes += written
                    if (totalBytes > limits.maxCompressionRatio.toLong() * archiveSize) {
                        throw PackArchiveException("Ratio de compression excessif")
                    }
                    extracted += target
                }
            }
            if (extracted.isEmpty()) throw PackArchiveException("Archive vide")
            return extracted
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            if (e is PackArchiveException) throw e
            throw PackArchiveException("Archive illisible: ${e.message}")
        }
    }

    private fun copyBounded(
        input: InputStream,
        out: OutputStream,
        maxEntryBytes: Long,
        remainingTotal: Long
    ): Long {
        val buf = ByteArray(8192)
        var count = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            count += n
            if (count > maxEntryBytes) throw PackArchiveException("Fichier décompressé trop volumineux")
            if (count > remainingTotal) throw PackArchiveException("Taille totale décompressée excessive")
            out.write(buf, 0, n)
        }
        return count
    }
}
