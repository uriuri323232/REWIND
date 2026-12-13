package com.rewind.app.ui.versions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rewind.app.ui.RewindViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.*
import com.rewind.app.data.entities.FileWithVersions

@Composable
fun VersionsScreen(vm: RewindViewModel, onOpenFile: (Long) -> Unit) {
    val files by vm.files.collectAsStateWithLifecycle()
    val query by vm.fileQuery.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("גרסאות")
        OutlinedTextField(
            value = query, onValueChange = { vm.fileQuery.value = it },
            placeholder = { Text("חיפוש קובץ") }, leadingIcon = { Icon(RewindIcons.Search, null) },
            singleLine = true, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        if (files.isEmpty()) {
            EmptyState(RewindIcons.Layers, if (query.isBlank()) "אין עדיין קבצים עם גרסאות" else "לא נמצאו קבצים", "גרסאות ישמרו כאן אחרי שמנוע שמירת הגרסאות יתווסף בשלב הבא.")
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(files, key = { it.file.id }) { fw -> FileItem(fw) { onOpenFile(fw.file.id) } }
            }
        }
    }
}

@Composable
private fun FileItem(fw: FileWithVersions, onClick: () -> Unit) {
    RewindCard(Modifier.fillMaxWidth(), onClick) {
        Text(fw.file.fileName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("${fw.versionCount} גרסאות  •  אחרונה: ${fw.lastVersionAt?.let { formatDateTime(it) } ?: "אין"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FileDetailScreen(vm: RewindViewModel, id: Long, onBack: () -> Unit) {
    val file by remember(id) { vm.file(id) }.collectAsStateWithLifecycle(null)
    val versions by remember(id) { vm.versionsOf(id) }.collectAsStateWithLifecycle(emptyList())
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("פרטי קובץ", file?.fileName,
            leading = { IconButton(onClick = onBack) { Icon(RewindIcons.Back, "חזרה") } })
        file?.let {
            RewindCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text("נתיב: ${it.relativePath}")
                Text("גודל: ${formatSize(it.size)}")
                Text("שונה לאחרונה: ${formatDateTime(it.lastModified)}")
            }
        }
        if (versions.isEmpty()) EmptyState(RewindIcons.Layers, "אין גרסאות שמורות", "שחזור גרסאות יתווסף בשלב הבא.")
        else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(versions, key = { it.id }) { v ->
                RewindCard(Modifier.fillMaxWidth()) {
                    Text("גרסה ${v.versionNumber}", fontWeight = FontWeight.SemiBold)
                    Text("${formatDateTime(v.createdAt)}  •  ${formatSize(v.fileSize)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
