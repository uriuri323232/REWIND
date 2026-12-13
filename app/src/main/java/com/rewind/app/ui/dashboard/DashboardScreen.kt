package com.rewind.app.ui.dashboard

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
import com.rewind.app.domain.models.AppSettings

@Composable
fun DashboardScreen(
    vm: RewindViewModel, settings: AppSettings,
    onSettings: () -> Unit, onHistory: () -> Unit, onAddFolder: () -> Unit, onComingSoon: () -> Unit
) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    val versions by vm.versionCount.collectAsStateWithLifecycle()
    val size by vm.archiveSize.collectAsStateWithLifecycle()
    val lastScan by vm.lastScan.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val limit = settings.storageLimitGb * 1024L * 1024L * 1024L
    val progress = if (limit > 0) (size.toFloat() / limit).coerceIn(0f, 1f) else 0f
    val pad = Modifier.padding(horizontal = 16.dp)

    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ScreenHeader(
                title = "מכונת הזמן של הקבצים", subtitle = "REWIND",
                leading = { LogoMark(44.dp); Spacer(Modifier.width(12.dp)) },
                trailing = { IconButton(onClick = onSettings) { Icon(RewindIcons.Settings, "הגדרות") } }
            )
        }
        item {
            RewindCard(pad.fillMaxWidth()) {
                Text("מצב המערכת", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (folders.isEmpty()) "אין עדיין תיקיות במעקב" else "מוכן. מנוע המעקב יופעל בשלב הבא",
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    Stat("סריקה אחרונה", lastScan?.let { formatDateTime(it) } ?: "טרם בוצעה", Modifier.weight(1.4f))
                    Stat("תיקיות", folders.size.toString(), Modifier.weight(1f))
                    Stat("גרסאות", versions.toString(), Modifier.weight(1f))
                }
            }
        }
        item {
            RewindCard(pad.fillMaxWidth()) {
                Text("נפח אחסון", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Stat("נפח הארכיון", formatSize(size), Modifier.weight(1f))
                    Stat("פנוי מתוך ${settings.storageLimitGb} GB", formatSize((limit - size).coerceAtLeast(0)), Modifier.weight(1f))
                }
            }
        }
        item {
            Column(pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("פעולות מהירות", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("הוספת תיקייה למעקב", RewindIcons.Add, onAddFolder, Modifier.weight(1f))
                    ActionTile("סריקה ידנית", RewindIcons.Refresh, onComingSoon, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("יצירת נקודת שחזור", RewindIcons.Check, onComingSoon, Modifier.weight(1f))
                    ActionTile("צפייה בהיסטוריה", RewindIcons.History, onHistory, Modifier.weight(1f))
                }
            }
        }
        item {
            RewindCard(pad.fillMaxWidth()) {
                Text("פעילות אחרונה", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (recent.isEmpty()) {
                    EmptyState(RewindIcons.History, "אין עדיין פעילות", "אחרי שתוסיף תיקייה ויתבצעו סריקות, האירועים יופיעו כאן.")
                } else recent.forEach { EventRow(it) }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ActionTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier) {
    RewindCard(modifier, onClick) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
