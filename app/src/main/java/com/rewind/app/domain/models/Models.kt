package com.rewind.app.domain.models

enum class ThemeMode(val label: String) { SYSTEM("אוטומטי"), LIGHT("בהיר"), DARK("כהה") }

enum class ScanInterval(val label: String) {
    MANUAL("ידני בלבד"), HOURS_6("כל 6 שעות"), DAILY("פעם ביום"), WEEKLY("פעם בשבוע")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val scanInterval: ScanInterval = ScanInterval.DAILY,
    val storageLimitGb: Int = 5,
    val versionsToKeep: Int = 10,
    val notifications: Boolean = true
)

enum class EventType(val label: String) {
    FILE_CREATED("קובץ נוצר"), FILE_MODIFIED("קובץ שונה"), FILE_DELETED("קובץ נמחק"),
    FILE_RENAMED("שם קובץ שונה"), FILE_MOVED("קובץ הועבר"), VERSION_SAVED("גרסה נשמרה"),
    BACKUP_CREATED("גיבוי נוצר"), RESTORE_COMPLETED("שחזור הושלם"),
    SCAN_COMPLETED("סריקה הושלמה"), SCAN_FAILED("סריקה נכשלה");

    companion object {
        fun from(name: String): EventType? = entries.firstOrNull { it.name == name }
    }
}

enum class EventFilter(val label: String, val types: Set<EventType>?) {
    ALL("הכל", null),
    FILES("קבצים", setOf(EventType.FILE_CREATED, EventType.FILE_MODIFIED, EventType.FILE_DELETED, EventType.FILE_RENAMED, EventType.FILE_MOVED)),
    VERSIONS("גרסאות", setOf(EventType.VERSION_SAVED, EventType.RESTORE_COMPLETED)),
    BACKUPS("גיבויים", setOf(EventType.BACKUP_CREATED)),
    SCANS("סריקות", setOf(EventType.SCAN_COMPLETED, EventType.SCAN_FAILED));

    val names: Set<String>? get() = types?.map { it.name }?.toSet()
}
