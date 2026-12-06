package com.shortfilm.engine.renderer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream

interface GalleryStorageGateway<Ref> {
    fun insertPending(displayName: String): Ref?
    fun openOutputStream(ref: Ref): OutputStream?
    fun markPublished(ref: Ref): Boolean
    fun delete(ref: Ref)
}

object GalleryMediaExporter {

    fun sanitizeDisplayTitle(displayTitle: String): String =
        displayTitle.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim()
            .replace(' ', '_')
            .ifBlank { "ShortFilm" }

    fun <Ref> exportMp4UsingGateway(
        sourceFile: File,
        displayTitle: String,
        gateway: GalleryStorageGateway<Ref>
    ): Ref {
        val expectedLength = sourceFile.length()
        if (!sourceFile.exists() || !sourceFile.isFile || expectedLength <= 0L) {
            throw IOException("Fichier source absent ou vide (${sourceFile.absolutePath})")
        }
        val fileName = "${sanitizeDisplayTitle(displayTitle)}_${System.currentTimeMillis()}.mp4"
        val itemRef = gateway.insertPending(fileName)
            ?: throw IOException("Impossible de créer l'entrée MediaStore pour $fileName")

        try {
            val outStream = gateway.openOutputStream(itemRef)
                ?: throw IOException("Flux de sortie MediaStore nul pour $fileName")
            val copiedBytes = outStream.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val copied = input.copyTo(out)
                    out.flush()
                    copied
                }
            }
            if (copiedBytes != expectedLength) {
                throw IOException(
                    "Copie Galerie incomplète ($copiedBytes/$expectedLength octets) pour $fileName"
                )
            }
            if (!gateway.markPublished(itemRef)) {
                throw IOException("Impossible de finaliser IS_PENDING=0 pour $fileName")
            }
            return itemRef
        } catch (e: Exception) {
            runCatching { gateway.delete(itemRef) }
            throw e
        }
    }

    fun exportMp4ToGalleryStrict(
        context: Context,
        sourceFile: File,
        displayTitle: String
    ): Uri {
        val resolver = context.contentResolver
        val gateway = object : GalleryStorageGateway<Uri> {
            override fun insertPending(displayName: String): Uri? {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/ShortFilmMaker"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                return resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            }

            override fun openOutputStream(ref: Uri): OutputStream? = resolver.openOutputStream(ref)

            override fun markPublished(ref: Uri): Boolean {
                val completeValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                return resolver.update(ref, completeValues, null, null) > 0
            }

            override fun delete(ref: Uri) {
                resolver.delete(ref, null, null)
            }
        }
        return exportMp4UsingGateway(
            sourceFile = sourceFile,
            displayTitle = displayTitle,
            gateway = gateway
        )
    }

    fun exportMp4ToGallery(
        context: Context,
        sourceFile: File,
        displayTitle: String
    ): Uri? = runCatching {
        exportMp4ToGalleryStrict(
            context = context,
            sourceFile = sourceFile,
            displayTitle = displayTitle
        )
    }.getOrNull()
}
