// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.runtime

import org.androidlinux.subsystem.core.artifacts.KernelArtifactManager
import org.androidlinux.subsystem.core.model.AvfAvailabilityState
import org.androidlinux.subsystem.core.model.BackendType
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.model.DiagnosticCategory
import org.androidlinux.subsystem.core.model.DiagnosticIssue
import org.androidlinux.subsystem.core.model.KernelStatus
import org.androidlinux.subsystem.core.model.RootfsStatus
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmStatus
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Clean backend abstraction supporting separate virtualization engines without
 * silent fallbacks between hardware virtualization and software emulation.
 */
interface VirtualizationBackend {
    val backendType: BackendType
    suspend fun detectCapabilities(): VmCapabilities
    suspend fun createVm(config: VmConfig): VmResult
    suspend fun startVm(vmId: String): VmResult
    suspend fun stopVm(vmId: String): VmResult
    suspend fun getVmState(vmId: String): VmState
    suspend fun getVmLogs(vmId: String): List<VmLog>
}

data class VmCapabilities(
    val backendType: BackendType,
    val available: Boolean,
    val hardwareAccelerated: Boolean,
    val protectedVmSupported: Boolean,
    val nonProtectedVmSupported: Boolean,
    val summary: String,
    val issues: List<DiagnosticIssue>,
)

data class VmResult(
    val success: Boolean,
    val status: VmStatus,
    val message: String,
    val diagnostics: List<DiagnosticIssue> = emptyList(),
)

data class VmState(
    val vmId: String,
    val status: VmStatus,
    val backendType: BackendType,
    val hasLiveProcess: Boolean,
    val detail: String,
)

data class VmLog(
    val timestampMillis: Long,
    val level: String,
    val source: String,
    val message: String,
)

sealed interface VmBootOutcome {
    data class Started(val backend: String, val detail: String) : VmBootOutcome
    data class Rejected(
        val status: VmStatus,
        val reason: String,
        val backend: String,
        val diagnostics: List<DiagnosticIssue> = emptyList(),
    ) : VmBootOutcome
}

data class GuestSessionHandle(
    val vmId: String,
    val transport: String,
    val isConnected: Boolean,
    val process: Process? = null,
)

/**
 * Evaluates structured, actionable diagnostics grouped into the 8 required categories.
 */
object StructuredDiagnostics {

    fun evaluate(config: VmConfig, caps: DeviceCapabilities): List<DiagnosticIssue> {
        return when (config.backendType) {
            BackendType.AVF -> evaluateAvf(config, caps)
            BackendType.QEMU_TCG -> evaluateQemuTcg(config, caps)
            BackendType.CROSVM_POC -> evaluateCrosvmPoc(config, caps)
        }
    }

