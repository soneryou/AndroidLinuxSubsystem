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
import org.androidlinux.subsystem.runtime.elf.ElfBinaryInspector
import org.androidlinux.subsystem.runtime.model.BridgeStatus
import org.androidlinux.subsystem.runtime.model.ElfInspectionReport
import org.androidlinux.subsystem.runtime.model.InitStrategy
import org.androidlinux.subsystem.runtime.model.LibcType
import org.androidlinux.subsystem.runtime.model.LinuxProcessInfo
import org.androidlinux.subsystem.runtime.model.RuntimeIdentity
import org.androidlinux.subsystem.runtime.model.UserspaceBackendType
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import org.androidlinux.subsystem.runtime.model.UserspaceEnvSpec
import org.androidlinux.subsystem.runtime.model.UserspaceStatus
import org.androidlinux.subsystem.runtime.process.LinuxProcessManager
import java.io.File
import java.util.UUID

sealed interface AppDestination {
    data object Home : AppDestination
    data object Distros : AppDestination
    data object Vms : AppDestination
    data object Terminal : AppDestination
    data object Files : AppDestination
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
    private val processManager = LinuxProcessManager(viewModelScope)
    private val downloadJobs = mutableMapOf<String, Job>()

    val catalog: List<DistroCatalogItem> = DistroCatalog.items
    val procSysPolicy: List<Pair<String, String>> = container.fsBridge.describeProcAndSysPolicy()
    val sharedStoragePath: String get() = container.fsBridge.sharedRoot.absolutePath

    val runningProcesses: StateFlow<List<LinuxProcessInfo>> = processManager.processes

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

    private val _userspaceCompat = MutableStateFlow<UserspaceCompatibilityReport?>(null)
    val userspaceCompat: StateFlow<UserspaceCompatibilityReport?> = _userspaceCompat.asStateFlow()

    private val _bridgeStatus = MutableStateFlow<BridgeStatus?>(null)
    val bridgeStatus: StateFlow<BridgeStatus?> = _bridgeStatus.asStateFlow()

    private val _sharedFiles = MutableStateFlow<List<File>>(emptyList())
    val sharedFiles: StateFlow<List<File>> = _sharedFiles.asStateFlow()

    private val _envBackends = MutableStateFlow<Map<String, UserspaceBackendType>>(emptyMap())
    val envBackends: StateFlow<Map<String, UserspaceBackendType>> = _envBackends.asStateFlow()

    private val _envElfReports = MutableStateFlow<Map<String, ElfInspectionReport>>(emptyMap())
    val envElfReports: StateFlow<Map<String, ElfInspectionReport>> = _envElfReports.asStateFlow()

    private val _lastElfReport = MutableStateFlow<ElfInspectionReport?>(null)
    val lastElfReport: StateFlow<ElfInspectionReport?> = _lastElfReport.asStateFlow()

    private val _notificationBridgeEnabled = MutableStateFlow(false)
    val notificationBridgeEnabled: StateFlow<Boolean> = _notificationBridgeEnabled.asStateFlow()

