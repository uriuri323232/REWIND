package com.rewind.app.ui.versions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rewind.app.data.entities.FileListItem
import com.rewind.app.data.entities.FileVersion
import com.rewind.app.domain.models.FileStatus
import com.rewind.app.domain.models.Integrity
import com.rewind.app.engine.RestoreEngine
import com.rewind.app.ui.Nav
import com.rewind.app.ui.appViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize

@Composable
fun VersionsScreen(nav: Nav) {
    val vm = appViewModel { VersionsListViewModel(it) }
    val files by vm.files.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val importantOnly by vm.importantOnly.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("גרסאות קבצים", "בחר קובץ כדי לראות, להשוות ולשחזר גרסאות")
        OutlinedTextField(
            value = query, onValueChange = { vm.query.value = it },
            placeholder = { Text("חיפוש לפי שם קובץ") }, leadingIcon = { Icon(RewindIcons.Search, null) },
            singleLine = true, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            FilterChip(selected = !importantOnly, onClick = { vm.importantOnly.value = false }, label = { Text("כל הקבצים") })
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = importantOnly, onClick = { vm.importantOnly.value = true },
                label = { Text("קבצים חשובים") }, leadingIcon = { Icon(RewindIcons.Star, null, Modifier.size(16.dp)) }
            )
        }
        if (files.isEmpty()) {
            EmptyState(
                RewindIcons.Layers,
                when { query.isNotBlank() -> "לא נמצאו קבצים"; importantOnly -> "אין קבצים מסומנים כחשובים"; else -> "אין עדיין קבצים במעקב" },
                if (importantOnly) "סמן קובץ כחשוב ממסך הפרטים שלו, והגרסאות שלו יוגנו מניקוי." else "אחרי הוספת תיקייה וסריקה, הקבצים והגרסאות שלהם יופיעו כאן."
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(files, key = { it.file.id }) { fw -> FileItem(fw) { nav.file(fw.file.id) } }
            }
        }
    }
}

@Composable
private fun FileItem(fw: FileListItem, onClick: () -> Unit) {
    RewindCard(Modifier.fillMaxWidth(), onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fw.file.fileName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (fw.file.isImportant) Icon(RewindIcons.Star, "חשוב", tint = Warning, modifier = Modifier.size(18.dp))
        }
        Text("${fw.folderName}/${fw.file.relativePath}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${fw.versionCount} גרסאות • אחרונה: ${fw.lastVersionAt?.let { formatDateTime(it) } ?: "אין עותק"}",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall
            )
            if (fw.file.status == FileStatus.DELETED) StatusPill("נמחק", MaterialTheme.colorScheme.error)
        }
    }
}

// ---------------- פרטי קובץ ----------------

@Composable
fun FileDetailScreen(id: Long, nav: Nav) {
    val vm = appViewModel(key = "file_$id") { FileDetailViewModel(it, id) }
    val file by vm.file.collectAsStateWithLifecycle()
    val versions by vm.versions.collectAsStateWithLifecycle()
    val folderName by vm.folderName.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var restoreTarget by remember { mutableStateOf<FileVersion?>(null) }
    var details by remember { mutableStateOf<FileVersion?>(null) }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        BackHeader("פרטי קובץ", file?.fileName, nav.back, trailing = {
            file?.let { f ->
                IconButton(onClick = { vm.toggleImportantFile(f) }) {
                    Icon(if (f.isImportant) RewindIcons.Star else RewindIcons.StarOutline, "סימון כחשוב", tint = if (f.isImportant) Warning else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        })
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            file?.let { f ->
                item {
                    RewindCard(Modifier.fillMaxWidth()) {
                        InfoRow("תיקייה", folderName ?: "")
                        InfoRow("נתיב", f.relativePath)
                        InfoRow("גודל נוכחי", formatSize(f.size))
                        InfoRow("שונה לאחרונה", formatDateTime(f.lastModified))
                        InfoRow("מצב", if (f.status == FileStatus.DELETED) "נמחק (ניתן לשחזר מגרסה)" else "קיים", if (f.status == FileStatus.DELETED) MaterialTheme.colorScheme.error else Success)
                        InfoRow("SHA-256", f.sha256?.take(16)?.plus("…") ?: "-")
                        if (f.isImportant) InfoRow("הגנה", "קובץ חשוב: מוגן מניקוי", Warning)
                        TextButton(onClick = { vm.createRestorePointForFolder(f.folderId) }) { Text("צור נקודת שחזור לתיקייה של הקובץ") }
                    }
                }
            }
            item {
                Text(
                    if (versions.size >= 2) "סמן שתי גרסאות כדי להשוות ביניהן" else "גרסאות שמורות",
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary
                )
            }
            if (versions.isEmpty()) {
                item {
                    EmptyState(
                        RewindIcons.Layers, "אין גרסאות שמורות",
                        "לא נשמר עותק של הקובץ (למשל כי הוא גדול מהמגבלה שבהגדרות או שהארכיון מלא)."
                    )
                }
            }
            items(versions, key = { it.id }) { v ->
                VersionCard(
                    v, isLatest = v.id == versions.firstOrNull()?.id, checked = v.id in selected,
                    onCheck = { vm.toggleSelect(v.id) },
                    onRestore = { restoreTarget = v },
                    onDetails = { details = v },
                    onOpen = { vm.openExternally(context, v) },
                    onImportant = { vm.toggleImportantVersion(v) }
                )
            }
        }
    }
    if (selected.size == 2) {
        ExtendedFloatingActionButton(
            onClick = { nav.compare(selected[0], selected[1]) },
            icon = { Icon(RewindIcons.Compare, null) }, text = { Text("השווה גרסאות") },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
        )
    }
    }
    restoreTarget?.let { v -> RestoreDialog(v, file?.status == FileStatus.ACTIVE, onDismiss = { restoreTarget = null }) { mode -> vm.restore(v.id, mode) } }
    details?.let { v -> VersionDetailsDialog(v) { details = null } }
}

