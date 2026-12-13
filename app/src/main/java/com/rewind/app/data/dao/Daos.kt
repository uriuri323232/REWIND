package com.rewind.app.data.dao

import androidx.room.*
import com.rewind.app.data.entities.*
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM monitored_folders ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<MonitoredFolder>>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(folder: MonitoredFolder): Long
    @Query("UPDATE monitored_folders SET monitoringEnabled = :enabled WHERE id = :id")
    suspend fun setMonitoring(id: Long, enabled: Boolean)
    @Delete
    suspend fun delete(folder: MonitoredFolder)
}

@Dao
interface FileDao {
    @Query(
        "SELECT f.*, COUNT(v.id) AS versionCount, MAX(v.createdAt) AS lastVersionAt " +
        "FROM file_records f LEFT JOIN file_versions v ON v.fileId = f.id " +
        "WHERE f.fileName LIKE '%' || :q || '%' GROUP BY f.id ORDER BY f.fileName"
    )
    fun observeWithVersions(q: String): Flow<List<FileWithVersions>>
    @Query("SELECT * FROM file_records WHERE id = :id")
    fun observe(id: Long): Flow<FileRecord?>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(file: FileRecord): Long
}

@Dao
interface VersionDao {
    @Query("SELECT COUNT(*) FROM file_versions")
    fun observeCount(): Flow<Int>
    @Query("SELECT COALESCE(SUM(fileSize), 0) FROM file_versions")
    fun observeTotalSize(): Flow<Long>
    @Query("SELECT * FROM file_versions WHERE fileId = :fileId ORDER BY versionNumber DESC")
    fun observeForFile(fileId: Long): Flow<List<FileVersion>>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(version: FileVersion): Long
}

@Dao
interface TimelineDao {
    @Query("SELECT * FROM timeline_events WHERE description LIKE '%' || :q || '%' ORDER BY createdAt DESC LIMIT 500")
    fun observe(q: String): Flow<List<TimelineEvent>>
    @Query("SELECT * FROM timeline_events ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TimelineEvent>>
    @Query("SELECT MAX(createdAt) FROM timeline_events WHERE eventType = 'SCAN_COMPLETED'")
    fun observeLastScan(): Flow<Long?>
    @Insert
    suspend fun insert(event: TimelineEvent): Long
}

@Dao
interface BackupDao {
    @Query("SELECT * FROM backup_records ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BackupRecord>>
    @Insert
    suspend fun insert(record: BackupRecord): Long
}