    fun evaluateAvf(config: VmConfig, caps: DeviceCapabilities): List<DiagnosticIssue> {
        val issues = mutableListOf<DiagnosticIssue>()

        if (!caps.isArm64) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.PLATFORM_UNSUPPORTED,
                title = "Unsupported CPU architecture",
                detail = "Host ABI (${caps.supportedAbis.joinToString()}) is not ARM64 / AArch64.",
                nextStep = "Run on an ARM64 Android device or select the QEMU TCG compatibility backend if a binary is supplied.",
            )
        }
        if (caps.apiLevel < 33) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.PLATFORM_UNSUPPORTED,
                title = "Android version below AVF minimum",
                detail = "AVF requires Android 13 (API 33)+. Running API ${caps.apiLevel}.",
                nextStep = "Upgrade to an Android 13+ device with AVF enabled by the OEM.",
            )
        }
        if (!caps.hasAvfClass || caps.avfState == AvfAvailabilityState.UNAVAILABLE) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE,
                title = "AVF API unavailable",
                detail = "android.system.virtualmachine.VirtualMachineManager is not exposed or VirtualizationService is unavailable on this runtime.",
                nextStep = "An ordinary Android app cannot enable AVF. Use an AVF-capable OEM device/firmware or explicitly switch backend to QEMU TCG (software compatibility).",
            )
        }
        if (!caps.hasManageVmPermission) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.PERMISSION_MISSING,
                title = "Missing MANAGE_VIRTUAL_MACHINE permission",
                detail = "android.permission.MANAGE_VIRTUAL_MACHINE is privileged/signature-protected on production Android builds.",
                nextStep = "Ordinary apps cannot grant this permission to themselves. Official AVF launch requires system-app/OEM integration or ADB-privileged dev builds.",
            )
        }
        if (config.protectedVmRequested && !caps.hasProtectedVmCapability) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE,
                title = "Protected VM (pKVM) unsupported",
                detail = "CAPABILITY_PROTECTED_VM is not reported by this runtime/firmware.",
                nextStep = "Disable Protected VM requirement only if non-protected AVF VMs are reported supported, or switch to an explicit compatibility backend.",
            )
        } else if (!config.protectedVmRequested && caps.hasAvfClass && caps.hasManageVmPermission && !caps.hasNonProtectedVmCapability) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE,
                title = "Non-protected VM unsupported",
                detail = "CAPABILITY_NON_PROTECTED_VM is not reported by this runtime/firmware.",
                nextStep = "Verify OEM firmware enables VirtualizationService and non-protected VM support.",
            )
        }
        issues += evaluateArtifactsAndResources(config, caps)
        return issues
    }

    fun evaluateQemuTcg(config: VmConfig, caps: DeviceCapabilities): List<DiagnosticIssue> {
        val issues = mutableListOf<DiagnosticIssue>()
        if (!caps.qemuExecutable || caps.qemuBinaryPath.isNullOrBlank()) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE,
                title = "QEMU TCG binary not installed",
                detail = "No executable qemu-system-aarch64 binary was found in app-accessible paths (nativeLibraryDir or files/bin/qemu-system-aarch64). QEMU TCG does NOT claim pKVM protection or hardware acceleration.",
                nextStep = "Provide an Android-compatible ARM64 qemu-system-aarch64 executable in app storage/build, or use a device with authorized AVF support.",
            )
        }
        issues += evaluateArtifactsAndResources(config, caps)
        return issues
    }

    fun evaluateCrosvmPoc(config: VmConfig, caps: DeviceCapabilities): List<DiagnosticIssue> {
        val issues = mutableListOf<DiagnosticIssue>()
        if (!caps.isArm64) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.PLATFORM_UNSUPPORTED,
                title = "Non-ARM64 host CPU",
                detail = "Direct crosvm PoC targets ARM64 hosts only.",
                nextStep = "Use an ARM64 Linux/Android device.",
            )
        }
        if (!caps.devKvmAccessible) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.PERMISSION_MISSING,
                title = if (caps.devKvmExists) "/dev/kvm access denied" else "/dev/kvm missing",
                detail = if (caps.devKvmExists) {
                    "/dev/kvm exists but SELinux/Android sandbox denies read-write access to this app UID."
                } else {
                    "/dev/kvm device node is absent on this device."
                },
                nextStep = "Standard Android apps cannot access /dev/kvm directly. Remember: a crosvm command preview does NOT prove launch.",
            )
        }
        if (caps.crosvmPath == null || !caps.crosvmExecutable) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE,
                title = "No executable crosvm binary",
                detail = "No app-executable crosvm binary found (${caps.crosvmPath ?: "absent"}).",
                nextStep = "Do not rely on extracting incompatible system crosvm binaries. Use official AVF or a compatible QEMU TCG backend.",
            )
        }
        issues += evaluateArtifactsAndResources(config, caps)
        return issues
    }

    private fun evaluateArtifactsAndResources(config: VmConfig, caps: DeviceCapabilities): List<DiagnosticIssue> {
        val issues = mutableListOf<DiagnosticIssue>()

        if (config.kernelPath.isNullOrBlank()) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.KERNEL_MISSING,
                title = "ARM64 Linux kernel image missing",
                detail = "No ARM64 Linux kernel Image is configured for direct VM boot.",
                nextStep = "Import a verified ARM64 Linux kernel `Image` (magic 0x644d5241) using the Import Kernel button. See docs/KERNEL_PREPARATION.md.",
            )
        } else {
            val kFile = File(config.kernelPath)
            if (!kFile.exists() || !kFile.isFile) {
                issues += DiagnosticIssue(
                    category = DiagnosticCategory.KERNEL_MISSING,
                    title = "Configured kernel file not found",
                    detail = "Kernel path does not exist on disk: ${config.kernelPath}",
                    nextStep = "Re-import your ARM64 Linux kernel Image via SAF.",
                )
            } else if (config.kernelStatus == KernelStatus.INCOMPATIBLE) {
                issues += DiagnosticIssue(
                    category = DiagnosticCategory.BOOT_CONFIG_INVALID,
                    title = "Incompatible kernel image",
                    detail = "The configured kernel failed ARM64 Linux Image header validation.",
                    nextStep = "Provide an uncompressed ARM64 `Image` (not ELF vmlinux or x86 bzImage).",
                )
            } else {
                val meta = KernelArtifactManager.inspectKernelStream(
                    kFile.inputStream().buffered(),
                    kFile.length(),
                )
                if (!meta.isArm64LinuxImage) {
                    issues += DiagnosticIssue(
                        category = DiagnosticCategory.BOOT_CONFIG_INVALID,
                        title = "Kernel header validation failed",
                        detail = meta.note,
                        nextStep = "Import a valid ARM64 Linux kernel Image (magic ARM\\x64 at offset 0x38).",
                    )
                }
            }
        }

        val diskExists = config.diskPath.isNotBlank() && File(config.diskPath).exists()
        val hasPreparedRootfs = config.rootfsStatus == RootfsStatus.VERIFIED &&
            !config.rootfsPreparedPath.isNullOrBlank() &&
            File(config.rootfsPreparedPath).exists()
        if (!diskExists) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.BOOT_CONFIG_INVALID,
                title = "Virtual disk image missing",
                detail = "Attached disk path does not exist: ${config.diskPath}",
                nextStep = "Recreate the VM disk or restore disk.img to app-confined storage.",
            )
        }
        if (config.rootfsPath.isNullOrBlank() && config.isoId.isNullOrBlank() && !hasPreparedRootfs) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.ROOTFS_MISSING,
                title = "Linux root filesystem missing",
                detail = "No Alpine/Linux rootfs archive or prepared rootfs is linked to this VM.",
                nextStep = "Download the ARM64 rootfs from Distros or prepare your existing alpine-arm64.tar.gz. Note: tar.gz is not a bootable disk image.",
            )
        } else if (config.rootfsStatus == RootfsStatus.ARCHIVE_ONLY && config.initrdPath.isNullOrBlank()) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.ROOTFS_MISSING,
                title = "Rootfs is archive-only",
                detail = "A raw .tar.gz archive (e.g. alpine-arm64.tar.gz) is attached without an extracted/verified rootfs or bootable initrd/ext4 image.",
                nextStep = "Run 'Prepare Rootfs' to safely extract & verify ARM64 ELF binaries, then package into ext4/initramfs for direct boot.",
                isBlocker = false,
            )
        }

        if (caps.availableRamMb > 0L && config.ramMb > caps.availableRamMb) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.BOOT_CONFIG_INVALID,
                title = "Insufficient available RAM",
                detail = "VM requests ${config.ramMb} MB RAM, exceeding currently free memory (${caps.availableRamMb} MB).",
                nextStep = "Close background apps or lower VM RAM allocation.",
            )
        }
        if (caps.thermalSeverity >= 4) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.VM_LAUNCH_FAILED,
                title = "Thermal protection active",
                detail = "Device thermal state is ${caps.thermalStatusLabel}.",
                nextStep = "Allow the device to cool before launching a VM.",
            )
        }
        return issues
    }
}

