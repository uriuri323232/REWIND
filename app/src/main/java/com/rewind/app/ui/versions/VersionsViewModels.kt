package com.rewind.app.ui.versions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rewind.app.AppContainer
import com.rewind.app.data.entities.FileListItem
import com.rewind.app.data.entities.FileRecord
import com.rewind.app.data.entities.FileVersion
import com.rewind.app.engine.RestoreEngine
import com.rewind.app.engine.TextDiff
import com.rewind.app.utils.friendlyError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class VersionsListViewModel(private val c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val importantOnly = MutableStateFlow(false)
    val files: StateFlow<List<FileListItem>> = combine(query, importantOnly) { q, i -> q.trim() to i }
        .flatMapLatest { (q, i) -> c.files.observeList(q, i) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

/** פעולות משותפות על גרסה: שחזור ופתיחה באפליקציה חיצונית. */
open class VersionActionsViewModel(protected val c: AppContainer) : ViewModel() {

    fun restore(versionId: Long, mode: RestoreEngine.Mode) {
        // רץ ב-scope של האפליקציה: יציאה מהמסך לא קוטעת שחזור באמצע.
        c.appScope.launch {
            val r = c.restoreEngine.restoreVersion(versionId, mode)
            c.notify(r.message)
        }
    }

    fun openExternally(context: Context, v: FileVersion) {
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) { c.restoreEngine.verifyBlob(v) }
            if (error != null) { c.notify(error); return@launch }
            val file = try {
                withContext(Dispatchers.IO) {
                    val dir = c.archive.exportCacheDir
                    dir.mkdirs()
                    dir.listFiles()?.forEach { it.delete() } // רק עותק זמני אחד בכל פעם
                    val safe = v.fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    val out = File(dir, "v${v.versionNumber}_$safe")
                    c.archive.fileFor(v.archivePath).copyTo(out, overwrite = true)
                    out
                }
            } catch (e: Exception) { c.notify("לא ניתן להכין את הקובץ לפתיחה: ${friendlyError(e)}"); return@launch }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, v.mimeType ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                c.notify("אין במכשיר אפליקציה שיודעת לפתוח קובץ מסוג זה. אפשר לשמור אותו בשם ולפתוח במקום אחר.")
            }
        }
    }
}

class FileDetailViewModel(c: AppContainer, val fileId: Long) : VersionActionsViewModel(c) {
    val file: StateFlow<FileRecord?> = c.files.observe(fileId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val versions: StateFlow<List<FileVersion>> = c.versions.observeForFile(fileId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val folderName = file.map { f -> f?.let { c.folders.getById(it.folderId)?.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val selected = MutableStateFlow<List<Long>>(emptyList())

    fun toggleSelect(id: Long) {
        val cur = selected.value
        selected.value = when {
            id in cur -> cur - id
            cur.size >= 2 -> listOf(cur.last(), id)
            else -> cur + id
        }
    }

    fun toggleImportantFile(f: FileRecord) = viewModelScope.launch {
        c.files.setImportant(f.id, !f.isImportant)
        c.notify(if (!f.isImportant) "הקובץ סומן כחשוב: הגרסאות שלו מוגנות מניקוי אוטומטי" else "סימון החשיבות הוסר")
    }

    fun toggleImportantVersion(v: FileVersion) = viewModelScope.launch {
        c.versions.setImportant(v.id, !v.isImportant)
    }

    fun createRestorePointForFolder(folderId: Long) {
        com.rewind.app.workers.ScanScheduler.runNow(c.appContext, listOf(folderId), restorePoint = true)
        c.notify("סורק ויוצר נקודת שחזור לתיקייה…")
    }
}

sealed interface CompareState {
    data object Loading : CompareState
    data class Text(val a: FileVersion, val b: FileVersion, val diff: TextDiff.Result) : CompareState
    data class Image(val a: FileVersion, val b: FileVersion, val imgA: ImageBitmap, val imgB: ImageBitmap) : CompareState
    data class Unsupported(val a: FileVersion, val b: FileVersion, val reason: String) : CompareState
    data class Error(val message: String) : CompareState
}

class CompareViewModel(c: AppContainer, private val idA: Long, private val idB: Long) : VersionActionsViewModel(c) {
    val state = MutableStateFlow<CompareState>(CompareState.Loading)

    init { load() }

    private fun load() = viewModelScope.launch(Dispatchers.IO) {
        try {
            val x = c.versions.getById(idA)
            val y = c.versions.getById(idB)
            if (x == null || y == null) { state.value = CompareState.Error("אחת הגרסאות לא נמצאה"); return@launch }
            val (a, b) = if (x.versionNumber <= y.versionNumber) x to y else y to x
            val fa = c.archive.fileFor(a.archivePath)
            val fb = c.archive.fileFor(b.archivePath)
            if (!fa.exists() || !fb.exists()) {
                state.value = CompareState.Unsupported(a, b, "העותק השמור של אחת הגרסאות חסר בארכיון, ולכן אי אפשר להשוות תוכן.")
                return@launch
            }
            state.value = when {
                isText(a) && isText(b) -> {
                    if (fa.length() > MAX_TEXT || fb.length() > MAX_TEXT) {
                        CompareState.Unsupported(a, b, "הקבצים גדולים מדי להשוואת שורות במכשיר. אפשר לפתוח כל גרסה בנפרד.")
                    } else {
                        val diff = TextDiff.diff(fa.readText(Charsets.UTF_8), fb.readText(Charsets.UTF_8))
                        if (diff == null) CompareState.Unsupported(a, b, "יש יותר מדי הבדלים להצגה שורה-שורה במכשיר הזה.")
                        else CompareState.Text(a, b, diff)
                    }
                }
                isImage(a) && isImage(b) -> {
                    val ia = decodeSampled(fa)
                    val ib = decodeSampled(fb)
                    if (ia == null || ib == null) CompareState.Unsupported(a, b, "לא ניתן לפענח את אחת התמונות.")
                    else CompareState.Image(a, b, ia, ib)
                }
                else -> CompareState.Unsupported(a, b, "השוואת תוכן פנימית נתמכת לקובצי טקסט ותמונות בלבד. מוצגים פרטי הגרסאות.")
            }
        } catch (e: OutOfMemoryError) {
            state.value = CompareState.Error("אין מספיק זיכרון להשוואה הזו במכשיר.")
        } catch (e: Exception) {
            state.value = CompareState.Error("ההשוואה נכשלה: ${friendlyError(e)}")
        }
    }

    /** טעינת תמונה מוקטנת, כדי לא לטעון תמונה גדולה במלואה לזיכרון. */
    private fun decodeSampled(f: File, maxSide: Int = 1280): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(f.path, opts)?.asImageBitmap()
    }

    companion object {
        private const val MAX_TEXT = 1024L * 1024L
        private val textExt = setOf(
            "txt", "md", "csv", "tsv", "json", "xml", "html", "htm", "log", "ini", "cfg", "conf", "yaml", "yml",
            "kt", "java", "py", "js", "ts", "css", "sql", "srt", "vtt", "properties", "bat", "sh"
        )
        private val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

        fun isText(v: FileVersion): Boolean =
            v.mimeType?.startsWith("text/") == true || v.fileName.substringAfterLast('.', "").lowercase() in textExt

        fun isImage(v: FileVersion): Boolean =
            v.mimeType?.startsWith("image/") == true || v.fileName.substringAfterLast('.', "").lowercase() in imageExt
    }
}
