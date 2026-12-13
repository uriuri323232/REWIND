package com.rewind.app.data.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.rewind.app.data.dao.*
import com.rewind.app.data.entities.*
import com.rewind.app.domain.models.FolderStatus

/**
 * מסד הנתונים של REWIND.
 * שינוי סכימה בעתיד: מעלים version ומוסיפים Migration מפורש (addMigrations).
 * אין fallbackToDestructiveMigration בכוונה, כדי שלא יאבדו נתוני גרסאות.
 */
@Database(
    entities = [
        MonitoredFolder::class, FileRecord::class, FileVersion::class, TimelineEvent::class,
        BackupRecord::class, RestoreRecord::class, RestorePoint::class, RestorePointItem::class,
        ScanSession::class
    ],
    version = 2,
    exportSchema = true
)
abstract class RewindDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun fileDao(): FileDao
    abstract fun versionDao(): VersionDao
    abstract fun timelineDao(): TimelineDao
    abstract fun backupDao(): BackupDao
    abstract fun restoreDao(): RestoreDao
    abstract fun restorePointDao(): RestorePointDao
    abstract fun scanSessionDao(): ScanSessionDao

    companion object {
        private const val NAME = "rewind2.db"
        private const val LEGACY_NAME = "rewind.db"

        fun create(context: Context): RewindDatabase =
            Room.databaseBuilder(context.applicationContext, RewindDatabase::class.java, NAME).build()

        /**
         * גרסה 0.1 שמרה רק רשימת תיקיות (בלי קבצים או גרסאות) בקובץ rewind.db.
         * מעבירים את התיקיות למסד החדש ורק אחר כך מוחקים את הקובץ הישן.
         */
        suspend fun importLegacyIfNeeded(context: Context, db: RewindDatabase) {
            val legacy = context.getDatabasePath(LEGACY_NAME)
            if (!legacy.exists()) return
            val rows = ArrayList<MonitoredFolder>()
            try {
                SQLiteDatabase.openDatabase(legacy.path, null, SQLiteDatabase.OPEN_READONLY).use { old ->
                    old.rawQuery("SELECT name, uri, addedAt, monitoringEnabled FROM monitored_folders", null).use { c ->
                        while (c.moveToNext()) {
                            rows += MonitoredFolder(
                                name = c.getString(0) ?: "תיקייה",
                                uri = c.getString(1) ?: continue,
                                addedAt = c.getLong(2),
                                permissionStatus = FolderStatus.GRANTED,
                                monitoringEnabled = c.getInt(3) != 0
                            )
                        }
                    }
                }
                val dao = db.folderDao()
                for (f in rows) if (dao.getByUri(f.uri) == null) dao.insert(f)
                context.deleteDatabase(LEGACY_NAME)
            } catch (e: Exception) {
                // לא מוחקים את הקובץ הישן אם ההעברה נכשלה.
                Log.w("REWIND", "legacy import failed", e)
            }
        }
    }
}