/**
 * Primary production backend targeting Android Virtualization Framework (AVF)
 * (`android.system.virtualmachine.VirtualMachineManager`).
 * Never silently falls back to QEMU TCG or proot/chroot.
 */
class AvfBackend(
    private val capabilityProvider: () -> DeviceCapabilities,
) : VirtualizationBackend {
    override val backendType: BackendType = BackendType.AVF

    private val registry = ConcurrentHashMap<String, VmConfig>()
    private val logs = ConcurrentHashMap<String, MutableList<VmLog>>()

    override suspend fun detectCapabilities(): VmCapabilities {
        val caps = capabilityProvider()
        val issues = mutableListOf<DiagnosticIssue>()
        if (caps.avfState == AvfAvailabilityState.UNAVAILABLE) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE,
                title = "AVF API unavailable",
                detail = "VirtualMachineManager is not exposed on this Android runtime.",
                nextStep = "Requires OEM firmware exposing com.android.virt APEX.",
            )
        } else if (!caps.hasManageVmPermission) {
            issues += DiagnosticIssue(
                category = DiagnosticCategory.PERMISSION_MISSING,
                title = "MANAGE_VIRTUAL_MACHINE denied",
                detail = "App lacks privileged authorization for AVF.",
                nextStep = "Requires system-app or OEM authorization.",
            )
        }
        val available = caps.avfState == AvfAvailabilityState.PROTECTED_SUPPORTED ||
            caps.avfState == AvfAvailabilityState.NON_PROTECTED_SUPPORTED
        return VmCapabilities(
            backendType = backendType,
            available = available,
            hardwareAccelerated = available,
            protectedVmSupported = caps.hasProtectedVmCapability && caps.hasManageVmPermission,
            nonProtectedVmSupported = caps.hasNonProtectedVmCapability && caps.hasManageVmPermission,
            summary = caps.avfState.label,
            issues = issues,
        )
    }

    override suspend fun createVm(config: VmConfig): VmResult {
        registry[config.id] = config
        appendLog(config.id, "INFO", "Registered VM '${config.name}' with AVF backend (${config.ramMb} MB RAM, ${config.cpuCores} vCPU).")
        return VmResult(true, VmStatus.INSTALLED, "Registered with AVF backend.")
    }

    override suspend fun startVm(vmId: String): VmResult {
        val config = registry[vmId]
            ?: return VmResult(false, VmStatus.FAILED, "VM '$vmId' is not registered with AVF backend.")
        val caps = capabilityProvider()
        val blockers = StructuredDiagnostics.evaluateAvf(config, caps).filter { it.isBlocker }
        if (blockers.isNotEmpty()) {
            val msg = blockers.joinToString("\n") { "[${it.category.label}] ${it.title}: ${it.detail}" }
            appendLog(vmId, "WARN", msg)
            val isUnsupported = blockers.any {
                it.category == DiagnosticCategory.PLATFORM_UNSUPPORTED ||
                    it.category == DiagnosticCategory.PERMISSION_MISSING ||
                    it.category == DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE
            }
            return VmResult(
                success = false,
                status = if (isUnsupported) VmStatus.UNSUPPORTED else VmStatus.FAILED,
                message = msg,
                diagnostics = blockers,
            )
        }

        // Honest boundary: real VirtualMachineConfig execution requires system-app signing & signed pVM payload.
        val issue = DiagnosticIssue(
            category = DiagnosticCategory.VM_LAUNCH_FAILED,
            title = "AVF payload hook not provisioned",
            detail = "Preflight passed, but live VirtualMachineConfig creation and signed guest payload wiring require OEM/platform runtime hooks not bundled in this APK.",
            nextStep = "Package with platform signing or integrate AVF VirtualMachineConfig JNI bindings on an authorized device.",
        )
        appendLog(vmId, "WARN", issue.detail)
        return VmResult(false, VmStatus.UNSUPPORTED, issue.detail, listOf(issue))
    }

    override suspend fun stopVm(vmId: String): VmResult {
        appendLog(vmId, "INFO", "No active AVF VM handle to stop for $vmId.")
        return VmResult(true, VmStatus.STOPPED, "No active AVF VM handle for $vmId.")
    }

    override suspend fun getVmState(vmId: String): VmState = VmState(
        vmId = vmId,
        status = VmStatus.STOPPED,
        backendType = backendType,
        hasLiveProcess = false,
        detail = "No active AVF guest instance.",
    )

    override suspend fun getVmLogs(vmId: String): List<VmLog> = logs[vmId]?.toList().orEmpty()

    private fun appendLog(vmId: String, level: String, message: String) {
        logs.getOrPut(vmId) { mutableListOf() } += VmLog(System.currentTimeMillis(), level, backendType.backendId, message)
    }
}

