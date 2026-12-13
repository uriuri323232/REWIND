package com.rewind.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rewind.app.AppContainer
import com.rewind.app.data.entities.MonitoredFolder
import com.rewind.app.domain.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class FolderUi(val folder: MonitoredFolder, val location: String)

@OptIn(ExperimentalCoroutinesApi::class)
class RewindViewModel(private val c: AppContainer) : ViewModel() {
    private val lazily = SharingStarted.WhileSubscribed(5000)

    val settings: StateFlow<AppSettings?> =
        c.settings.settings.map { it as AppSettings? }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // מוצגות רק תיקיות שההרשאה אליהן עדיין קיימת במערכת.
    val folders: StateFlow<List<FolderUi>> = c.folders.observeAll()
        .map { list -> list.filter { c.folderManager.hasPermission(it.uri) }.map { FolderUi(it, c.folderManager.location(it.uri)) } }
        .flowOn(Dispatchers.IO).stateIn(viewModelScope, lazily, emptyList())

    val versionCount = c.versions.observeCount().stateIn(viewModelScope, lazily, 0)
    val archiveSize = c.versions.observeTotalSize().stateIn(viewModelScope, lazily, 0L)
    val lastScan = c.timeline.observeLastScan().stateIn(viewModelScope, lazily, null)
    val recent = c.timeline.observeRecent(5).stateIn(viewModelScope, lazily, emptyList())
    val backups = c.backups.observeAll().stateIn(viewModelScope, lazily, emptyList())

    val timelineQuery = MutableStateFlow("")
    val timelineFilter = MutableStateFlow(EventFilter.ALL)
    val events = timelineQuery.flatMapLatest { c.timeline.observe(it.trim()) }
        .combine(timelineFilter) { list, f ->
            val names = f.names
            if (names == null) list else list.filter { it.eventType in names }
        }.stateIn(viewModelScope, lazily, emptyList())

    val fileQuery = MutableStateFlow("")
    val files = fileQuery.flatMapLatest { c.files.observeWithVersions(it.trim()) }
        .stateIn(viewModelScope, lazily, emptyList())

    fun file(id: Long) = c.files.observe(id)
    fun versionsOf(id: Long) = c.versions.observeForFile(id)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()
    fun notify(msg: String) { _messages.tryEmit(msg) }

    fun addFolder(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        val fm = c.folderManager
        if (!fm.persist(uri)) { notify("לא ניתן לשמור הרשאה לתיקייה"); return@launch }
        val id = c.folders.insert(
            MonitoredFolder(name = fm.displayName(uri), uri = uri.toString(),
                addedAt = System.currentTimeMillis(), permissionStatus = "GRANTED")
        )
        notify(if (id == -1L) "התיקייה כבר במעקב" else "התיקייה נוספה למעקב")
    }

    fun setMonitoring(f: MonitoredFolder, enabled: Boolean) = viewModelScope.launch { c.folders.setMonitoring(f.id, enabled) }

    fun removeFolder(f: MonitoredFolder) = viewModelScope.launch(Dispatchers.IO) {
        c.folderManager.release(f.uri); c.folders.delete(f); notify("התיקייה הוסרה")
    }

    fun setTheme(m: ThemeMode) = viewModelScope.launch { c.settings.setThemeMode(m) }
    fun setScanInterval(s: ScanInterval) = viewModelScope.launch { c.settings.setScanInterval(s) }
    fun setStorageLimit(gb: Int) = viewModelScope.launch { c.settings.setStorageLimit(gb) }
    fun setVersionsToKeep(n: Int) = viewModelScope.launch { c.settings.setVersionsToKeep(n) }
    fun setNotifications(on: Boolean) = viewModelScope.launch { c.settings.setNotifications(on) }
}

class RewindViewModelFactory(private val c: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = RewindViewModel(c) as T
}
