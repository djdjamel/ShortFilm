package com.shortfilm.data.sync

import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.engine.template.TemplateParser
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Téléchargeur HTTPS et installateur atomique de packs de templates (.zip).
 * Toute défaillance (réseau, SHA-256, Zip Slip, Zip Bomb, JSON/média manquant ou commit BDD)
 * nettoie la zone de staging et restaure intégralement l'état antérieur des packs installés.
 */
@Singleton
class PackArchiveInstaller @Inject constructor(
    private val templateParser: TemplateParser
) {

    fun validateHttpsUrl(url: String): URL {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            throw PackArchiveException("URL de pack vide")
        }
        val parsed = try {
            URI(trimmed).toURL()
        } catch (e: Exception) {
            throw PackArchiveException("URL invalide: '$trimmed'")
        }
        if (!parsed.protocol.equals("https", ignoreCase = true) || parsed.host.isNullOrBlank()) {
            throw PackArchiveException("Protocole HTTPS obligatoire pour '$trimmed'")
        }
        return parsed
    }

    fun downloadHttpsToFile(
        url: String,
        targetPartFile: File,
        maxDownloadBytes: Long = DEFAULT_MAX_DOWNLOAD_BYTES
    ) {
        var currentUrl = validateHttpsUrl(url)
        targetPartFile.parentFile?.mkdirs()

        try {
            var redirects = 0
            while (true) {
                val connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/zip, application/octet-stream")
                }

                try {
                    val code = connection.responseCode
                    if (code in 300..399) {
                        if (++redirects > MAX_REDIRECTS) {
                            throw PackArchiveException("Trop de redirections HTTPS")
                        }
                        val location = connection.getHeaderField("Location")
                            ?: throw PackArchiveException("Redirection sans en-tête Location")
                        val nextUri = currentUrl.toURI().resolve(location).toString()
                        currentUrl = validateHttpsUrl(nextUri)
                        continue
                    }
                    if (code !in 200..299) {
                        throw PackArchiveException("Erreur HTTP $code lors du téléchargement du pack")
                    }
                    val contentLength = connection.contentLengthLong
                    if (contentLength > maxDownloadBytes) {
                        throw PackArchiveException("Archive distante trop volumineuse ($contentLength octets)")
                    }
                    connection.inputStream.buffered().use { input ->
                        targetPartFile.outputStream().buffered().use { output ->
                            val buf = ByteArray(8192)
                            var total = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > maxDownloadBytes) {
                                    throw PackArchiveException("Flux HTTPS dépassant la limite ($maxDownloadBytes octets)")
                                }
                                output.write(buf, 0, n)
                            }
                        }
                    }
                    return
                } finally {
                    connection.disconnect()
                }
            }
        } catch (e: Exception) {
            targetPartFile.delete()
            if (e is PackArchiveException) throw e
            throw PackArchiveException("Échec téléchargement HTTPS: ${e.message}")
        }
    }

    suspend fun stageValidateAndSwapZipArchive(
        packId: String,
        archiveFile: File,
        expectedSizeBytes: Long?,
        expectedSha256: String,
        stagingRootDir: File,
        packsRootDir: File,
        knownMusicTrackIds: Set<String>? = null,
        limits: PackExtractionLimits = PackExtractionLimits(),
        onCommitToDatabase: suspend (List<Pair<FilmTemplate, String>>) -> Unit
    ): AppResult<Int> {
        val stagingDir = File(stagingRootDir, "${packId}_${UUID.randomUUID()}")
        return try {
            SafePackArchiveExtractor.verifyIntegrity(archiveFile, expectedSizeBytes, expectedSha256)
            SafePackArchiveExtractor.extract(archiveFile, stagingDir, limits)

            val jsonFiles = stagingDir.walkTopDown()
                .filter {
                    it.isFile &&
                        it.extension.equals("json", ignoreCase = true) &&
                        !it.name.equals("index.json", ignoreCase = true) &&
                        !it.name.equals("packs_catalog.json", ignoreCase = true)
                }
                .sortedBy { it.relativeTo(stagingDir).path }
                .toList()

            if (jsonFiles.isEmpty()) {
                return AppResult.Error("Archive du pack '$packId' sans fichier template JSON")
            }

            val finalPackDir = File(packsRootDir, packId)
            val parsedEntries = mutableListOf<Pair<FilmTemplate, String>>()
            val seenIds = mutableSetOf<String>()

            for (jsonFile in jsonFiles) {
                val rawJson = jsonFile.readText(Charsets.UTF_8)
                val hash = templateParser.computeSha256(rawJson)
                val parsed = templateParser.parseAndValidate(rawJson, knownMusicTrackIds)
                if (parsed is AppResult.Error) {
                    return parsed
                }
                val domainTemplate = (parsed as AppResult.Success).data
                if (!seenIds.add(domainTemplate.id)) {
                    return AppResult.Error("Template dupliqué '${domainTemplate.id}' dans le pack '$packId'")
                }

                val resolvedThumbUri = resolveAndValidatePackMediaUri(
                    uriOrRelPath = domainTemplate.thumbnailUri,
                    stagingDir = stagingDir,
                    finalPackDir = finalPackDir,
                    fieldName = "thumbnailUri",
                    templateId = domainTemplate.id
                ) ?: return AppResult.Error(
                    "Miniature '${domainTemplate.thumbnailUri}' introuvable ou vide dans le pack '$packId'"
                )

                val resolvedVideoUri = resolveAndValidatePackMediaUri(
                    uriOrRelPath = domainTemplate.previewVideoUri,
                    stagingDir = stagingDir,
                    finalPackDir = finalPackDir,
                    fieldName = "previewVideoUri",
                    templateId = domainTemplate.id
                ) ?: return AppResult.Error(
                    "Aperçu vidéo '${domainTemplate.previewVideoUri}' introuvable ou vide dans le pack '$packId'"
                )

                parsedEntries += domainTemplate.copy(
                    thumbnailUri = resolvedThumbUri.value,
                    previewVideoUri = resolvedVideoUri.value
                ) to hash
            }

            swapDirectoryAndCommit(
                packId = packId,
                stagingDir = stagingDir,
                finalPackDir = finalPackDir,
                packsRootDir = packsRootDir,
                commitAction = { onCommitToDatabase(parsedEntries) }
            )
            AppResult.Success(parsedEntries.size)
        } catch (e: Exception) {
            AppResult.Error("Installation du pack '$packId' annulée : ${e.message}", e)
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    internal suspend fun swapDirectoryAndCommit(
        packId: String,
        stagingDir: File,
        finalPackDir: File,
        packsRootDir: File,
        commitAction: suspend () -> Unit
    ) {
        packsRootDir.mkdirs()
        val backupDir = File(packsRootDir, ".backup_${packId}_${UUID.randomUUID()}")
        var movedOldToBackup = false
        var swappedNewIntoPlace = false
        try {
            if (finalPackDir.exists()) {
                moveDirectory(finalPackDir, backupDir)
                movedOldToBackup = true
            }
            moveDirectory(stagingDir, finalPackDir)
            swappedNewIntoPlace = true

            commitAction()
            backupDir.deleteRecursively()
        } catch (t: Throwable) {
            if (swappedNewIntoPlace) {
                finalPackDir.deleteRecursively()
            }
            if (movedOldToBackup && backupDir.exists()) {
                runCatching { moveDirectory(backupDir, finalPackDir) }
            }
            throw t
        } finally {
            if (backupDir.exists()) {
                backupDir.deleteRecursively()
            }
        }
    }

    private fun resolveAndValidatePackMediaUri(
        uriOrRelPath: String?,
        stagingDir: File,
        finalPackDir: File,
        fieldName: String,
        templateId: String
    ): ResolvedOptionalUri? {
        if (uriOrRelPath == null) return ResolvedOptionalUri(null)
        if (uriOrRelPath.startsWith("asset:///") || uriOrRelPath.startsWith("file://")) {
            return ResolvedOptionalUri(uriOrRelPath)
        }
        val safeRel = runCatching { SafePackArchiveExtractor.validateEntryName(uriOrRelPath) }
            .getOrNull() ?: return null
        val stagedFile = File(stagingDir, safeRel)
        val stagingCanon = stagingDir.canonicalPath
        val fileCanon = stagedFile.canonicalPath
        if (!fileCanon.startsWith(stagingCanon + File.separator)) return null
        if (!stagedFile.isFile || stagedFile.length() <= 0L) return null
        return ResolvedOptionalUri(File(finalPackDir, safeRel).toURI().toString())
    }

    private fun moveDirectory(source: File, target: File) {
        if (target.exists()) {
            target.deleteRecursively()
        }
        val moved = try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (_: Exception) {
            source.renameTo(target)
        }
        if (!moved) {
            if (!source.copyRecursively(target, overwrite = true)) {
                throw IOException("Impossible de déplacer ${source.absolutePath} vers ${target.absolutePath}")
            }
            source.deleteRecursively()
        }
    }

    @JvmInline
    private value class ResolvedOptionalUri(val value: String?)

    companion object {
        const val DEFAULT_MAX_DOWNLOAD_BYTES = 80L * 1024 * 1024
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_REDIRECTS = 3
    }
}
