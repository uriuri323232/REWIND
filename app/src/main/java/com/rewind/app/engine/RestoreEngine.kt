package com.rewind.app.engine

import android.net.Uri
import androidx.room.withTransaction
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.entities.*
import com.rewind.app.data.repository.TimelineRepository
import com.rewind.app.domain.managers.FolderManager
import com.rewind.app.domain.models.*
import com.rewind.app.utils.formatSize
import com.rewind.app.utils.friendlyError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * שחזור בטוח.
 * לפני כל שחזור: העותק השמור קיים, ה-SHA-256 שלו מחושב מחדש ומושווה לערך המקורי.
 * אחרי הכתיבה: הקובץ ביעד נקרא שוב ומושווה. רק אז הפעולה נחשבת מוצלחת.
 * ברירת המחדל היא קובץ חדש ליד המקור. דריסה של הקובץ הקיים נעשית רק באישור מפורש,
 * ולפניה נשמר עותק בטיחות של המצב הנוכחי.
 */
class RestoreEngine(
    private val db: RewindDatabase,
    private val fm: FolderManager,
    private val archive: ArchiveStore,
    private val versions: VersionManager,
    private val timeline: TimelineRepository,
    private val archiveLock: Mutex
) {
    sealed interface Mode {
        data object Copy : Mode
        data object Overwrite : Mode
        data class SaveAs(val uri: Uri) : Mode
    }

    data class Outcome(val ok: Boolean, val message: String)

    private val _operation = MutableStateFlow<OperationProgress?>(null)
    val operation: StateFlow<OperationProgress?> = _operation.asStateFlow()

    private class RestoreFailure(msg: String) : Exception(msg)

    // ---------- שחזור גרסה אחת ----------

    suspend fun restoreVersion(versionId: Long, mode: Mode): Outcome = withContext(Dispatchers.IO) {
        val v = db.versionDao().getById(versionId) ?: return@withContext Outcome(false, "הגרסה לא נמצאה")
        val modeName = when (mode) { Mode.Copy -> "COPY"; Mode.Overwrite -> "OVERWRITE"; is Mode.SaveAs -> "SAVE_AS" }
        _operation.value = OperationProgress("משחזר את ${v.fileName}", 0, 1)
        try {
            verifyBlob(v)?.let { throw RestoreFailure(it) }
            val target = when (mode) {
                Mode.Copy -> restoreAsCopy(v)
                Mode.Overwrite -> archiveLock.withLock { restoreOverwrite(v) }
                is Mode.SaveAs -> {
                    try { writeVerified(mode.uri, v) } catch (e: Exception) { fm.delete(mode.uri); throw e }
                    fm.displayNameOf(mode.uri) ?: "קובץ שנבחר"
                }
            }
            record(v, modeName, target, null)
            Outcome(true, "השחזור הושלם ונבדק (SHA-256 תואם): $target")
        } catch (e: Exception) {
            val msg = if (e is RestoreFailure) e.message ?: "שגיאה" else friendlyError(e)
            record(v, modeName, "-", msg)
            Outcome(false, "השחזור נכשל: $msg")
        } finally {
            _operation.value = null
        }
    }

    private suspend fun restoreAsCopy(v: FileVersion): String {
        val file = db.fileDao().getById(v.fileId)
        val folder = writableFolder(file?.folderId ?: v.folderId)
        val relPath = file?.relativePath ?: v.relativePath
        val relDir = relPath.substringBeforeLast('/', "")
        checkSpace(folder, v.size)
        val dirId = fm.findOrCreateDir(folder.uri, relDir)
        val uri = fm.createFile(folder.uri, dirId, v.mimeType, restoredName(v.fileName))
        try { writeVerified(uri, v) } catch (e: Exception) { fm.delete(uri); throw e }
        val name = fm.displayNameOf(uri) ?: restoredName(v.fileName)
        return listOf(folder.name, relDir, name).filter { it.isNotBlank() }.joinToString("/")
    }

    private suspend fun restoreOverwrite(v: FileVersion): String {
        val file = db.fileDao().getById(v.fileId) ?: throw RestoreFailure("הקובץ המקורי אינו במעקב עוד. השתמש ב\"שמור בשם\".")
        if (file.status != FileStatus.ACTIVE) throw RestoreFailure("הקובץ המקורי נמחק. השתמש בשחזור לקובץ חדש.")
        val folder = writableFolder(file.folderId)
        if (!fm.exists(folder.uri, file.documentId)) throw RestoreFailure("הקובץ המקורי לא נמצא במיקומו. הרץ סריקה או שחזר לקובץ חדש.")
        val docUri = fm.documentUri(folder.uri, file.documentId)

        // עותק בטיחות של המצב הנוכחי, לפני כל שינוי בקובץ.
        if (archive.freeSpace() < file.size + ScanEngine.DISK_RESERVE / 4) {
            throw RestoreFailure("אין מספיק מקום פנוי כדי לשמור עותק בטיחות של המצב הנוכחי, ולכן הקובץ לא נדרס.")
        }
        val staged = fm.openInput(docUri).use { archive.stage(it) }
        if (staged.sha256 == v.sha256) {
            archive.discard(staged)
            return "${folder.name}/${file.relativePath} (כבר היה זהה לגרסה)"
        }
        try {
            versions.updateFile(
                file.copy(sha256 = staged.sha256, size = staged.size), staged, note = "עותק בטיחות לפני שחזור"
            )
        } catch (e: Exception) {
            archive.discard(staged)
            throw RestoreFailure("לא ניתן היה לשמור עותק בטיחות של המצב הנוכחי, ולכן הקובץ לא נדרס. (${friendlyError(e)})")
        }
        checkSpace(folder, v.size)
        try {
            writeVerified(docUri, v)
        } catch (e: Exception) {
            throw RestoreFailure(
                "הכתיבה לקובץ נכשלה (${friendlyError(e)}). המצב הקודם של הקובץ נשמר כגרסה בארכיון וניתן לשחזר אותו."
            )
        }
        db.fileDao().getById(file.id)?.let { db.fileDao().update(it.copy(sha256 = v.sha256, size = v.size)) }
        return "${folder.name}/${file.relativePath} (נדרס)"
    }

    // ---------- שחזור מרובה ----------

    /** שחזור קבצים שנמחקו למיקומם המקורי. אם כבר קיים שם קובץ באותו שם, Android נותן שם חלופי. */
    suspend fun restoreDeleted(fileIds: List<Long>): Outcome = withContext(Dispatchers.IO) {
        var ok = 0
        val failures = ArrayList<String>()
        try {
            for ((i, id) in fileIds.withIndex()) {
                currentCoroutineContext().ensureActive()
                val v = db.versionDao().latestForFile(id)
                val name = v?.fileName ?: "קובץ"
                _operation.value = OperationProgress("משחזר קבצים שנמחקו", i, fileIds.size, name)
                if (v == null) { failures += "$name: אין עותק שמור"; continue }
                try {
                    verifyBlob(v)?.let { throw RestoreFailure(it) }
                    val file = db.fileDao().getById(id)
                    val folder = writableFolder(file?.folderId ?: v.folderId)
                    val relDir = (file?.relativePath ?: v.relativePath).substringBeforeLast('/', "")
                    checkSpace(folder, v.size)
                    val dirId = fm.findOrCreateDir(folder.uri, relDir)
                    val uri = fm.createFile(folder.uri, dirId, v.mimeType, v.fileName)
                    try { writeVerified(uri, v) } catch (e: Exception) { fm.delete(uri); throw e }
                    record(v, "RESTORE_DELETED", "${folder.name}/${relDir}", null)
                    ok++
                } catch (e: Exception) {
                    val msg = if (e is RestoreFailure) e.message ?: "" else friendlyError(e)
                    record(v, "RESTORE_DELETED", "-", msg)
                    failures += "$name: $msg"
                }
            }
        } finally {
            _operation.value = null
        }
        summarize(ok, failures)
    }

    /**
     * שחזור נקודת שחזור: כל הקבצים נכתבים לתיקייה חדשה בשם "REWIND שחזור <תאריך>" בתוך התיקייה
     * שבמעקב, עם מבנה התיקיות המקורי. שום קובץ קיים לא נדרס.
     */
    suspend fun restorePoint(pointId: Long): Outcome = withContext(Dispatchers.IO) {
        val pDao = db.restorePointDao()
        val point = pDao.getById(pointId) ?: return@withContext Outcome(false, "נקודת השחזור לא נמצאה")
        val items = pDao.getItems(pointId)
        val versionsById = items.map { it.versionId }.chunked(500).flatMap { db.versionDao().getByIds(it) }.associateBy { it.id }
        val stamp = SimpleDateFormat("dd-MM-yyyy HH-mm", Locale.US).format(Date())
        val rootName = "REWIND שחזור $stamp"
        var ok = 0
        val failures = ArrayList<String>()
        try {
            for ((i, item) in items.withIndex()) {
                currentCoroutineContext().ensureActive()
                val v = versionsById[item.versionId] ?: continue
                _operation.value = OperationProgress("משחזר את \"${point.name}\"", i, items.size, v.fileName)
                try {
                    verifyBlob(v)?.let { throw RestoreFailure(it) }
                    val folder = writableFolder(item.folderId)
                    val relDir = item.relativePath.substringBeforeLast('/', "")
                    val targetDir = if (relDir.isBlank()) rootName else "$rootName/$relDir"
                    checkSpace(folder, v.size)
                    val dirId = fm.findOrCreateDir(folder.uri, targetDir)
                    val uri = fm.createFile(folder.uri, dirId, v.mimeType, item.relativePath.substringAfterLast('/'))
                    try { writeVerified(uri, v) } catch (e: Exception) { fm.delete(uri); throw e }
                    ok++
                } catch (e: Exception) {
                    failures += "${v.fileName}: " + if (e is RestoreFailure) e.message else friendlyError(e)
                }
            }
        } finally {
            _operation.value = null
        }
        val outcome = summarize(ok, failures, "לתיקייה \"$rootName\"")
        timeline.log(
            if (failures.isEmpty()) EventType.RESTORE_COMPLETED else EventType.RESTORE_FAILED,
            "שחזור נקודת השחזור \"${point.name}\": ${outcome.message}",
            fileName = point.name
        )
        outcome
    }

    private fun summarize(ok: Int, failures: List<String>, where: String = ""): Outcome {
        val head = "שוחזרו $ok קבצים ונבדקו ב-SHA-256 $where".trim()
        return if (failures.isEmpty()) Outcome(true, head)
        else Outcome(false, "$head. ${failures.size} נכשלו: " + failures.take(5).joinToString("; ") +
            if (failures.size > 5) " ועוד ${failures.size - 5}" else "")
    }

    // ---------- כלים משותפים ----------

    /** null = תקין. אחרת הודעת שגיאה. גם מעדכן את סטטוס התקינות של הגרסה. */
    suspend fun verifyBlob(v: FileVersion): String? {
        val f = archive.fileFor(v.archivePath)
        val now = System.currentTimeMillis()
        if (!f.exists()) {
            db.versionDao().setIntegrityByHash(v.sha256, Integrity.MISSING, now)
            return "העותק השמור של הגרסה חסר בארכיון, ולכן אי אפשר לשחזר ממנו."
        }
        val h = HashEngine.sha256(f)
        if (h != v.sha256) {
            db.versionDao().setIntegrityByHash(v.sha256, Integrity.CORRUPT, now)
            return "העותק השמור פגום (SHA-256 אינו תואם). הוא לא ישוחזר, כדי לא להחליף קובץ תקין בקובץ פגום."
        }
        db.versionDao().setIntegrityByHash(v.sha256, Integrity.OK, now)
        return null
    }

    private suspend fun writeVerified(target: Uri, v: FileVersion) {
        fm.openOutput(target).use { out ->
            archive.fileFor(v.archivePath).inputStream().use { input ->
                val buf = ByteArray(HashEngine.BUFFER)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    currentCoroutineContext().ensureActive()
                }
            }
            out.flush()
            (out as? FileOutputStream)?.fd?.sync()
        }
        val back = fm.openInput(target).use { HashEngine.sha256(it) }
        if (back != v.sha256) throw IOException("הקובץ ששוחזר אינו תואם לגרסה השמורה (בדיקת SHA-256 אחרי הכתיבה נכשלה)")
    }

    private suspend fun writableFolder(folderId: Long): MonitoredFolder {
        val folder = db.folderDao().getById(folderId)
            ?: throw RestoreFailure("התיקייה המקורית אינה במעקב עוד. השתמש ב\"שמור בשם\" כדי לבחור יעד.")
        if (folder.permissionStatus == FolderStatus.REMOVED || !fm.hasPermission(folder.uri)) {
            throw RestoreFailure("אין הרשאת גישה לתיקייה \"${folder.name}\". בחר אותה מחדש במסך התיקיות או השתמש ב\"שמור בשם\".")
        }
        if (!fm.canWrite(folder.uri)) {
            throw RestoreFailure("לתיקייה \"${folder.name}\" יש הרשאת קריאה בלבד. השתמש ב\"שמור בשם\".")
        }
        return folder
    }

    private fun checkSpace(folder: MonitoredFolder, needed: Long) {
        val free = fm.freeSpace(folder.uri)
        if (free in 0 until needed + 1024 * 1024) {
            throw RestoreFailure("אין מספיק מקום פנוי במכשיר: נדרש ${formatSize(needed)}, פנוי ${formatSize(free)}.")
        }
    }

    private suspend fun record(v: FileVersion, mode: String, target: String, error: String?) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.restoreDao().insert(
                RestoreRecord(
                    versionId = v.id, fileId = v.fileId, fileName = v.fileName, mode = mode, target = target,
                    status = if (error == null) "OK" else "FAILED", error = error, createdAt = now
                )
            )
            db.timelineDao().insert(
                TimelineEvent(
                    eventType = (if (error == null) EventType.RESTORE_COMPLETED else EventType.RESTORE_FAILED).name,
                    fileId = v.fileId, folderId = v.folderId, fileName = v.fileName,
                    description = if (error == null) "גרסה ${v.versionNumber} שוחזרה אל: $target" else "שחזור גרסה ${v.versionNumber} נכשל: $error",
                    createdAt = now
                )
            )
        }
    }

    companion object {
        fun restoredName(name: String): String {
            val stamp = SimpleDateFormat("dd-MM-yyyy HH-mm", Locale.US).format(Date())
            val dot = name.lastIndexOf('.')
            return if (dot > 0) "${name.substring(0, dot)} (שוחזר $stamp)${name.substring(dot)}"
            else "$name (שוחזר $stamp)"
        }
    }
}
