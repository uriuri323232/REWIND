package com.rewind.app.ui.versions

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rewind.app.data.entities.FileVersion
import com.rewind.app.engine.TextDiff
import com.rewind.app.ui.Nav
import com.rewind.app.ui.appViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize

@Composable
fun CompareScreen(a: Long, b: Long, nav: Nav) {
    val vm = appViewModel(key = "cmp_${a}_$b") { CompareViewModel(it, a, b) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        BackHeader("השוואת גרסאות", null, nav.back)
        when (val s = state) {
            CompareState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            is CompareState.Error -> EmptyState(RewindIcons.Warning, "לא ניתן להשוות", s.message)
            is CompareState.Text -> TextCompare(s)
            is CompareState.Image -> ImageCompare(s)
            is CompareState.Unsupported -> {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    VersionInfoCard(s.a) { vm.openExternally(context, s.a) }
                    VersionInfoCard(s.b) { vm.openExternally(context, s.b) }
                    Text(
                        if (s.a.sha256 == s.b.sha256) "ה-Hash זהה: התוכן של שתי הגרסאות זהה לחלוטין."
                        else "ה-Hash שונה: התוכן של הגרסאות שונה.",
                        fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun VersionInfoCard(v: FileVersion, onOpen: () -> Unit) {
    RewindCard(Modifier.fillMaxWidth()) {
        Text("גרסה ${v.versionNumber}", fontWeight = FontWeight.SemiBold)
        InfoRow("נשמרה", formatDateTime(v.createdAt))
        InfoRow("גודל", formatSize(v.size))
        InfoRow("סוג", v.mimeType ?: "לא ידוע")
        Text("SHA-256: ${v.sha256}", style = MaterialTheme.typography.labelSmall)
        TextButton(onClick = onOpen) { Text("פתח באמצעות אפליקציה מתאימה") }
    }
}

private val AddedBg = Color(0x3334D399)
private val RemovedBg = Color(0x33F87171)
private val ChangedBg = Color(0x33FBBF24)

@Composable
private fun TextCompare(s: CompareState.Text) {
    var onlyChanges by remember { mutableStateOf(true) }
    val lines = remember(s, onlyChanges) { if (onlyChanges) s.diff.lines.filter { it.kind != TextDiff.Kind.SAME } else s.diff.lines }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("גרסה ${s.a.versionNumber} (${formatDateTime(s.a.createdAt)}) ← גרסה ${s.b.versionNumber} (${formatDateTime(s.b.createdAt)})", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill("נוספו ${s.diff.added}", Success)
                StatusPill("נמחקו ${s.diff.removed}", Color(0xFFF87171))
                StatusPill("שונו ${s.diff.changed}", Warning)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("הצג שינויים בלבד", Modifier.weight(1f))
                Switch(checked = onlyChanges, onCheckedChange = { onlyChanges = it })
            }
        }
        if (lines.isEmpty()) {
            EmptyState(RewindIcons.Check, "אין הבדלים בשורות", "התוכן של שתי הגרסאות זהה ברמת השורות.")
        } else {
            // תוכן הקבצים מוצג בכיוון הטקסט שלו; LTR לקוד ואנגלית, Android מיישר עברית לפי התוכן.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(lines) { l -> DiffLine(l) }
                }
            }
        }
    }
}

@Composable
private fun DiffLine(l: TextDiff.Line) {
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    @Composable
    fun row(bg: Color, sign: String, no: Int?, text: String?) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text((no?.toString() ?: "").padStart(4), style = mono, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(" $sign ", style = mono, fontWeight = FontWeight.Bold)
            Text(text ?: "", style = mono)
        }
    }
    when (l.kind) {
        TextDiff.Kind.SAME -> row(Color.Transparent, " ", l.newNo, l.newText)
        TextDiff.Kind.ADDED -> row(AddedBg, "+", l.newNo, l.newText)
        TextDiff.Kind.REMOVED -> row(RemovedBg, "-", l.oldNo, l.oldText)
        TextDiff.Kind.CHANGED -> Column {
            row(ChangedBg, "~", l.oldNo, l.oldText)
            row(AddedBg, "→", l.newNo, l.newText)
        }
    }
}

@Composable
private fun ImageCompare(s: CompareState.Image) {
    // זום והזזה משותפים לשתי התמונות, כדי להשוות את אותו אזור.
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    fun applyZoom(z: Float, pan: Offset) {
        scale = (scale * z).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(s.a to s.imgA, s.b to s.imgB).forEach { (v, img) ->
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text("גרסה ${v.versionNumber}", fontWeight = FontWeight.SemiBold)
                    Text("${formatDateTime(v.createdAt)} • ${formatSize(v.size)}", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(4.dp))
                    ZoomImage(img, scale, offset, Modifier.weight(1f).fillMaxWidth()) { z, p -> applyZoom(z, p) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { applyZoom(1f / 1.5f, Offset.Zero) }) { Text("הקטן") }
            Text("  ${(scale * 100).toInt()}%  ")
            OutlinedButton(onClick = { applyZoom(1.5f, Offset.Zero) }) { Text("הגדל") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { scale = 1f; offset = Offset.Zero }) { Text("איפוס") }
        }
    }
}

@Composable
private fun ZoomImage(img: ImageBitmap, scale: Float, offset: Offset, modifier: Modifier, onGesture: (Float, Offset) -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clipToBounds()
            .pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> onGesture(zoom, pan) } }
    ) {
        Image(
            bitmap = img, contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
            }
        )
    }
}