/**
 * Explicitly separate QEMU TCG software-emulation compatibility backend.
 *
 * Security & honesty rules:
 * - NEVER claims pKVM protection or hardware acceleration.
 * - NEVER silently falls back from AVF.
 * - Uses fixed allowlisted argv (zero shell string concatenation).
 * - Only reports RUNNING if an actual OS Process starts and stays alive.
 */
class QemuBackend(
    private val capabilityProvider: () -> DeviceCapabilities,
) : VirtualizationBackend {
    override val backendType: BackendType = BackendType.QEMU_TCG

    private val registry = ConcurrentHashMap<String, VmConfig>()
    private val processes = ConcurrentHashMap<String, Process>()
    private val logs = ConcurrentHashMap<String, MutableList<VmLog>>()

    override suspend fun detectCapabilities(): VmCapabilities {
        val caps = capabilityProvider()
        val available = caps.qemuExecutable && !caps.qemuBinaryPath.isNullOrBlank()
        val issues = if (!available) {
            listOf(
                DiagnosticIssue(
                    category = DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE,
                    title = "QEMU TCG binary unavailable",
                    detail = "No executable qemu-system-aarch64 binary detected in app-accessible storage.",
                    nextStep = "Install a compatible Android ARM64 qemu-system-aarch64 executable into app files/bin or nativeLibraryDir.",
                ),
            )
        } else emptyList()
        return VmCapabilities(
            backendType = backendType,
            available = available,
            hardwareAccelerated = false,
            protectedVmSupported = false,
            nonProtectedVmSupported = false,
            summary = if (available) {
                "QEMU TCG compatibility binary detected (${caps.qemuBinaryPath}). Software emulation only — no pKVM isolation."
            } else {
                "QEMU TCG compatibility binary not installed."
            },
            issues = issues,
        )
    }

    override suspend fun createVm(config: VmConfig): VmResult {
        registry[config.id] = config
        appendLog(config.id, "INFO", "Registered VM '${config.name}' with QEMU TCG compatibility backend (software emulation, no pKVM).")
        return VmResult(true, VmStatus.INSTALLED, "Registered with QEMU TCG backend.")
    }

    override suspend fun startVm(vmId: String): VmResult {
        val config = registry[vmId]
            ?: return VmResult(false, VmStatus.FAILED, "VM '$vmId' not registered with QEMU TCG backend.")
        val caps = capabilityProvider()
        val blockers = StructuredDiagnostics.evaluateQemuTcg(config, caps).filter { it.isBlocker }
        if (blockers.isNotEmpty()) {
            val msg = blockers.joinToString("\n") { "[${it.category.label}] ${it.title}: ${it.detail}" }
            appendLog(vmId, "WARN", msg)
            return VmResult(false, VmStatus.UNSUPPORTED, msg, blockers)
        }

        val binaryPath = caps.qemuBinaryPath
            ?: return VmResult(false, VmStatus.UNSUPPORTED, "Missing qemu-system-aarch64 binary.")

        val argv = buildQemuArgv(binaryPath, config)
        return runCatching {
            val process = ProcessBuilder(argv)
                .redirectErrorStream(true)
                .start()
            Thread.sleep(200L)
            if (!process.isAlive) {
                val exit = process.exitValue()
                val errOutput = process.inputStream.bufferedReader().readText().take(400)
                val issue = DiagnosticIssue(
                    category = DiagnosticCategory.VM_LAUNCH_FAILED,
                    title = "QEMU exited immediately (code $exit)",
                    detail = errOutput.ifBlank { "Process terminated before guest console became ready." },
                    nextStep = "Verify kernel image format, initrd/rootfs boot arguments, and binary Android bionic compatibility.",
                )
                appendLog(vmId, "ERROR", issue.detail)
                return VmResult(false, VmStatus.FAILED, issue.detail, listOf(issue))
            }
            processes[vmId] = process
            appendLog(vmId, "INFO", "Started QEMU TCG process (pid alive). Software emulation active — no pKVM protection.")
            VmResult(
                success = true,
                status = VmStatus.RUNNING,
                message = "QEMU TCG compatibility VM started (software emulation only; no pKVM protection).",
            )
        }.getOrElse { ex ->
            val issue = DiagnosticIssue(
                category = DiagnosticCategory.VM_LAUNCH_FAILED,
                title = "Failed to launch QEMU TCG process",
                detail = ex.message ?: ex::class.java.simpleName,
                nextStep = "Verify qemu-system-aarch64 has execute permission and compatible shared libraries.",
            )
            appendLog(vmId, "ERROR", issue.detail)
            VmResult(false, VmStatus.FAILED, issue.detail, listOf(issue))
        }
    }

    override suspend fun stopVm(vmId: String): VmResult {
        val process = processes.remove(vmId)
        if (process == null) {
            return VmResult(true, VmStatus.STOPPED, "No active QEMU TCG process for $vmId.")
        }
        process.destroy()
        appendLog(vmId, "INFO", "Requested termination of QEMU TCG process for $vmId.")
        return VmResult(true, VmStatus.STOPPED, "QEMU TCG process terminated.")
    }

    fun forceStop(vmId: String): Result<String> {
        val process = processes.remove(vmId) ?: return Result.success("No active QEMU TCG process for $vmId.")
        process.destroyForcibly()
        appendLog(vmId, "WARN", "Force-terminated QEMU TCG process for $vmId.")
        return Result.success("QEMU TCG process force-terminated.")
    }

    override suspend fun getVmState(vmId: String): VmState {
        val proc = processes[vmId]
        val alive = proc?.isAlive == true
        if (!alive && proc != null) processes.remove(vmId)
        return VmState(
            vmId = vmId,
            status = if (alive) VmStatus.RUNNING else VmStatus.STOPPED,
            backendType = backendType,
            hasLiveProcess = alive,
            detail = if (alive) "Running under QEMU TCG (software emulation, no pKVM)." else "Stopped.",
        )
    }

    override suspend fun getVmLogs(vmId: String): List<VmLog> = logs[vmId]?.toList().orEmpty()

    private fun appendLog(vmId: String, level: String, message: String) {
        logs.getOrPut(vmId) { mutableListOf() } += VmLog(System.currentTimeMillis(), level, backendType.backendId, message)
    }

    companion object {
        fun buildQemuArgv(binaryPath: String, config: VmConfig): List<String> = buildList {
            add(binaryPath)
            addAll(listOf("-machine", "virt", "-accel", "tcg", "-cpu", "cortex-a57"))
            addAll(listOf("-m", config.ramMb.toString()))
            addAll(listOf("-smp", config.cpuCores.toString()))
            add("-nographic")
            if (!config.kernelPath.isNullOrBlank()) {
                addAll(listOf("-kernel", config.kernelPath))
            }
            if (!config.initrdPath.isNullOrBlank()) {
                addAll(listOf("-initrd", config.initrdPath))
            }
            if (config.diskPath.isNotBlank()) {
                addAll(listOf("-drive", "file=${config.diskPath},format=raw,if=virtio"))
            }
            addAll(listOf("-append", "console=ttyAMA0 root=/dev/vda rw"))
        }
    }
}

