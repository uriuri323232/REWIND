package com.rewind.app.data.entities

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * תיקייה במעקב. הסרה מהמעקב היא "רכה" (permissionStatus = REMOVED) כדי שהיסטוריית הגרסאות
 * לא תימחק בלי אישור נפרד ומפורש.
 */
@Entity(tableName = "monitored_folders", indices = [Index(value = ["uri"], unique = true)])
data class MonitoredFolder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val uri: String,
    val addedAt: Long,
    val permissionStatus: String,
    val monitoringEnabled: Boolean = true,
    val canWrite: Boolean = true,
    val fileCount: Int = 0,
    val totalSize: Long = 0,
    val lastScanAt: Long? = null,
    val lastScanStatus: String? = null,
    val lastError: String? = null
)

@Entity(
    tableName = "file_records",
    foreignKeys = [ForeignKey(
        entity = MonitoredFolder::class, parentColumns = ["id"], childColumns = ["folderId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["folderId", "relativePath"], unique = true),
        Index(value = ["sha256"]),
        Index(value = ["fileName"]),
        Index(value = ["status"])
    ]
)
data class FileRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long,
    val fileName: String,
    val relativePath: String,
    val documentId: String,
    val mimeType: String?,
    val size: Long,
    val lastModified: Long,
    val sha256: String?,
    val status: String,
    val isImportant: Boolean = false,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
    val lastScanId: Long
)

@Entity(
    tableName = "file_versions",
    foreignKeys = [ForeignKey(
        entity = FileRecord::class, parentColumns = ["id"], childColumns = ["fileId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["fileId", "versionNumber"], unique = true),
        Index(value = ["sha256"]),
        Index(value = ["createdAt"])
    ]
)
data class FileVersion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileId: Long,
    val versionNumber: Int,
    val fileName: String,
    val relativePath: String,
    val folderId: Long,
    val size: Long,
    val sha256: String,
    val createdAt: Long,
    val sourceModified: Long,
    val mimeType: String?,
    /** נתיב יחסי לתיקיית REWIND הפנימית. כמה גרסאות עם אותו Hash מצביעות על אותו עותק. */
    val archivePath: String,
    val integrity: String,
    val verifiedAt: Long? = null,
    val isImportant: Boolean = false,
    val note: String? = null
)

@Entity(
    tableName = "timeline_events",
    indices = [Index(value = ["createdAt"]), Index(value = ["eventType"]), Index(value = ["fileName"]), Index(value = ["folderId"])]
)
data class TimelineEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: String,
    val fileId: Long? = null,
    val folderId: Long? = null,
    val fileName: String? = null,
    val folderName: String? = null,
    val description: String,
    val createdAt: Long
)

@Entity(tableName = "backup_records", indices = [Index(value = ["createdAt"])])
data class BackupRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val size: Long,
    val status: String,
    val type: String,
    val backupPath: String
)

@Entity(tableName = "restore_records", indices = [Index(value = ["createdAt"])])
data class RestoreRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val versionId: Long?,
    val fileId: Long?,
    val fileName: String,
    val mode: String,
    val target: String,
    val status: String,
    val error: String? = null,
    val createdAt: Long
)

@Entity(tableName = "restore_points", indices = [Index(value = ["createdAt"])])
data class RestorePoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val folderId: Long?,
    val fileCount: Int,
    val totalSize: Long,
    val excludedCount: Int
)

@Entity(
    tableName = "restore_point_items",
    primaryKeys = ["pointId", "versionId"],
    foreignKeys = [
        ForeignKey(entity = RestorePoint::class, parentColumns = ["id"], childColumns = ["pointId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = FileVersion::class, parentColumns = ["id"], childColumns = ["versionId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index(value = ["versionId"])]
)
data class RestorePointItem(
    val pointId: Long,
    val versionId: Long,
    val folderId: Long,
    val relativePath: String
)

@Entity(tableName = "scan_sessions", indices = [Index(value = ["startedAt"]), Index(value = ["status"])])
data class ScanSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val status: String,
    val trigger: String,
    val filesSeen: Int = 0,
    val filesHashed: Int = 0,
    val created: Int = 0,
    val modified: Int = 0,
    val deleted: Int = 0,
    val moved: Int = 0,
    val errors: Int = 0,
    val error: String? = null
)

// ---------- תוצאות שאילתות ----------

data class FileListItem(
    @Embedded val file: FileRecord,
    val folderName: String,
    val versionCount: Int,
    val lastVersionAt: Long?
)

data class FolderVersionCount(val folderId: Long, val count: Int)

data class HashPath(val sha256: String, val archivePath: String, val size: Long)
