package org.anubisblack.assistral.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher

/** Export de auditoría JSON vía SAF (ACTION_CREATE_DOCUMENT). */
object AuditExporter {

    const val REQUEST_CODE = 9091

    fun launchCreate(activity: android.app.Activity) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "anubis_audit_${System.currentTimeMillis()}.json")
        }
        activity.startActivityForResult(intent, REQUEST_CODE)
    }

    fun writeAudit(activity: android.app.Activity, uri: Uri, json: String): Boolean = try {
        activity.contentResolver.openOutputStream(uri, "w")?.use {
            it.write(json.toByteArray(Charsets.UTF_8))
        } != null
    } catch (_: Exception) { false }
}
