package com.rewind.app.ui.folders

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
import com.rewind.app.ui.FolderUi

@Composable
fun FoldersScreen(vm: RewindViewModel, onAddFolder: () -> Unit) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    var toRemove by remember { mutableStateOf<FolderUi?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("תיקיות במעקב")
        Button(onClick = onAddFolder, Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(RewindIcons.Add, null); Spacer(Modifier.width(8.dp)); Text("הוסף תיקייה למעקב")
        }
        if (folders.isEmpty()) {
            EmptyState(RewindIcons.Folder, "לא נבחרו תיקיות", "בחר תיקייה כדי להתחיל. האפליקציה תקבל גישה רק לתיקיות שתאשר.")
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(folders, key = { it.folder.id }) { fu ->
                    val f = fu.folder
                    RewindCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(RewindIcons.Folder, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(fu.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { toRemove = fu }) { Icon(RewindIcons.Delete, "הסר") }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("הרשאה: מאושרת  •  נוספה: ${formatDate(f.addedAt)}", style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (f.monitoringEnabled) "סטטוס: במעקב" else "סטטוס: מושהה",
                                Modifier.weight(1f), color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(onClick = { vm.setMonitoring(f, !f.monitoringEnabled) }) {
                                Text(if (f.monitoringEnabled) "השהה מעקב" else "חדש מעקב")
                            }
                        }
                    }
                }
            }
        }
    }
    toRemove?.let { fu ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("להסיר את \"${fu.folder.name}\"?") },
            text = { Text("המעקב והרשאת הגישה לתיקייה יוסרו. הקבצים עצמם לא יימחקו.") },
            confirmButton = { TextButton(onClick = { vm.removeFolder(fu.folder); toRemove = null }) { Text("הסר") } },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("ביטול") } }
        )
    }
}
