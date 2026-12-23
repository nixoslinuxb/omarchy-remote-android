package org.omarchyremote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * View of the phone's shared storage for the paired computer.
 *
 * The desktop browses folders over the direct TLS listener, copies files and
 * whole folders to itself, and can also copy files and folders from the
 * computer into the folder it is looking at. Access needs Android's "all files
 * access" grant, which the user turns on from the app; without it every
 * request is refused with a permission error and the app asks the user to
 * open it.
 */
object PhoneFiles {
    private const val MAX_ENTRIES = 2000
    private const val MAX_DEPTH = 32

    fun hasAccess(): Boolean =
        runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)

    private fun root(): File = Environment.getExternalStorageDirectory()

    /**
     * Resolves a relative path below the shared storage root, or null when it
     * climbs out (.., absolute paths, symlinks pointing outside) or is too deep.
     */
    fun resolve(relative: String): File? {
        val base = runCatching { root().canonicalFile }.getOrNull() ?: return null
        val cleaned = relative.replace('\\', '/').trim('/')
        val parts = cleaned.split('/').filter { it.isNotEmpty() }
        if (parts.size > MAX_DEPTH) return null
        if (parts.any { it == "." || it == ".." || it.contains('\u0000') }) return null
        val target = runCatching {
            File(base, parts.joinToString(File.separator)).canonicalFile
        }.getOrNull() ?: return null
        if (target != base && !target.path.startsWith(base.path + File.separator)) return null
        return target
    }

    fun normalize(relative: String): String =
        relative.replace('\\', '/').trim('/').split('/')
            .filter { it.isNotEmpty() && it != "." }
            .joinToString("/")

    /** Lists one directory: folders first, then files, hidden names skipped. */
    fun list(relative: String): JSONObject {
        val clean = normalize(relative)
        val dir = resolve(clean) ?: return JSONObject().put("error", "bad path")
        if (!dir.exists()) return JSONObject().put("error", "not found")
        if (!dir.isDirectory) return JSONObject().put("error", "not a directory")
        val children = dir.listFiles() ?: return JSONObject().put("error", "cannot read directory")
        val sorted = children
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
        val out = JSONArray()
        var truncated = false
        for (child in sorted) {
            if (out.length() >= MAX_ENTRIES) {
                truncated = true
                break
            }
            val isDir = child.isDirectory
            out.put(
                JSONObject()
                    .put("name", child.name)
                    .put("dir", isDir)
                    .put("size", if (isDir) 0L else child.length())
                    .put("mtime", child.lastModified() / 1000L)
            )
        }
        return JSONObject()
            .put("path", clean)
            .put("entries", out)
            .put("truncated", truncated)
    }

    // -- writing (files and folders copied from the computer) ----------------

    /**
     * Resolves a path that is about to be created or modified: same rules as
     * [resolve], plus refusing the root itself and the folders Android keeps
     * closed to file managers.
     */
    fun resolveMutable(relative: String): JSONObject? {
        val clean = normalize(relative)
        if (clean.isEmpty()) return JSONObject().put("error", "bad path")
        if (clean == "Android/data" || clean.startsWith("Android/data/") ||
            clean == "Android/obb" || clean.startsWith("Android/obb/")) {
            return JSONObject().put("error", "denied")
        }
        val target = resolve(clean) ?: return JSONObject().put("error", "bad path")
        if (runCatching { Files.isSymbolicLink(target.toPath()) }.getOrDefault(false)) {
            return JSONObject().put("error", "bad path")
        }
        return null
    }

    /** Creates one empty file or one folder (parents must exist). */
    fun create(relative: String, dir: Boolean): JSONObject {
        resolveMutable(relative)?.let { return it }
        val target = resolve(relative)!!
        if (target.exists()) return JSONObject().put("error", "exists")
        val parent = target.parentFile
        if (parent == null || !parent.isDirectory) return JSONObject().put("error", "not found")
        return try {
            if (dir) {
                if (!target.mkdir()) return JSONObject().put("error", "cannot create folder")
            } else {
                if (!target.createNewFile()) return JSONObject().put("error", "cannot create file")
            }
            JSONObject().put("ok", true).put("path", normalize(relative))
        } catch (error: Throwable) {
            JSONObject().put("error", "cannot write: ${error.message ?: "denied"}")
        }
    }

    /** Creates any missing parent folders for a relative file path. */
    fun ensureParent(relative: String): JSONObject? {
        val clean = normalize(relative)
        val parentRel = clean.substringBeforeLast('/', "")
        if (parentRel.isEmpty()) return null
        resolveMutable(parentRel)?.let { return it }
        val parent = resolve(parentRel) ?: return JSONObject().put("error", "bad path")
        if (parent.isDirectory) return null
        if (parent.exists()) return JSONObject().put("error", "not a directory")
        return if (parent.mkdirs()) null else JSONObject().put("error", "cannot create folder")
    }

    /** Writes bytes at an offset, optionally truncating first (FUSE writes). */
    fun writeAt(relative: String, offset: Long, data: ByteArray, length: Int, truncate: Boolean): JSONObject {
        if (offset < 0 || length < 0 || length > data.size) return JSONObject().put("error", "bad range")
        resolveMutable(relative)?.let { return it }
        ensureParent(relative)?.let { return it }
        val target = resolve(relative)!!
        if (target.isDirectory) return JSONObject().put("error", "is a directory")
        return try {
            RandomAccessFile(target, "rw").use { file ->
                if (truncate) file.setLength(0)
                file.seek(offset)
                file.write(data, 0, length)
            }
            JSONObject().put("ok", true).put("size", target.length())
        } catch (error: Throwable) {
            JSONObject().put("error", "cannot write: ${error.message ?: "denied"}")
        }
    }

    /**
     * Streams `length` bytes into a new or replaced file. Written to a hidden
     * temporary sibling first and moved over the target in one step, so the
     * phone never shows a half-copied file and an interrupted copy leaves the
     * existing file untouched.
     */
    fun putStream(relative: String, input: InputStream, length: Long): JSONObject {
        if (length < 0) return JSONObject().put("error", "bad length")
        resolveMutable(relative)?.let { return it }
        ensureParent(relative)?.let { return it }
        val target = resolve(relative)!!
        if (target.isDirectory) return JSONObject().put("error", "is a directory")
        val parent = target.parentFile ?: return JSONObject().put("error", "bad path")
        val temp = File(parent, ".omarchy-upload-" + java.util.UUID.randomUUID().toString() + ".part")
        try {
            var left = length
            temp.outputStream().use { output ->
                val buffer = ByteArray(65536)
                while (left > 0) {
                    val want = minOf(buffer.size.toLong(), left).toInt()
                    val read = input.read(buffer, 0, want)
                    if (read <= 0) throw IllegalStateException("upload ended early")
                    output.write(buffer, 0, read)
                    left -= read
                }
                output.flush()
            }
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE)
            } catch (error: Throwable) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return JSONObject().put("ok", true).put("size", target.length())
        } catch (error: Throwable) {
            runCatching { temp.delete() }
            return JSONObject().put("error", "cannot write: ${error.message ?: "denied"}")
        }
    }

    /** Truncates or extends an existing file to `size` bytes. */
    fun truncate(relative: String, size: Long): JSONObject {
        if (size < 0) return JSONObject().put("error", "bad size")
        resolveMutable(relative)?.let { return it }
        val target = resolve(relative)!!
        if (!target.isFile) return JSONObject().put("error", "not found")
        return try {
            RandomAccessFile(target, "rw").use { it.setLength(size) }
            JSONObject().put("ok", true).put("size", target.length())
        } catch (error: Throwable) {
            JSONObject().put("error", "cannot write: ${error.message ?: "denied"}")
        }
    }

    /** Renames a file or folder inside storage (same filesystem). */
    fun rename(from: String, to: String): JSONObject {
        resolveMutable(from)?.let { return it }
        resolveMutable(to)?.let { return it }
        val source = resolve(from)!!
        val target = resolve(to)!!
        if (!source.exists()) return JSONObject().put("error", "not found")
        val parent = target.parentFile
        if (parent == null || !parent.isDirectory) return JSONObject().put("error", "not found")
        return try {
            if (!source.renameTo(target)) return JSONObject().put("error", "cannot rename")
            JSONObject().put("ok", true)
        } catch (error: Throwable) {
            JSONObject().put("error", "cannot rename")
        }
    }

    /** Deletes one file (or one empty folder). The root is never deletable. */
    fun delete(relative: String, dir: Boolean): JSONObject {
        resolveMutable(relative)?.let { return it }
        val target = resolve(relative)!!
        if (!target.exists()) return JSONObject().put("error", "not found")
        if (dir) {
            if (!target.isDirectory) return JSONObject().put("error", "not a directory")
            val children = target.listFiles()
            if (children != null && children.isNotEmpty()) return JSONObject().put("error", "not empty")
            if (!target.delete()) return JSONObject().put("error", "cannot delete")
        } else {
            if (!target.isFile) return JSONObject().put("error", "not a file")
            if (!target.delete()) return JSONObject().put("error", "cannot delete")
        }
        return JSONObject().put("ok", true)
    }

    /** Opens the system screen where the user grants all-files access. */
    fun openSettings(context: Context) {
        val app = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(app) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
