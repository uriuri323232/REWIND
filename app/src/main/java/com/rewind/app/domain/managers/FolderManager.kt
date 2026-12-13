package com.rewind.app.domain.managers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

/** כל הגישה להרשאות SAF במקום אחד. */
class FolderManager(private val context: Context) {
    private val resolver get() = context.contentResolver

    fun persist(uri: Uri): Boolean = try {
        resolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        true
    } catch (e: Exception) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); true
        } catch (e2: Exception) { false }
    }

    fun hasPermission(uri: String): Boolean =
        resolver.persistedUriPermissions.any { it.uri.toString() == uri && it.isReadPermission }

    fun release(uri: String) {
        try {
            resolver.releasePersistableUriPermission(
                Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) { }
    }

    fun displayName(uri: Uri): String =
        DocumentFile.fromTreeUri(context, uri)?.name ?: uri.lastPathSegment ?: "תיקייה"

    fun location(uri: String): String = try {
        val id = DocumentsContract.getTreeDocumentId(Uri.parse(uri))
        if (id.startsWith("primary:")) "אחסון פנימי/" + id.removePrefix("primary:") else id.replace(":", "/")
    } catch (e: Exception) { uri }
}
