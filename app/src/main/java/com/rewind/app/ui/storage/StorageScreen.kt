package com.rewind.app.ui.storage

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rewind.app.AppContainer
import com.rewind.app.domain.models.AppSettings
import com.rewind.app.engine.ArchiveMaintenance
import com.rewind.app.ui.MainViewModel
import com.rewind.app.ui.Nav
import com.rewind.app.ui.appViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize
import com.rewind.app.utils.friendlyError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StorageViewModel(private val c: AppContainer) : ViewModel() {
    val archiveSize = c.versions.observeArchiveSize().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)
    val plan = MutableStateFlow<ArchiveMaintenance.CleanupPlan?>(null)
    val report = MutableStateFlow<ArchiveMaintenance.IntegrityReport?>(null)
    val busy = MutableStateFlow(false)

    fun freeDeviceSpace(): Long = c.archive.freeSpace()

    fun preview() = viewModelScope.launch {
        busy.value = true
        try { plan.value = c.maintenance.planCleanup(c.settings.settings.first()) }
        catch (e: Exception) { c.notify("חישוב הניקוי נכשל: ${friendlyError(e)}") }
        finally { busy.value = false }
    }

    fun execute() {
        val p = plan.value ?: return
        plan.value = null
        c.appScope.launch {
            try { c.notify(c.maintenance.executeCleanup(p)) } catch (e: Exception) { c.notify("הניקוי נכשל: ${friendlyError(e)}") }
        }
    }

    fun checkIntegrity() {
        c.appScope.launch {
            try { report.value = c.maintenance.integrityCheck() } catch (e: Exception) { c.notify("בדיקת התקינות נכשלה: ${friendlyError(e)}") }
        }
    }

    fun deleteOrphans() {
        val r = report.value ?: return
        c.appScope.launch {
            val n = c.maintenance.deleteOrphans(r.orphanPaths)
            report.value = r.copy(orphanPaths = emptyList(), orphanBytes = 0)
            c.notify("נמחקו $n קבצים יתומים מהארכיון")
        }
    }
}

@Composable
fun StorageScreen(main: MainViewModel, settings: AppSettings, nav: Nav) {
    val vm = appViewModel { StorageViewModel(it) }
    val size by vm.archiveSize.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val report by vm.report.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var confirmOrphans by remember { mutableStateOf(false) }
    val limit = settings.storageLimitBytes
    val free = remember(size) { vm.freeDeviceSpace() }

    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { BackHeader("ניהול נפח אחסון", null, nav.back) }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                SectionTitle("ארכיון הגרסאות")
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { if (limit > 0) (size.toFloat() / limit).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(8.dp), strokeCap = StrokeCap.Round
                )
                Spacer(Modifier.height(8.dp))
                InfoRow("נפח בשימוש", formatSize(size))
                InfoRow("מגבלה", formatSize(limit))
                InfoRow("פנוי במכשיר", formatSize(free))
                InfoRow("גרסאות לקובץ (בניקוי)", "${settings.versionsPerFile}")
                InfoRow("שמירת גרסאות", if (settings.retentionDays == 0) "ללא הגבלת זמן" else "${settings.retentionDays} ימים")
                InfoRow("גודל קובץ מרבי לשמירה", "${settings.maxFileSizeMb}MB")
                Text(
                    "את המגבלות משנים בהגדרות. כל תוכן נשמר פעם אחת בלבד, גם אם הוא מופיע בכמה קבצים או גרסאות.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { nav.open("settings") }) { Text("להגדרות") }
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                SectionTitle("ניקוי גרסאות ישנות")
                Text(
                    "הניקוי לא מתבצע מעצמו. קודם מוצגת רשימה של מה שיימחק, ורק אחרי אישור הוא מתבצע. " +
                        "לעולם לא נמחקות: הגרסה האחרונה של קובץ, גרסאות וקבצים שסומנו כחשובים, וגרסאות שבנקודות שחזור.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = { vm.preview() }, enabled = !busy) { Text(if (busy) "מחשב…" else "הצג מה אפשר לנקות") }
            }
        }
        plan?.let { p ->
            item {
                RewindCard(Modifier.fillMaxWidth()) {
                    SectionTitle(if (p.items.isEmpty()) "אין מה לנקות" else "יימחקו ${p.items.size} גרסאות")
                    InfoRow("נפח שיתפנה", formatSize(p.bytesFreed))
                    InfoRow("גרסאות מוגנות", "${p.protectedCount}")
                    if (p.stillOverLimit) Text("גם אחרי הניקוי הארכיון יישאר מעל המגבלה (השאר מוגן). שקול להגדיל את המגבלה.", color = Warning, style = MaterialTheme.typography.bodySmall)
                    if (p.items.isNotEmpty()) {
                        Row {
                            Button(onClick = { vm.execute() }) { Text("מחק ${p.items.size} גרסאות") }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { vm.plan.value = null }) { Text("ביטול") }
                        }
                    }
                }
            }
            items(p.items.take(300), key = { it.version.id }) { cnd ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("${cnd.version.fileName} • גרסה ${cnd.version.versionNumber}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text("${formatDateTime(cnd.version.createdAt)} • ${cnd.reason}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(formatSize(cnd.version.size), style = MaterialTheme.typography.labelMedium)
                }
            }
            if (p.items.size > 300) item { Text("ועוד ${p.items.size - 300} גרסאות…", style = MaterialTheme.typography.bodySmall) }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                SectionTitle("בדיקת תקינות ארכיון")
                Text(
                    "מחשבת מחדש SHA-256 לכל עותק שמור ומשווה לערך המקורי, ומאתרת עותקים חסרים או פגומים וקבצים יתומים.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = { vm.checkIntegrity() }) { Text("הרץ בדיקת תקינות") }
                report?.let { r ->
                    Spacer(Modifier.height(8.dp))
                    InfoRow("עותקים שנבדקו", "${r.checked}")
                    InfoRow("תקינים", "${r.ok}", Success)
                    InfoRow("פגומים", "${r.corrupt}", if (r.corrupt > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    InfoRow("חסרים", "${r.missing}", if (r.missing > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    InfoRow("קבצים יתומים", "${r.orphanPaths.size} (${formatSize(r.orphanBytes)})")
                    if (r.corrupt + r.missing > 0) {
                        Text(
                            "גרסאות פגומות או חסרות סומנו ולא ישוחזרו. אם הקובץ המקורי עדיין קיים ולא השתנה, \"בדיקה מעמיקה\" תשמור לו עותק תקין מחדש.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = { main.scanAll(deep = true) }) { Text("הרץ בדיקה מעמיקה") }
                    }
                    if (r.orphanPaths.isNotEmpty()) TextButton(onClick = { confirmOrphans = true }) { Text("מחק קבצים יתומים") }
                }
            }
        }
    }
    if (confirmOrphans) {
        ConfirmDialog(
            "למחוק קבצים יתומים?",
            "אלה עותקים בארכיון שאף גרסה לא מצביעה עליהם (למשל שאריות מהפסקת חשמל או מהיסטוריה שנמחקה). המחיקה לא משפיעה על גרסאות קיימות.",
            "מחק", { vm.deleteOrphans() }, { confirmOrphans = false }, destructive = true
        )
    }
}
