// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.androidlinux.subsystem.core.artifacts.KernelArtifactManager
import org.androidlinux.subsystem.core.artifacts.RootfsPreparationManager
import org.androidlinux.subsystem.core.distro.DistroCatalog
import org.androidlinux.subsystem.core.model.AuditLogEntry
import org.androidlinux.subsystem.core.model.BackendType
import org.androidlinux.subsystem.core.model.ChecksumStatus
import org.androidlinux.subsystem.core.model.DiagnosticCategory
import org.androidlinux.subsystem.core.model.DiskFormat
import org.androidlinux.subsystem.core.model.DisplayMode
import org.androidlinux.subsystem.core.model.DistroCatalogItem
import org.androidlinux.subsystem.core.model.DistroDownloadProgress
import org.androidlinux.subsystem.core.model.DistroInstallState
import org.androidlinux.subsystem.core.model.IsoRecord
import org.androidlinux.subsystem.core.model.KernelMetadata
import org.androidlinux.subsystem.core.model.KernelStatus
import org.androidlinux.subsystem.core.model.NetworkMode
import org.androidlinux.subsystem.core.model.RootfsReport
import org.androidlinux.subsystem.core.model.RootfsStatus
import org.androidlinux.subsystem.core.model.VirtualizationMode
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmLogEntry
import org.androidlinux.subsystem.core.model.VmStatus
import org.androidlinux.subsystem.core.network.ImageDownloadManager
import org.androidlinux.subsystem.core.security.SecurityUtils
import org.androidlinux.subsystem.core.storage.StorageSummary
import org.androidlinux.subsystem.core.storage.VirtualDiskManager
import java.io.File
import java.util.UUID

private val Context.alsPrefs by preferencesDataStore(name = "als_settings")

enum class ThemePreference(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System"),
}

data class UserPreferences(
    val theme: ThemePreference = ThemePreference.DARK,
    val defaultRamMb: Int = 2048,
    val defaultCpuCores: Int = 2,
    val preferProtectedVm: Boolean = true,
    val thermalGuardEnabled: Boolean = true,
    val batterySaverSuspendEnabled: Boolean = true,
    val strictOfficialMirrors: Boolean = true,
    val developerPocMode: Boolean = false,
)

