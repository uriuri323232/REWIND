package com.rewind.app.utils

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
