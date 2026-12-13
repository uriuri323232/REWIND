package com.rewind.app.domain.models

enum class ThemeMode(val label: String) { SYSTEM("אוטומטי"), LIGHT("בהיר"), DARK("כהה") }

/** WorkManager אינו מבטיח שעה מדויקת. התדירות היא "לא יותר מאשר", ו-Android עשוי לדחות. */
enum class ScanInterval(val label: String, val hours: Long) {
    MANUAL("ידנית בלבד", 0), HOURLY("כל שעה", 1), HOURS_6("כל 6 שעות", 6), DAILY("פעם ביום", 24)
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val scanInterval: ScanInterval = ScanInterval.DAILY,
    /** מגבלת נפח לארכיון הגרסאות (MB). */
    val storageLimitMb: Int = 1024,
    /** מספר גרסאות לשמירה לכל קובץ (משמש בניקוי, אחרי אישור). */
    val versionsPerFile: Int = 10,
    /** כמה ימים לשמור גרסאות. 0 = ללא הגבלת זמן. */
    val retentionDays: Int = 0,
    /** קבצים גדולים מזה נבדקים (Hash) אך לא נשמר להם עותק. */
    val maxFileSizeMb: Int = 100,
    /** דילוג על קבצים זמניים (tmp, part, crdownload ועוד): מאיץ סריקה ומונע גרסאות מיותרות. */
    val skipTempFiles: Boolean = true,
    /** דילוג על קבצים נסתרים (שמתחילים בנקודה). */
    val skipHiddenFiles: Boolean = false,
    /** קבצים גדולים מזה מדולגים לגמרי בסריקה (ללא Hash). 0 = כבוי. מאיץ סריקה משמעותית. */
    val skipAboveMb: Int = 0,
    /** סריקה אוטומטית רק בזמן טעינה (חוסך סוללה). */
    val scanOnlyWhenCharging: Boolean = false
) {
    val storageLimitBytes: Long get() = storageLimitMb.toLong() * 1024L * 1024L
    val maxFileSizeBytes: Long get() = maxFileSizeMb.toLong() * 1024L * 1024L
}

object FolderStatus {
    const val GRANTED = "GRANTED"
    const val LOST = "LOST"
    const val REMOVED = "REMOVED"
}

object FileStatus {
    const val ACTIVE = "ACTIVE"
    const val DELETED = "DELETED"
}

object Integrity {
    const val OK = "OK"
    const val CORRUPT = "CORRUPT"
    const val MISSING = "MISSING"
}

object ScanStatus {
    const val RUNNING = "RUNNING"
    const val COMPLETED = "COMPLETED"
    const val PARTIAL = "PARTIAL"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
    const val INTERRUPTED = "INTERRUPTED"
}

enum class EventType(val label: String) {
    FILE_CREATED("קובץ חדש"),
    FILE_MODIFIED("קובץ השתנה"),
    FILE_DELETED("קובץ נמחק"),
    FILE_RENAMED("שינוי שם זוהה"),
    FILE_MOVED("העברה זוהתה"),
    VERSION_SKIPPED("גרסה לא נשמרה"),
    RESTORE_POINT_CREATED("נקודת שחזור נוצרה"),
    BACKUP_COMPLETED("גיבוי הושלם"),
    RESTORE_COMPLETED("שחזור בוצע"),
    RESTORE_FAILED("שחזור נכשל"),
    SCAN_COMPLETED("סריקה הושלמה"),
    SCAN_FAILED("סריקה נכשלה"),
    PERMISSION_LOST("הרשאה לתיקייה אבדה"),
    CLEANUP_DONE("ניקוי ארכיון"),
    INTEGRITY_CHECK("בדיקת תקינות ארכיון");

    companion object {
        fun from(name: String): EventType? = entries.firstOrNull { it.name == name }
    }
}

enum class TimeRange(val label: String) { TODAY("היום"), WEEK("השבוע האחרון"), MONTH("החודש האחרון"), ALL("כל ההיסטוריה") }

enum class TypeFilter(val label: String, val types: List<EventType>?) {
    ALL("הכול", null),
    CHANGES("שינויים בלבד", listOf(EventType.FILE_CREATED, EventType.FILE_MODIFIED, EventType.FILE_RENAMED, EventType.FILE_MOVED)),
    DELETIONS("מחיקות בלבד", listOf(EventType.FILE_DELETED)),
    BACKUPS("גיבויים בלבד", listOf(EventType.BACKUP_COMPLETED, EventType.RESTORE_POINT_CREATED)),
    RESTORES("שחזורים בלבד", listOf(EventType.RESTORE_COMPLETED, EventType.RESTORE_FAILED))
}

/** התקדמות סריקה אמיתית, מתעדכנת מתוך מנוע הסריקה. */
data class ScanProgress(
    val phase: String,
    val folderName: String = "",
    val folderIndex: Int = 0,
    val folderCount: Int = 0,
    val done: Int = 0,
    val total: Int = 0,
    val currentFile: String? = null
)

/** פעולה ארוכה (שחזור מרובה, בדיקת תקינות, ניקוי) שמוצגת עם התקדמות. */
data class OperationProgress(val title: String, val done: Int, val total: Int, val detail: String? = null)
