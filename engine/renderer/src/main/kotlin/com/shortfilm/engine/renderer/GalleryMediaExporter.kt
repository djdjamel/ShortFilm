package com.shortfilm.engine.renderer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream

object GalleryMediaExporter {

    fun exportMp4ToGallery(
        context: Context,
        sourceFile: File,
        displayTitle: String
    ): Uri? {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return null
        val sanitized = displayTitle.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim()
            .replace(' ', '_')
            .ifBlank { "ShortFilm" }
        val fileName = "${sanitized}_${System.currentTimeMillis()}.mp4"

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_MOVIES}/ShortFilmMaker"
            )
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null

        return try {
            resolver.openOutputStream(itemUri)?.use { outStream ->
                FileInputStream(sourceFile).use { inStream ->
                    inStream.copyTo(outStream)
                }
            }
            val completeValues = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(itemUri, completeValues, null, null)
            itemUri
        } catch (e: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            null
        }
    }
}
