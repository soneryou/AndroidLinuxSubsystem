// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.androidlinux.subsystem.AppContainer
import org.androidlinux.subsystem.core.data.ThemePreference
import org.androidlinux.subsystem.core.data.UserPreferences
import org.androidlinux.subsystem.core.distro.DistroCatalog
import org.androidlinux.subsystem.core.model.AuditLogEntry
import org.androidlinux.subsystem.core.model.BackendType
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.model.DiagnosticIssue
import org.androidlinux.subsystem.core.model.DiskFormat
import org.androidlinux.subsystem.core.model.DisplayMode
import org.androidlinux.subsystem.core.model.DistroCatalogItem
import org.androidlinux.subsystem.core.model.DistroDownloadProgress
import org.androidlinux.subsystem.core.model.DistroInstallState
import org.androidlinux.subsystem.core.model.IsoRecord
import org.androidlinux.subsystem.core.model.NetworkMode
import org.androidlinux.subsystem.core.model.TerminalLine
import org.androidlinux.subsystem.core.model.TerminalSession
import org.androidlinux.subsystem.core.model.VirtualizationMode
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmLogEntry
import org.androidlinux.subsystem.core.model.VmStatus
import org.androidlinux.subsystem.core.runtime.VmBootOutcome
import org.androidlinux.subsystem.core.runtime.VmForegroundService
import org.androidlinux.subsystem.core.security.SecurityUtils
import org.androidlinux.subsystem.core.storage.StorageSummary
import java.util.UUID

sealed interface AppDestination {
    data object Home : AppDestination
    data object Distros : AppDestination
    data object Vms : AppDestination
    data object Terminal : AppDestination
    data object IsoManager : AppDestination
    data object Settings : AppDestination
    data object DesktopDisplay : AppDestination
    data object Compatibility : AppDestination
}