class AlsRepository(
    private val context: Context,
    private val db: AlsDatabase,
    val diskManager: VirtualDiskManager,
    val downloadManager: ImageDownloadManager,
    val kernelArtifactManager: KernelArtifactManager = KernelArtifactManager(context),
    val rootfsPreparationManager: RootfsPreparationManager = RootfsPreparationManager(),
) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_pref")
        val DEFAULT_RAM = intPreferencesKey("default_ram_mb")
        val DEFAULT_CPU = intPreferencesKey("default_cpu_cores")
        val PREFER_PROTECTED = booleanPreferencesKey("prefer_protected_vm")
        val THERMAL_GUARD = booleanPreferencesKey("thermal_guard_enabled")
        val BATTERY_GUARD = booleanPreferencesKey("battery_guard_enabled")
        val STRICT_MIRRORS = booleanPreferencesKey("strict_official_mirrors")
        val DEV_POC_MODE = booleanPreferencesKey("developer_poc_mode")
    }

    val preferences: Flow<UserPreferences> = context.alsPrefs.data.map { prefs ->
        UserPreferences(
            theme = runCatching { ThemePreference.valueOf(prefs[Keys.THEME] ?: ThemePreference.DARK.name) }
                .getOrDefault(ThemePreference.DARK),
            defaultRamMb = prefs[Keys.DEFAULT_RAM] ?: 2048,
            defaultCpuCores = prefs[Keys.DEFAULT_CPU] ?: 2,
            preferProtectedVm = prefs[Keys.PREFER_PROTECTED] ?: true,
            thermalGuardEnabled = prefs[Keys.THERMAL_GUARD] ?: true,
            batterySaverSuspendEnabled = prefs[Keys.BATTERY_GUARD] ?: true,
            strictOfficialMirrors = prefs[Keys.STRICT_MIRRORS] ?: true,
            developerPocMode = prefs[Keys.DEV_POC_MODE] ?: false,
        )
    }

    val vms: Flow<List<VmConfig>> = db.vmDao().observeAll().map { list -> list.map { it.toDomain() } }
    val isos: Flow<List<IsoRecord>> = db.isoDao().observeAll().map { list -> list.map { it.toDomain() } }
    val distroInstalls: Flow<Map<String, DistroDownloadProgress>> = db.distroInstallDao().observeAll()
        .map { rows -> rows.associate { it.distroId to it.toDomain() } }
    val recentLogs: Flow<List<VmLogEntry>> = db.vmLogDao().observeRecent().map { rows ->
        rows.map { VmLogEntry(it.id, it.vmId, it.level, it.component, it.message, it.timestampMillis) }
    }
    val auditLogs: Flow<List<AuditLogEntry>> = db.auditLogDao().observeRecent().map { rows ->
        rows.map { AuditLogEntry(it.id, it.component, it.action, it.allowed, it.detail, it.timestampMillis) }
    }

    suspend fun updateTheme(pref: ThemePreference) {
        context.alsPrefs.edit { it[Keys.THEME] = pref.name }
    }

    suspend fun updateDefaults(ramMb: Int, cpuCores: Int, preferProtected: Boolean) {
        context.alsPrefs.edit {
            it[Keys.DEFAULT_RAM] = ramMb.coerceIn(512, 4096)
            it[Keys.DEFAULT_CPU] = cpuCores.coerceIn(1, 8)
            it[Keys.PREFER_PROTECTED] = preferProtected
        }
    }

    suspend fun updateGuards(thermalGuard: Boolean, batteryGuard: Boolean, devPoc: Boolean) {
        context.alsPrefs.edit {
            it[Keys.THERMAL_GUARD] = thermalGuard
            it[Keys.BATTERY_GUARD] = batteryGuard
            it[Keys.DEV_POC_MODE] = devPoc
        }
    }

    suspend fun log(vmId: String?, level: String, component: String, message: String) {
        db.vmLogDao().insert(
            VmLogEntity(
                vmId = vmId,
                level = level,
                component = component,
                message = message,
                timestampMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun audit(component: String, action: String, allowed: Boolean, detail: String) {
        db.auditLogDao().insert(
            AuditLogEntity(
                component = component,
                action = action,
                allowed = allowed,
                detail = detail,
                timestampMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun clearLogs() {
        db.vmLogDao().clearAll()
    }

    suspend fun createVm(
        name: String,
        distro: DistroCatalogItem,
        mode: VirtualizationMode,
        ramMb: Int,
        cpuCores: Int,
        diskSizeGb: Int,
        diskFormat: DiskFormat,
        networkMode: NetworkMode,
        displayMode: DisplayMode,
        displayResolution: String,
        audioEnabled: Boolean,
        clipboardEnabled: Boolean,
        isoId: String?,
        kernelPath: String?,
        initrdPath: String?,
    ): Result<VmConfig> = withContext(Dispatchers.IO) {
        val id = "vm_${UUID.randomUUID().toString().take(8)}"
        val diskResult = diskManager.createVirtualDisk(id, diskSizeGb, diskFormat)
        if (diskResult.isFailure) {
            audit("vm-storage", "CREATE_DISK", false, diskResult.exceptionOrNull()?.message ?: "Disk creation failed")
            return@withContext Result.failure(diskResult.exceptionOrNull()!!)
        }
        val diskFile = diskResult.getOrThrow()
        val now = System.currentTimeMillis()
        val trimmedKernel = kernelPath?.trim()?.takeIf { it.isNotBlank() }
        val kernelMeta = trimmedKernel?.let { File(it) }?.takeIf { it.exists() }?.let {
            kernelArtifactManager.inspectKernelFile(it)
        }
        val rootfsFile = downloadManager.getFinalFile(distro).takeIf { it.exists() }
        val backendType = when (mode) {
            VirtualizationMode.SOFTWARE_EXPERIMENTAL -> BackendType.QEMU_TCG
            else -> BackendType.AVF
        }
        val config = VmConfig(
            id = id,
            name = name.trim(),
            distroId = distro.id,
            distroName = distro.name,
            virtualizationMode = mode,
            status = VmStatus.INSTALLED,
            ramMb = ramMb,
            cpuCores = cpuCores,
            diskSizeGb = diskSizeGb,
            diskPath = diskFile.absolutePath,
            diskFormat = diskFormat,
            kernelPath = trimmedKernel,
            initrdPath = initrdPath?.trim()?.takeIf { it.isNotBlank() },
            rootfsPath = rootfsFile?.absolutePath,
            isoId = isoId,
            networkMode = networkMode,
            displayMode = displayMode,
            displayResolution = displayResolution,
            audioEnabled = audioEnabled,
            clipboardEnabled = clipboardEnabled,
            protectedVmRequested = mode == VirtualizationMode.PROTECTED_PKVM,
            guestAgentVsockPort = 1024,
            createdAtMillis = now,
            updatedAtMillis = now,
            lastError = null,
            lastStatusDetail = "Virtual disk allocated (${diskSizeGb} GB ${diskFormat.extension}). Kernel not yet booted.",
            backendType = backendType,
            kernelStatus = when {
                trimmedKernel == null -> KernelStatus.NOT_INSTALLED
                kernelMeta != null -> kernelMeta.status
                else -> KernelStatus.CONFIGURED
            },
            kernelSha256 = kernelMeta?.sha256,
            rootfsStatus = if (rootfsFile != null) RootfsStatus.ARCHIVE_ONLY else RootfsStatus.NOT_DOWNLOADED,
            rootfsPreparedPath = null,
            lastDiagnosticCategory = null,
        )
        db.vmDao().upsert(config.toEntity())
        log(id, "INFO", "vm-manager", "Created VM '${config.name}' (${distro.name}, ${ramMb} MB RAM, ${cpuCores} vCPU, ${diskSizeGb} GB ${diskFormat.extension}, backend=${backendType.backendId}).")
        audit("vm-storage", "CREATE_VM", true, "Allocated ${diskFile.name} inside app-confined storage.")
        Result.success(config)
    }

    suspend fun updateVmStatus(
        vmId: String,
        status: VmStatus,
        error: String? = null,
        detail: String? = null,
        diagnosticCategory: DiagnosticCategory? = null,
    ) {
        db.vmDao().updateStatus(
            id = vmId,
            status = status.name,
            lastError = error,
            detail = detail,
            diagCategory = diagnosticCategory?.name,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun updateVmBackend(vm: VmConfig, backendType: BackendType) {
        val newMode = when (backendType) {
            BackendType.QEMU_TCG -> VirtualizationMode.SOFTWARE_EXPERIMENTAL
            BackendType.AVF -> if (vm.protectedVmRequested) VirtualizationMode.PROTECTED_PKVM else VirtualizationMode.NON_PROTECTED_HW
            BackendType.CROSVM_POC -> VirtualizationMode.NON_PROTECTED_HW
        }
        val protected = backendType == BackendType.AVF && vm.protectedVmRequested
        db.vmDao().updateBackend(
            id = vm.id,
            backendType = backendType.name,
            virtualizationMode = newMode.name,
            protectedVm = protected,
            updatedAt = System.currentTimeMillis(),
        )
        log(vm.id, "INFO", "backend-select", "Explicitly switched VM '${vm.name}' backend to ${backendType.displayName}.")
    }

    suspend fun importKernelForVm(vm: VmConfig, uri: Uri): Result<KernelMetadata> = withContext(Dispatchers.IO) {
        val result = kernelArtifactManager.importFromSaf(uri)
        result.map { (file, metadata) ->
            db.vmDao().updateKernel(
                id = vm.id,
                kernelPath = file.absolutePath,
                kernelStatus = metadata.status.name,
                kernelSha256 = metadata.sha256,
                updatedAt = System.currentTimeMillis(),
            )
            log(
                vm.id,
                if (metadata.isArm64LinuxImage) "INFO" else "WARN",
                "kernel-manager",
                "Imported '${file.name}': status=${metadata.status.label}, magic=${metadata.magicHex}. ${metadata.note}",
            )
            audit(
                "kernel-manager",
                "IMPORT_KERNEL_SAF",
                metadata.isArm64LinuxImage,
                "VM ${vm.id}: ${file.name} -> ${metadata.status.label}",
            )
            metadata
        }
    }

    suspend fun prepareRootfsForVm(vm: VmConfig): Result<RootfsReport> = withContext(Dispatchers.IO) {
        val archivePath = vm.rootfsPath
            ?: return@withContext Result.failure(IllegalStateException("No rootfs archive is linked to '${vm.name}'."))
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) {
            return@withContext Result.failure(IllegalStateException("Rootfs archive missing on disk: $archivePath"))
        }
        db.vmDao().updateRootfsStatus(
            id = vm.id,
            rootfsStatus = RootfsStatus.PREPARING.name,
            preparedPath = null,
            updatedAt = System.currentTimeMillis(),
        )
        val vmRootfsDir = File(diskManager.vmsRoot, "${vm.id}/rootfs")
        val prepResult = rootfsPreparationManager.prepareTarGzRootfs(archiveFile, vmRootfsDir)
        prepResult.onSuccess { report ->
            db.vmDao().updateRootfsStatus(
                id = vm.id,
                rootfsStatus = report.status.name,
                preparedPath = report.preparedDirPath,
                updatedAt = System.currentTimeMillis(),
            )
            log(
                vm.id,
                if (report.status == RootfsStatus.VERIFIED) "INFO" else "WARN",
                "rootfs-manager",
                report.note,
            )
            audit("rootfs-manager", "PREPARE_ROOTFS", report.status == RootfsStatus.VERIFIED, "VM ${vm.id}: ${report.status.label} (${report.extractedFileCount} files).")
        }.onFailure { err ->
            db.vmDao().updateRootfsStatus(
                id = vm.id,
                rootfsStatus = RootfsStatus.INCOMPATIBLE.name,
                preparedPath = null,
                updatedAt = System.currentTimeMillis(),
            )
            log(vm.id, "ERROR", "rootfs-manager", "Rootfs extraction failed: ${err.message}")
        }
        prepResult
    }

    suspend fun resizeVmDisk(vm: VmConfig, newSizeGb: Int): Result<Long> = withContext(Dispatchers.IO) {
        val result = diskManager.resizeVirtualDisk(vm.diskPath, newSizeGb)
        if (result.isSuccess) {
            db.vmDao().updateDiskSize(vm.id, newSizeGb, System.currentTimeMillis())
            log(vm.id, "INFO", "vm-storage", "Resized virtual disk from ${vm.diskSizeGb} GB to $newSizeGb GB.")
            audit("vm-storage", "RESIZE_DISK", true, "VM ${vm.id} disk expanded to $newSizeGb GB.")
        } else {
            audit("vm-storage", "RESIZE_DISK", false, result.exceptionOrNull()?.message ?: "Resize rejected.")
        }
        result
    }

    suspend fun deleteVm(vm: VmConfig) = withContext(Dispatchers.IO) {
        diskManager.deleteVmStorage(vm.id)
        db.vmDao().deleteById(vm.id)
        log(vm.id, "INFO", "vm-manager", "Deleted VM '${vm.name}' and removed confined storage directory.")
        audit("vm-storage", "DELETE_VM", true, "Removed VM ${vm.id} storage.")
    }

    suspend fun saveDistroProgress(progress: DistroDownloadProgress) {
        db.distroInstallDao().upsert(
            DistroInstallEntity(
                distroId = progress.distroId,
                state = progress.state.name,
                bytesDownloaded = progress.bytesDownloaded,
                totalBytes = progress.totalBytes,
                computedSha256 = progress.computedSha256,
                expectedSha256 = progress.expectedSha256,
                checksumVerified = progress.checksumVerified,
                localPath = progress.localPath,
                errorMessage = progress.errorMessage,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun removeDistroInstall(distro: DistroCatalogItem) = withContext(Dispatchers.IO) {
        runCatching { downloadManager.getFinalFile(distro).delete() }
        runCatching { downloadManager.getPartialFile(distro).delete() }
        db.distroInstallDao().deleteById(distro.id)
        log(null, "INFO", "distro-manager", "Removed downloaded image for ${distro.name}.")
    }

    suspend fun importIsoFromSaf(uri: Uri): Result<IsoRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val (fileName, sizeBytes) = queryDocumentMeta(uri)
            val meta = SecurityUtils.inspectIso9660(
                streamProvider = { context.contentResolver.openInputStream(uri) },
                fileNameHint = fileName,
            )
            val id = "iso_${UUID.randomUUID().toString().take(8)}"
            val record = IsoRecord(
                id = id,
                fileName = fileName,
                displayName = meta.volumeId.ifBlank { fileName.substringBeforeLast('.') },
                sourceUri = uri.toString(),
                localPath = null,
                sizeBytes = if (sizeBytes > 0) sizeBytes else meta.volumeSizeBytes,
                sha256 = null,
                expectedSha256 = null,
                checksumStatus = ChecksumStatus.UNVERIFIED,
                isIso9660 = meta.isIso9660,
                volumeId = meta.volumeId.ifBlank { "N/A" },
                systemId = meta.systemId.ifBlank { "N/A" },
                publisherId = meta.publisherId.ifBlank { "N/A" },
                hasElToritoBootRecord = meta.hasElToritoBootRecord,
                detectedArch = meta.detectedArchHint,
                testedStatus = if (meta.detectedArchHint.contains("ARM64", true)) "Untested on this hardware" else "Incompatible architecture",
                importedAtMillis = System.currentTimeMillis(),
            )
            db.isoDao().upsert(record.toEntity())
            audit("iso-manager", "IMPORT_SAF_ISO", true, "Imported '$fileName' via SAF (${if (meta.isIso9660) "valid ISO9660" else "non-ISO9660"}). No broad storage permission used.")
            log(null, "INFO", "iso-manager", "Inspected ISO '$fileName': ${meta.notes}")
            record
        }
    }

    suspend fun verifyIsoChecksum(record: IsoRecord, expectedHex: String?): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanExpected = expectedHex?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanExpected != null) {
                require(SecurityUtils.isValidSha256Hex(cleanExpected)) {
                    "Expected SHA-256 must be exactly 64 hexadecimal characters."
                }
            }
            db.isoDao().updateChecksum(record.id, record.sha256, cleanExpected, ChecksumStatus.VERIFYING.name)
            val stream = if (record.localPath != null && File(record.localPath).exists()) {
                File(record.localPath).inputStream()
            } else {
                context.contentResolver.openInputStream(Uri.parse(record.sourceUri))
            } ?: error("Cannot open ISO stream for checksum verification.")

            val computed = stream.use { SecurityUtils.computeSha256(it, record.sizeBytes) }
            val status = when {
                cleanExpected == null -> ChecksumStatus.COMPUTED
                SecurityUtils.digestsEqual(cleanExpected, computed) -> ChecksumStatus.VERIFIED
                else -> ChecksumStatus.MISMATCH
            }
            db.isoDao().updateChecksum(record.id, computed, cleanExpected, status.name)
            audit("iso-manager", "VERIFY_SHA256", status != ChecksumStatus.MISMATCH, "${record.fileName} -> ${status.label}")
            computed
        }
    }

    suspend fun deleteIso(record: IsoRecord) = withContext(Dispatchers.IO) {
        record.localPath?.let { runCatching { File(it).delete() } }
        db.isoDao().deleteById(record.id)
        log(null, "INFO", "iso-manager", "Removed ISO record '${record.fileName}'.")
    }

    suspend fun getStorageSummary(): StorageSummary = withContext(Dispatchers.IO) {
        diskManager.getStorageSummary()
    }

    fun exportVmConfigJson(vm: VmConfig): String = buildString {
        appendLine("{")
        appendLine("  \"schema\": \"org.androidlinux.subsystem.vm-config/v1\",")
        appendLine("  \"id\": \"${escapeJson(vm.id)}\",")
        appendLine("  \"name\": \"${escapeJson(vm.name)}\",")
        appendLine("  \"distroId\": \"${escapeJson(vm.distroId)}\",")
        appendLine("  \"virtualizationMode\": \"${vm.virtualizationMode.name}\",")
        appendLine("  \"ramMb\": ${vm.ramMb},")
        appendLine("  \"cpuCores\": ${vm.cpuCores},")
        appendLine("  \"diskSizeGb\": ${vm.diskSizeGb},")
        appendLine("  \"diskFormat\": \"${vm.diskFormat.name}\",")
        appendLine("  \"networkMode\": \"${vm.networkMode.name}\",")
        appendLine("  \"displayMode\": \"${vm.displayMode.name}\",")
        appendLine("  \"displayResolution\": \"${escapeJson(vm.displayResolution)}\",")
        appendLine("  \"protectedVmRequested\": ${vm.protectedVmRequested},")
        appendLine("  \"audioEnabled\": ${vm.audioEnabled},")
        appendLine("  \"clipboardEnabled\": ${vm.clipboardEnabled}")
        appendLine("}")
    }

    private fun escapeJson(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")

    private fun queryDocumentMeta(uri: Uri): Pair<String, Long> {
        var name = "imported_image.iso"
        var size = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    private fun VmEntity.toDomain(): VmConfig = VmConfig(
        id = id,
        name = name,
        distroId = distroId,
        distroName = distroName,
        virtualizationMode = runCatching { VirtualizationMode.valueOf(virtualizationMode) }
            .getOrDefault(VirtualizationMode.PROTECTED_PKVM),
        status = runCatching { VmStatus.valueOf(status) }.getOrDefault(VmStatus.STOPPED),
        ramMb = ramMb,
        cpuCores = cpuCores,
        diskSizeGb = diskSizeGb,
        diskPath = diskPath,
        diskFormat = runCatching { DiskFormat.valueOf(diskFormat) }.getOrDefault(DiskFormat.RAW_SPARSE),
        kernelPath = kernelPath,
        initrdPath = initrdPath,
        rootfsPath = rootfsPath,
        isoId = isoId,
        networkMode = runCatching { NetworkMode.valueOf(networkMode) }.getOrDefault(NetworkMode.VIRTIO_NET_NAT),
        displayMode = runCatching { DisplayMode.valueOf(displayMode) }.getOrDefault(DisplayMode.HEADLESS),
        displayResolution = displayResolution,
        audioEnabled = audioEnabled,
        clipboardEnabled = clipboardEnabled,
        protectedVmRequested = protectedVmRequested,
        guestAgentVsockPort = guestAgentVsockPort,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        lastError = lastError,
        lastStatusDetail = lastStatusDetail,
        backendType = runCatching { BackendType.valueOf(backendType) }.getOrDefault(BackendType.AVF),
        kernelStatus = runCatching { KernelStatus.valueOf(kernelStatus) }.getOrDefault(KernelStatus.NOT_INSTALLED),
        kernelSha256 = kernelSha256,
        rootfsStatus = runCatching { RootfsStatus.valueOf(rootfsStatus) }.getOrDefault(RootfsStatus.NOT_DOWNLOADED),
        rootfsPreparedPath = rootfsPreparedPath,
        lastDiagnosticCategory = lastDiagnosticCategory?.let {
            runCatching { DiagnosticCategory.valueOf(it) }.getOrNull()
        },
    )

    private fun VmConfig.toEntity(): VmEntity = VmEntity(
        id = id,
        name = name,
        distroId = distroId,
        distroName = distroName,
        virtualizationMode = virtualizationMode.name,
        status = status.name,
        ramMb = ramMb,
        cpuCores = cpuCores,
        diskSizeGb = diskSizeGb,
        diskPath = diskPath,
        diskFormat = diskFormat.name,
        kernelPath = kernelPath,
        initrdPath = initrdPath,
        rootfsPath = rootfsPath,
        isoId = isoId,
        networkMode = networkMode.name,
        displayMode = displayMode.name,
        displayResolution = displayResolution,
        audioEnabled = audioEnabled,
        clipboardEnabled = clipboardEnabled,
        protectedVmRequested = protectedVmRequested,
        guestAgentVsockPort = guestAgentVsockPort,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        lastError = lastError,
        lastStatusDetail = lastStatusDetail,
        backendType = backendType.name,
        kernelStatus = kernelStatus.name,
        kernelSha256 = kernelSha256,
        rootfsStatus = rootfsStatus.name,
        rootfsPreparedPath = rootfsPreparedPath,
        lastDiagnosticCategory = lastDiagnosticCategory?.name,
    )

    private fun IsoEntity.toDomain(): IsoRecord = IsoRecord(
        id = id,
        fileName = fileName,
        displayName = displayName,
        sourceUri = sourceUri,
        localPath = localPath,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        expectedSha256 = expectedSha256,
        checksumStatus = runCatching { ChecksumStatus.valueOf(checksumStatus) }.getOrDefault(ChecksumStatus.UNVERIFIED),
        isIso9660 = isIso9660,
        volumeId = volumeId,
        systemId = systemId,
        publisherId = publisherId,
        hasElToritoBootRecord = hasElToritoBootRecord,
        detectedArch = detectedArch,
        testedStatus = testedStatus,
        importedAtMillis = importedAtMillis,
    )

    private fun IsoRecord.toEntity(): IsoEntity = IsoEntity(
        id = id,
        fileName = fileName,
        displayName = displayName,
        sourceUri = sourceUri,
        localPath = localPath,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        expectedSha256 = expectedSha256,
        checksumStatus = checksumStatus.name,
        isIso9660 = isIso9660,
        volumeId = volumeId,
        systemId = systemId,
        publisherId = publisherId,
        hasElToritoBootRecord = hasElToritoBootRecord,
        detectedArch = detectedArch,
        testedStatus = testedStatus,
        importedAtMillis = importedAtMillis,
    )

    private fun DistroInstallEntity.toDomain(): DistroDownloadProgress = DistroDownloadProgress(
        distroId = distroId,
        state = runCatching { DistroInstallState.valueOf(state) }.getOrDefault(DistroInstallState.AVAILABLE),
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytes,
        computedSha256 = computedSha256,
        expectedSha256 = expectedSha256,
        checksumVerified = checksumVerified,
        localPath = localPath,
        errorMessage = errorMessage,
    )

    fun catalog(): List<DistroCatalogItem> = DistroCatalog.items
}
