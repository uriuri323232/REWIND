package com.rewind.app.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.rewind.app.data.entities.*
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM monitored_folders ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<MonitoredFolder>>

    @Query("SELECT * FROM monitored_folders ORDER BY addedAt DESC")
    suspend fun getAll(): List<MonitoredFolder>

    @Query("SELECT * FROM monitored_folders WHERE id = :id")
    suspend fun getById(id: Long): MonitoredFolder?

    @Query("SELECT * FROM monitored_folders WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): MonitoredFolder?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(folder: MonitoredFolder): Long

    @Update
    suspend fun update(folder: MonitoredFolder)

    @Query("UPDATE monitored_folders SET monitoringEnabled = :enabled WHERE id = :id")
    suspend fun setMonitoring(id: Long, enabled: Boolean)

    @Query("UPDATE monitored_folders SET permissionStatus = :status WHERE id = :id")
    suspend fun setPermission(id: Long, status: String)

    @Query(
        "UPDATE monitored_folders SET fileCount = :count, totalSize = :size, lastScanAt = :at, " +
            "lastScanStatus = :status, lastError = :error WHERE id = :id"
    )
    suspend fun updateScanResult(id: Long, count: Int, size: Long, at: Long, status: String, error: String?)

    @Query("UPDATE monitored_folders SET lastScanAt = :at, lastScanStatus = :status, lastError = :error WHERE id = :id")
    suspend fun updateScanStatus(id: Long, at: Long, status: String, error: String?)

    @Delete
    suspend fun delete(folder: MonitoredFolder)
}

@Dao
interface FileDao {
    @Query("SELECT * FROM file_records WHERE folderId = :folderId")
    suspend fun getByFolder(folderId: Long): List<FileRecord>

    @Query("SELECT * FROM file_records WHERE id = :id")
    suspend fun getById(id: Long): FileRecord?

    @Query("SELECT * FROM file_records WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<FileRecord>

    @Query("SELECT * FROM file_records WHERE id = :id")
    fun observe(id: Long): Flow<FileRecord?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(file: FileRecord): Long

    @Update
    suspend fun update(file: FileRecord)

    @Query("DELETE FROM file_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE file_records SET lastScanId = :scanId, lastSeenAt = :now WHERE id IN (:ids)")
    suspend fun touch(ids: List<Long>, scanId: Long, now: Long)

    @Query("UPDATE file_records SET status = 'DELETED' WHERE id = :id")
    suspend fun markDeleted(id: Long)

    @Query("UPDATE file_records SET isImportant = :important WHERE id = :id")
    suspend fun setImportant(id: Long, important: Boolean)

    @Query(
        "SELECT f.*, d.name AS folderName, COUNT(v.id) AS versionCount, MAX(v.createdAt) AS lastVersionAt " +
            "FROM file_records f JOIN monitored_folders d ON d.id = f.folderId " +
            "LEFT JOIN file_versions v ON v.fileId = f.id " +
            "WHERE f.fileName LIKE '%' || :q || '%' AND (:importantOnly = 0 OR f.isImportant = 1) " +
            "GROUP BY f.id ORDER BY lastVersionAt DESC, f.fileName LIMIT 2000"
    )
    fun observeList(q: String, importantOnly: Boolean): Flow<List<FileListItem>>

    @Query(
        "SELECT f.*, d.name AS folderName, COUNT(v.id) AS versionCount, MAX(v.createdAt) AS lastVersionAt " +
            "FROM file_records f JOIN monitored_folders d ON d.id = f.folderId " +
            "JOIN file_versions v ON v.fileId = f.id " +
            "WHERE f.status = 'DELETED' GROUP BY f.id ORDER BY f.lastSeenAt DESC LIMIT 1000"
    )
    fun observeDeletedWithVersions(): Flow<List<FileListItem>>

    @Query("SELECT COUNT(*) FROM file_records WHERE status = 'ACTIVE'")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT * FROM file_records WHERE status = 'ACTIVE' AND (:folderId IS NULL OR folderId = :folderId)")
    suspend fun getActive(folderId: Long?): List<FileRecord>

    @Query("SELECT id, isImportant FROM file_records")
    suspend fun importantFlags(): List<FileFlag>
}

data class FileFlag(val id: Long, val isImportant: Boolean)

@Dao
interface VersionDao {
    @Query("SELECT COUNT(*) FROM file_versions")
    fun observeCount(): Flow<Int>

    /** נפח אמיתי של הארכיון: כל תוכן (Hash) נספר פעם אחת. */
    @Query("SELECT COALESCE(SUM(s), 0) FROM (SELECT MAX(size) AS s FROM file_versions GROUP BY sha256)")
    fun observeArchiveSize(): Flow<Long>

    @Query("SELECT COALESCE(SUM(s), 0) FROM (SELECT MAX(size) AS s FROM file_versions GROUP BY sha256)")
    suspend fun archiveSize(): Long

    @Query("SELECT COUNT(*) FROM file_versions WHERE integrity != 'OK'")
    fun observeBadCount(): Flow<Int>

