package com.rewind.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.entities.*
import com.rewind.app.domain.models.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** כתיבת אירועים לציר הזמן במקום אחד. */
class TimelineRepository(private val db: RewindDatabase) {
    private val dao get() = db.timelineDao()

    suspend fun log(
        type: EventType, description: String, fileId: Long? = null, folderId: Long? = null,
        fileName: String? = null, folderName: String? = null, at: Long = System.currentTimeMillis()
    ) {
        dao.insert(TimelineEvent(
            eventType = type.name, fileId = fileId, folderId = folderId, fileName = fileName,
            folderName = folderName, description = description, createdAt = at
        ))
    }

    fun observe(since: Long, types: List<EventType>?, folderId: Long?, q: String): Flow<List<TimelineEvent>> =
        dao.observe(since, types == null, types?.map { it.name } ?: listOf("_"), folderId, q)

    fun observeRecent(limit: Int) = dao.observeRecent(limit)
    fun observeChangeCountSince(since: Long) = dao.observeChangeCountSince(since)
    suspend fun getById(id: Long) = dao.getById(id)
}

class FolderRepository(private val db: RewindDatabase) {
    private val dao get() = db.folderDao()
    fun observeAll() = dao.observeAll()
    suspend fun getAll() = dao.getAll()
    suspend fun getById(id: Long) = dao.getById(id)
    suspend fun getByUri(uri: String) = dao.getByUri(uri)
    suspend fun insert(f: MonitoredFolder) = dao.insert(f)
    suspend fun update(f: MonitoredFolder) = dao.update(f)
    suspend fun setMonitoring(id: Long, enabled: Boolean) = dao.setMonitoring(id, enabled)
    suspend fun setPermission(id: Long, status: String) = dao.setPermission(id, status)
    suspend fun delete(f: MonitoredFolder) = dao.delete(f)
    fun observeVersionCounts() = db.versionDao().observeCountsByFolder()
}

class FileRepository(private val db: RewindDatabase) {
    private val dao get() = db.fileDao()
    fun observeList(q: String, importantOnly: Boolean) = dao.observeList(q, importantOnly)
    fun observeDeleted() = dao.observeDeletedWithVersions()
    fun observe(id: Long) = dao.observe(id)
    fun observeActiveCount() = dao.observeActiveCount()
    suspend fun getById(id: Long) = dao.getById(id)
    suspend fun setImportant(id: Long, v: Boolean) = dao.setImportant(id, v)
}

class VersionRepository(private val db: RewindDatabase) {
    private val dao get() = db.versionDao()
    fun observeCount() = dao.observeCount()
    fun observeArchiveSize() = dao.observeArchiveSize()
    fun observeBadCount() = dao.observeBadCount()
    fun observeForFile(id: Long) = dao.observeForFile(id)
    suspend fun getById(id: Long) = dao.getById(id)
    suspend fun setImportant(id: Long, v: Boolean) = dao.setImportant(id, v)
}

class RestoreRepository(private val db: RewindDatabase) {
    fun observeRecords() = db.restoreDao().observeRecent()
    fun observePoints() = db.restorePointDao().observeAll()
    suspend fun deletePoint(id: Long) = db.restorePointDao().delete(id)
}

class BackupRepository(private val db: RewindDatabase) {
    fun observeAll() = db.backupDao().observeAll()
}

class ScanSessionRepository(private val db: RewindDatabase) {
    fun observeLatest() = db.scanSessionDao().observeLatest()
    fun observeLastSuccess() = db.scanSessionDao().observeLastSuccess()
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "rewind_settings")

private inline fun <reified T : Enum<T>> enumOr(v: String?, d: T): T = enumValues<T>().firstOrNull { it.name == v } ?: d

/** ההגדרות נשמרות ב-DataStore (המנגנון המומלץ ב-Android להגדרות), לא בטבלת Room. */
class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme_mode")
        val scan = stringPreferencesKey("scan_interval")
        val limitMb = intPreferencesKey("storage_limit_mb")
        val perFile = intPreferencesKey("versions_per_file")
        val retention = intPreferencesKey("retention_days")
        val maxFile = intPreferencesKey("max_file_size_mb")
        val skipTemp = booleanPreferencesKey("skip_temp_files")
        val skipHidden = booleanPreferencesKey("skip_hidden_files")
        val skipAbove = intPreferencesKey("skip_above_mb")
        val charging = booleanPreferencesKey("scan_only_charging")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            themeMode = enumOr(p[K.theme], d.themeMode),
            scanInterval = enumOr(p[K.scan], d.scanInterval),
            storageLimitMb = p[K.limitMb] ?: d.storageLimitMb,
            versionsPerFile = p[K.perFile] ?: d.versionsPerFile,
            retentionDays = p[K.retention] ?: d.retentionDays,
            maxFileSizeMb = p[K.maxFile] ?: d.maxFileSizeMb,
            skipTempFiles = p[K.skipTemp] ?: d.skipTempFiles,
            skipHiddenFiles = p[K.skipHidden] ?: d.skipHiddenFiles,
            skipAboveMb = p[K.skipAbove] ?: d.skipAboveMb,
            scanOnlyWhenCharging = p[K.charging] ?: d.scanOnlyWhenCharging
        )
    }

    suspend fun setThemeMode(m: ThemeMode) { context.dataStore.edit { it[K.theme] = m.name } }
    suspend fun setScanInterval(s: ScanInterval) { context.dataStore.edit { it[K.scan] = s.name } }
    suspend fun setStorageLimitMb(mb: Int) { context.dataStore.edit { it[K.limitMb] = mb } }
    suspend fun setVersionsPerFile(n: Int) { context.dataStore.edit { it[K.perFile] = n } }
    suspend fun setRetentionDays(d: Int) { context.dataStore.edit { it[K.retention] = d } }
    suspend fun setMaxFileSizeMb(mb: Int) { context.dataStore.edit { it[K.maxFile] = mb } }
    suspend fun setSkipTempFiles(v: Boolean) { context.dataStore.edit { it[K.skipTemp] = v } }
    suspend fun setSkipHiddenFiles(v: Boolean) { context.dataStore.edit { it[K.skipHidden] = v } }
    suspend fun setSkipAboveMb(mb: Int) { context.dataStore.edit { it[K.skipAbove] = mb } }
    suspend fun setScanOnlyWhenCharging(v: Boolean) { context.dataStore.edit { it[K.charging] = v } }
    suspend fun reset() { context.dataStore.edit { it.clear() } }
}
