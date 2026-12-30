// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.runtime

import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.model.VirtualizationMode
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmStatus
import java.io.File

sealed interface VmBootOutcome {
    data class Started(val backend: String, val detail: String) : VmBootOutcome
    data class Rejected(val status: VmStatus, val reason: String, val backend: String) : VmBootOutcome
}

data class GuestSessionHandle(
    val vmId: String,
    val transport: String,
    val isConnected: Boolean,
    val process: Process? = null,
)

/**
 * Abstraction keeping the Jetpack Compose UI decoupled from the virtualization VMM backend.
 * Zero silent fallbacks to proot, chroot, or software emulation.
 */
interface VmRuntimeBackend {
    val backendId: String
    fun evaluatePreflight(config: VmConfig, caps: DeviceCapabilities): List<String>
    fun attemptBoot(config: VmConfig, caps: DeviceCapabilities): VmBootOutcome
    fun requestStop(vmId: String, force: Boolean): Result<String>
}

/**
 * Primary production backend targeting Android Virtualization Framework (AVF)
 * (`android.system.virtualmachine.VirtualMachineManager`).
 */
class AvfBackend : VmRuntimeBackend {
    override val backendId: String = "avf-pkvm"

    override fun evaluatePreflight(config: VmConfig, caps: DeviceCapabilities): List<String> {
        val blockers = mutableListOf<String>()
        if (!caps.isArm64) {
            blockers += "Device CPU ABI (${caps.supportedAbis.joinToString()}) is not ARM64 / AArch64."
        }
        if (caps.apiLevel < 33) {
            blockers += "Android Virtualization Framework requires Android 13 (API 33)+. Running API ${caps.apiLevel}."
        }
        if (!caps.hasAvfClass) {
            blockers += "android.system.virtualmachine.VirtualMachineManager is not exposed on this Android runtime."
        }
        if (!caps.hasManageVmPermission) {
            blockers += "Missing privileged permission android.permission.MANAGE_VIRTUAL_MACHINE (restricted to system/OEM-authorized apps on production devices)."
        }
        if (config.protectedVmRequested && !caps.hasProtectedVmCapability) {
            blockers += "Protected VM (pKVM) isolation requested, but device does not report CAPABILITY_PROTECTED_VM."
        }
        if (!config.protectedVmRequested && !caps.hasNonProtectedVmCapability) {
            blockers += "Device does not report CAPABILITY_NON_PROTECTED_VM support."
        }
        if (config.diskPath.isBlank() || !File(config.diskPath).exists()) {
            blockers += "Attached virtual disk image does not exist at configured path."
        }
        if (config.kernelPath.isNullOrBlank()) {
            blockers += "No ARM64 Linux kernel image configured for direct VM boot."
        }
        if (config.ramMb > caps.availableRamMb && caps.availableRamMb > 0L) {
            blockers += "Requested RAM (${config.ramMb} MB) exceeds currently available device memory (${caps.availableRamMb} MB)."
        }
        if (caps.thermalSeverity >= 4) {
            blockers += "Device thermal state is ${caps.thermalStatusLabel}. VM boot paused for thermal protection."
        }
        return blockers
    }

    override fun attemptBoot(config: VmConfig, caps: DeviceCapabilities): VmBootOutcome {
        val blockers = evaluatePreflight(config, caps)
        if (blockers.isNotEmpty()) {
            val isUnsupported = !caps.isArm64 || !caps.hasAvfClass || !caps.hasManageVmPermission ||
                (config.protectedVmRequested && !caps.hasProtectedVmCapability)
            return VmBootOutcome.Rejected(
                status = if (isUnsupported) VmStatus.UNSUPPORTED else VmStatus.FAILED,
                reason = blockers.joinToString(separator = "\n"),
                backend = backendId,
            )
        }

        // Real AVF launch requires authorized system-app signing + VirtualMachineConfig + signed guest artifacts.
        return VmBootOutcome.Rejected(
            status = VmStatus.UNSUPPORTED,
            reason = "AVF preflight passed, but signed pVM kernel/payload integration requires OEM-provisioned VirtualMachineConfig runtime hooks not yet bundled in this build.",
            backend = backendId,
        )
    }