    private val _clipboardBridgeEnabled = MutableStateFlow(true)
    val clipboardBridgeEnabled: StateFlow<Boolean> = _clipboardBridgeEnabled.asStateFlow()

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
                title = "Shell 1",
                transport = "PRoot / Shared Android Kernel",
                connected = false,
                statusBanner = "No active PRoot shell process attached",
                lines = listOf(
                    TerminalLine(1L, "\u001B[1;36mAndroid Linux Subsystem\u001B[0m — ${RuntimeIdentity.EXECUTION_MODE_LABEL}", isSystem = true),
                    TerminalLine(2L, "Backend: PRoot userspace translation (no root, AVF, or pKVM required).", isSystem = true),
                    TerminalLine(3L, "\u001B[33mStatus:\u001B[0m No live PRoot shell process is currently attached.", isSystem = true),
                    TerminalLine(4L, "Prepare a rootfs and launch an environment from Envs to stream real stdout/stderr.", isSystem = true),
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
            val uCompat = withContext(Dispatchers.IO) { container.compatEngine.inspect() }
            val bridge = withContext(Dispatchers.IO) { container.apiBridges.inspectStatus(_notificationBridgeEnabled.value) }
            val shared = withContext(Dispatchers.IO) { container.fsBridge.listSharedFiles() }
            val caps = withContext(Dispatchers.IO) { container.capabilityDetector.inspect() }
            val storage = repo.getStorageSummary()
            _userspaceCompat.value = uCompat
            _bridgeStatus.value = bridge
            _sharedFiles.value = shared
            _capabilities.value = caps
            _storageSummary.value = storage
            repo.log(
                vmId = null,
                level = "INFO",
                component = "compat-engine",
                message = "Userspace probe: ${uCompat.overallTier.label} · Kernel ${uCompat.hostKernel.osVersion} · PRoot=${if (uCompat.prootExecutable) "ready" else "not bundled"} · AVF not required",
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

    fun buildUserspaceSpec(vm: VmConfig): UserspaceEnvSpec {
        val prepared = vm.rootfsPreparedPath?.takeIf { File(it).exists() }
        val rootfsDir = prepared ?: container.fsBridge.getRootfsDir(vm.id).absolutePath
        val backend = _envBackends.value[vm.id] ?: UserspaceBackendType.PROOT
        val libc = if (vm.distroId.contains("alpine", ignoreCase = true)) LibcType.MUSL else LibcType.GLIBC
        val init = when {
            vm.distroId.contains("alpine", ignoreCase = true) -> InitStrategy.OPENRC
            vm.distroId.contains("ubuntu", ignoreCase = true) ||
                vm.distroId.contains("debian", ignoreCase = true) ||
                vm.distroId.contains("fedora", ignoreCase = true) ||
                vm.distroId.contains("arch", ignoreCase = true) -> InitStrategy.DIRECT_SHELL
            else -> InitStrategy.DIRECT_SHELL
        }
        val running = processManager.isRunning(vm.id)
        val status = when {
            running -> UserspaceStatus.RUNNING
            vm.rootfsPreparedPath != null && File(vm.rootfsPreparedPath).exists() -> UserspaceStatus.STOPPED
            vm.rootfsPath != null -> UserspaceStatus.NOT_INSTALLED
            else -> UserspaceStatus.NOT_INSTALLED
        }
        return UserspaceEnvSpec(
            id = vm.id,
            name = vm.name,
            distroId = vm.distroId,
            distroName = vm.distroName,
            rootfsDirPath = rootfsDir,
            archivePath = vm.rootfsPath,
            backendType = backend,
            libcType = libc,
            initStrategy = init,
            shellPath = if (libc == LibcType.MUSL) "/bin/sh" else "/bin/bash",
            workingDir = "/root",
            fakeRoot = true,
            bindSharedStorage = true,
            status = status,
            lastElfReport = _envElfReports.value[vm.id],
        )
    }

    fun buildProotArgvPreview(vm: VmConfig): List<String> =
        container.prootBackend.buildArgvPreview(buildUserspaceSpec(vm))

    fun setUserspaceBackend(envId: String, backend: UserspaceBackendType) {
        _envBackends.update { it + (envId to backend) }
        showMessage("Userspace backend set to ${backend.shortLabel}.")
    }

    fun startUserspaceShell(vm: VmConfig) {
        viewModelScope.launch {
            val compat = withContext(Dispatchers.IO) { container.compatEngine.inspect() }
            _userspaceCompat.value = compat
            val spec = buildUserspaceSpec(vm)

            if (spec.backendType == UserspaceBackendType.NATIVE_DIRECT) {
                val err = container.nativeBackend.buildLaunchCommand(spec, compat).exceptionOrNull()
                val msg = err?.message ?: "Native Direct backend is experimental (Phase 5)."
                repo.updateVmStatus(vm.id, VmStatus.UNSUPPORTED, error = msg, detail = "Native Direct backend not yet executable")
                repo.log(vm.id, "WARN", "native-direct", msg)
                appendTerminalDiagnostic(vm, VmStatus.UNSUPPORTED, "native-direct", msg)
                showMessage(msg)
                return@launch
            }

            val argvResult = container.prootBackend.buildLaunchCommand(spec, compat, command = null)
            if (argvResult.isFailure) {
                val msg = argvResult.exceptionOrNull()?.message ?: "PRoot launch prerequisites not satisfied."
                repo.updateVmStatus(vm.id, VmStatus.UNSUPPORTED, error = msg, detail = "PRoot preflight blocked")
                repo.log(vm.id, "WARN", "proot-backend", msg)
                appendTerminalDiagnostic(vm, VmStatus.UNSUPPORTED, "proot-backend", msg)
                showMessage("${vm.name}: ${msg.lineSequence().firstOrNull().orEmpty()}")
                return@launch
            }

            val argv = argvResult.getOrThrow()
            val envVars = container.prootBackend.buildEnvironmentVariables(spec)
            val termSessionId = createOrAttachUserspaceSession(vm)
            val startRes = withContext(Dispatchers.IO) {
                processManager.startProcess(
                    envId = vm.id,
                    argv = argv,
                    envVars = envVars,
                    workingDir = container.fsBridge.runtimeRoot.absolutePath,
                    onOutputLine = { line, isErr ->
                        appendLineToSession(termSessionId, line, isError = isErr)
                    },
                    onExit = { code ->
                        viewModelScope.launch {
                            repo.updateVmStatus(vm.id, VmStatus.STOPPED, error = null, detail = "PRoot shell exited (code $code)")
                            markSessionConnected(termSessionId, false, "Process exited (code $code)")
                            appendLineToSession(termSessionId, "\u001B[33m[EXITED code=$code]\u001B[0m PRoot shell terminated.", isSystem = true)
                            if (processManager.processes.value.isEmpty() && _activeDownloadIds.value.isEmpty()) {
                                VmForegroundService.stop(getApplication())
                            }
                        }
                    },
                )
            }

            startRes.fold(
                onSuccess = { info ->
                    VmForegroundService.startForEnvironment(getApplication(), vm.name)
                    repo.updateVmStatus(vm.id, VmStatus.RUNNING, error = null, detail = "PRoot PID ${info.pid} active (shared Android kernel)")
                    repo.log(vm.id, "INFO", "proot-backend", "Launched PRoot shell PID ${info.pid} for '${vm.name}'.")
                    repo.audit("proot-backend", "START_SHELL", true, "Env ${vm.id} PID=${info.pid}")
                    markSessionConnected(termSessionId, true, "Connected via PRoot · PID ${info.pid} (shared kernel)")
                    appendLineToSession(termSessionId, "\u001B[1;32m[ATTACHED]\u001B[0m PRoot PID ${info.pid} — shared Android kernel (${compat.hostKernel.osVersion}).", isSystem = true)
                    _activeDestination.value = AppDestination.Terminal
                    showMessage("Started ${vm.name} via PRoot (PID ${info.pid}).")
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to spawn PRoot process."
                    repo.updateVmStatus(vm.id, VmStatus.FAILED, error = msg, detail = "PRoot exec failed")
                    repo.log(vm.id, "ERROR", "proot-backend", msg)
                    appendTerminalDiagnostic(vm, VmStatus.FAILED, "proot-backend", msg)
                    showMessage("PRoot start failed: $msg")
                },
            )
        }
    }

    fun stopUserspaceEnv(vm: VmConfig, force: Boolean = false) {
        viewModelScope.launch {
            val stoppedReal = processManager.stopEnvironment(vm.id, force = force)
            if (stoppedReal) {
                repo.updateVmStatus(vm.id, VmStatus.STOPPED, error = null, detail = if (force) "PRoot force-killed" else "PRoot shell terminated")
                repo.log(vm.id, "INFO", "proot-backend", "Stopped PRoot process for '${vm.name}' (force=$force).")
                _terminalSessions.update { list ->
                    list.map { s ->
                        if (s.vmId == vm.id) s.copy(connected = false, statusBanner = "Disconnected — environment stopped") else s
                    }
                }
                if (processManager.processes.value.isEmpty() && _activeDownloadIds.value.isEmpty()) {
                    VmForegroundService.stop(getApplication())
                }
                showMessage("Stopped ${vm.name}.")
            } else {
                stopVm(vm, force)
            }
        }
    }

    fun prepareUserspaceRootfs(vm: VmConfig) {
        viewModelScope.launch {
            showMessage("Extracting rootfs into isolated userspace layout...")
            repo.prepareRootfsForVm(vm).fold(
                onSuccess = { report ->
                    withContext(Dispatchers.IO) {
                        val destDir = report.preparedDirPath?.let { File(it) }
                        if (destDir != null) {
                            ensureMinimalFhsOverlay(destDir)
                            val elf = inspectRootfsElfInternal(destDir)
                            if (elf != null) {
                                _envElfReports.update { it + (vm.id to elf) }
                                _lastElfReport.value = elf
                            }
                        }
                    }
                    _storageSummary.value = repo.getStorageSummary()
                    showMessage("RootFS ${report.status.label}: ${report.extractedFileCount} files (${report.elfArch}).")
                },
                onFailure = {
                    showMessage(it.message ?: "RootFS preparation failed.")
                },
            )
        }
    }

    fun inspectEnvElf(vm: VmConfig) {
        viewModelScope.launch {
            val spec = buildUserspaceSpec(vm)
            val report = withContext(Dispatchers.IO) {
                inspectRootfsElfInternal(File(spec.rootfsDirPath))
            }
            if (report == null) {
                showMessage("No ELF binary found inside ${vm.name} rootfs yet. Extract/prepare RootFS first.")
            } else {
                _envElfReports.update { it + (vm.id to report) }
                _lastElfReport.value = report
                repo.log(vm.id, if (report.isArm64) "INFO" else "WARN", "elf-inspector", "${report.fileName}: ${report.architecture} · ${report.libcType.label} · ${report.compatibilityTier.label}")
                showMessage("ELF: ${report.architecture} · ${report.libcType.label} (${report.compatibilityTier.label})")
            }
        }
    }

    fun importSharedFile(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { container.apiBridges.importFileToShared(uri) }
            res.fold(
                onSuccess = { file ->
                    _sharedFiles.value = withContext(Dispatchers.IO) { container.fsBridge.listSharedFiles() }
                    repo.audit("storage-bridge", "SAF_IMPORT", true, "Imported '${file.name}' into /mnt/shared")
                    showMessage("Imported '${file.name}' into /mnt/shared.")
                },
                onFailure = {
                    showMessage(it.message ?: "Failed to import shared file.")
                },
            )
        }
    }

    fun deleteSharedFile(file: File) {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { runCatching { file.delete() }.getOrDefault(false) }
            _sharedFiles.value = withContext(Dispatchers.IO) { container.fsBridge.listSharedFiles() }
            if (deleted) showMessage("Removed '${file.name}' from /mnt/shared.")
        }
    }

