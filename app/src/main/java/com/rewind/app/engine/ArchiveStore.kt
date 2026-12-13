package com.rewind.app.engine

import android.content.Context
import android.os.StatFs
import com.rewind.app.engine.HashEngine.toHex
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * ארכיון העותקים, בתוך האחסון הפרטי של האפליקציה:
 *
 *   REWIND/
 *     Archives/Documents|Images|Other/<2 תווים>/<sha256>   ← כל תוכן נשמר פעם אחת בלבד
 *     tmp/                                                  ← העתקות בתהליך (.part)
 *     Exports/, Backups/, Logs/                             ← לשלבים הבאים
 *
 * כתיבת עותק היא "אטומית ככל האפשר": כותבים לקובץ זמני, מסנכרנים לדיסק, קוראים אותו שוב
 * ומוודאים SHA-256, ורק אז משנים את שמו לשם הסופי. קובץ סופי תמיד שלם.
 */
class ArchiveStore(context: Context) {
    val root = File(context.filesDir, "REWIND")
    val archivesDir = File(root, "Archives")
    private val tmpDir = File(root, "tmp")
    val exportCacheDir = File(context.cacheDir, "exports")

    init {
        listOf(archivesDir, tmpDir, File(root, "Backups"), File(root, "Exports"), File(root, "Logs"))
            .forEach { it.mkdirs() }
    }

    class Staged(val temp: File, val sha256: String, val size: Long)

    fun fileFor(relPath: String): File = File(root, relPath)

    fun newRelPath(sha: String, category: String): String = "Archives/$category/${sha.substring(0, 2)}/$sha"

    fun freeSpace(): Long = try { StatFs(root.path).availableBytes } catch (e: Exception) { Long.MAX_VALUE }

    /** קריאה מהמקור, חישוב Hash וכתיבה לקובץ זמני במעבר אחד. */
    suspend fun stage(input: InputStream): Staged {
        tmpDir.mkdirs()
        val temp = File.createTempFile("stg", ".part", tmpDir)
        try {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(HashEngine.BUFFER)
            var total = 0L
            FileOutputStream(temp).use { out ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    out.write(buf, 0, n)
                    total += n
                    currentCoroutineContext().ensureActive()
                }
                out.flush()
                out.fd.sync()
            }
            return Staged(temp, md.digest().toHex(), total)
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }

    fun discard(staged: Staged) {
        if (staged.temp.exists()) staged.temp.delete()
    }

    /**
     * מעביר עותק זמני למקומו הקבוע. מחזיר את מספר הבתים שנוספו לארכיון
     * (0 אם עותק תקין עם אותו Hash כבר קיים — אין כפילויות).
     * עותק קיים פגום מוחלף בעותק התקין החדש.
     */
    suspend fun commit(staged: Staged, relPath: String): Long {
        val dest = fileFor(relPath)
        if (dest.exists()) {
            val ok = try { HashEngine.sha256(dest) == staged.sha256 } catch (e: IOException) { false }
            if (ok) { discard(staged); return 0 }
            dest.delete()
        }
        val check = HashEngine.sha256(staged.temp)
        if (check != staged.sha256) {
            discard(staged)
            throw IOException("העותק שנכתב לארכיון אינו תואם למקור (בדיקת SHA-256 נכשלה)")
        }
        dest.parentFile?.mkdirs()
        if (!staged.temp.renameTo(dest)) {
            discard(staged)
            throw IOException("לא ניתן היה להעביר את העותק למקומו בארכיון")
        }
        return staged.size
    }

    /** קבצי .part ישנים שנשארו מהפסקת חשמל או סגירה. קבצים חדשים (פעולה פעילה) לא נוגעים בהם. */
    fun cleanStaleTemp(olderThanMs: Long = 60 * 60 * 1000L) {
        val cutoff = System.currentTimeMillis() - olderThanMs
        tmpDir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
    }

    /** כל הקבצים הפיזיים בארכיון (נתיב יחסי → גודל). */
    fun listArchiveFiles(): Map<String, Long> {
        val out = HashMap<String, Long>()
        archivesDir.walkTopDown().filter { it.isFile }.forEach {
            out[it.relativeTo(root).path.replace(File.separatorChar, '/')] = it.length()
        }
        return out
    }

    companion object {
        private val docExt = setOf("pdf", "doc", "docx", "odt", "rtf", "txt", "md", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "json", "xml", "html", "htm")

        fun category(mime: String?, name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                mime?.startsWith("image/") == true -> "Images"
                mime?.startsWith("text/") == true || ext in docExt -> "Documents"
                else -> "Other"
            }
        }
    }
}
