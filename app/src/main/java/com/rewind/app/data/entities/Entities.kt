package com.rewind.app.data.entities

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "monitored_folders", indices = [Index(value = ["uri"], unique = true)])
data class MonitoredFolder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val uri: String,
    val addedAt: Long,
    val permissionStatus: String,
    val monitoringEnabled: Boolean = true
)

@Entity(
    tableName = "file_records",
    foreignKeys = [ForeignKey(MonitoredFolder::class, ["id"], ["folderId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["folderId"]), Index(value = ["folderId", "relativePath"], unique = true)]
)
data class FileRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long,
    val fileName: String,
    val relativePath: String,
    val size: Long,
    val lastModified: Long,
    val lastKnownHash: String? = null,
    val status: String
)

@Entity(
    tableName = "file_versions",
    foreignKeys = [ForeignKey(FileRecord::class, ["id"], ["fileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["fileId", "versionNumber"], unique = true)]
)
data class FileVersion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileId: Long,
    val versionNumber: Int,
    val fileSize: Long,
    val sha256: String,
    val createdAt: Long,
    val archivePath: String,
    val isProtected: Boolean = false
)

@Entity(tableName = "timeline_events", indices = [Index(value = ["createdAt"])])
data class TimelineEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: String,
    val fileId: Long? = null,
    val folderId: Long? = null,
    val description: String,
    val createdAt: Long
)

@Entity(tableName = "backup_records")
data class BackupRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val size: Long,
    val status: String,
    val type: String,
    val backupPath: String
)

data class FileWithVersions(
    @Embedded val file: FileRecord,
    val versionCount: Int,
    val lastVersionAt: Long?
)