/**
 * Development-only diagnostic backend targeting direct crosvm execution where explicitly permitted.
 * Command preview does NOT prove launch capability.
 */
class CrosvmPocBackend(
    private val capabilityProvider: () -> DeviceCapabilities,
) : VirtualizationBackend {
    override val backendType: BackendType = BackendType.CROSVM_POC

    private val registry = ConcurrentHashMap<String, VmConfig>()
    private val logs = ConcurrentHashMap<String, MutableList<VmLog>>()

    override suspend fun detectCapabilities(): VmCapabilities {
        val caps = capabilityProvider()
        val available = caps.isArm64 && caps.devKvmAccessible && caps.crosvmExecutable
        return VmCapabilities(
            backendType = backendType,
            available = available,
            hardwareAccelerated = available,
            protectedVmSupported = false,
            nonProtectedVmSupported = available,
            summary = if (available) "Direct /dev/kvm + executable crosvm accessible (Dev PoC)." else "Inaccessible to app sandbox.",
            issues = emptyList(),
        )
    }

    override suspend fun createVm(config: VmConfig): VmResult {
        registry[config.id] = config
        return VmResult(true, VmStatus.INSTALLED, "Registered with crosvm PoC diagnostic backend.")
    }

    override suspend fun startVm(vmId: String): VmResult {
        val config = registry[vmId]
            ?: return VmResult(false, VmStatus.FAILED, "VM '$vmId' not registered with crosvm PoC backend.")
        val caps = capabilityProvider()
        val blockers = StructuredDiagnostics.evaluateCrosvmPoc(config, caps).filter { it.isBlocker }
        val msg = if (blockers.isNotEmpty()) {
            blockers.joinToString("\n") { "[${it.category.label}] ${it.title}: ${it.detail}" }
        } else {
            "Direct crosvm launch is restricted to verified dev harnesses; argv preview does not prove live VM boot."
        }
        appendLog(vmId, "WARN", msg)
        return VmResult(false, VmStatus.UNSUPPORTED, msg, blockers)
    }

    override suspend fun stopVm(vmId: String): VmResult {
        return VmResult(true, VmStatus.STOPPED, "No active crosvm process for $vmId.")
    }

    override suspend fun getVmState(vmId: String): VmState = VmState(
        vmId = vmId,
        status = VmStatus.STOPPED,
        backendType = backendType,
        hasLiveProcess = false,
        detail = "Diagnostic PoC backend only; no active process.",
    )

    override suspend fun getVmLogs(vmId: String): List<VmLog> = logs[vmId]?.toList().orEmpty()

    private fun appendLog(vmId: String, level: String, message: String) {
        logs.getOrPut(vmId) { mutableListOf() } += VmLog(System.currentTimeMillis(), level, backendType.backendId, message)
    }
}

