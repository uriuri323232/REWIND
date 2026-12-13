package com.rewind.app.engine

import androidx.room.withTransaction
import com.rewind.app.data.database.RewindDatabase
import com.rewind.app.data.entities.FileVersion
import com.rewind.app.data.repository.TimelineRepository
import com.rewind.app.domain.models.AppSettings
import com.rewind.app.domain.models.EventType
import com.rewind.app.domain.models.Integrity
import com.rewind.app.domain.models.OperationProgress
import com.rewind.app.utils.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * ניקוי ובדיקת תקינות של הארכיון.
 * הניקוי לעולם לא מוחק בלי שהמשתמש ראה את הרשימה ואישר.
 * מוגנים תמיד: הגרסה האחרונה של כל קובץ (ולכן לעולם לא הגרסה היחידה), קבצים וגרסאות שסומנו
 * כחשובים, וגרסאות שנכללות בנקודת שחזור.
 */
class ArchiveMaintenance(
    private val db: RewindDatabase,
    private val archive: ArchiveStore,
    private val timeline: TimelineRepository,
    private val archiveLock: Mutex
) {
    data class Candidate(val version: FileVersion, val reason: String)

    data class CleanupPlan(
        val items: List<Candidate>,
        val bytesFreed: Long,
        val protectedCount: Int,
        val archiveSize: Long,
        val stillOverLimit: Boolean
    )

    data class IntegrityReport(
        val checked: Int, val ok: Int, val corrupt: Int, val missing: Int,
        val orphanPaths: List<String>, val orphanBytes: Long
    )

    private val _operation = MutableStateFlow<OperationProgress?>(null)
    val operation: StateFlow<OperationProgress?> = _operation.asStateFlow()

    suspend fun planCleanup(settings: AppSettings): CleanupPlan = withContext(Dispatchers.IO) {
        val vDao = db.versionDao()
        val all = vDao.getAll()
        val importantFiles = db.fileDao().importantFlags().filter { it.isImportant }.map { it.id }.toHashSet()
        val inPoints = db.restorePointDao().allVersionIds().toHashSet()
        val refCount = HashMap<String, Int>()
        all.forEach { refCount[it.sha256] = (refCount[it.sha256] ?: 0) + 1 }
        val blobSize = HashMap<String, Long>()
        all.forEach { blobSize[it.sha256] = maxOf(blobSize[it.sha256] ?: 0L, it.size) }
        val archiveSize = blobSize.values.sum()

        val chosen = LinkedHashMap<Long, Candidate>()
        val eligibleAll = ArrayList<FileVersion>()
        var protectedCount = 0
        val cutoff = if (settings.retentionDays > 0) System.currentTimeMillis() - TimeUnit.DAYS.toMillis(settings.retentionDays.toLong()) else 0L

        for ((fileId, list) in all.groupBy { it.fileId }) {
            val sorted = list.sortedByDescending { it.versionNumber }
            val older = sorted.drop(1) // הגרסה האחרונה תמיד נשמרת
            val eligible = older.filter { v ->
                val prot = v.isImportant || fileId in importantFiles || v.id in inPoints
                if (prot) protectedCount++
                !prot
            }
            eligibleAll += eligible
            val keep = settings.versionsPerFile.coerceAtLeast(1)
            sorted.drop(keep).filter { it in eligible }.forEach {
                chosen[it.id] = Candidate(it, "מעבר ל-$keep גרסאות לקובץ")
            }
            if (cutoff > 0) eligible.filter { it.createdAt < cutoff && it.id !in chosen }.forEach {
                chosen[it.id] = Candidate(it, "ישנה מ-${settings.retentionDays} ימים")
            }
        }

        fun freed(): Long {
            val removedPerHash = HashMap<String, Int>()
            chosen.values.forEach { removedPerHash[it.version.sha256] = (removedPerHash[it.version.sha256] ?: 0) + 1 }
            return removedPerHash.entries.filter { (sha, n) -> refCount[sha] == n }.sumOf { blobSize[it.key] ?: 0L }
        }

        var freedBytes = freed()
        if (archiveSize - freedBytes > settings.storageLimitBytes) {
            for (v in eligibleAll.sortedBy { it.createdAt }) {
                if (archiveSize - freedBytes <= settings.storageLimitBytes) break
                if (v.id in chosen) continue
                chosen[v.id] = Candidate(v, "ארכיון מעל מגבלת ${formatSize(settings.storageLimitBytes)}")
                freedBytes = freed()
            }
        }
        CleanupPlan(
            items = chosen.values.sortedBy { it.version.createdAt },
            bytesFreed = freedBytes,
            protectedCount = protectedCount,
            archiveSize = archiveSize,
            stillOverLimit = archiveSize - freedBytes > settings.storageLimitBytes
        )
    }

    suspend fun executeCleanup(plan: CleanupPlan): String = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            val vDao = db.versionDao()
            val ids = plan.items.map { it.version.id }
            db.withTransaction { ids.chunked(500).forEach { vDao.deleteByIds(it) } }
            var deletedFiles = 0
            var bytes = 0L
            for ((sha, path) in plan.items.map { it.version.sha256 to it.version.archivePath }.distinct()) {
                if (vDao.countByHash(sha) == 0) {
                    val f = archive.fileFor(path)
                    val len = f.length()
                    if (!f.exists() || f.delete()) { deletedFiles++; bytes += len }
                }
            }
            val msg = "נמחקו ${ids.size} גרסאות ישנות ופונו ${formatSize(bytes)}."
            timeline.log(EventType.CLEANUP_DONE, msg)
            msg
        }
    }

    suspend fun integrityCheck(): IntegrityReport = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            try {
                val vDao = db.versionDao()
                val blobs = vDao.distinctBlobs()
                var ok = 0; var corrupt = 0; var missing = 0
                val now = System.currentTimeMillis()
                for ((i, b) in blobs.withIndex()) {
                    _operation.value = OperationProgress("בודק תקינות ארכיון", i, blobs.size, File(b.archivePath).name.take(12))
                    val f = archive.fileFor(b.archivePath)
                    val status = when {
                        !f.exists() -> Integrity.MISSING
                        HashEngine.sha256(f) != b.sha256 -> Integrity.CORRUPT
                        else -> Integrity.OK
                    }
                    vDao.setIntegrityByHash(b.sha256, status, now)
                    when (status) { Integrity.OK -> ok++; Integrity.CORRUPT -> corrupt++; else -> missing++ }
                }
                val known = blobs.map { it.archivePath }.toHashSet()
                val orphans = archive.listArchiveFiles().filterKeys { it !in known }
                archive.cleanStaleTemp()
                val report = IntegrityReport(blobs.size, ok, corrupt, missing, orphans.keys.toList(), orphans.values.sum())
                timeline.log(
                    EventType.INTEGRITY_CHECK,
                    "נבדקו ${report.checked} עותקים: $ok תקינים, $corrupt פגומים, $missing חסרים." +
                        if (orphans.isNotEmpty()) " נמצאו ${orphans.size} קבצים יתומים (${formatSize(report.orphanBytes)})." else ""
                )
                report
            } finally {
                _operation.value = null
            }
        }
    }

    /** קבצים יתומים: עותקים בארכיון שאף גרסה במסד הנתונים לא מצביעה עליהם. */
    suspend fun deleteOrphans(paths: List<String>): Int = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            val known = db.versionDao().distinctBlobs().map { it.archivePath }.toHashSet()
            paths.count { p -> p !in known && p.startsWith("Archives/") && archive.fileFor(p).delete() }
        }
    }
}
