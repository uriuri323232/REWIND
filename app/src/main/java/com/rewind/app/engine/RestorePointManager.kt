package com.rewind.app.engine

import androidx.room.withTransaction
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.entities.RestorePoint
import com.rewind.app.data.entities.RestorePointItem
import com.rewind.app.data.repository.TimelineRepository
import com.rewind.app.domain.models.EventType
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * נקודת שחזור = רשימה של הגרסה השמורה של כל קובץ פעיל, ברגע מסוים.
 * נוצרת תמיד אחרי סריקה, כדי שתשקף את המצב העדכני. קבצים שאין להם עותק שתואם לתוכן
 * הנוכחי (למשל גדולים מהמגבלה) לא נכללים, והמספר שלהם מוצג למשתמש.
 */
class RestorePointManager(private val db: RewindDatabase, private val timeline: TimelineRepository) {

    suspend fun create(name: String?, folderId: Long?): RestorePoint = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val folder = folderId?.let { db.folderDao().getById(it) }
        val files = db.fileDao().getActive(folderId)
        val items = ArrayList<RestorePointItem>()
        var size = 0L
        var excluded = 0
        for (f in files) {
            val v = db.versionDao().latestForFile(f.id)
            if (v != null && v.sha256 == f.sha256) {
                items += RestorePointItem(0, v.id, f.folderId, f.relativePath)
                size += v.size
            } else excluded++
        }
        val title = name?.takeIf { it.isNotBlank() }
            ?: ((folder?.let { "${it.name} • " } ?: "") + formatDateTime(now))
        val point = RestorePoint(
            name = title, createdAt = now, folderId = folderId, fileCount = items.size,
            totalSize = size, excludedCount = excluded
        )
        val id = db.withTransaction {
            val id = db.restorePointDao().insert(point)
            items.chunked(500).forEach { chunk -> db.restorePointDao().insertItems(chunk.map { it.copy(pointId = id) }) }
            id
        }
        timeline.log(
            EventType.RESTORE_POINT_CREATED,
            "נכללו ${items.size} קבצים (${formatSize(size)})" +
                if (excluded > 0) ". $excluded קבצים לא נכללו כי אין להם עותק שמור של התוכן הנוכחי." else ".",
            folderId = folderId, fileName = title, folderName = folder?.name
        )
        point.copy(id = id)
    }
}
