package com.rewind.app.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.asFlow
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.rewind.app.AppContainer
import com.rewind.app.data.entities.MonitoredFolder
import com.rewind.app.data.entities.ScanSession
import com.rewind.app.domain.managers.FolderManager
import com.rewind.app.domain.models.*
import com.rewind.app.utils.formatSize
import com.rewind.app.utils.startOfTodayMillis
import com.rewind.app.workers.ScanScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer missing") }

/** יצירת ViewModel עם גישה לרכיבי האפליקציה. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline factory: (AppContainer) -> VM): VM {
    val c = LocalAppContainer.current
    return viewModel(key = key, factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = factory(c) as T
    })
}

data class Health(val level: Int, val title: String, val issues: List<String>)

data class DashboardStats(
    val folders: Int, val files: Int, val versions: Int, val archiveSize: Long,
    val changesToday: Int, val lastScan: Long?
)

/** מצב משותף לכל האפליקציה: הגדרות, סריקה, הוספת תיקיות ונקודות שחזור. */
class MainViewModel(val c: AppContainer) : ViewModel() {
    private val lazily = SharingStarted.WhileSubscribed(5000)
    private val wm = WorkManager.getInstance(c.appContext)

    val settings: StateFlow<AppSettings?> =
        c.settings.settings.map { it as AppSettings? }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val scanProgress = c.scanEngine.progress
    val restoreOperation = c.restoreEngine.operation
    val maintenanceOperation = c.maintenance.operation

