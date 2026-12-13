package com.rewind.app

import android.app.Application
import android.content.Context
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.repository.*
import com.rewind.app.domain.managers.FolderManager
import com.rewind.app.engine.*
import com.rewind.app.workers.ScanScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** חיבור כל הרכיבים במקום אחד (Dependency container פשוט, בלי ספריות). */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    /** פעולות שאסור שייעצרו כשעוזבים מסך (שחזור, ניקוי). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val db: RewindDatabase by lazy { RewindDatabase.create(appContext) }
    val folderManager = FolderManager(appContext)
    val archive by lazy { ArchiveStore(appContext) }
    val settings = SettingsRepository(appContext)

    val folders by lazy { FolderRepository(db) }
    val files by lazy { FileRepository(db) }
    val versions by lazy { VersionRepository(db) }
    val timeline by lazy { TimelineRepository(db) }
    val backups by lazy { BackupRepository(db) }
    val restores by lazy { RestoreRepository(db) }
    val sessions by lazy { ScanSessionRepository(db) }

    /** נעילה אחת לכל פעולה שמשנה את הארכיון (סריקה, ניקוי, בדיקת תקינות, דריסה בשחזור). */
    private val archiveLock = kotlinx.coroutines.sync.Mutex()

    val versionManager by lazy { VersionManager(db, archive) }
    val scanEngine by lazy { ScanEngine(db, folderManager, archive, versionManager, timeline, settings, archiveLock) }
    val restoreEngine by lazy { RestoreEngine(db, folderManager, archive, versionManager, timeline, archiveLock) }
    val maintenance by lazy { ArchiveMaintenance(db, archive, timeline, archiveLock) }
    val restorePoints by lazy { RestorePointManager(db, timeline) }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages = _messages.asSharedFlow()
    fun notify(msg: String) { _messages.tryEmit(msg) }

    fun start() {
        appScope.launch {
            RewindDatabase.importLegacyIfNeeded(appContext, db)
        }
        // התזמון התקופתי תמיד תואם להגדרה השמורה.
        appScope.launch {
            settings.settings.map { it.scanInterval to it.scanOnlyWhenCharging }.distinctUntilChanged().collect { (interval, charging) ->
                ScanScheduler.applyInterval(appContext, interval, charging)
            }
        }
    }
}

class RewindApplication : Application() {
    lateinit var container: AppContainer
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start()
    }
}