/**
 * Coordinates explicit backend selection.
 * NEVER silently switches or falls back between backends (e.g. AVF -> QEMU or AVF -> crosvm).
 */
class VmRuntimeCoordinator {

    fun selectBackend(config: VmConfig, caps: DeviceCapabilities): VirtualizationBackend {
        val provider = { caps }
        return when (config.backendType) {
            BackendType.AVF -> AvfBackend(provider)
            BackendType.QEMU_TCG -> QemuBackend(provider)
            BackendType.CROSVM_POC -> CrosvmPocBackend(provider)
        }
    }

    fun evaluateDiagnostics(config: VmConfig, caps: DeviceCapabilities): List<DiagnosticIssue> {
        return StructuredDiagnostics.evaluate(config, caps)
    }

    fun evaluatePreflight(config: VmConfig, caps: DeviceCapabilities): Pair<String, List<String>> {
        val issues = evaluateDiagnostics(config, caps).filter { it.isBlocker }
        return config.backendType.backendId to issues.map { "[${it.category.label}] ${it.title}: ${it.detail}" }
    }

    suspend fun bootVm(config: VmConfig, caps: DeviceCapabilities): VmBootOutcome {
        val backend = selectBackend(config, caps)
        backend.createVm(config)
        val result = backend.startVm(config.id)
        return if (result.success) {
            VmBootOutcome.Started(backend.backendType.backendId, result.message)
        } else {
            VmBootOutcome.Rejected(
                status = result.status,
                reason = result.message,
                backend = backend.backendType.backendId,
                diagnostics = result.diagnostics,
            )
        }
    }

    suspend fun stopVm(config: VmConfig, caps: DeviceCapabilities, force: Boolean): Result<String> {
        val backend = selectBackend(config, caps)
        return if (force && backend is QemuBackend) {
            backend.forceStop(config.id)
        } else {
            Result.success(backend.stopVm(config.id).message)
        }
    }
}
