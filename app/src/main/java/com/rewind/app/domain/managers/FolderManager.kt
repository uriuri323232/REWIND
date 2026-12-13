package com.rewind.app.domain.managers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * כל הגישה לקבצים של המשתמש עוברת כאן, דרך Storage Access Framework בלבד.
 * האפליקציה רואה רק תיקיות שהמשתמש בחר ואישר.
 */
class FolderManager(private val context: Context) {
    private val resolver get() = context.contentResolver

    data class DocEntry(
        val documentId: String,
        val name: String,
        val mimeType: String?,
        val size: Long,
        val lastModified: Long,
        val relativePath: String
    )

    enum class PersistResult { READ_WRITE, READ_ONLY, FAILED }

    fun persist(uri: Uri): PersistResult = try {
        resolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        PersistResult.READ_WRITE
    } catch (e: Exception) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            PersistResult.READ_ONLY
        } catch (e2: Exception) { PersistResult.FAILED }
    }

    fun hasPermission(uri: String): Boolean =
        resolver.persistedUriPermissions.any { it.uri.toString() == uri && it.isReadPermission }

    fun canWrite(uri: String): Boolean =
        resolver.persistedUriPermissions.any { it.uri.toString() == uri && it.isWritePermission }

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

    private fun rootId(treeUri: String): String = DocumentsContract.getTreeDocumentId(Uri.parse(treeUri))

    fun documentUri(treeUri: String, docId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), docId)

    /** רשימת כל הקבצים בעץ התיקייה, בשאילתות ישירות (מהיר בהרבה מ-DocumentFile.listFiles). */
    suspend fun enumerate(treeUri: String, onDirectory: suspend (Int) -> Unit): List<DocEntry> {
        val tree = Uri.parse(treeUri)
        val out = ArrayList<DocEntry>()
        val queue = ArrayDeque<Pair<String, String>>()
        queue.addLast(rootId(treeUri) to "")
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED
        )
        while (queue.isNotEmpty()) {
            onDirectory(out.size)
            val (docId, dir) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val cursor = resolver.query(childrenUri, projection, null, null, null)
                ?: throw IOException("לא ניתן לקרוא את תוכן התיקייה ${if (dir.isEmpty()) "הראשית" else dir}")
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    val rel = if (dir.isEmpty()) name else "$dir/$name"
                    if (mime == Document.MIME_TYPE_DIR) {
                        queue.addLast(id to rel)
                    } else {
                        val size = if (c.isNull(3)) 0L else c.getLong(3)
                        val modified = if (c.isNull(4)) 0L else c.getLong(4)
                        out += DocEntry(id, name, mime, size, modified, rel)
                    }
                }
            }
        }
        return out
    }

    fun openInput(treeUri: String, docId: String): InputStream =
        resolver.openInputStream(documentUri(treeUri, docId)) ?: throw IOException("לא ניתן לפתוח את הקובץ לקריאה")

    fun openInput(uri: Uri): InputStream =
        resolver.openInputStream(uri) ?: throw IOException("לא ניתן לפתוח את הקובץ לקריאה")

    /** "wt" = כתיבה עם קיצוץ התוכן הקודם. */
    fun openOutput(uri: Uri): OutputStream =
        resolver.openOutputStream(uri, "wt") ?: throw IOException("לא ניתן לפתוח את היעד לכתיבה")

    fun exists(treeUri: String, docId: String): Boolean = try {
        resolver.query(documentUri(treeUri, docId), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
    } catch (e: Exception) { false }

    private fun findChild(treeUri: String, parentDocId: String, name: String): Pair<String, String?>? {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(Uri.parse(treeUri), parentDocId)
        val cursor = resolver.query(
            uri, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null
        ) ?: return null
        var found: Pair<String, String?>? = null
        try {
            while (found == null && cursor.moveToNext()) {
                val id = cursor.getString(0)
                if (id != null && cursor.getString(1) == name) found = id to cursor.getString(2)
            }
        } finally {
            cursor.close()
        }
        return found
    }

    /** מוצא (או יוצר) תת-תיקייה לפי נתיב יחסי, ומחזיר את מזהה המסמך שלה. */
    fun findOrCreateDir(treeUri: String, relativeDir: String): String {
        var current = rootId(treeUri)
        if (relativeDir.isBlank()) return current
        for (segment in relativeDir.split('/').filter { it.isNotBlank() }) {
            val existing = findChild(treeUri, current, segment)
            current = if (existing != null && existing.second == Document.MIME_TYPE_DIR) {
                existing.first
            } else {
                val created = DocumentsContract.createDocument(
                    resolver, documentUri(treeUri, current), Document.MIME_TYPE_DIR, segment
                ) ?: throw IOException("לא ניתן ליצור את התיקייה $segment")
                DocumentsContract.getDocumentId(created)
            }
        }
        return current
    }

    /**
     * יוצר קובץ חדש. אם כבר קיים קובץ באותו שם, מערכת Android נותנת שם חלופי (למשל "name (1).txt"),
     * כך שקובץ קיים לעולם לא נדרס כאן.
     */
    fun createFile(treeUri: String, parentDocId: String, mime: String?, name: String): Uri =
        DocumentsContract.createDocument(
            resolver, documentUri(treeUri, parentDocId), mime ?: "application/octet-stream", name
        ) ?: throw IOException("לא ניתן ליצור את הקובץ $name")

    fun delete(uri: Uri) {
        try { DocumentsContract.deleteDocument(resolver, uri) } catch (_: Exception) { }
    }

    fun displayNameOf(uri: Uri): String? = try {
        resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) { null }

    /** מקום פנוי ביעד. ידוע רק לאחסון הפנימי הראשי; אחרת -1 (לא ידוע). */
    fun freeSpace(treeUri: String): Long = try {
        if (rootId(treeUri).startsWith("primary:")) StatFs(Environment.getExternalStorageDirectory().path).availableBytes else -1L
    } catch (e: Exception) { -1L }
}
