package com.rewind.app.ui.settings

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
import androidx.compose.ui.platform.LocalContext
import com.rewind.app.domain.models.*

@Composable
fun SettingsScreen(vm: RewindViewModel, s: AppSettings, onBack: () -> Unit, onMessage: (String) -> Unit) {
    var dialog by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val version = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "?" } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("הגדרות", leading = { IconButton(onClick = onBack) { Icon(RewindIcons.Back, "חזרה") } })
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                RewindCard(Modifier.fillMaxWidth()) {
                    SettingRow("מצב תצוגה", s.themeMode.label) { dialog = "theme" }
                    SettingRow("שפת ממשק", "עברית") { onMessage("שפות נוספות יתווספו בשלב הבא") }
                    SettingRow("תדירות סריקה", s.scanInterval.label) { dialog = "scan" }
                    SettingRow("מגבלת אחסון", "${s.storageLimitGb} GB") { dialog = "limit" }
                    SettingRow("גרסאות לשמירה לכל קובץ", s.versionsToKeep.toString()) { dialog = "keep" }
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("התראות", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = s.notifications, onCheckedChange = { vm.setNotifications(it) })
                    }
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                RewindCard(Modifier.fillMaxWidth()) {
                    Text("מידע על האפליקציה", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("REWIND, מכונת הזמן של הקבצים. פועלת ללא אינטרנט, ללא שרתים וללא שירותי ענן.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("גרסה: $version", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    when (dialog) {
        "theme" -> ChoiceDialog("מצב תצוגה", ThemeMode.entries, s.themeMode, { it.label }, { vm.setTheme(it) }) { dialog = null }
        "scan" -> ChoiceDialog("תדירות סריקה", ScanInterval.entries, s.scanInterval, { it.label }, { vm.setScanInterval(it) }) { dialog = null }
        "limit" -> ChoiceDialog("מגבלת אחסון", listOf(1, 2, 5, 10, 20, 50), s.storageLimitGb, { "$it GB" }, { vm.setStorageLimit(it) }) { dialog = null }
        "keep" -> ChoiceDialog("גרסאות לשמירה", listOf(3, 5, 10, 20, 50), s.versionsToKeep, { it.toString() }, { vm.setVersionsToKeep(it) }) { dialog = null }
    }
}
