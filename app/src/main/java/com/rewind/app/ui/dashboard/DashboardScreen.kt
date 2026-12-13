package com.rewind.app.ui.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.rewind.app.domain.models.AppSettings
import com.rewind.app.domain.models.ScanInterval
import com.rewind.app.ui.MainViewModel
import com.rewind.app.ui.Nav
import com.rewind.app.ui.components.*
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize

@Composable
fun DashboardScreen(vm: MainViewModel, settings: AppSettings, nav: Nav) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val points by vm.restorePoints.collectAsStateWithLifecycle()
    val progress by vm.scanProgress.collectAsStateWithLifecycle()
    val pending by vm.manualPending.collectAsStateWithLifecycle()
    val periodic by vm.periodicState.collectAsStateWithLifecycle()
    var details by remember { mutableStateOf<com.rewind.app.data.entities.TimelineEvent?>(null) }

    val limit = settings.storageLimitBytes
    val usage = if (limit > 0) (stats.archiveSize.toFloat() / limit).coerceIn(0f, 1f) else 0f
    val pad = Modifier.padding(horizontal = 16.dp)

    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ScreenHeader(
                title = "REWIND", subtitle = "מכונת הזמן של הקבצים",
                leading = { LogoMark(44.dp); Spacer(Modifier.width(12.dp)) },
                trailing = { Row { TextButton(onClick = { nav.open("guide") }) { Text("מדריך") }; IconButton(onClick = { nav.open("settings") }) { Icon(RewindIcons.Settings, "הגדרות") } } }
            )
        }
        progress?.let { p -> item { ScanProgressCard(p, vm::cancelScan, pad) } }

        // מצב המערכת
        item {
            val color = when (health.level) { 0 -> Success; 1 -> Warning; else -> MaterialTheme.colorScheme.error }
            RewindCard(pad.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (health.level == 0) RewindIcons.Shield else RewindIcons.Warning, null, tint = color)
                    Spacer(Modifier.width(10.dp))
                    Text(health.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = color)
                }
                health.issues.forEach {
                    Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    Stat("תיקיות", stats.folders.toString(), Modifier.weight(1f))
                    Stat("קבצים שנבדקו", stats.files.toString(), Modifier.weight(1f))
                    Stat("גרסאות", stats.versions.toString(), Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Stat("שינויים היום", stats.changesToday.toString(), Modifier.weight(1f))
                    Stat("סריקה אחרונה", stats.lastScan?.let { formatDateTime(it) } ?: "טרם בוצעה", Modifier.weight(2f))
                }
                Spacer(Modifier.height(8.dp))
                val schedule = when {
                    progress != null -> "סריקה פעילה עכשיו"
                    pending -> "סריקה ממתינה לביצוע"
                    settings.scanInterval == ScanInterval.MANUAL -> "סריקה ידנית בלבד"
                    periodic == WorkInfo.State.ENQUEUED -> "סריקה תקופתית: ${settings.scanInterval.label} (Android עשוי לדחות)"
                    else -> "סריקה תקופתית: ${settings.scanInterval.label}"
                }
                Text(schedule, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }

        item {
            Button(
                onClick = { vm.createRestorePoint() },
                modifier = pad.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(RewindIcons.Restore, null)
                Spacer(Modifier.width(10.dp))
                Text("צור נקודת שחזור עכשיו", style = MaterialTheme.typography.titleMedium)
            }
        }

        item {
            Row(pad, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionTile("סריקה ידנית", RewindIcons.Refresh, { vm.scanAll() }, Modifier.weight(1f))
                ActionTile("הוספת תיקייה", RewindIcons.Add, nav.pickFolder, Modifier.weight(1f))
            }
        }

        // נפח אחסון
        item {
            RewindCard(pad.fillMaxWidth(), onClick = { nav.open("storage") }) {
                SectionTitle("נפח אחסון")
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { usage }, modifier = Modifier.fillMaxWidth().height(8.dp), strokeCap = StrokeCap.Round,
                    color = if (usage > 0.9f) Warning else MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                Text("${formatSize(stats.archiveSize)} מתוך ${formatSize(limit)} • לניהול וניקוי", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            Row(pad, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RewindCard(Modifier.weight(1f), onClick = { nav.tab("folders") }) {
                    Icon(RewindIcons.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text("תיקיות במעקב", fontWeight = FontWeight.Medium)
                    Text("${stats.folders}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                RewindCard(Modifier.weight(1f), onClick = { nav.tab("restore") }) {
                    Icon(RewindIcons.Restore, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text("נקודות שחזור", fontWeight = FontWeight.Medium)
                    Text("${points.size}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            RewindCard(pad.fillMaxWidth(), onClick = { nav.open("backups") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(RewindIcons.Storage, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("מרכז גיבויים", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                }
            }
        }

        item {
            RewindCard(pad.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("פעילות אחרונה", Modifier.weight(1f))
                    TextButton(onClick = { nav.tab("timeline") }) { Text("הכול") }
                }
                if (recent.isEmpty()) {
                    EmptyState(RewindIcons.History, "אין עדיין פעילות", "אחרי הוספת תיקייה והסריקה הראשונה, השינויים יופיעו כאן.")
                } else recent.forEach { e -> EventRow(e, onClick = { details = e }) }
            }
        }
    }

    details?.let { e -> EventDetailsDialog(e, { details = null }, onOpenFile = { nav.file(it) }) }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ActionTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    RewindCard(modifier, onClick) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
