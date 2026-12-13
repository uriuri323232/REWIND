package com.rewind.app.ui.restore

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rewind.app.AppContainer
import com.rewind.app.data.entities.RestorePoint
import com.rewind.app.ui.MainViewModel
import com.rewind.app.ui.Nav
import com.rewind.app.ui.appViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RestoreViewModel(private val c: AppContainer) : ViewModel() {
    private val lazily = SharingStarted.WhileSubscribed(5000)
    val deleted = c.files.observeDeleted().stateIn(viewModelScope, lazily, emptyList())
    val points = c.restores.observePoints().stateIn(viewModelScope, lazily, emptyList())
    val records = c.restores.observeRecords().stateIn(viewModelScope, lazily, emptyList())
    val selected = MutableStateFlow<Set<Long>>(emptySet())

    fun toggle(id: Long) { selected.value = selected.value.let { if (id in it) it - id else it + id } }
    fun selectAll(ids: List<Long>) { selected.value = if (selected.value.size == ids.size) emptySet() else ids.toSet() }

    fun restoreSelected() {
        val ids = selected.value.toList()
        if (ids.isEmpty()) return
        selected.value = emptySet()
        c.appScope.launch { c.notify(c.restoreEngine.restoreDeleted(ids).message) }
    }

    fun restorePoint(p: RestorePoint) {
        c.appScope.launch { c.notify(c.restoreEngine.restorePoint(p.id).message) }
    }

    fun deletePoint(p: RestorePoint) = viewModelScope.launch {
        c.restores.deletePoint(p.id)
        c.notify("נקודת השחזור נמחקה. הגרסאות עצמן נשארו בארכיון.")
    }
}

private enum class RestoreTab(val label: String) { DELETED("קבצים שנמחקו"), POINTS("נקודות שחזור"), HISTORY("היסטוריית שחזורים") }

@Composable
fun RestoreScreen(main: MainViewModel, nav: Nav) {
    val vm = appViewModel { RestoreViewModel(it) }
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    val points by vm.points.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(RestoreTab.DELETED) }
    var confirmBatch by remember { mutableStateOf(false) }
    var pointToRestore by remember { mutableStateOf<RestorePoint?>(null) }
    var pointToDelete by remember { mutableStateOf<RestorePoint?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("מרכז שחזור", "שחזור בטוח: שום קובץ קיים לא נדרס בלי אישור")
        TabRow(selectedTabIndex = tab.ordinal, containerColor = MaterialTheme.colorScheme.background) {
            RestoreTab.entries.forEach { t ->
                Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label, maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
        when (tab) {
            RestoreTab.DELETED -> {
                if (deleted.isEmpty()) {
                    EmptyState(RewindIcons.Restore, "אין קבצים מחוקים לשחזור", "קבצים שנמחקו ויש להם עותק שמור יופיעו כאן אחרי הסריקה שבה זוהתה המחיקה.")
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { vm.selectAll(deleted.map { it.file.id }) }) {
                            Text(if (selected.size == deleted.size) "בטל בחירה" else "בחר הכול")
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { confirmBatch = true }, enabled = selected.isNotEmpty()) { Text("שחזר ${selected.size} קבצים") }
                    }
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(deleted, key = { it.file.id }) { item ->
                            RewindCard(Modifier.fillMaxWidth(), onClick = { nav.file(item.file.id) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = item.file.id in selected, onCheckedChange = { vm.toggle(item.file.id) })
                                    Column(Modifier.weight(1f)) {
                                        Text(item.file.fileName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.folderName}/${item.file.relativePath}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("נראה לאחרונה: ${formatDateTime(item.file.lastSeenAt)} • ${item.versionCount} גרסאות", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            RestoreTab.POINTS -> {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Button(onClick = { main.createRestorePoint() }, modifier = Modifier.fillMaxWidth()) {
                            Icon(RewindIcons.Add, null); Spacer(Modifier.width(8.dp)); Text("צור נקודת שחזור עכשיו")
                        }
                    }
                    if (points.isEmpty()) item {
                        EmptyState(RewindIcons.Restore, "אין נקודות שחזור", "נקודת שחזור שומרת את מצב כל הקבצים ברגע מסוים, כדי שאפשר יהיה לשחזר את כולם יחד.")
                    }
                    items(points, key = { it.id }) { p ->
                        RewindCard(Modifier.fillMaxWidth()) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Text("${formatDateTime(p.createdAt)} • ${p.fileCount} קבצים • ${formatSize(p.totalSize)}", style = MaterialTheme.typography.bodySmall)
                            if (p.excludedCount > 0) Text("${p.excludedCount} קבצים לא נכללו (אין להם עותק שמור)", style = MaterialTheme.typography.labelSmall, color = Warning)
                            Row {
                                TextButton(onClick = { pointToRestore = p }, enabled = p.fileCount > 0) { Text("שחזר הכול") }
                                TextButton(onClick = { pointToDelete = p }) { Text("מחק נקודה", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
            RestoreTab.HISTORY -> {
                if (records.isEmpty()) {
                    EmptyState(RewindIcons.History, "עדיין לא בוצעו שחזורים", "כל שחזור, מוצלח או כושל, יתועד כאן ובציר הזמן.")
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(records, key = { it.id }) { r ->
                            RewindCard(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.fileName, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    StatusPill(if (r.status == "OK") "הצליח" else "נכשל", if (r.status == "OK") Success else MaterialTheme.colorScheme.error)
                                }
                                Text(formatDateTime(r.createdAt), style = MaterialTheme.typography.labelSmall)
                                Text(r.error ?: "יעד: ${r.target}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmBatch) {
        ConfirmDialog(
            "לשחזר ${selected.size} קבצים?",
            "כל קובץ ישוחזר מהגרסה האחרונה השמורה שלו למיקומו המקורי. אם כבר קיים שם קובץ באותו שם, הקובץ המשוחזר יקבל שם חלופי ושום קובץ לא יידרס. כל עותק ייבדק ב-SHA-256 לפני ואחרי.",
            "שחזר", { vm.restoreSelected() }, { confirmBatch = false }
        )
    }
    pointToRestore?.let { p ->
        ConfirmDialog(
            "לשחזר את \"${p.name}\"?",
            "${p.fileCount} קבצים ישוחזרו לתיקייה חדשה בשם \"REWIND שחזור …\" בתוך כל תיקייה שבמעקב, עם מבנה התיקיות המקורי. הקבצים הנוכחיים לא ייגעו.",
            "שחזר", { vm.restorePoint(p) }, { pointToRestore = null }
        )
    }
    pointToDelete?.let { p ->
        ConfirmDialog(
            "למחוק את נקודת השחזור?",
            "הנקודה \"${p.name}\" תימחק. הגרסאות עצמן לא יימחקו, אבל הן כבר לא יהיו מוגנות מניקוי בגלל הנקודה הזו.",
            "מחק", { vm.deletePoint(p) }, { pointToDelete = null }, destructive = true
        )
    }
}