    val manualPending: StateFlow<Boolean> = wm.getWorkInfosForUniqueWorkLiveData(ScanScheduler.MANUAL_WORK).asFlow()
        .map { list -> list.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED } }
        .stateIn(viewModelScope, lazily, false)

    val periodicState: StateFlow<WorkInfo.State?> = wm.getWorkInfosForUniqueWorkLiveData(ScanScheduler.PERIODIC_WORK).asFlow()
        .map { list -> list.firstOrNull { !it.state.isFinished }?.state }
        .stateIn(viewModelScope, lazily, null)

    private val activeFolders = c.folders.observeAll().map { list -> list.filter { it.permissionStatus != FolderStatus.REMOVED } }

    val stats: StateFlow<DashboardStats> = combine(
        activeFolders,
        c.versions.observeCount(),
        c.versions.observeArchiveSize(),
        c.timeline.observeChangeCountSince(startOfTodayMillis()),
        c.sessions.observeLastSuccess()
    ) { folders, versions, size, changes, last ->
        DashboardStats(folders.size, folders.sumOf { it.fileCount }, versions, size, changes, last)
    }.stateIn(viewModelScope, lazily, DashboardStats(0, 0, 0, 0, 0, null))

    val health: StateFlow<Health> = combine(
        activeFolders,
        c.versions.observeBadCount(),
        c.versions.observeArchiveSize(),
        c.settings.settings,
        c.sessions.observeLatest()
    ) { folders, bad, size, s, latest -> computeHealth(folders, bad, size, s, latest) }
        .stateIn(viewModelScope, lazily, Health(0, "בודק…", emptyList()))

    val recent = c.timeline.observeRecent(6).stateIn(viewModelScope, lazily, emptyList())
    val restorePoints = c.restores.observePoints().stateIn(viewModelScope, lazily, emptyList())

    private fun computeHealth(folders: List<MonitoredFolder>, bad: Int, size: Long, s: AppSettings, latest: ScanSession?): Health {
        val issues = ArrayList<String>()
        var level = 0
        val lost = folders.count { it.permissionStatus == FolderStatus.LOST }
        if (lost > 0) { issues += "ל-$lost תיקיות אין הרשאת גישה, והן לא נסרקות"; level = 2 }
        if (bad > 0) { issues += "$bad גרסאות שמורות פגומות או חסרות (מומלץ להריץ בדיקת תקינות)"; level = 2 }
        if (size > s.storageLimitBytes) { issues += "הארכיון (${formatSize(size)}) מעל המגבלה; גרסאות חדשות לא נשמרות"; level = maxOf(level, 2) }
        else if (size > s.storageLimitBytes * 9 / 10) { issues += "הארכיון קרוב למגבלת הנפח (${formatSize(size)} מתוך ${formatSize(s.storageLimitBytes)})"; level = maxOf(level, 1) }
        when (latest?.status) {
            ScanStatus.FAILED -> { issues += "הסריקה האחרונה נכשלה"; level = maxOf(level, 2) }
            ScanStatus.PARTIAL -> { issues += "הסריקה האחרונה הושלמה חלקית" + (latest?.error?.let { ": $it" } ?: ""); level = maxOf(level, 1) }
            ScanStatus.INTERRUPTED -> { issues += "הסריקה האחרונה נקטעה ותמשיך בהפעלה הבאה"; level = maxOf(level, 1) }
            null -> if (folders.isNotEmpty()) { issues += "עדיין לא בוצעה סריקה"; level = maxOf(level, 1) }
        }
        if (folders.isEmpty()) return Health(1, "אין עדיין תיקיות במעקב", listOf("הוסף תיקייה כדי להתחיל"))
        val title = when (level) { 0 -> "המערכת תקינה"; 1 -> "יש דברים שכדאי לבדוק"; else -> "נדרשת תשומת לב" }
        return Health(level, title, issues)
    }

    // ---------- פעולות ----------

    fun notify(msg: String) = c.notify(msg)

    fun addFolder(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        val fm = c.folderManager
        val uriStr = uri.toString()
        val newRoot = try { DocumentsContract.getTreeDocumentId(uri) } catch (e: Exception) { null }
        val existingAll = c.folders.getAll()
        val existing = existingAll.firstOrNull { it.uri == uriStr }
        if (existing == null && newRoot != null) {
            val overlap = existingAll.filter { it.permissionStatus != FolderStatus.REMOVED }.firstOrNull { f ->
                val r = try { DocumentsContract.getTreeDocumentId(Uri.parse(f.uri)) } catch (e: Exception) { null }
                r != null && (newRoot.startsWith("$r/") || r.startsWith("$newRoot/"))
            }
            if (overlap != null) {
                c.notify("התיקייה חופפת לתיקייה \"${overlap.name}\" שכבר במעקב (אחת נמצאת בתוך השנייה), ולכן לא נוספה.")
                return@launch
            }
        }
        val result = fm.persist(uri)
        if (result == FolderManager.PersistResult.FAILED) {
            c.notify("לא ניתן לקבל הרשאת גישה קבועה לתיקייה הזו, ולכן היא לא נוספה. נסה לבחור תיקייה אחרת.")
            return@launch
        }
        val canWrite = result == FolderManager.PersistResult.READ_WRITE
        val folderId: Long
        if (existing != null) {
            if (existing.permissionStatus == FolderStatus.GRANTED && existing.monitoringEnabled) {
                c.notify("התיקייה כבר במעקב")
                return@launch
            }
            c.folders.update(existing.copy(permissionStatus = FolderStatus.GRANTED, monitoringEnabled = true, canWrite = canWrite))
            folderId = existing.id
            c.notify("המעקב אחרי \"${existing.name}\" חודש. מתחילה סריקה…")
        } else {
            folderId = c.folders.insert(
                MonitoredFolder(
                    name = fm.displayName(uri), uri = uriStr, addedAt = System.currentTimeMillis(),
                    permissionStatus = FolderStatus.GRANTED, canWrite = canWrite
                )
            )
            c.notify(
                if (canWrite) "התיקייה נוספה. מתחילה סריקה ראשונה ששומרת עותק בסיס של הקבצים…"
                else "התיקייה נוספה עם הרשאת קריאה בלבד: שחזור לתוכה לא יתאפשר, רק \"שמור בשם\"."
            )
        }
        ScanScheduler.runNow(c.appContext, listOf(folderId))
    }

    fun scanAll(deep: Boolean = false) {
        viewModelScope.launch {
            val any = c.folders.getAll().any { it.permissionStatus != FolderStatus.REMOVED && it.monitoringEnabled }
            if (!any) { c.notify("אין תיקיות פעילות לסריקה. הוסף תיקייה או חדש מעקב."); return@launch }
            ScanScheduler.runNow(c.appContext, null, deep = deep)
            c.notify(if (deep) "בדיקה מעמיקה התחילה (Hash לכל הקבצים)" else "הסריקה התחילה")
        }
    }

    fun scanFolder(id: Long) {
        ScanScheduler.runNow(c.appContext, listOf(id))
        c.notify("סריקת התיקייה התחילה")
    }

    fun createRestorePoint(folderId: Long? = null, name: String? = null) {
        viewModelScope.launch {
            val any = c.folders.getAll().any { it.permissionStatus != FolderStatus.REMOVED && it.monitoringEnabled }
            if (!any) { c.notify("אין תיקיות במעקב, ולכן אין ממה ליצור נקודת שחזור."); return@launch }
            ScanScheduler.runNow(c.appContext, folderId?.let { listOf(it) }, restorePoint = true, pointName = name)
            c.notify("סורק ויוצר נקודת שחזור…")
        }
    }

    fun cancelScan() {
        c.scanEngine.requestCancel()
        c.notify("הסריקה בוטלה. מה שכבר נבדק נשמר.")
    }
}