    @Query("SELECT * FROM file_versions WHERE fileId = :fileId ORDER BY versionNumber DESC")
    fun observeForFile(fileId: Long): Flow<List<FileVersion>>

    @Query("SELECT * FROM file_versions WHERE id = :id")
    suspend fun getById(id: Long): FileVersion?

    @Query("SELECT * FROM file_versions WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<FileVersion>

    @Query("SELECT * FROM file_versions WHERE fileId = :fileId ORDER BY versionNumber DESC LIMIT 1")
    suspend fun latestForFile(fileId: Long): FileVersion?

    @Query("SELECT MAX(versionNumber) FROM file_versions WHERE fileId = :fileId")
    suspend fun maxVersionNumber(fileId: Long): Int?

    @Query("SELECT archivePath FROM file_versions WHERE sha256 = :sha LIMIT 1")
    suspend fun pathForHash(sha: String): String?

    @Query("SELECT COUNT(*) FROM file_versions WHERE sha256 = :sha")
    suspend fun countByHash(sha: String): Int

    @Query("SELECT sha256, archivePath, MAX(size) AS size FROM file_versions GROUP BY sha256")
    suspend fun distinctBlobs(): List<HashPath>

    @Query("SELECT * FROM file_versions ORDER BY fileId, versionNumber DESC")
    suspend fun getAll(): List<FileVersion>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(version: FileVersion): Long

    @Query("UPDATE file_versions SET integrity = :status, verifiedAt = :at WHERE sha256 = :sha")
    suspend fun setIntegrityByHash(sha: String, status: String, at: Long)

    @Query("UPDATE file_versions SET isImportant = :important WHERE id = :id")
    suspend fun setImportant(id: Long, important: Boolean)

    @Query("DELETE FROM file_versions WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT folderId, COUNT(*) AS count FROM file_versions GROUP BY folderId")
    fun observeCountsByFolder(): Flow<List<FolderVersionCount>>
}

@Dao
interface TimelineDao {
    @Query(
        "SELECT * FROM timeline_events WHERE createdAt >= :since " +
            "AND (:allTypes = 1 OR eventType IN (:types)) " +
            "AND (:folderId IS NULL OR folderId = :folderId) " +
            "AND (:q = '' OR fileName LIKE '%' || :q || '%') " +
            "ORDER BY createdAt DESC, id DESC LIMIT 1000"
    )
    fun observe(since: Long, allTypes: Boolean, types: List<String>, folderId: Long?, q: String): Flow<List<TimelineEvent>>

    @Query("SELECT * FROM timeline_events ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TimelineEvent>>

    @Query(
        "SELECT COUNT(*) FROM timeline_events WHERE createdAt >= :since AND eventType IN " +
            "('FILE_CREATED','FILE_MODIFIED','FILE_DELETED','FILE_RENAMED','FILE_MOVED')"
    )
    fun observeChangeCountSince(since: Long): Flow<Int>

    @Query("SELECT * FROM timeline_events WHERE id = :id")
    suspend fun getById(id: Long): TimelineEvent?

    @Insert
    suspend fun insert(event: TimelineEvent): Long

    @Insert
    suspend fun insertAll(events: List<TimelineEvent>)
}

@Dao
interface BackupDao {
    @Query("SELECT * FROM backup_records ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BackupRecord>>

    @Insert
    suspend fun insert(record: BackupRecord): Long
}

@Dao
interface RestoreDao {
    @Insert
    suspend fun insert(record: RestoreRecord): Long

    @Query("SELECT * FROM restore_records ORDER BY createdAt DESC LIMIT 200")
    fun observeRecent(): Flow<List<RestoreRecord>>
}

@Dao
interface RestorePointDao {
    @Insert
    suspend fun insert(point: RestorePoint): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItems(items: List<RestorePointItem>)

    @Query("SELECT * FROM restore_points ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<RestorePoint>>

    @Query("SELECT * FROM restore_points WHERE id = :id")
    suspend fun getById(id: Long): RestorePoint?

    @Query("SELECT * FROM restore_point_items WHERE pointId = :pointId")
    suspend fun getItems(pointId: Long): List<RestorePointItem>

    @Query("SELECT DISTINCT versionId FROM restore_point_items")
    suspend fun allVersionIds(): List<Long>

    @Query("DELETE FROM restore_points WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ScanSessionDao {
    @Insert
    suspend fun insert(s: ScanSession): Long

    @Update
    suspend fun update(s: ScanSession)

    @Query("UPDATE scan_sessions SET status = 'INTERRUPTED', finishedAt = :now WHERE status = 'RUNNING'")
    suspend fun markStaleRunning(now: Long): Int

    @Query("SELECT * FROM scan_sessions ORDER BY startedAt DESC LIMIT 1")
    fun observeLatest(): Flow<ScanSession?>

    @Query("SELECT MAX(finishedAt) FROM scan_sessions WHERE status IN ('COMPLETED','PARTIAL')")
    fun observeLastSuccess(): Flow<Long?>
}
