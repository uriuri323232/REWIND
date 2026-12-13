package com.rewind.app.engine

import android.os.SystemClock
import androidx.room.withTransaction
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.entities.*
import com.rewind.app.data.repository.SettingsRepository
import com.rewind.app.data.repository.TimelineRepository
import com.rewind.app.domain.managers.FolderManager
import com.rewind.app.domain.models.*
import com.rewind.app.utils.formatSize
import com.rewind.app.utils.friendlyError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * מנוע הסריקה.
 *
 * עקרונות:
 * - קובץ שגודלו ותאריך השינוי שלו לא השתנו מאז הסריקה הקודמת אינו נקרא שוב (חיסכון בסוללה).
 *   "בדיקה מעמיקה" מחשבת Hash לכל הקבצים בלי קשר לכך.
 * - כל קובץ שנבדק נשמר מיד במסד הנתונים. סריקה שנקטעה ממשיכה מהר, כי מה שכבר נבדק מדולג.
 * - מחיקות מזוהות רק אחרי שכל רשימת הקבצים של התיקייה נקראה בהצלחה. סריקה חלקית לעולם לא
 *   מסמנת קבצים כמחוקים.
 * - העברה או שינוי שם מזוהים רק כשההתאמה חד-משמעית: קובץ אחד שנעלם וקובץ אחד חדש, עם אותו
 *   SHA-256 ואותו גודל. אחרת הם מוצגים כמחיקה והוספה.
 */
