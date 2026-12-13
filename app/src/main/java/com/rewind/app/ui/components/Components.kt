package com.rewind.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rewind.app.data.entities.TimelineEvent
import com.rewind.app.domain.models.EventType
import com.rewind.app.domain.models.OperationProgress
import com.rewind.app.domain.models.ScanProgress
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatTime

val Success = Color(0xFF34D399)
val Warning = Color(0xFFFBBF24)

@Composable
fun RewindCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    val shape = RoundedCornerShape(20.dp)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors) {
            Column(Modifier.padding(16.dp), content = content)
        }
    } else {
        Card(modifier = modifier, shape = shape, colors = colors) {
            Column(Modifier.padding(16.dp), content = content)
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
fun BackHeader(title: String, subtitle: String? = null, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    ScreenHeader(title, subtitle, leading = { IconButton(onClick = onBack) { Icon(RewindIcons.Back, "חזרה") } }, trailing = trailing)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
fun LogoMark(size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(Color(0xFF0E7490), Color(0xFF22D3EE)))),
        contentAlignment = Alignment.Center
    ) {
        Icon(RewindIcons.History, null, tint = Color(0xFF04202A), modifier = Modifier.size(size * 0.62f))
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

fun eventColor(type: EventType?): Color = when (type) {
    EventType.FILE_DELETED, EventType.SCAN_FAILED, EventType.RESTORE_FAILED, EventType.PERMISSION_LOST -> Color(0xFFF87171)
    EventType.FILE_MODIFIED, EventType.VERSION_SKIPPED -> Warning
    EventType.FILE_CREATED, EventType.RESTORE_COMPLETED, EventType.RESTORE_POINT_CREATED, EventType.BACKUP_COMPLETED -> Success
    else -> Color(0xFF22D3EE)
}

@Composable
fun EventRow(e: TimelineEvent, showDate: Boolean = false, onClick: (() -> Unit)? = null) {
    val type = EventType.from(e.eventType)
    val mod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(mod.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(eventColor(type)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                e.fileName ?: (type?.label ?: e.eventType),
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(type?.label, e.folderName).joinToString("  •  ")
            Text(meta, style = MaterialTheme.typography.labelMedium, color = eventColor(type))
            if (onClick == null && e.description.isNotBlank()) {
                Text(e.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (showDate) formatDateTime(e.createdAt) else formatTime(e.createdAt),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun EventDetailsDialog(e: TimelineEvent, onDismiss: () -> Unit, onOpenFile: ((Long) -> Unit)?) {
    val type = EventType.from(e.eventType)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(type?.label ?: e.eventType) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoRow("תאריך ושעה", formatDateTime(e.createdAt))
                e.fileName?.let { InfoRow("קובץ", it) }
                e.folderName?.let { InfoRow("תיקייה", it) }
                Text(e.description, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("סגור") } },
        dismissButton = {
            val fid = e.fileId
            if (fid != null && onOpenFile != null) {
                TextButton(onClick = { onDismiss(); onOpenFile(fid) }) { Text("לגרסאות הקובץ") }
            }
        }
    )
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(0.42f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.58f), style = MaterialTheme.typography.bodySmall, color = valueColor)
    }
}

@Composable
fun StatusPill(text: String, color: Color) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 3.dp)
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = color) }
}

@Composable
fun ScanProgressCard(p: ScanProgress, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    RewindCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("סריקה פעילה", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    buildString {
                        append(p.phase)
                        if (p.folderName.isNotBlank()) append(" • ${p.folderName}")
                        if (p.folderCount > 1) append(" (${p.folderIndex}/${p.folderCount})")
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onCancel) { Text("ביטול") }
        }
        Spacer(Modifier.height(8.dp))
        if (p.total > 0) {
            LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text("${p.done} מתוך ${p.total}" + (p.currentFile?.let { " • $it" } ?: ""), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun OperationDialog(op: OperationProgress) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text(op.title) },
        text = {
            Column {
                if (op.total > 0) LinearProgressIndicator(progress = { op.done.toFloat() / op.total }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text(
                    (if (op.total > 0) "${op.done} מתוך ${op.total}" else "") + (op.detail?.let { " • $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = { }
    )
}

@Composable
fun ConfirmDialog(
    title: String, body: String, confirmText: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    destructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmText, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } }
    )
}

@Composable
fun <T> ChoiceDialog(
    title: String, options: List<T>, selected: T?, label: (T) -> String,
    onSelect: (T) -> Unit, onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { o ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onSelect(o); onDismiss() }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = o == selected, onClick = { onSelect(o); onDismiss() })
                        Text(label(o))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("סגור") } }
    )
}

@Composable
fun NumberInputDialog(
    title: String, hint: String, initial: Int, range: IntRange, onConfirm: (Int) -> Unit, onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial.toString()) }
    val value = text.toIntOrNull()
    val valid = value != null && value in range
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { s -> text = s.filter { it.isDigit() }.take(6) },
                    singleLine = true, label = { Text(hint) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                if (!valid) Text("יש להזין מספר בין ${range.first} ל-${range.last}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onConfirm(value!!); onDismiss() }) { Text("שמור") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } }
    )
}

@Composable
fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    }
}
