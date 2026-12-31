// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.runtime.model

import androidx.compose.runtime.Immutable

/**
 * Primary execution architecture label.
 * Android Linux Subsystem executes ARM64 Linux distributions directly on the
 * existing Android Linux kernel — NOT as a full VM with an independent kernel.
 */
object RuntimeIdentity {
    const val EXECUTION_MODE_LABEL = "Linux Userspace Mode — Shared Android Kernel"
    const val ARCHITECTURE_SUMMARY =
        "ARM64 Linux userspace environments isolated inside the Android app sandbox using PRoot on the shared Android Linux kernel. No root, AVF, or pKVM required."
    const val LICENSE_SPDX = "Apache-2.0"
    const val NAMESPACE = "org.androidlinux.subsystem"
}

enum class UserspaceBackendType(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val description: String,
) {
    PROOT(
        id = "proot",
        displayName = "PRoot Userspace Translation",
        shortLabel = "PRoot",
        description = "Primary backend. Translates rootfs paths, mounts, and fake root identity via ptrace inside the Android sandbox. Uses the shared Android kernel (not a VM).",
    ),
    NATIVE_DIRECT(
        id = "native-direct",
        displayName = "Native Direct Runtime (Future)",
        shortLabel = "Native",
        description = "Experimental future backend for executing compatible ARM64 Linux ELF binaries directly with minimal ptrace overhead. Does not fake unsupported syscalls.",
    ),
}

enum class CompatibilityTier(val label: String) {
    NATIVE_COMPATIBLE("Native-compatible"),
    PROOT_COMPATIBLE("Compatible with PRoot"),
    BRIDGE_COMPATIBLE("Compatible with translation bridge"),
    PARTIALLY_COMPATIBLE("Partially compatible"),
    UNSUPPORTED("Unsupported"),
}

enum class UserspaceStatus(val label: String) {
    NOT_INSTALLED("Not installed"),
    DOWNLOADING("Downloading"),
    EXTRACTING("Extracting"),
    PREPARING("Preparing"),
    STARTING("Starting"),
    RUNNING("Running"),
    STOPPING("Stopping"),
    STOPPED("Stopped"),
    FAILED("Failed"),
    UNSUPPORTED("Unsupported"),
}

enum class LibcType(val label: String) {
    MUSL("musl"),
    GLIBC("glibc"),
    BIONIC("Android Bionic"),
    UNKNOWN("Unknown"),
}

enum class InitStrategy(val label: String, val supportedInUserspace: Boolean, val notes: String) {
    DIRECT_SHELL(
        label = "Direct Shell",
        supportedInUserspace = true,
        notes = "Recommended default inside PRoot. Launches /bin/sh, /bin/ash, or /bin/bash directly without PID 1 daemon requirements.",
    ),
    BUSYBOX_INIT(
        label = "BusyBox init / supervisor",
        supportedInUserspace = true,
        notes = "Lightweight userspace supervision without kernel namespace assumptions.",
    ),
    OPENRC(
        label = "OpenRC",
        supportedInUserspace = true,
        notes = "Supported in Alpine for service scripts; kernel-level cgroups/mounts remain constrained by Android sandbox.",
    ),
    S6(
        label = "s6",
        supportedInUserspace = true,
        notes = "Lightweight process supervisor well-suited for unprivileged userspace environments.",
    ),
    RUNIT(
        label = "runit",
        supportedInUserspace = true,
        notes = "Simple directory-based supervision compatible with unprivileged environments.",
    ),
    SYSTEMD_UNSUPPORTED(
        label = "systemd (Limited / Unsupported)",
        supportedInUserspace = false,
        notes = "Full systemd requires PID 1, cgroups v2, D-Bus system bus, and mount privileges unavailable in unprivileged Android app sandboxes.",
    ),
}

@Immutable
data class ElfInspectionReport(
    val fileName: String,
    val isValidElf: Boolean,
    val is64Bit: Boolean,
    val isLittleEndian: Boolean,
    val architecture: String,
    val isArm64: Boolean,
    val elfType: String,
    val dynamicLinker: String?,
    val libcType: LibcType,
    val compatibilityTier: CompatibilityTier,
    val notes: String,
)

@Immutable
data class HostKernelInfo(
    val osVersion: String,
    val osArch: String,
    val procVersion: String?,
    val isSharedAndroidKernel: Boolean = true,
)

@Immutable
data class SyscallSupportEntry(
    val syscall: String,
    val status: String, // "PASS", "EXPERIMENTAL", "UNSUPPORTED"
    val semantics: String,
    val limitation: String,
)

@Immutable
data class UserspaceCheckItem(
    val id: String,
    val title: String,
    val status: String, // "PASS", "WARN", "FAIL", "INFO"
    val observedValue: String,
    val detail: String,
    val remediation: String? = null,
)

@Immutable
data class UserspaceCompatibilityReport(
    val overallTier: CompatibilityTier,
    val summary: String,
    val hostKernel: HostKernelInfo,
    val isArm64: Boolean,
    val supportedAbis: List<String>,
    val androidVersion: String,
    val apiLevel: Int,
    val prootBinaryPath: String?,
    val prootExecutable: Boolean,
    val nativeLoaderReady: Boolean,
    val ptraceNote: String,
    val seccompNote: String,
    val selinuxNote: String,
    val checks: List<UserspaceCheckItem>,
    val syscallMatrix: List<SyscallSupportEntry>,
    val checkedAtMillis: Long,
)

@Immutable
data class LinuxProcessInfo(
    val pid: Long,
    val envId: String,
    val command: String,
    val state: String,
    val startedAtMillis: Long,
    val isAlive: Boolean,
)

@Immutable
data class BridgeStatus(
    val storageReady: Boolean,
    val networkOnline: Boolean,
    val networkTransport: String,
    val dnsAvailable: Boolean,
    val clipboardReady: Boolean,
    val audioOutputReady: Boolean,
    val audioInputGranted: Boolean,
    val notificationsEnabled: Boolean,
    val notificationPermissionGranted: Boolean,
    val foregroundServiceReady: Boolean,
)

@Immutable
data class UserspaceEnvSpec(
    val id: String,
    val name: String,
    val distroId: String,
    val distroName: String,
    val rootfsDirPath: String,
    val archivePath: String?,
    val backendType: UserspaceBackendType,
    val libcType: LibcType,
    val initStrategy: InitStrategy,
    val shellPath: String,
    val workingDir: String,
    val fakeRoot: Boolean,
    val bindSharedStorage: Boolean,
    val status: UserspaceStatus,
    val lastElfReport: ElfInspectionReport? = null,
)
