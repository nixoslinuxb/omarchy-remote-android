package org.omarchyremote

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.FileOutputStream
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

    private fun pendingRelativeDir(parts: List<String>): String {
        val folders = parts.dropLast(1)
        return Environment.DIRECTORY_DOWNLOADS + "/OmarchyRemote" +
            (if (folders.isEmpty()) "" else "/" + folders.joinToString("/")) + "/"
    }

    /**
     * The hidden in-progress Downloads entry for `relativePath`, created when
     * there is none. Returns (uri, bytes already written). A transfer that lost
     * the connection resumes into this same entry, so the phone never shows a
     * half-copied file and the retry continues where it stopped.
     */
    fun pendingTarget(context: Context, relativePath: String): Pair<Uri, Long> {
        val parts = safeParts(relativePath)
        val fileName = parts.last()
        val relativeDir = pendingRelativeDir(parts)
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        runCatching {
            resolver.query(
                collection,
                projection,
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=1",
                arrayOf(fileName, relativeDir),
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                    val size = runCatching {
                        resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
                    }.getOrDefault(-1L)
                    if (size >= 0) return uri to size
                }
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE,
                android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
                    ?: "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("Cannot create file")
        return uri to 0L
    }

    /**
     * Writes the streamed body at `start` (where the server's reply begins:
     * the requested offset for 206, or 0 when the whole file came again) and
     * returns the number of bytes the file holds afterwards.
     */
    fun writeAtOffset(
        context: Context,
        uri: Uri,
        start: Long,
        existing: Long,
        input: InputStream,
    ): Long {
        val resolver = context.contentResolver
        val pfd = resolver.openFileDescriptor(uri, "rw") ?: error("Cannot open file")
        FileOutputStream(pfd.fileDescriptor).use { output ->
            val channel = output.channel
            val base = if (start > 0 && existing >= start) start else 0L
            channel.truncate(base)
            channel.position(base)
            var written = base
            val buffer = ByteArray(65536)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                written += read
            }
            output.flush()
            channel.truncate(written)
            return written
        }
    }

    /** Makes a fully written pending file visible in Downloads. */
    fun finishPending(context: Context, uri: Uri) {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        context.contentResolver.update(uri, values, null, null)
    }

    /** Deletes a pending entry that can no longer be resumed. */
    fun discardPending(context: Context, uri: Uri) {
        runCatching { context.contentResolver.delete(uri, null, null) }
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
