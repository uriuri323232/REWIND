package com.rewind.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rewind.app.domain.models.*
import com.rewind.app.ui.MainViewModel
import com.rewind.app.ui.Nav
import com.rewind.app.ui.components.*
import com.rewind.app.ui.guide.CreditBanner
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(vm: MainViewModel, s: AppSettings, nav: Nav) {
    var dialog by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val repo = vm.c.settings
    val ctx = LocalContext.current
    val version = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "?" } }

    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { BackHeader("הגדרות", null, nav.back) }
        item {
            RewindCard(Modifier.fillMaxWidth(), onClick = { nav.open("guide") }) {
                Text("📖 מדריך שימוש", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("איך מתחילים, איך משחזרים קובץ, ומה כל אפשרות עושה", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                SectionTitle("תצוגה")
                SettingRow("מצב תצוגה", s.themeMode.label) { dialog = "theme" }
                SettingRow("שפת ממשק", "עברית") { dialog = "lang" }
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                SectionTitle("סריקה")
                SettingRow("תדירות סריקה", s.scanInterval.label) { dialog = "scan" }
                Text(
                    "Android אינו מבטיח שעה מדויקת: הסריקה התקופתית עשויה להידחות בגלל חיסכון בסוללה. " +
                        "לכן מחיקה מזוהה בסריקה הבאה ולא ברגע שהתרחשה. תמיד אפשר להריץ סריקה ידנית.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ToggleRow("דלג על קבצים זמניים (מהיר יותר)", s.skipTempFiles) { scope.launch { repo.setSkipTempFiles(it) } }
                ToggleRow("סריקה אוטומטית רק בזמן טעינה", s.scanOnlyWhenCharging) { scope.launch { repo.setScanOnlyWhenCharging(it) } }
                SettingRow("דלג על קבצים גדולים מ…", if (s.skipAboveMb == 0) "כבוי" else "${s.skipAboveMb}MB") { dialog = "skipabove" }
                ToggleRow("דלג על קבצים נסתרים", s.skipHiddenFiles) { scope.launch { repo.setSkipHiddenFiles(it) } }
                TextButton(onClick = { vm.scanAll(deep = true) }) { Text("בדיקה מעמיקה עכשיו (Hash לכל הקבצים)") }
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                SectionTitle("אחסון וגרסאות")
                SettingRow("מגבלת נפח לארכיון", limitLabel(s.storageLimitMb)) { dialog = "limit" }
                SettingRow("גרסאות לשמירה לכל קובץ", "${s.versionsPerFile}") { dialog = "keep" }
                SettingRow("כמה זמן לשמור גרסאות", if (s.retentionDays == 0) "ללא הגבלה" else "${s.retentionDays} ימים") { dialog = "retention" }
                SettingRow("גודל קובץ מרבי לשמירת עותק", "${s.maxFileSizeMb}MB") { dialog = "maxfile" }
                Text(
                    "גרסאות וקבצים שסומנו כחשובים, וגרסאות שבנקודות שחזור, תמיד מוגנים מניקוי. הניקוי מתבצע רק אחרי שאישרת את הרשימה.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { nav.open("storage") }) { Text("ניהול נפח, ניקוי ובדיקת תקינות ארכיון") }
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                SectionTitle("נתונים")
                TextButton(onClick = { nav.open("backups") }) { Text("גיבוי וייצוא נתונים") }
                TextButton(onClick = { dialog = "reset" }) { Text("שחזור הגדרות ברירת מחדל") }
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                Text("מידע על האפליקציה", fontWeight = FontWeight.SemiBold)
                Text(
                    "REWIND, מכונת הזמן של הקבצים. פועלת ללא אינטרנט (אין לה הרשאת רשת בכלל), ללא שרתים, ללא חשבון וללא מעקב. " +
                        "כל הנתונים והעותקים נשמרים רק במכשיר. האפליקציה רואה רק תיקיות שבחרת.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text("גרסה: $version", color = MaterialTheme.colorScheme.primary)
            }
        }
        item { CreditBanner() }
    }

    when (dialog) {
        "theme" -> ChoiceDialog("מצב תצוגה", ThemeMode.entries, s.themeMode, { it.label }, { scope.launch { repo.setThemeMode(it) } }) { dialog = null }
        "lang" -> ChoiceDialog("שפת ממשק", listOf("עברית"), "עברית", { it }, { }) { dialog = null }
        "scan" -> ChoiceDialog("תדירות סריקה", ScanInterval.entries, s.scanInterval, { it.label }, { scope.launch { repo.setScanInterval(it) } }) { dialog = null }
        "limit" -> {
            val presets = listOf(250, 500, 1024, 2048)
            ChoiceDialog(
                "מגבלת נפח", presets + -1, if (s.storageLimitMb in presets) s.storageLimitMb else -1,
                { if (it == -1) "מותאם אישית…" else limitLabel(it) },
                { v ->
                    if (v == -1) {
                        dialog = "limit_custom"
                    } else {
                        scope.launch { repo.setStorageLimitMb(v) }
                    }
                    Unit
                }
            ) { if (dialog == "limit") dialog = null }
        }
        "limit_custom" -> NumberInputDialog("מגבלה מותאמת (MB)", "MB", s.storageLimitMb, 50..500_000, { v -> scope.launch { repo.setStorageLimitMb(v) } }) { dialog = null }
        "keep" -> ChoiceDialog("גרסאות לכל קובץ", listOf(3, 5, 10, 20, 50, 100), s.versionsPerFile, { "$it" }, { scope.launch { repo.setVersionsPerFile(it) } }) { dialog = null }
        "retention" -> ChoiceDialog(
            "כמה זמן לשמור גרסאות", listOf(0, 7, 30, 90, 180, 365), s.retentionDays,
            { if (it == 0) "ללא הגבלה" else "$it ימים" }, { scope.launch { repo.setRetentionDays(it) } }
        ) { dialog = null }
        "maxfile" -> ChoiceDialog("גודל קובץ מרבי", listOf(10, 50, 100, 250, 500, 1024), s.maxFileSizeMb, { "${it}MB" }, { scope.launch { repo.setMaxFileSizeMb(it) } }) { dialog = null }
        "skipabove" -> ChoiceDialog("דלג על קבצים גדולים מ…", listOf(0, 100, 250, 500, 1024, 2048), s.skipAboveMb, { if (it == 0) "כבוי (בודק הכול)" else "${it}MB" }, { scope.launch { repo.setSkipAboveMb(it) } }) { dialog = null }
        "reset" -> ConfirmDialog(
            "לשחזר הגדרות ברירת מחדל?", "ההגדרות יחזרו לברירת המחדל. תיקיות, גרסאות והיסטוריה לא ייפגעו.", "שחזר",
            { scope.launch { repo.reset(); vm.notify("ההגדרות שוחזרו לברירת המחדל") } }, { dialog = null }
        )
    }
}

private fun limitLabel(mb: Int): String = if (mb >= 1024 && mb % 1024 == 0) "${mb / 1024}GB" else "${mb}MB"

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