@Composable
private fun VersionCard(
    v: FileVersion, isLatest: Boolean, checked: Boolean, onCheck: () -> Unit,
    onRestore: () -> Unit, onDetails: () -> Unit, onOpen: () -> Unit, onImportant: () -> Unit
) {
    RewindCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onCheck() })
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("גרסה ${v.versionNumber}", fontWeight = FontWeight.SemiBold)
                    if (isLatest) { Spacer(Modifier.width(8.dp)); StatusPill("אחרונה", MaterialTheme.colorScheme.primary) }
                    if (v.integrity != Integrity.OK) { Spacer(Modifier.width(8.dp)); StatusPill(if (v.integrity == Integrity.MISSING) "חסרה" else "פגומה", MaterialTheme.colorScheme.error) }
                }
                Text("${formatDateTime(v.createdAt)} • ${formatSize(v.size)}", style = MaterialTheme.typography.bodySmall)
                v.note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Warning) }
            }
            IconButton(onClick = onImportant) {
                Icon(if (v.isImportant) RewindIcons.Star else RewindIcons.StarOutline, "גרסה חשובה", tint = if (v.isImportant) Warning else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row {
            TextButton(onClick = onRestore, enabled = v.integrity == Integrity.OK) { Text("שחזר") }
            TextButton(onClick = onDetails) { Text("פרטים") }
            TextButton(onClick = onOpen, enabled = v.integrity == Integrity.OK) { Text("פתח") }
        }
    }
}

@Composable
fun VersionDetailsDialog(v: FileVersion, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("גרסה ${v.versionNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                InfoRow("שם הקובץ", v.fileName)
                InfoRow("מיקום בעת השמירה", v.relativePath)
                InfoRow("נשמרה", formatDateTime(v.createdAt))
                InfoRow("גודל", formatSize(v.size))
                InfoRow("סוג", v.mimeType ?: "לא ידוע")
                InfoRow("תקינות", when (v.integrity) { Integrity.OK -> "תקינה"; Integrity.MISSING -> "העותק חסר"; else -> "העותק פגום" })
                v.verifiedAt?.let { InfoRow("נבדקה לאחרונה", formatDateTime(it)) }
                Text("SHA-256:", style = MaterialTheme.typography.bodySmall)
                Text(v.sha256, style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("סגור") } }
    )
}

/** חלון אישור לפני שחזור. ברירת המחדל: קובץ חדש, בלי לגעת בקובץ הקיים. */
@Composable
fun RestoreDialog(v: FileVersion, canOverwrite: Boolean, onDismiss: () -> Unit, onRestore: (RestoreEngine.Mode) -> Unit) {
    var confirmOverwrite by remember { mutableStateOf(false) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(v.mimeType ?: "application/octet-stream")) { uri ->
        if (uri != null) onRestore(RestoreEngine.Mode.SaveAs(uri))
        onDismiss()
    }
    if (confirmOverwrite) {
        ConfirmDialog(
            "לדרוס את הקובץ הנוכחי?",
            "התוכן הנוכחי של \"${v.fileName}\" יוחלף בגרסה ${v.versionNumber}. לפני הדריסה יישמר עותק בטיחות של המצב הנוכחי כגרסה חדשה, כך שאפשר יהיה לחזור אליו.",
            "דרוס", { onRestore(RestoreEngine.Mode.Overwrite) }, { confirmOverwrite = false; onDismiss() }, destructive = true
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("שחזור גרסה ${v.versionNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoRow("קובץ", v.fileName)
                InfoRow("נשמרה", formatDateTime(v.createdAt))
                InfoRow("גודל", formatSize(v.size))
                Text(
                    "לפני השחזור העותק השמור ייבדק ב-SHA-256, ואחרי הכתיבה הקובץ ביעד ייבדק שוב.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = { onDismiss(); onRestore(RestoreEngine.Mode.Copy) }, modifier = Modifier.fillMaxWidth()) {
                    Text("שחזר כקובץ חדש ליד המקור (מומלץ)")
                }
                OutlinedButton(onClick = { saveAs.launch(RestoreEngine.restoredName(v.fileName)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("שמור בשם / ייצוא למיקום אחר…")
                }
                if (canOverwrite) {
                    OutlinedButton(onClick = { confirmOverwrite = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("דרוס את הקובץ הנוכחי", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } }
    )
}
