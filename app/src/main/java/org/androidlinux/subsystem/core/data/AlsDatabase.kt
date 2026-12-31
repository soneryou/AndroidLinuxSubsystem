// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "virtual_machines")
data class VmEntity(
    @PrimaryKey val id: String,
    val name: String,
    val distroId: String,
    val distroName: String,
    val virtualizationMode: String,
    val status: String,
    val ramMb: Int,
    val cpuCores: Int,
    val diskSizeGb: Int,
    val diskPath: String,
    val diskFormat: String,
    val kernelPath: String?,
    val initrdPath: String?,
    val rootfsPath: String?,
    val isoId: String?,
    val networkMode: String,
    val displayMode: String,
    val displayResolution: String,
    val audioEnabled: Boolean,
    val clipboardEnabled: Boolean,
    val protectedVmRequested: Boolean,
    val guestAgentVsockPort: Int,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val lastError: String?,
    val lastStatusDetail: String?,
    val backendType: String = "AVF",
    val kernelStatus: String = "NOT_INSTALLED",
    val kernelSha256: String? = null,
    val rootfsStatus: String = "NOT_DOWNLOADED",
    val rootfsPreparedPath: String? = null,
    val lastDiagnosticCategory: String? = null,
)

@Entity(tableName = "iso_images")
data class IsoEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val displayName: String,
    val sourceUri: String,
    val localPath: String?,
    val sizeBytes: Long,
    val sha256: String?,
    val expectedSha256: String?,
    val checksumStatus: String,
    val isIso9660: Boolean,
    val volumeId: String,
    val systemId: String,
    val publisherId: String,
    val hasElToritoBootRecord: Boolean,
    val detectedArch: String,
    val testedStatus: String,
    val importedAtMillis: Long,
)

@Entity(tableName = "distro_installs")
data class DistroInstallEntity(
    @PrimaryKey val distroId: String,
    val state: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val computedSha256: String?,
    val expectedSha256: String?,
    val checksumVerified: Boolean,
    val localPath: String?,
    val errorMessage: String?,
    val updatedAtMillis: Long,
)

@Entity(tableName = "vm_logs")
data class VmLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vmId: String?,
    val level: String,
    val component: String,
    val message: String,
    val timestampMillis: Long,
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val component: String,
    val action: String,
    val allowed: Boolean,
    val detail: String,
    val timestampMillis: Long,
)

@Dao
interface VmDao {
    @Query("SELECT * FROM virtual_machines ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<VmEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VmEntity)

    @Query("DELETE FROM virtual_machines WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE virtual_machines SET status = :status, lastError = :lastError, lastStatusDetail = :detail, lastDiagnosticCategory = :diagCategory, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateStatus(
        id: String,
        status: String,
        lastError: String?,
        detail: String?,
        diagCategory: String?,
        updatedAt: Long,
    )

    @Query("UPDATE virtual_machines SET backendType = :backendType, virtualizationMode = :virtualizationMode, protectedVmRequested = :protectedVm, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateBackend(
        id: String,
        backendType: String,
        virtualizationMode: String,
        protectedVm: Boolean,
        updatedAt: Long,
    )

    @Query("UPDATE virtual_machines SET kernelPath = :kernelPath, kernelStatus = :kernelStatus, kernelSha256 = :kernelSha256, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateKernel(
        id: String,
        kernelPath: String?,
        kernelStatus: String,
        kernelSha256: String?,
        updatedAt: Long,
    )

    @Query("UPDATE virtual_machines SET rootfsStatus = :rootfsStatus, rootfsPreparedPath = :preparedPath, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateRootfsStatus(
        id: String,
        rootfsStatus: String,
        preparedPath: String?,
        updatedAt: Long,
    )

    @Query("UPDATE virtual_machines SET diskSizeGb = :newSizeGb, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateDiskSize(id: String, newSizeGb: Int, updatedAt: Long)
}

@Dao
interface IsoDao {
    @Query("SELECT * FROM iso_images ORDER BY importedAtMillis DESC")
    fun observeAll(): Flow<List<IsoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: IsoEntity)

    @Query("DELETE FROM iso_images WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE iso_images SET sha256 = :sha256, expectedSha256 = :expected, checksumStatus = :status WHERE id = :id")
    suspend fun updateChecksum(id: String, sha256: String?, expected: String?, status: String)
}

@Dao
interface DistroInstallDao {
    @Query("SELECT * FROM distro_installs")
    fun observeAll(): Flow<List<DistroInstallEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DistroInstallEntity)

    @Query("DELETE FROM distro_installs WHERE distroId = :distroId")
    suspend fun deleteById(distroId: String)
}

@Dao
interface VmLogDao {
    @Query("SELECT * FROM vm_logs ORDER BY timestampMillis DESC LIMIT 200")
    fun observeRecent(): Flow<List<VmLogEntity>>

    @Query("SELECT * FROM vm_logs WHERE vmId = :vmId ORDER BY timestampMillis DESC LIMIT 150")
    fun observeForVm(vmId: String): Flow<List<VmLogEntity>>

    @Insert
    suspend fun insert(entry: VmLogEntity)

    @Query("DELETE FROM vm_logs")
    suspend fun clearAll()
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestampMillis DESC LIMIT 150")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insert(entry: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Database(
    entities = [
        VmEntity::class,
        IsoEntity::class,
        DistroInstallEntity::class,
        VmLogEntity::class,
        AuditLogEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AlsDatabase : RoomDatabase() {
    abstract fun vmDao(): VmDao
    abstract fun isoDao(): IsoDao
    abstract fun distroInstallDao(): DistroInstallDao
    abstract fun vmLogDao(): VmLogDao
    abstract fun auditLogDao(): AuditLogDao

    companion object {
        /**
         * Non-destructive migration from v1 to v2.
         * Preserves all existing VM rows, disk.img paths, alpine-arm64.tar.gz paths,
         * RAM, CPU, display, and virtio-net NAT configurations.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE virtual_machines ADD COLUMN backendType TEXT NOT NULL DEFAULT 'AVF'")
                db.execSQL("ALTER TABLE virtual_machines ADD COLUMN kernelStatus TEXT NOT NULL DEFAULT 'NOT_INSTALLED'")
                db.execSQL("ALTER TABLE virtual_machines ADD COLUMN kernelSha256 TEXT")
                db.execSQL("ALTER TABLE virtual_machines ADD COLUMN rootfsStatus TEXT NOT NULL DEFAULT 'NOT_DOWNLOADED'")
                db.execSQL("ALTER TABLE virtual_machines ADD COLUMN rootfsPreparedPath TEXT")
                db.execSQL("ALTER TABLE virtual_machines ADD COLUMN lastDiagnosticCategory TEXT")
                db.execSQL("UPDATE virtual_machines SET backendType = 'QEMU_TCG' WHERE virtualizationMode = 'SOFTWARE_EXPERIMENTAL'")
                db.execSQL("UPDATE virtual_machines SET kernelStatus = 'CONFIGURED' WHERE kernelPath IS NOT NULL AND kernelPath != ''")
                db.execSQL("UPDATE virtual_machines SET rootfsStatus = 'ARCHIVE_ONLY' WHERE rootfsPath IS NOT NULL AND rootfsPath != ''")
            }
        }

        @Volatile
        private var INSTANCE: AlsDatabase? = null

        fun getInstance(context: Context): AlsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AlsDatabase::class.java,
                    "android_linux_subsystem.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