class AlsViewModel(
    application: Application,
    private val container: AppContainer,
) : AndroidViewModel(application) {

    private val repo = container.repository
    private val downloadJobs = mutableMapOf<String, Job>()

    val catalog: List<DistroCatalogItem> = DistroCatalog.items

    val preferences: StateFlow<UserPreferences> = repo.preferences.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        UserPreferences(),
    )

    val vms: StateFlow<List<VmConfig>> = repo.vms.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    val isos: StateFlow<List<IsoRecord>> = repo.isos.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    val distroInstalls: StateFlow<Map<String, DistroDownloadProgress>> = repo.distroInstalls.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyMap(),
    )

    val recentLogs: StateFlow<List<VmLogEntry>> = repo.recentLogs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    val auditLogs: StateFlow<List<AuditLogEntry>> = repo.auditLogs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    private val _capabilities = MutableStateFlow<DeviceCapabilities?>(null)
    val capabilities: StateFlow<DeviceCapabilities?> = _capabilities.asStateFlow()

    private val _storageSummary = MutableStateFlow<StorageSummary?>(null)
    val storageSummary: StateFlow<StorageSummary?> = _storageSummary.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _selectedVmIdForDetail = MutableStateFlow<String?>(null)
    val selectedVmIdForDetail: StateFlow<String?> = _selectedVmIdForDetail.asStateFlow()

    private val _activeDestination = MutableStateFlow<AppDestination>(AppDestination.Home)
    val activeDestination: StateFlow<AppDestination> = _activeDestination.asStateFlow()

    private val _terminalSessions = MutableStateFlow(
        listOf(
            TerminalSession(
                id = "term_main",
                vmId = null,
                title = "Console 1",
                transport = "virtio-vsock / virtio-console",
                connected = false,
                statusBanner = "No active guest VM console attached",
                lines = listOf(
                    TerminalLine(1L, "\u001B[1;36mAndroid Linux Subsystem\u001B[0m — Console Bridge", isSystem = true),
                    TerminalLine(2L, "Transport: virtio-vsock (preferred) / virtio-console (fallback)", isSystem = true),
                    TerminalLine(3L, "\u001B[33mStatus:\u001B[0m No live ARM64 guest kernel is currently booted.", isSystem = true),
                    TerminalLine(4L, "Real shell I/O attaches only when an authorized AVF/pKVM or KVM/crosvm VM boots.", isSystem = true),
                ),
            ),
        ),
    )
    val terminalSessions: StateFlow<List<TerminalSession>> = _terminalSessions.asStateFlow()

    private val _activeTerminalId = MutableStateFlow("term_main")
    val activeTerminalId: StateFlow<String> = _activeTerminalId.asStateFlow()

    private val _activeDownloadIds = MutableStateFlow<Set<String>>(emptySet())
    val activeDownloadIds: StateFlow<Set<String>> = _activeDownloadIds.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var lineSeq = 10L

    init {
        refreshSystemState()
    }

    fun navigateTo(destination: AppDestination) {
        _activeDestination.value = destination
    }

    fun selectVmDetail(vmId: String?) {
        _selectedVmIdForDetail.value = vmId
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun refreshSystemState() {
        viewModelScope.launch {
            _isRefreshing.value = true
            val caps = withContext(Dispatchers.IO) { container.capabilityDetector.inspect() }
            val storage = repo.getStorageSummary()
            _capabilities.value = caps
            _storageSummary.value = storage
            repo.log(
                vmId = null,
                level = "INFO",
                component = "capability-probe",
                message = "Probed device: ${caps.manufacturer} ${caps.deviceModel} · API ${caps.apiLevel} · ${caps.overallLevel.label}",
            )
            _isRefreshing.value = false
        }
    }

    fun createVm(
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
        onCreated: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val nameError = SecurityUtils.validateVmName(name)
            if (nameError != null) {
                showMessage(nameError)
                onCreated(false)
                return@launch
            }
            val caps = _capabilities.value ?: container.capabilityDetector.inspect()
            val resourceIssues = SecurityUtils.validateVmResources(
                ramMb = ramMb,
                cpuCores = cpuCores,
                diskSizeGb = diskSizeGb,
                deviceTotalRamMb = caps.totalRamMb,
                deviceCpuCores = caps.cpuCores,
                deviceAvailableStorageMb = caps.availableStorageMb,
            )
            val hardBlockers = resourceIssues.filterNot { it.contains("Sparse creation reserves") }
            if (hardBlockers.isNotEmpty()) {
                showMessage(hardBlockers.first())
                onCreated(false)
                return@launch
            }
            val res = repo.createVm(
                name = name,
                distro = distro,
                mode = mode,
                ramMb = ramMb,
                cpuCores = cpuCores,
                diskSizeGb = diskSizeGb,
                diskFormat = diskFormat,
                networkMode = networkMode,
                displayMode = displayMode,
                displayResolution = displayResolution,
                audioEnabled = audioEnabled,
                clipboardEnabled = clipboardEnabled,
                isoId = isoId,
                kernelPath = kernelPath,
                initrdPath = initrdPath,
            )
            res.fold(
                onSuccess = {
                    _storageSummary.value = repo.getStorageSummary()
                    showMessage("Created VM '${it.name}' with ${diskSizeGb} GB ${diskFormat.extension} disk.")
                    onCreated(true)
                },
                onFailure = {
                    showMessage(it.message ?: "Failed to create VM.")
                    onCreated(false)
                },
            )
        }
    }

    fun evaluateDiagnostics(vm: VmConfig, caps: DeviceCapabilities?): List<DiagnosticIssue> {
        val resolvedCaps = caps ?: return emptyList()
        return container.runtimeCoordinator.evaluateDiagnostics(vm, resolvedCaps)
    }

    fun changeVmBackend(vm: VmConfig, backendType: BackendType) {
        viewModelScope.launch {
            repo.updateVmBackend(vm, backendType)
            showMessage("Backend set to ${backendType.shortLabel}. No automatic fallback occurs.")
        }
    }

    fun importKernel(vm: VmConfig, uri: Uri) {
        viewModelScope.launch {
            showMessage("Validating ARM64 Linux kernel Image header...")
            repo.importKernelForVm(vm, uri).fold(
                onSuccess = { meta ->
                    showMessage("Kernel: ${meta.status.label} — ${meta.magicHex}")
                },
                onFailure = {
                    showMessage(it.message ?: "Kernel import failed.")
                },
            )
        }
    }

    fun prepareRootfs(vm: VmConfig) {
        viewModelScope.launch {
            showMessage("Extracting and verifying rootfs archive safely...")
            repo.prepareRootfsForVm(vm).fold(
                onSuccess = { report ->
                    showMessage("Rootfs ${report.status.label}: ${report.extractedFileCount} files (${report.elfArch}).")
                },
                onFailure = {
                    showMessage(it.message ?: "Rootfs preparation failed.")
                },
            )
        }
    }

    fun startVm(vm: VmConfig) {
        viewModelScope.launch {
            val caps = withContext(Dispatchers.IO) { container.capabilityDetector.inspect() }
            _capabilities.value = caps
            repo.updateVmStatus(vm.id, VmStatus.BOOTING, detail = "Running real hardware/permission pre-flight checks for ${vm.backendType.shortLabel}...")
            repo.log(vm.id, "INFO", "vm-runtime", "Starting preflight for '${vm.name}' using backend ${vm.backendType.backendId}.")

            val outcome = withContext(Dispatchers.IO) {
                container.runtimeCoordinator.bootVm(vm, caps)
            }
            when (outcome) {
                is VmBootOutcome.Started -> {
                    repo.updateVmStatus(vm.id, VmStatus.RUNNING, error = null, detail = outcome.detail, diagnosticCategory = null)
                    repo.log(vm.id, "INFO", outcome.backend, outcome.detail)
                    repo.audit(outcome.backend, "BOOT_VM", true, "VM ${vm.id} started.")
                }
                is VmBootOutcome.Rejected -> {
                    val primaryCategory = outcome.diagnostics.firstOrNull()?.category
                    repo.updateVmStatus(
                        vmId = vm.id,
                        status = outcome.status,
                        error = outcome.reason,
                        detail = "Blocked by ${outcome.backend} preflight",
                        diagnosticCategory = primaryCategory,
                    )
                    repo.log(vm.id, "WARN", outcome.backend, outcome.reason.replace("\n", " | "))
                    repo.audit(outcome.backend, "BOOT_VM", false, "Rejected (${outcome.status.label}): ${outcome.reason.lineSequence().firstOrNull().orEmpty()}")
                    appendTerminalDiagnostic(vm, outcome.status, outcome.backend, outcome.reason)
                    showMessage("${vm.name}: ${outcome.status.label} — check structured diagnostics.")
                }
            }
        }
    }

    fun stopVm(vm: VmConfig, force: Boolean = false) {
        viewModelScope.launch {
            val caps = _capabilities.value ?: withContext(Dispatchers.IO) { container.capabilityDetector.inspect() }
            repo.updateVmStatus(vm.id, VmStatus.STOPPING, detail = if (force) "Force stop requested" else "Graceful shutdown requested")
            val result = container.runtimeCoordinator.stopVm(vm, caps, force)
            repo.updateVmStatus(
                vm.id,
                VmStatus.STOPPED,
                error = null,
                detail = result.getOrElse { it.message ?: "Stopped" },
            )
            repo.log(vm.id, "INFO", "vm-runtime", result.getOrElse { it.message ?: "Stopped" })
            showMessage("${vm.name} marked Stopped.")
        }
    }

    fun restartVm(vm: VmConfig) {
        viewModelScope.launch {
            stopVm(vm, force = false)
            startVm(vm)
        }
    }

    fun resizeVmDisk(vm: VmConfig, newSizeGb: Int) {
        viewModelScope.launch {
            repo.resizeVmDisk(vm, newSizeGb).fold(
                onSuccess = {
                    _storageSummary.value = repo.getStorageSummary()
                    showMessage("Disk resized to $newSizeGb GB.")
                },
                onFailure = { showMessage(it.message ?: "Disk resize failed.") },
            )
        }
    }

    fun deleteVm(vm: VmConfig) {
        viewModelScope.launch {
            repo.deleteVm(vm)
            if (_selectedVmIdForDetail.value == vm.id) _selectedVmIdForDetail.value = null
            _storageSummary.value = repo.getStorageSummary()
            showMessage("Deleted '${vm.name}'.")
        }
    }

    fun exportVmConfig(vm: VmConfig, destinationUri: Uri) {
        viewModelScope.launch {
            val json = repo.exportVmConfigJson(vm)
            val res = withContext(Dispatchers.IO) {
                container.diskManager.exportJsonToSaf(json, destinationUri)
            }
            res.fold(
                onSuccess = {
                    repo.audit("vm-storage", "EXPORT_CONFIG_SAF", true, "Exported config JSON for ${vm.id}.")
                    showMessage("Exported VM configuration JSON.")
                },
                onFailure = { showMessage(it.message ?: "Export failed.") },
            )
        }
    }

    fun startOrResumeDownload(distro: DistroCatalogItem) {
        if (downloadJobs[distro.id]?.isActive == true) return
        _activeDownloadIds.update { it + distro.id }
        VmForegroundService.startForDownload(getApplication(), distro.name)

        val job = viewModelScope.launch {
            try {
                repo.log(null, "INFO", "download-manager", "Downloading ${distro.name} ${distro.version} from ${distro.officialMirrorHost}")
                val finalState = container.downloadManager.downloadAndVerify(distro) { progress ->
                    viewModelScope.launch {
                        repo.saveDistroProgress(progress)
                    }
                }
                repo.saveDistroProgress(finalState)
                when (finalState.state) {
                    DistroInstallState.INSTALLED -> {
                        repo.audit("download-manager", "DOWNLOAD_VERIFY", true, "${distro.id} SHA-256=${finalState.computedSha256?.take(16)} verified=${finalState.checksumVerified}")
                        showMessage("${distro.name} downloaded${if (finalState.checksumVerified) " & SHA-256 verified" else ""}.")
                    }
                    DistroInstallState.FAILED -> {
                        repo.log(null, "ERROR", "download-manager", "${distro.name}: ${finalState.errorMessage}")
                        showMessage(finalState.errorMessage ?: "Download failed.")
                    }
                    else -> Unit
                }
                _storageSummary.value = repo.getStorageSummary()
            } finally {
                _activeDownloadIds.update { it - distro.id }
                if (_activeDownloadIds.value.isEmpty()) {
                    VmForegroundService.stop(getApplication())
                }
            }
        }
        downloadJobs[distro.id] = job
    }

    fun cancelDownload(distro: DistroCatalogItem) {
        downloadJobs[distro.id]?.cancel()
        downloadJobs.remove(distro.id)
        _activeDownloadIds.update { it - distro.id }
        viewModelScope.launch {
            val partial = container.downloadManager.getPartialFile(distro)
            repo.saveDistroProgress(
                DistroDownloadProgress(
                    distroId = distro.id,
                    state = DistroInstallState.PAUSED,
                    bytesDownloaded = if (partial.exists()) partial.length() else 0L,
                    totalBytes = distro.estimatedBytes,
                    errorMessage = "Paused by user. Partial data kept for HTTP Range resume.",
                ),
            )
            if (_activeDownloadIds.value.isEmpty()) VmForegroundService.stop(getApplication())
            showMessage("Paused ${distro.name} download.")
        }
    }

    fun verifyDownloadedDistro(distro: DistroCatalogItem, expectedSha256: String?) {
        viewModelScope.launch {
            val file = container.downloadManager.getFinalFile(distro)
            if (!file.exists()) {
                showMessage("Image file not found locally.")
                return@launch
            }
            repo.saveDistroProgress(
                DistroDownloadProgress(
                    distroId = distro.id,
                    state = DistroInstallState.VERIFYING,
                    bytesDownloaded = file.length(),
                    totalBytes = file.length(),
                    localPath = file.absolutePath,
                ),
            )
            val computed = withContext(Dispatchers.IO) {
                SecurityUtils.computeFileSha256(file)
            }
            val cleanExpected = expectedSha256?.trim()?.takeIf { it.isNotEmpty() }
            val matched = cleanExpected == null || SecurityUtils.digestsEqual(cleanExpected, computed)
            repo.saveDistroProgress(
                DistroDownloadProgress(
                    distroId = distro.id,
                    state = if (matched) DistroInstallState.INSTALLED else DistroInstallState.FAILED,
                    bytesDownloaded = file.length(),
                    totalBytes = file.length(),
                    computedSha256 = computed,
                    expectedSha256 = cleanExpected,
                    checksumVerified = cleanExpected != null && matched,
                    localPath = file.absolutePath,
                    errorMessage = if (!matched) "Expected SHA-256 did not match computed hash." else null,
                ),
            )
            showMessage(
                when {
                    cleanExpected == null -> "SHA-256 computed: ${computed.take(12)}..."
                    matched -> "SHA-256 matches expected digest."
                    else -> "SHA-256 mismatch!"
                },
            )
        }
    }

    fun removeDistroInstall(distro: DistroCatalogItem) {
        downloadJobs[distro.id]?.cancel()
        downloadJobs.remove(distro.id)
        viewModelScope.launch {
            repo.removeDistroInstall(distro)
            _storageSummary.value = repo.getStorageSummary()
            showMessage("Removed ${distro.name} local image.")
        }
    }

    fun importIso(uri: Uri) {
        viewModelScope.launch {
            repo.importIsoFromSaf(uri).fold(
                onSuccess = {
                    showMessage("Imported '${it.fileName}' (${if (it.isIso9660) "ISO9660 valid" else "non-ISO9660"}). ")
                },
                onFailure = { showMessage(it.message ?: "Failed to import ISO.") },
            )
        }
    }

    fun verifyIso(record: IsoRecord, expectedHex: String?) {
        viewModelScope.launch {
            showMessage("Computing SHA-256 for ${record.fileName}...")
            repo.verifyIsoChecksum(record, expectedHex).fold(
                onSuccess = { hash ->
                    showMessage("SHA-256: ${hash.take(16)}...")
                },
                onFailure = { showMessage(it.message ?: "Verification failed.") },
            )
        }
    }

    fun deleteIso(record: IsoRecord) {
        viewModelScope.launch {
            repo.deleteIso(record)
            showMessage("Removed ISO '${record.fileName}'.")
        }
    }

    fun createTerminalSession(vm: VmConfig? = null) {
        val index = _terminalSessions.value.size + 1
        val id = "term_${UUID.randomUUID().toString().take(6)}"
        val session = TerminalSession(
            id = id,
            vmId = vm?.id,
            title = vm?.name?.take(14) ?: "Console $index",
            transport = "virtio-vsock / virtio-console",
            connected = false,
            statusBanner = "Disconnected — no active guest kernel stream",
            lines = listOf(
                TerminalLine(++lineSeq, "\u001B[1;36mSession $index\u001B[0m created for ${vm?.name ?: "unattached host view"}", isSystem = true),
                TerminalLine(++lineSeq, "Waiting for live virtio-vsock / virtio-console stream from a running VM.", isSystem = true),
            ),
        )
        _terminalSessions.update { it + session }
        _activeTerminalId.value = id
    }

    fun closeTerminalSession(sessionId: String) {
        if (_terminalSessions.value.size <= 1) return
        _terminalSessions.update { list -> list.filterNot { it.id == sessionId } }
        if (_activeTerminalId.value == sessionId) {
            _activeTerminalId.value = _terminalSessions.value.first().id
        }
    }

    fun selectTerminalSession(sessionId: String) {
        _activeTerminalId.value = sessionId
    }

    fun submitTerminalInput(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        val activeId = _activeTerminalId.value
        _terminalSessions.update { sessions ->
            sessions.map { session ->
                if (session.id != activeId) session
                else {
                    val newLines = mutableListOf<TerminalLine>()
                    newLines += TerminalLine(++lineSeq, "\u001B[90m> $trimmed\u001B[0m")
                    if (!session.connected) {
                        newLines += TerminalLine(
                            ++lineSeq,
                            "\u001B[31m[DISCONNECTED]\u001B[0m Cannot send input: no ARM64 guest VM shell is attached. No simulated shell output is returned.",
                            isError = true,
                        )
                    }
                    session.copy(lines = (session.lines + newLines).takeLast(300))
                }
            }
        }
    }

    fun clearActiveTerminal() {
        val activeId = _activeTerminalId.value
        _terminalSessions.update { sessions ->
            sessions.map { s ->
                if (s.id != activeId) s else s.copy(
                    lines = listOf(TerminalLine(++lineSeq, "Buffer cleared. Still disconnected from guest VM.", isSystem = true)),
                )
            }
        }
    }

    fun updateTheme(pref: ThemePreference) {
        viewModelScope.launch { repo.updateTheme(pref) }
    }

    fun updateDefaults(ramMb: Int, cpuCores: Int, preferProtected: Boolean) {
        viewModelScope.launch { repo.updateDefaults(ramMb, cpuCores, preferProtected) }
    }

    fun updateGuards(thermalGuard: Boolean, batteryGuard: Boolean, devPoc: Boolean) {
        viewModelScope.launch { repo.updateGuards(thermalGuard, batteryGuard, devPoc) }
    }

    fun clearLogs() {
        viewModelScope.launch { repo.clearLogs() }
    }

    private fun appendTerminalDiagnostic(vm: VmConfig, status: VmStatus, backend: String, reason: String) {
        val activeId = _activeTerminalId.value
        _terminalSessions.update { sessions ->
            sessions.map { session ->
                if (session.id != activeId) session
                else {
                    val added = mutableListOf(
                        TerminalLine(++lineSeq, "\u001B[1;33m[PREFLIGHT ${status.label.uppercase()}]\u001B[0m ${vm.name} ($backend)", isSystem = true),
                    )
                    reason.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                        added += TerminalLine(++lineSeq, "\u001B[31m  • $line\u001B[0m", isError = true)
                    }
                    session.copy(lines = (session.lines + added).takeLast(300))
                }
            }
        }
    }

    class Factory(
        private val application: Application,
        private val container: AppContainer,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AlsViewModel(application, container) as T
        }
    }
}
