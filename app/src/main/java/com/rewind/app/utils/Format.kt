package com.rewind.app.utils

import android.system.ErrnoException
import android.system.OsConstants
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = bytes.toDouble(); var i = -1
    while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
    return String.format(Locale.US, "%.1f %s", v, units[i])
}

private val dateTimeFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private fun zdt(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())

fun formatDateTime(ms: Long): String = zdt(ms).format(dateTimeFmt)
fun formatDate(ms: Long): String = zdt(ms).format(dateFmt)
fun formatTime(ms: Long): String = zdt(ms).format(timeFmt)

fun dayLabel(ms: Long): String {
    val d = zdt(ms).toLocalDate(); val today = LocalDate.now()
    return when (d) { today -> "היום"; today.minusDays(1) -> "אתמול"; else -> d.format(dateFmt) }
}

fun startOfTodayMillis(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** הודעת שגיאה בעברית במקום הודעה טכנית. */
fun friendlyError(e: Throwable): String {
    var t: Throwable? = e
    while (t != null) {
        if (t is ErrnoException && t.errno == OsConstants.ENOSPC) return "אין מספיק מקום פנוי באחסון"
        if (t.message?.contains("ENOSPC") == true || t.message?.contains("No space left") == true) return "אין מספיק מקום פנוי באחסון"
        t = t.cause
    }
    return when (e) {
        is SecurityException -> "אין הרשאת גישה (ייתכן שההרשאה לתיקייה בוטלה)"
        is FileNotFoundException -> "הקובץ לא נמצא (ייתכן שנמחק או הועבר בזמן הפעולה)"
        is IOException -> e.message?.takeIf { it.any { c -> c in '֐'..'׿' } } ?: "שגיאת קריאה/כתיבה בקובץ"
        else -> e.message?.takeIf { it.any { c -> c in '֐'..'׿' } } ?: "שגיאה לא צפויה (${e.javaClass.simpleName})"
    }
}
