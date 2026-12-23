package org.omarchyremote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Read-only view of the phone's shared storage for the paired computer.
 *
 * The desktop browses folders over the direct TLS listener and copies files
 * and whole folders to itself. Access needs Android's "all files access"
 * grant, which the user turns on from the app; without it every listing is
 * refused with a permission error and the app asks the user to open it.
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