    override fun requestStop(vmId: String, force: Boolean): Result<String> {
        return Result.success(
            if (force) "No active AVF handle to force-terminate for $vmId."
            else "No active AVF guest session to shut down for $vmId.",
        )
    }
}

/**
 * Development-only PoC backend targeting direct crosvm execution where explicitly permitted
 * (never performs privilege escalation or root exploits).
 */
class CrosvmPocBackend : VmRuntimeBackend {
    override val backendId: String = "crosvm-poc"

    override fun evaluatePreflight(config: VmConfig, caps: DeviceCapabilities): List<String> {
        val blockers = mutableListOf<String>()
        if (!caps.isArm64) blockers += "Device is not ARM64."
        if (!caps.devKvmAccessible) {
            blockers += if (caps.devKvmExists) {
                "/dev/kvm exists but is inaccessible to this app UID (SELinux/sandbox policy)."
            } else {
                "/dev/kvm device node is absent."
            }
        }
        if (caps.crosvmPath == null || !caps.crosvmExecutable) {
            blockers += "No executable crosvm binary accessible to this app (${caps.crosvmPath ?: "absent"})."
        }
        if (config.kernelPath.isNullOrBlank()) {
            blockers += "ARM64 Linux kernel image path is not configured."
        }
        return blockers
    }

    override fun attemptBoot(config: VmConfig, caps: DeviceCapabilities): VmBootOutcome {
        val blockers = evaluatePreflight(config, caps)
        return VmBootOutcome.Rejected(
            status = VmStatus.UNSUPPORTED,
            reason = blockers.joinToString("\n").ifBlank {
                "Direct crosvm boot requires verified kernel, initrd, and rootfs assets prepared on compatible hardware."
            },
            backend = backendId,
        )
    }

    override fun requestStop(vmId: String, force: Boolean): Result<String> {
        return Result.success("No active crosvm process for $vmId.")
    }
}

class VmRuntimeCoordinator(
    private val avfBackend: VmRuntimeBackend = AvfBackend(),
    private val crosvmPocBackend: VmRuntimeBackend = CrosvmPocBackend(),
) {
    fun selectBackend(config: VmConfig, caps: DeviceCapabilities): VmRuntimeBackend {
        return when (config.virtualizationMode) {
            VirtualizationMode.PROTECTED_PKVM -> avfBackend
            VirtualizationMode.NON_PROTECTED_HW -> {
                if (caps.hasManageVmPermission && caps.hasNonProtectedVmCapability) avfBackend
                else crosvmPocBackend
            }
            VirtualizationMode.SOFTWARE_EXPERIMENTAL -> avfBackend
        }
    }

    fun evaluatePreflight(config: VmConfig, caps: DeviceCapabilities): Pair<String, List<String>> {
        if (config.virtualizationMode == VirtualizationMode.SOFTWARE_EXPERIMENTAL) {
            return "policy-block" to listOf(
                "Software emulation (TCG) / proot / chroot fallback is disabled by project policy. Select AVF/pKVM or Non-Protected Hardware VM.",
            )
        }
        val backend = selectBackend(config, caps)
        return backend.backendId to backend.evaluatePreflight(config, caps)
    }

    fun bootVm(config: VmConfig, caps: DeviceCapabilities): VmBootOutcome {
        if (config.virtualizationMode == VirtualizationMode.SOFTWARE_EXPERIMENTAL) {
            return VmBootOutcome.Rejected(
                status = VmStatus.UNSUPPORTED,
                reason = "Software emulation fallback is intentionally not implemented. Android Linux Subsystem requires real hardware virtualization (AVF/pKVM or KVM/crosvm).",
                backend = "policy-block",
            )
        }
        val backend = selectBackend(config, caps)
        return backend.attemptBoot(config, caps)
    }

    fun stopVm(config: VmConfig, caps: DeviceCapabilities, force: Boolean): Result<String> {
        return selectBackend(config, caps).requestStop(config.id, force)
    }
}
