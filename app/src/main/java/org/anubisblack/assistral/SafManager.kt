package org.anubisblack.assistral

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * SAF — ojos y manos sobre el almacenamiento sin permisos invasivos.
 * URIs de contenido persistentes; cualquier tipo de archivo.
 */
object SafManager {

    fun openDocumentIntent(): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                     Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    fun createDocumentIntent(mime: String, name: String): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, name)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                     Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }

    fun persistPermission(ctx: Context, uri: Uri, write: Boolean = false) {
        val flags = if (write)
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        else Intent.FLAG_GRANT_READ_URI_PERMISSION
        try {
            ctx.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) { }
    }

    fun readText(ctx: Context, uri: Uri, maxBytes: Int = 2 * 1024 * 1024): String? = try {
        ctx.contentResolver.openInputStream(uri)?.use { ins ->
            val buf = ByteArray(maxBytes)
            val n = ins.read(buf)
            if (n > 0) String(buf, 0, n) else ""
        }
    } catch (_: Exception) { null }

    fun writeText(ctx: Context, uri: Uri, text: String): Boolean = try {
        ctx.contentResolver.openOutputStream(uri, "w")?.use { os ->
            os.write(text.toByteArray(Charsets.UTF_8))
        } != null
    } catch (_: Exception) { false }

    fun fileName(ctx: Context, uri: Uri): String? {
        val c = ctx.contentResolver.query(uri, null, null, null, null) ?: return null
        c.use {
            val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && it.moveToFirst()) return it.getString(idx)
        }
        return null
    }
}
