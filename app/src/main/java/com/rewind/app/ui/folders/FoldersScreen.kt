package com.rewind.app.ui.folders

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rewind.app.AppContainer
import com.rewind.app.data.entities.MonitoredFolder
import com.rewind.app.domain.models.FolderStatus
import com.rewind.app.domain.models.ScanStatus
import com.rewind.app.ui.MainViewModel
import com.rewind.app.ui.Nav
import com.rewind.app.ui.appViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FolderUi(val folder: MonitoredFolder, val location: String, val versions: Int, val hasPermission: Boolean)

class FoldersViewModel(private val c: AppContainer) : ViewModel() {
    val folders = combine(c.folders.observeAll(), c.folders.observeVersionCounts()) { list, counts ->
        val byId = counts.associate { it.folderId to it.count }
        list.map { FolderUi(it, c.folderManager.location(it.uri), byId[it.id] ?: 0, c.folderManager.hasPermission(it.uri)) }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setMonitoring(f: MonitoredFolder, enabled: Boolean) = viewModelScope.launch {
        c.folders.setMonitoring(f.id, enabled)
        c.notify(if (enabled) "המעקב חודש" else "המעקב הושהה. התיקייה לא תיסרק עד שתחדש אותו.")
    }

    /** הסרה מהמעקב: ההרשאה משוחררת, אבל היסטוריית הגרסאות נשארת זמינה לשחזור. */
    fun remove(f: MonitoredFolder) = viewModelScope.launch(Dispatchers.IO) {
        c.folderManager.release(f.uri)
        c.folders.update(f.copy(permissionStatus = FolderStatus.REMOVED, monitoringEnabled = false))
        c.notify("התיקייה הוסרה מהמעקב. הגרסאות השמורות שלה נשארו בארכיון.")
    }

    /** מחיקה מלאה של ההיסטוריה של תיקייה שהוסרה. רק אחרי אישור מפורש. */
    fun deleteHistory(f: MonitoredFolder) = viewModelScope.launch(Dispatchers.IO) {
        c.folders.delete(f)
        c.notify("היסטוריית התיקייה נמחקה ממסד הנתונים. העותקים יפונו מהארכיון בבדיקת התקינות הבאה (קבצים יתומים).")
    }
}

@Composable
fun FoldersScreen(main: MainViewModel, nav: Nav) {
    val vm = appViewModel { FoldersViewModel(it) }
    val folders by vm.folders.collectAsStateWithLifecycle()
    val progress by main.scanProgress.collectAsStateWithLifecycle()
    var toRemove by remember { mutableStateOf<MonitoredFolder?>(null) }
    var toDelete by remember { mutableStateOf<MonitoredFolder?>(null) }
    val active = folders.filter { it.folder.permissionStatus != FolderStatus.REMOVED }
    val removed = folders.filter { it.folder.permissionStatus == FolderStatus.REMOVED }

    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column {
                ScreenHeader("תיקיות במעקב", "האפליקציה רואה רק תיקיות שבחרת ואישרת")
                Button(
                    onClick = nav.pickFolder, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp)
                ) { Icon(RewindIcons.Add, null); Spacer(Modifier.width(8.dp)); Text("הוסף תיקייה למעקב") }
            }
        }
        progress?.let { p -> item { ScanProgressCard(p, main::cancelScan, Modifier.padding(horizontal = 16.dp)) } }
        if (active.isEmpty()) {
            item {
                EmptyState(
                    RewindIcons.Folder, "לא נבחרו תיקיות",
                    "בחר תיקייה כדי להתחיל. בסריקה הראשונה נשמר עותק בסיס של כל קובץ (עד הגודל המרבי שבהגדרות), " +
                        "וממנו והלאה כל שינוי נשמר כגרסה."
                )
            }
        }
        items(active, key = { it.folder.id }) { fu ->
            FolderCard(
                fu, Modifier.padding(horizontal = 16.dp),
                onScan = { main.scanFolder(fu.folder.id) },
                onPause = { vm.setMonitoring(fu.folder, !fu.folder.monitoringEnabled) },
                onRestorePoint = { main.createRestorePoint(fu.folder.id) },
                onHistory = { nav.folderTimeline(fu.folder.id) },
                onRemove = { toRemove = fu.folder },
                onRepick = nav.pickFolder
            )
        }
        if (removed.isNotEmpty()) {
            item { SectionTitle("תיקיות שהוסרו (הגרסאות עדיין שמורות)", Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            items(removed, key = { "r${it.folder.id}" }) { fu ->
                RewindCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(fu.folder.name, fontWeight = FontWeight.SemiBold)
                    Text("${fu.location} • ${fu.versions} גרסאות שמורות", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row {
                        TextButton(onClick = nav.pickFolder) { Text("הוסף מחדש") }
                        TextButton(onClick = { toDelete = fu.folder }) { Text("מחק היסטוריה", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }

    toRemove?.let { f ->
        ConfirmDialog(
            "להסיר את \"${f.name}\" מהמעקב?",
            "התיקייה לא תיסרק יותר והרשאת הגישה תשוחרר. הקבצים עצמם לא יימחקו, והגרסאות השמורות יישארו זמינות לשחזור.",
            "הסר מהמעקב", { vm.remove(f) }, { toRemove = null }
        )
    }
    toDelete?.let { f ->
        ConfirmDialog(
            "למחוק את היסטוריית \"${f.name}\"?",
            "כל הגרסאות השמורות של התיקייה יימחקו ולא ניתן יהיה לשחזר מהן. הקבצים שבתיקייה עצמה לא ייפגעו. הפעולה אינה הפיכה.",
            "מחק לצמיתות", { vm.deleteHistory(f) }, { toDelete = null }, destructive = true
        )
    }
}

@Composable
private fun FolderCard(
    fu: FolderUi, modifier: Modifier,
    onScan: () -> Unit, onPause: () -> Unit, onRestorePoint: () -> Unit,
    onHistory: () -> Unit, onRemove: () -> Unit, onRepick: () -> Unit
) {
    val f = fu.folder
    val lost = !fu.hasPermission || f.permissionStatus == FolderStatus.LOST
    RewindCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(RewindIcons.Folder, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(fu.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove) { Icon(RewindIcons.Delete, "הסר מהמעקב") }
        }
        Spacer(Modifier.height(6.dp))
        when {
            lost -> StatusPill("ההרשאה אבדה – לא במעקב", MaterialTheme.colorScheme.error)
            !f.monitoringEnabled -> StatusPill("מושהה", Warning)
            f.lastScanStatus == ScanStatus.FAILED -> StatusPill("הסריקה האחרונה נכשלה", MaterialTheme.colorScheme.error)
            f.lastScanStatus == ScanStatus.PARTIAL -> StatusPill("נסרקה חלקית", Warning)
            f.lastScanAt == null -> StatusPill("ממתינה לסריקה ראשונה", Warning)
            else -> StatusPill("במעקב", Success)
        }
        Spacer(Modifier.height(6.dp))
        InfoRow("קבצים", "${f.fileCount}")
        InfoRow("נפח", formatSize(f.totalSize))
        InfoRow("סריקה אחרונה", f.lastScanAt?.let { formatDateTime(it) } ?: "טרם בוצעה")
        InfoRow("גרסאות שמורות", "${fu.versions}")
        if (!f.canWrite) InfoRow("הרשאה", "קריאה בלבד (שחזור רק ב\"שמור בשם\")", Warning)
        f.lastError?.let { InfoRow("הערה", it, Warning) }
        Spacer(Modifier.height(4.dp))
        if (lost) {
            Text(
                "Android ביטל את הגישה לתיקייה (למשל אחרי שהתיקייה נמחקה או הועברה). בחר אותה מחדש כדי לחדש את המעקב.",
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = onRepick) { Text("בחר את התיקייה מחדש") }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onScan, enabled = f.monitoringEnabled) { Text("סרוק") }
                TextButton(onClick = onRestorePoint, enabled = f.monitoringEnabled) { Text("נקודת שחזור") }
                TextButton(onClick = onHistory) { Text("היסטוריה") }
            }
            TextButton(onClick = onPause) { Text(if (f.monitoringEnabled) "השהה מעקב" else "חדש מעקב") }
        }
    }
}
