package com.rewind.app.engine

import androidx.room.withTransaction
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.entities.FileRecord
import com.rewind.app.data.entities.FileVersion
import com.rewind.app.domain.models.Integrity

/**
 * לב המערכת: שמירת גרסאות.
 * סדר הפעולות מבטיח שמסד הנתונים לעולם לא "חושב" שקיים עותק שלא נשמר:
 *   1. העותק נכתב ונבדק בארכיון (ArchiveStore.commit).
 *   2. רק אחר כך, בתוך Transaction אחת, נשמרים פרטי הקובץ והגרסה.
 * אם שלב 2 נכשל, נשאר לכל היותר עותק "יתום" שבדיקת התקינות מזהה ומנקה.
 */
class VersionManager(private val db: RewindDatabase, private val archive: ArchiveStore) {

    data class Result(val fileId: Long, val versionAdded: Boolean, val bytesAdded: Long)

    suspend fun archiveSize(): Long = db.versionDao().archiveSize()

    private suspend fun commitBlob(staged: ArchiveStore.Staged, fileName: String, mime: String?): Pair<String, Long> {
        val vDao = db.versionDao()
        val existingPath = vDao.pathForHash(staged.sha256)
        val rel = existingPath ?: archive.newRelPath(staged.sha256, ArchiveStore.category(mime, fileName))
        val added = archive.commit(staged, rel)
        if (existingPath != null && added > 0) {
            // עותק קיים היה חסר או פגום והוחלף בעותק תקין: כל הגרסאות שמצביעות עליו תקינות שוב.
            vDao.setIntegrityByHash(staged.sha256, Integrity.OK, System.currentTimeMillis())
        }
        return rel to added
    }

    private fun versionOf(rec: FileRecord, staged: ArchiveStore.Staged, rel: String, number: Int, note: String?) = FileVersion(
        fileId = rec.id,
        versionNumber = number,
        fileName = rec.fileName,
        relativePath = rec.relativePath,
        folderId = rec.folderId,
        size = staged.size,
        sha256 = staged.sha256,
        createdAt = System.currentTimeMillis(),
        sourceModified = rec.lastModified,
        mimeType = rec.mimeType,
        archivePath = rel,
        integrity = Integrity.OK,
        verifiedAt = System.currentTimeMillis(),
        note = note
    )

    /** קובץ חדש: רשומת הקובץ וגרסה 1 נשמרות יחד. */
    suspend fun insertNewFile(rec: FileRecord, staged: ArchiveStore.Staged): Result {
        val (rel, bytes) = commitBlob(staged, rec.fileName, rec.mimeType)
        val id = db.withTransaction {
            val id = db.fileDao().insert(rec)
            db.versionDao().insert(versionOf(rec.copy(id = id), staged, rel, 1, null))
            id
        }
        return Result(id, true, bytes)
    }

    /**
     * עדכון קובץ קיים. אם יש עותק (staged) והתוכן שונה מהגרסה האחרונה, נשמרת גרסה חדשה.
     * עדכון הקובץ והוספת הגרסה הם Transaction אחת.
     */
    suspend fun updateFile(updated: FileRecord, staged: ArchiveStore.Staged?, note: String? = null): Result {
        val vDao = db.versionDao()
        if (staged == null) {
            db.fileDao().update(updated)
            return Result(updated.id, false, 0)
        }
        val latest = vDao.latestForFile(updated.id)
        if (latest != null && latest.sha256 == staged.sha256) {
            archive.discard(staged)
            db.fileDao().update(updated)
            return Result(updated.id, false, 0)
        }
        val (rel, bytes) = commitBlob(staged, updated.fileName, updated.mimeType)
        db.withTransaction {
            db.fileDao().update(updated)
            val n = (vDao.maxVersionNumber(updated.id) ?: 0) + 1
            vDao.insert(versionOf(updated, staged, rel, n, note))
        }
        return Result(updated.id, true, bytes)
    }
}
