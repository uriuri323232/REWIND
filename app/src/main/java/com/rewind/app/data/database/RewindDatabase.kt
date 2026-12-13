package com.rewind.app.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.rewind.app.data.dao.*
import com.rewind.app.data.entities.*

// כשמשנים סכימה: מעלים version ומוסיפים Migration. אין fallbackToDestructiveMigration בכוונה כדי לא לאבד נתונים.
@Database(
    entities = [MonitoredFolder::class, FileRecord::class, FileVersion::class, TimelineEvent::class, BackupRecord::class],
    version = 1,
    exportSchema = true
)
abstract class RewindDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun fileDao(): FileDao
    abstract fun versionDao(): VersionDao
    abstract fun timelineDao(): TimelineDao
    abstract fun backupDao(): BackupDao

    companion object {
        fun create(context: Context): RewindDatabase =
            Room.databaseBuilder(context.applicationContext, RewindDatabase::class.java, "rewind.db").build()
    }
}
