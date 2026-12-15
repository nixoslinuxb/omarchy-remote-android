package org.omarchyremote

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.InputStream

/**
 * Writes received files into Downloads/OmarchyRemote, keeping any folder path
 * the sender used. Shared by the relayed outbox and the direct P2P listener so
 * both save to the same place.
 */
object DownloadsSaver {

    fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** Safe relative path segments; refuses empty or parent-climbing paths. */
    fun safeParts(relative: String): List<String> {
        val raw = relative.replace('\\', '/').split('/').map { it.trim() }
        val parts = raw.filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.size > 32) error("Bad file path")
        for (part in parts) {
            if (part == "." || part == ".." || part.startsWith(".") || part.length > 120) {
                error("Bad file path")
            }
        }
        return parts
    }

    /**
     * Saves one streamed file. Returns the relative path it was saved under.
     * Folder parts become MediaStore subfolders below OmarchyRemote.
     */
    fun save(
        context: Context,
        relativePath: String,
        input: InputStream,
        mime: String? = null,
    ): String {
        val parts = safeParts(relativePath)
        val fileName = parts.last()
        val folders = parts.dropLast(1)
        val relativeDir = Environment.DIRECTORY_DOWNLOADS + "/OmarchyRemote" +
            (if (folders.isEmpty()) "" else "/" + folders.joinToString("/"))
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime?.takeIf { it.isNotBlank() } ?: mimeFor(fileName))
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Cannot create file")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                input.copyTo(output, 65536)
            } ?: error("Cannot open output")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
        }
        return parts.joinToString("/")
    }
}
