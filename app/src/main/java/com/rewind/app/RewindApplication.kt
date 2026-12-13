package com.rewind.app

import android.app.Application
import android.content.Context
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.repository.*
import com.rewind.app.domain.managers.FolderManager

class AppContainer(context: Context) {
    // ה-DB נוצר בעצלתיים (פתיחה מהירה); Room פותח קובץ רק בגישה הראשונה.
    private val db by lazy { RewindDatabase.create(context) }
    val folders by lazy { FolderRepository(db.folderDao()) }
    val files by lazy { FileRepository(db.fileDao()) }
    val versions by lazy { VersionRepository(db.versionDao()) }
    val timeline by lazy { TimelineRepository(db.timelineDao()) }
    val backups by lazy { BackupRepository(db.backupDao()) }
    val settings = SettingsRepository(context.applicationContext)
    val folderManager = FolderManager(context.applicationContext)
}

class RewindApplication : Application() {
    lateinit var container: AppContainer
    override fun onCreate() { super.onCreate(); container = AppContainer(this) }
}