class ScanEngine(
    private val db: RewindDatabase,
    private val fm: FolderManager,
    private val archive: ArchiveStore,
    private val versions: VersionManager,
    private val timeline: TimelineRepository,
    private val settingsRepo: SettingsRepository,
    private val archiveLock: Mutex
) {
    class UserCancelledException : Exception("הסריקה בוטלה")

    data class Summary(
        val status: String, val seen: Int, val created: Int, val modified: Int,
        val deleted: Int, val moved: Int, val errors: Int, val message: String
    )

    private val _progress = MutableStateFlow<ScanProgress?>(null)
    val progress: StateFlow<ScanProgress?> = _progress.asStateFlow()
    private val cancelFlag = AtomicBoolean(false)

    fun requestCancel() = cancelFlag.set(true)

    suspend fun scan(folderIds: List<Long>?, trigger: String, deep: Boolean): Summary {
        cancelFlag.set(false)
        return archiveLock.withLock {
            try {
                withContext(Dispatchers.IO) { Run(folderIds, trigger, deep).execute() }
            } finally {
                _progress.value = null
            }
        }
    }

    private class NewFile(
        val fileId: Long, val folder: MonitoredFolder, val entry: FolderManager.DocEntry,
        val hash: String, val size: Long, val archived: Boolean, val baseline: Boolean
    )

    private inner class Run(val folderIds: List<Long>?, val trigger: String, val deep: Boolean) {
        lateinit var settings: AppSettings
        var sessionId = 0L
        var startedAt = 0L
        var archiveBytes = 0L
        var seen = 0; var hashed = 0; var created = 0; var modified = 0; var deleted = 0; var moved = 0; var errors = 0
        var skippedLarge = 0; var skippedLimit = 0; var skippedDisk = 0
        var partial = false
        var lastError: String? = null
        val createdFiles = ArrayList<NewFile>()
        val deletedCandidates = ArrayList<Pair<FileRecord, MonitoredFolder>>()
        val pendingEvents = ArrayList<TimelineEvent>()

        fun isIgnored(e: FolderManager.DocEntry): Boolean {
            val name = e.name
            if (settings.skipAboveMb > 0 && e.size > settings.skipAboveMb.toLong() * 1024L * 1024L) return true
            if (settings.skipHiddenFiles && name.startsWith(".")) return true
            if (settings.skipTempFiles) {
                val n = name.lowercase()
                if (n.startsWith("~$") || n.endsWith("~") || n == "thumbs.db" || n == ".ds_store" || n == "desktop.ini") return true
                val ext = n.substringAfterLast('.', "")
                if (ext in TEMP_EXT) return true
            }
            return false
        }

        fun checkCancel() { if (cancelFlag.get()) throw UserCancelledException() }

        fun event(type: EventType, desc: String, rec: FileRecord? = null, folder: MonitoredFolder? = null, fileName: String? = null, fileId: Long? = null) {
            pendingEvents += TimelineEvent(
                eventType = type.name, fileId = fileId ?: rec?.id, folderId = folder?.id ?: rec?.folderId,
                fileName = fileName ?: rec?.fileName, folderName = folder?.name, description = desc,
                createdAt = System.currentTimeMillis()
            )
        }

        suspend fun flushEvents() {
            if (pendingEvents.isEmpty()) return
            pendingEvents.chunked(300).forEach { db.timelineDao().insertAll(it) }
            pendingEvents.clear()
        }

        suspend fun execute(): Summary {
            val sDao = db.scanSessionDao()
            val start = System.currentTimeMillis()
            startedAt = start
            if (sDao.markStaleRunning(start) > 0) {
                timeline.log(
                    EventType.SCAN_FAILED,
                    "סריקה קודמת נקטעה לפני שהסתיימה (האפליקציה נסגרה או שהמערכת עצרה אותה). " +
                        "קבצים שכבר נבדקו נשמרו, והסריקה הנוכחית ממשיכה מהם."
                )
            }
            archive.cleanStaleTemp()
            settings = settingsRepo.settings.first()
            archiveBytes = versions.archiveSize()
            sessionId = sDao.insert(ScanSession(startedAt = start, status = ScanStatus.RUNNING, trigger = trigger))
            var status = ScanStatus.COMPLETED
            try {
                val targets = db.folderDao().getAll().filter {
                    it.permissionStatus != FolderStatus.REMOVED && it.monitoringEnabled &&
                        (folderIds == null || it.id in folderIds)
                }
                if (targets.isEmpty()) lastError = "אין תיקיות פעילות לסריקה"
                for ((i, folder) in targets.withIndex()) {
                    checkCancel()
                    scanFolder(folder, i, targets.size)
                    flushEvents()
                }
                _progress.value = ScanProgress("מזהה העברות ומחיקות", done = 1, total = 1)
                resolveMovesAndDeletions()
                logCreated()
                if (skippedLarge + skippedLimit + skippedDisk > 0) {
                    val parts = buildList {
                        if (skippedLarge > 0) add("$skippedLarge קבצים גדולים מ-${settings.maxFileSizeMb}MB (נבדקים ב-Hash אך לא נשמר להם עותק)")
                        if (skippedLimit > 0) add("$skippedLimit קבצים כי ארכיון הגרסאות הגיע למגבלת ${formatSize(settings.storageLimitBytes)}")
                        if (skippedDisk > 0) add("$skippedDisk קבצים בגלל מחסור במקום פנוי במכשיר")
                    }
                    event(EventType.VERSION_SKIPPED, "לא נשמר עותק עבור: " + parts.joinToString("; ") + ". אפשר לשנות זאת בהגדרות או לפנות מקום בניהול האחסון.")
                }
                if (partial || errors > 0) status = ScanStatus.PARTIAL
                return finish(status)
            } catch (e: UserCancelledException) {
                logCreated()
                return finish(ScanStatus.CANCELLED)
            } catch (e: CancellationException) {
                // המערכת עצרה את העבודה (למשל מגבלת זמן של WorkManager). מה שנבדק נשמר.
                withContext(NonCancellable) {
                    logCreated()
                    event(EventType.SCAN_FAILED, "הסריקה נעצרה על ידי מערכת Android לפני סיומה. היא תמשיך מהנקודה שבה נעצרה בהפעלה הבאה.")
                    finish(ScanStatus.INTERRUPTED)
                }
                throw e
            } catch (e: Exception) {
                lastError = friendlyError(e)
                withContext(NonCancellable) {
                    logCreated()
                    event(EventType.SCAN_FAILED, "הסריקה נכשלה: $lastError")
                    finish(ScanStatus.FAILED)
                }
                return Summary(ScanStatus.FAILED, seen, created, modified, deleted, moved, errors, lastError ?: "")
            }
        }

        suspend fun finish(status: String): Summary {
            val msg = buildString {
                append("נבדקו $seen קבצים")
                append(" • חדשים $created • שונו $modified • נמחקו $deleted")
                if (moved > 0) append(" • הועברו/שונה שם $moved")
                if (errors > 0) append(" • $errors קבצים לא נקראו")
            }
            if (status == ScanStatus.COMPLETED || status == ScanStatus.PARTIAL) {
                event(EventType.SCAN_COMPLETED, msg + if (status == ScanStatus.PARTIAL && lastError != null) ". $lastError" else "")
            }
            flushEvents()
            db.scanSessionDao().update(
                ScanSession(
                    id = sessionId, startedAt = startedAt, finishedAt = System.currentTimeMillis(), status = status,
                    trigger = trigger, filesSeen = seen, filesHashed = hashed, created = created, modified = modified,
                    deleted = deleted, moved = moved, errors = errors, error = lastError
                )
            )
            return Summary(status, seen, created, modified, deleted, moved, errors, msg)
        }

        suspend fun scanFolder(folder: MonitoredFolder, index: Int, count: Int) {
            val fDao = db.folderDao()
            if (!fm.hasPermission(folder.uri)) {
                if (folder.permissionStatus != FolderStatus.LOST) {
                    fDao.setPermission(folder.id, FolderStatus.LOST)
                    event(
                        EventType.PERMISSION_LOST,
                        "ההרשאה לתיקייה אינה קיימת עוד, ולכן היא לא נסרקה. כדי לחדש את המעקב, בחר את התיקייה מחדש במסך התיקיות.",
                        folder = folder
                    )
                }
                partial = true
                return
            }
            if (folder.permissionStatus == FolderStatus.LOST) fDao.setPermission(folder.id, FolderStatus.GRANTED)

            _progress.value = ScanProgress("קורא את רשימת הקבצים", folder.name, index + 1, count)
            val entries = try {
                fm.enumerate(folder.uri) { found ->
                    checkCancel()
                    _progress.value = ScanProgress("קורא את רשימת הקבצים ($found)", folder.name, index + 1, count)
                }
            } catch (e: UserCancelledException) { throw e
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                val msg = friendlyError(e)
                fDao.updateScanStatus(folder.id, System.currentTimeMillis(), ScanStatus.FAILED, msg)
                event(EventType.SCAN_FAILED, "לא ניתן היה לקרוא את התיקייה: $msg", folder = folder)
                partial = true
                lastError = msg
                return
            }

            val existing = db.fileDao().getByFolder(folder.id).associateBy { it.relativePath }
            val baseline = existing.isEmpty()
            val seenPaths = HashSet<String>(entries.size * 2)
            var failed = 0
            var bytes = 0L
            var lastPublish = 0L
            for ((i, e) in entries.withIndex()) {
                checkCancel()
                seenPaths += e.relativePath
                bytes += e.size
                seen++
                val t = SystemClock.uptimeMillis()
                if (t - lastPublish > 200) {
                    lastPublish = t
                    _progress.value = ScanProgress("בודק קבצים", folder.name, index + 1, count, i, entries.size, e.name)
                }
                if (isIgnored(e)) continue
                val rec = existing[e.relativePath]
                if (rec != null && rec.status == FileStatus.ACTIVE && !deep && rec.sha256 != null &&
                    rec.size == e.size && rec.lastModified == e.lastModified
                ) continue
                try {
                    processFile(folder, e, rec, baseline)
                } catch (ex: UserCancelledException) { throw ex
                } catch (ex: CancellationException) { throw ex
                } catch (ex: Exception) {
                    failed++
                    errors++
                    lastError = "${e.name}: ${friendlyError(ex)}"
                }
                if (pendingEvents.size >= 200) flushEvents()
            }
            _progress.value = ScanProgress("בודק קבצים", folder.name, index + 1, count, entries.size, entries.size)

            // הרשימה נקראה במלואה: קבצים שהיו ולא נמצאו הם מועמדים למחיקה (או להעברה).
            for (rec in existing.values) {
                if (rec.status == FileStatus.ACTIVE && rec.relativePath !in seenPaths) deletedCandidates += rec to folder
            }
            fDao.updateScanResult(
                folder.id, entries.size, bytes, System.currentTimeMillis(),
                if (failed == 0) ScanStatus.COMPLETED else ScanStatus.PARTIAL,
                if (failed == 0) null else "$failed קבצים לא נקראו בסריקה האחרונה"
            )
            if (failed > 0) partial = true
        }

        suspend fun processFile(folder: MonitoredFolder, e: FolderManager.DocEntry, rec: FileRecord?, baseline: Boolean) {
            val now = System.currentTimeMillis()
            val archivable = e.size <= settings.maxFileSizeBytes
            val inLimit = archiveBytes + e.size <= settings.storageLimitBytes
            val onDisk = archive.freeSpace() > e.size + DISK_RESERVE
            val doArchive = archivable && inLimit && onDisk
            val skipReason = when {
                !archivable -> "הקובץ גדול מ-${settings.maxFileSizeMb}MB ולכן לא נשמר עותק"
                !inLimit -> "ארכיון הגרסאות הגיע למגבלת הנפח ולכן לא נשמר עותק"
                !onDisk -> "אין מספיק מקום פנוי במכשיר ולכן לא נשמר עותק"
                else -> null
            }
            var staged: ArchiveStore.Staged? = null
            try {
                val hash = fm.openInput(folder.uri, e.documentId).use { input ->
                    if (doArchive) {
                        val s = archive.stage(input)
                        staged = s
                        s.sha256
                    } else {
                        HashEngine.sha256(input) { checkCancel() }
                    }
                }
                hashed++
                val size = staged?.size ?: e.size
                fun countSkip(versionAdded: Boolean) {
                    if (versionAdded || skipReason == null) return
                    when { !archivable -> skippedLarge++; !inLimit -> skippedLimit++; else -> skippedDisk++ }
                }

                when {
                    rec == null -> {
                        val newRec = FileRecord(
                            folderId = folder.id, fileName = e.name, relativePath = e.relativePath,
                            documentId = e.documentId, mimeType = e.mimeType, size = size,
                            lastModified = e.lastModified, sha256 = hash, status = FileStatus.ACTIVE,
                            firstSeenAt = now, lastSeenAt = now, lastScanId = sessionId
                        )
                        val s = staged
                        val id = if (s != null) {
                            val r = versions.insertNewFile(newRec, s)
                            archiveBytes += r.bytesAdded
                            r.fileId
                        } else db.fileDao().insert(newRec)
                        countSkip(s != null)
                        createdFiles += NewFile(id, folder, e, hash, size, s != null, baseline)
                    }
                    rec.status == FileStatus.DELETED -> {
                        val upd = rec.copy(
                            fileName = e.name, documentId = e.documentId, mimeType = e.mimeType, size = size,
                            lastModified = e.lastModified, sha256 = hash, status = FileStatus.ACTIVE,
                            lastSeenAt = now, lastScanId = sessionId
                        )
                        val r = versions.updateFile(upd, staged)
                        archiveBytes += r.bytesAdded
                        created++
                        event(
                            EventType.FILE_CREATED,
                            "הקובץ הופיע שוב באותו מיקום (${formatSize(size)})" +
                                if (r.versionAdded) ". נשמרה גרסה של התוכן" else if (hash == rec.sha256) ". התוכן זהה לגרסה השמורה" else ". ${skipReason ?: ""}",
                            upd, folder
                        )
                    }
                    hash == rec.sha256 -> {
                        // התוכן לא השתנה (רק תאריך/מזהה). אם עדיין אין לקובץ אף עותק, נשמור עכשיו עותק בסיס.
                        val upd = rec.copy(
                            fileName = e.name, documentId = e.documentId, mimeType = e.mimeType, size = size,
                            lastModified = e.lastModified, lastSeenAt = now, lastScanId = sessionId
                        )
                        val hasVersion = db.versionDao().latestForFile(rec.id) != null
                        val r = versions.updateFile(upd, if (hasVersion) null else staged)
                        archiveBytes += r.bytesAdded
                        if (!hasVersion) countSkip(r.versionAdded)
                    }
                    else -> {
                        val upd = rec.copy(
                            fileName = e.name, documentId = e.documentId, mimeType = e.mimeType, size = size,
                            lastModified = e.lastModified, sha256 = hash, lastSeenAt = now, lastScanId = sessionId
                        )
                        val r = versions.updateFile(upd, staged)
                        archiveBytes += r.bytesAdded
                        countSkip(r.versionAdded)
                        modified++
                        event(
                            EventType.FILE_MODIFIED,
                            "התוכן השתנה (${formatSize(rec.size)} ← ${formatSize(size)}). " +
                                if (r.versionAdded) "נשמרה גרסה חדשה; הגרסאות הקודמות זמינות לשחזור."
                                else (skipReason ?: "התוכן זהה לגרסה האחרונה השמורה."),
                            upd, folder
                        )
                    }
                }
            } finally {
                staged?.let { archive.discard(it) }
            }
        }

        suspend fun resolveMovesAndDeletions() {
            val now = System.currentTimeMillis()
            val createdByHash = createdFiles.filter { !it.baseline }.groupBy { it.hash }
            val deletedByHash = deletedCandidates.filter { it.first.sha256 != null }.groupBy { it.first.sha256!! }
            val matchedCreated = HashSet<Long>()
            val matchedDeleted = HashSet<Long>()
            for ((hash, news) in createdByHash) {
                val olds = deletedByHash[hash] ?: continue
                if (news.size != 1 || olds.size != 1) continue // לא חד-משמעי: יוצג כמחיקה + הוספה
                val n = news[0]
                val (old, oldFolder) = olds[0]
                if (old.size != n.size) continue
                val oldHasVersion = db.versionDao().latestForFile(old.id) != null
                if (!oldHasVersion && n.archived) continue // לא מאחדים, כדי לא לאבד את העותק שנשמר לקובץ החדש
                db.withTransaction {
                    db.fileDao().deleteById(n.fileId)
                    db.fileDao().update(
                        old.copy(
                            folderId = n.folder.id, fileName = n.entry.name, relativePath = n.entry.relativePath,
                            documentId = n.entry.documentId, mimeType = n.entry.mimeType, size = n.size,
                            lastModified = n.entry.lastModified, status = FileStatus.ACTIVE,
                            lastSeenAt = now, lastScanId = sessionId
                        )
                    )
                }
                matchedCreated += n.fileId
                matchedDeleted += old.id
                moved++
                val sameDir = oldFolder.id == n.folder.id &&
                    old.relativePath.substringBeforeLast('/', "") == n.entry.relativePath.substringBeforeLast('/', "")
                if (sameDir) {
                    event(
                        EventType.FILE_RENAMED,
                        "השם שונה מ-\"${old.fileName}\" ל-\"${n.entry.name}\" (זוהה לפי תוכן זהה, SHA-256). ההיסטוריה נשמרה.",
                        folder = n.folder, fileName = n.entry.name, fileId = old.id
                    )
                } else {
                    event(
                        EventType.FILE_MOVED,
                        "הועבר מ-\"${oldFolder.name}/${old.relativePath}\" אל \"${n.folder.name}/${n.entry.relativePath}\" (זוהה לפי תוכן זהה, SHA-256). ההיסטוריה נשמרה.",
                        folder = n.folder, fileName = n.entry.name, fileId = old.id
                    )
                }
            }
            createdFiles.removeAll { it.fileId in matchedCreated }
            for ((rec, folder) in deletedCandidates) {
                if (rec.id in matchedDeleted) continue
                db.fileDao().markDeleted(rec.id)
                deleted++
                val hasVersion = db.versionDao().latestForFile(rec.id) != null
                event(
                    EventType.FILE_DELETED,
                    "הקובץ לא נמצא בסריקה (${rec.relativePath}). " +
                        if (hasVersion) "אפשר לשחזר אותו ממרכז השחזור." else "לא נשמר לו עותק, ולכן אין אפשרות לשחזר אותו.",
                    rec, folder
                )
            }
            flushEvents()
        }

        /** אירועי "קובץ חדש". בסריקה הראשונה של תיקייה נרשם אירוע מסכם אחד במקום אלפי אירועים. */
        suspend fun logCreated() {
            val (base, regular) = createdFiles.partition { it.baseline }
            created += createdFiles.size
            base.groupBy { it.folder.id }.forEach { (_, list) ->
                val folder = list.first().folder
                val total = list.sumOf { it.size }
                val archived = list.count { it.archived }
                event(
                    EventType.FILE_CREATED,
                    "סריקה ראשונה של התיקייה: נוספו ${list.size} קבצים למעקב (${formatSize(total)}). " +
                        "נשמר עותק בסיס ל-$archived מהם.",
                    folder = folder, fileName = "${list.size} קבצים"
                )
            }
            for (n in regular) {
                event(
                    EventType.FILE_CREATED,
                    "קובץ חדש (${formatSize(n.size)}) ב-${n.entry.relativePath}. " +
                        if (n.archived) "נשמר עותק בארכיון." else "לא נשמר עותק (גודל או מגבלת נפח).",
                    folder = n.folder, fileName = n.entry.name, fileId = n.fileId
                )
            }
            createdFiles.clear()
            flushEvents()
        }
    }

    companion object {
        /** מקום שנשאר תמיד פנוי במכשיר, כדי שהארכיון לא ימלא את האחסון עד הסוף. */
        const val DISK_RESERVE = 200L * 1024 * 1024
        val TEMP_EXT = setOf("tmp", "temp", "part", "crdownload", "download", "partial", "swp", "lock", "bak~")
    }
}