    fun readClipboardToMessage() {
        val text = container.apiBridges.readHostClipboardText()
        if (text.isNullOrEmpty()) {
            showMessage("Android clipboard is empty.")
        } else {
            showMessage("Clipboard read (${text.length} chars): ${text.take(40)}")
        }
    }

    fun writeClipboardTest(text: String) {
        val ok = container.apiBridges.writeHostClipboardText("Android Linux Subsystem", text)
        showMessage(if (ok) "Copied to Android clipboard." else "Clipboard service unavailable.")
    }

    fun toggleNotificationBridge(enabled: Boolean) {
        _notificationBridgeEnabled.value = enabled
        viewModelScope.launch {
            _bridgeStatus.value = withContext(Dispatchers.IO) { container.apiBridges.inspectStatus(enabled) }
        }
    }

    fun toggleClipboardBridge(enabled: Boolean) {
        _clipboardBridgeEnabled.value = enabled
    }

    private fun inspectRootfsElfInternal(rootfsDir: File): ElfInspectionReport? {
        if (!rootfsDir.exists() || !rootfsDir.isDirectory) return null
        val candidates = listOf(
            File(rootfsDir, "bin/busybox"),
            File(rootfsDir, "bin/sh"),
            File(rootfsDir, "bin/bash"),
            File(rootfsDir, "usr/bin/env"),
            File(rootfsDir, "sbin/init"),
        )
        val target = candidates.firstOrNull { it.exists() && it.isFile && it.length() >= 64L } ?: return null
        return ElfBinaryInspector.inspectFile(target)
    }

