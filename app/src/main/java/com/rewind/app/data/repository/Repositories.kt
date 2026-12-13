package com.rewind.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.rewind.app.data.dao.*
import com.rewind.app.data.entities.*
import com.rewind.app.domain.models.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FolderRepository(private val dao: FolderDao) {
    fun observeAll() = dao.observeAll()
    suspend fun insert(f: MonitoredFolder) = dao.insert(f)
    suspend fun setMonitoring(id: Long, enabled: Boolean) = dao.setMonitoring(id, enabled)
    suspend fun delete(f: MonitoredFolder) = dao.delete(f)
}

class FileRepository(private val dao: FileDao) {
    fun observeWithVersions(q: String) = dao.observeWithVersions(q)
    fun observe(id: Long) = dao.observe(id)
}

class VersionRepository(private val dao: VersionDao) {
    fun observeCount() = dao.observeCount()
    fun observeTotalSize() = dao.observeTotalSize()
    fun observeForFile(id: Long) = dao.observeForFile(id)
}

class TimelineRepository(private val dao: TimelineDao) {
    fun observe(q: String) = dao.observe(q)
    fun observeRecent(limit: Int) = dao.observeRecent(limit)
    fun observeLastScan() = dao.observeLastScan()
}

class BackupRepository(private val dao: BackupDao) {
    fun observeAll() = dao.observeAll()
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "rewind_settings")

private inline fun <reified T : Enum<T>> enumOr(v: String?, d: T): T = enumValues<T>().firstOrNull { it.name == v } ?: d

class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme_mode")
        val scan = stringPreferencesKey("scan_interval")
        val limit = intPreferencesKey("storage_limit_gb")
        val keep = intPreferencesKey("versions_to_keep")
        val notif = booleanPreferencesKey("notifications")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            themeMode = enumOr(p[K.theme], d.themeMode),
            scanInterval = enumOr(p[K.scan], d.scanInterval),
            storageLimitGb = p[K.limit] ?: d.storageLimitGb,
            versionsToKeep = p[K.keep] ?: d.versionsToKeep,
            notifications = p[K.notif] ?: d.notifications
        )
    }

    suspend fun setThemeMode(m: ThemeMode) { context.dataStore.edit { it[K.theme] = m.name } }
    suspend fun setScanInterval(s: ScanInterval) { context.dataStore.edit { it[K.scan] = s.name } }
    suspend fun setStorageLimit(gb: Int) { context.dataStore.edit { it[K.limit] = gb } }
    suspend fun setVersionsToKeep(n: Int) { context.dataStore.edit { it[K.keep] = n } }
    suspend fun setNotifications(on: Boolean) { context.dataStore.edit { it[K.notif] = on } }
}
