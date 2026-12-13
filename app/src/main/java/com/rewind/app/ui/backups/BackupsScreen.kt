package com.rewind.app.ui.backups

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

@Composable
fun BackupsScreen(vm: RewindViewModel, onComingSoon: () -> Unit) {
    val backups by vm.backups.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("מרכז גיבויים")
        Button(onClick = onComingSoon, Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(RewindIcons.Add, null); Spacer(Modifier.width(8.dp)); Text("צור גיבוי")
        }
        if (backups.isEmpty()) {
            EmptyState(RewindIcons.Storage, "אין גיבויים", "מנגנון הגיבוי יתווסף בשלב הבא. עד אז לא נוצרים גיבויים.")
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(backups, key = { it.id }) { b ->
                    RewindCard(Modifier.fillMaxWidth()) {
                        Text(b.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${formatDateTime(b.createdAt)}  •  ${formatSize(b.size)}", style = MaterialTheme.typography.bodySmall)
                        Text("סוג: ${b.type}  •  תקינות: ${b.status}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