    private fun ensureMinimalFhsOverlay(rootfsDir: File) {
        listOf("dev", "proc", "sys", "tmp", "mnt/shared", "etc", "root", "run", "var").forEach { rel ->
            val d = File(rootfsDir, rel)
            if (!d.exists()) d.mkdirs()
        }
        val resolv = File(rootfsDir, "etc/resolv.conf")
        if (!resolv.exists()) {
            resolv.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        }
        val hosts = File(rootfsDir, "etc/hosts")
        if (!hosts.exists()) {
            hosts.writeText("127.0.0.1 localhost\n::1 localhost\n")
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
        prepareUserspaceRootfs(vm)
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

    private fun createOrAttachUserspaceSession(vm: VmConfig): String {
        val existing = _terminalSessions.value.firstOrNull { it.vmId == vm.id }
        if (existing != null) {
            _activeTerminalId.value = existing.id
            return existing.id
        }
        val id = "term_${UUID.randomUUID().toString().take(6)}"
        val session = TerminalSession(
            id = id,
            vmId = vm.id,
            title = vm.name.take(14),
            transport = "PRoot / Shared Android Kernel",
            connected = false,
            statusBanner = "Starting PRoot shell...",
            lines = listOf(
                TerminalLine(++lineSeq, "\u001B[1;36m${vm.name}\u001B[0m — ${RuntimeIdentity.EXECUTION_MODE_LABEL}", isSystem = true),
            ),
        )
        _terminalSessions.update { it + session }
        _activeTerminalId.value = id
        return id
    }

    private fun markSessionConnected(sessionId: String, connected: Boolean, banner: String) {
        _terminalSessions.update { sessions ->
            sessions.map { s ->
                if (s.id != sessionId) s else s.copy(connected = connected, statusBanner = banner)
            }
        }
    }

    private fun appendLineToSession(sessionId: String, text: String, isSystem: Boolean = false, isError: Boolean = false) {
        _terminalSessions.update { sessions ->
            sessions.map { s ->
                if (s.id != sessionId) s else s.copy(
                    lines = (s.lines + TerminalLine(++lineSeq, text, isSystem = isSystem, isError = isError)).takeLast(300),
                )
            }
        }
    }

    fun createTerminalSession(vm: VmConfig? = null) {
        val index = _terminalSessions.value.size + 1
        val id = "term_${UUID.randomUUID().toString().take(6)}"
        val session = TerminalSession(
            id = id,
            vmId = vm?.id,
            title = vm?.name?.take(14) ?: "Shell $index",
            transport = "PRoot / Shared Android Kernel",
            connected = false,
            statusBanner = "Disconnected — start environment to attach PRoot shell",
            lines = listOf(
                TerminalLine(++lineSeq, "\u001B[1;36mSession $index\u001B[0m created for ${vm?.name ?: "unattached shell view"}", isSystem = true),
                TerminalLine(++lineSeq, "Tip: test commands once attached: uname -m, uname -r (host kernel), cat /etc/os-release, id, pwd, ls /, ps", isSystem = true),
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
        val activeSession = _terminalSessions.value.firstOrNull { it.id == activeId } ?: return
        val envId = activeSession.vmId
        if (activeSession.connected && envId != null && processManager.isRunning(envId)) {
            appendLineToSession(activeId, "\u001B[90m$ $trimmed\u001B[0m")
            val sendRes = processManager.sendInput(envId, trimmed)
            if (sendRes.isFailure) {
                appendLineToSession(
                    activeId,
                    "\u001B[31m[WRITE FAILED]\u001B[0m ${sendRes.exceptionOrNull()?.message}",
                    isError = true,
                )
            }
            return
        }
        _terminalSessions.update { sessions ->
            sessions.map { session ->
                if (session.id != activeId) session
                else {
                    val newLines = listOf(
                        TerminalLine(++lineSeq, "\u001B[90m> $trimmed\u001B[0m"),
                        TerminalLine(
                            ++lineSeq,
                            "\u001B[31m[DISCONNECTED]\u001B[0m No live PRoot shell process is attached. No simulated shell output is returned. Bundle ARM64 proot and start an environment from Envs.",
                            isError = true,
                        ),
                    )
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
                    lines = listOf(
                        TerminalLine(
                            ++lineSeq,
                            if (s.connected) "Buffer cleared. PRoot shell remains attached." else "Buffer cleared. Disconnected from PRoot shell.",
                            isSystem = true,
                        ),
                    ),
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

    override fun onCleared() {
        processManager.stopAll()
        super.onCleared()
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
