// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.runtime.compat

import android.content.Context
import android.os.Build
import org.androidlinux.subsystem.runtime.fs.FilesystemBridge
import org.androidlinux.subsystem.runtime.model.CompatibilityTier
import org.androidlinux.subsystem.runtime.model.HostKernelInfo
import org.androidlinux.subsystem.runtime.model.SyscallSupportEntry
import org.androidlinux.subsystem.runtime.model.UserspaceCheckItem
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import java.io.File

/**
 * Capability detector for Linux Userspace Mode (shared Android Linux kernel).
 *
 * AVF, pKVM, MANAGE_VIRTUAL_MACHINE, and root access are NOT required.
 * Reports actual runtime readiness honestly without fabricating kernel or hardware info.
 */
class CompatibilityEngine(
    private val context: Context,
    private val fsBridge: FilesystemBridge,
) {

    fun inspect(): UserspaceCompatibilityReport {
        val abis = Build.SUPPORTED_ABIS.toList()
        val isArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }
        val apiLevel = Build.VERSION.SDK_INT
        val kernelInfo = probeHostKernel()

        val prootCandidates = buildList {
            context.applicationInfo?.nativeLibraryDir?.let {
                add(File(it, "libproot.so"))
                add(File(it, "proot"))
            }
            add(File(fsBridge.binRoot, "proot"))
            add(File(context.filesDir, "bin/proot"))
        }
        val prootFile = prootCandidates.firstOrNull {
            runCatching { it.exists() && it.isFile }.getOrDefault(false)
        }
        val prootExecutable = prootFile?.let {
            runCatching { it.canExecute() }.getOrDefault(false)
        } ?: false

        val nativeLoaderReady = isArm64 && File("/system/bin/linker64").exists()

        val tier = when {
            !isArm64 -> CompatibilityTier.UNSUPPORTED
            prootExecutable -> CompatibilityTier.PROOT_COMPATIBLE
            nativeLoaderReady -> CompatibilityTier.PARTIALLY_COMPATIBLE
            else -> CompatibilityTier.UNSUPPORTED
        }

        val summary = when (tier) {
            CompatibilityTier.PROOT_COMPATIBLE ->
                "ARM64 shared Android kernel (${kernelInfo.osVersion}) with executable PRoot binary detected. Ready to launch Linux userspace rootfs environments without root, AVF, or pKVM."
            CompatibilityTier.PARTIALLY_COMPATIBLE ->
                "ARM64 shared Android kernel (${kernelInfo.osVersion}) detected. AVF/pKVM are NOT required. Bundle/install an Android NDK-built ARM64 `proot` binary (nativeLibraryDir/libproot.so or files/linux/runtime/bin/proot) to launch live interactive Linux shells."
            CompatibilityTier.UNSUPPORTED ->
                "Non-ARM64 host ABI (${abis.joinToString()}). Linux Userspace Mode targets ARM64 / AArch64 distributions only."
            else ->
                "Host runtime compatibility could not be verified."
        }

        val checks = listOf(
            UserspaceCheckItem(
                id = "host_arch",
                title = "Host CPU Architecture",
                status = if (isArm64) "PASS" else "FAIL",
                observedValue = abis.joinToString(", ").ifEmpty { "Unknown" },
                detail = if (isArm64) "Matches ARM64 / AArch64 Linux distribution userspace targets (Alpine, Debian, Ubuntu, Arch, Fedora)." else "Requires ARM64 / arm64-v8a device.",
            ),
            UserspaceCheckItem(
                id = "shared_kernel",
                title = "Shared Android Linux Kernel",
                status = "INFO",
                observedValue = kernelInfo.procVersion?.take(64) ?: "Linux ${kernelInfo.osVersion} (${kernelInfo.osArch})",
                detail = "Linux distributions run directly on the existing Android Linux kernel — `uname -r` reports this host kernel, not a separate guest kernel.",
            ),
            UserspaceCheckItem(
                id = "proot_backend",
                title = "PRoot Compatibility Backend",
                status = if (prootExecutable) "PASS" else "WARN",
                observedValue = if (prootExecutable) "Ready (${prootFile?.name})" else if (prootFile != null) "Found but non-executable" else "Not bundled",
                detail = "Primary userspace execution backend. Translates rootfs paths, mounts, and fake root (-0) via ptrace without requiring Android root or AVF.",
                remediation = if (!prootExecutable) "Build ARM64 PRoot with Android NDK (docs/PROOT_INTEGRATION.md) and bundle as libproot.so or place in files/linux/runtime/bin/proot." else null,
            ),
            UserspaceCheckItem(
                id = "native_backend",
                title = "Native Direct Backend (Future)",
                status = if (nativeLoaderReady) "INFO" else "WARN",
                observedValue = if (nativeLoaderReady) "Bionic linker64 present" else "Unavailable",
                detail = "Android Bionic and GNU glibc/musl are NOT interchangeable. Linux distributions keep their own isolated dynamic loader inside each rootfs.",
            ),
            UserspaceCheckItem(
                id = "avf_independence",
                title = "AVF / pKVM Independence",
                status = "PASS",
                observedValue = "Not Required",
                detail = "Linux Userspace Mode operates under normal Android app permissions. AVF API, VirtualizationService, MANAGE_VIRTUAL_MACHINE, and pKVM are not needed.",
            ),
            UserspaceCheckItem(
                id = "sandbox_limits",
                title = "Android Sandbox & Seccomp",
                status = "WARN",
                observedValue = "API $apiLevel · unprivileged UID",
                detail = "SELinux, seccomp-bpf, and Android sandbox restrict raw sockets (NET_ADMIN), kernel mounts, cgroups v2, real mknod, and unrestricted namespaces (e.g., Docker).",
            ),
            UserspaceCheckItem(
                id = "libc_isolation",
                title = "Per-Distro libc Isolation",
                status = "PASS",
                observedValue = "musl (Alpine) / glibc (Debian, Ubuntu, Arch, Fedora)",
                detail = "Each distribution maintains its own isolated rootfs under files/linux/distributions/<id>/. Android system libraries are never overwritten.",
            ),
        )

        return UserspaceCompatibilityReport(
            overallTier = tier,
            summary = summary,
            hostKernel = kernelInfo,
            isArm64 = isArm64,
            supportedAbis = abis,
            androidVersion = Build.VERSION.RELEASE ?: "unknown",
            apiLevel = apiLevel,
            prootBinaryPath = prootFile?.absolutePath,
            prootExecutable = prootExecutable,
            nativeLoaderReady = nativeLoaderReady,
            ptraceNote = "PRoot relies on ptrace syscall interception; overhead is measurable vs native execution.",
            seccompNote = "Android app seccomp-bpf filters may reject privileged syscalls (e.g., mount, unshare, keyctl).",
            selinuxNote = "SELinux confines execution to the app sandbox; untrusted binaries cannot access other apps or host system partitions.",
            checks = checks,
            syscallMatrix = defaultSyscallMatrix(),
            checkedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun probeHostKernel(): HostKernelInfo {
        val osVersion = System.getProperty("os.version") ?: "unknown"
        val osArch = System.getProperty("os.arch") ?: "unknown"
        val procVersion = runCatching {
            val f = File("/proc/version")
            if (f.exists() && f.canRead()) f.readText().trim().take(180) else null
        }.getOrNull()
        return HostKernelInfo(
            osVersion = osVersion,
            osArch = osArch,
            procVersion = procVersion,
            isSharedAndroidKernel = true,
        )
    }

    companion object {
        fun defaultSyscallMatrix(): List<SyscallSupportEntry> = listOf(
            SyscallSupportEntry("execve / openat / read / write", "PASS", "Standard POSIX file and process execution.", "Paths translated within app-private rootfs by PRoot."),
            SyscallSupportEntry("mmap / brk / futex / epoll", "PASS", "Memory mapping and event loops on shared Android kernel.", "Subject to Android OOM killer and low-RAM budgets."),
            SyscallSupportEntry("ptrace", "EXPERIMENTAL", "Used by PRoot to intercept & translate guest paths/UIDs.", "Higher CPU overhead than native execution; restricted on some hardened kernels."),
            SyscallSupportEntry("chroot / fake root (-0)", "EXPERIMENTAL", "Emulated in userspace by PRoot.", "Does NOT grant real Android host root privileges."),
            SyscallSupportEntry("mount / umount / mknod", "UNSUPPORTED", "Privileged kernel mount & device node creation.", "Blocked by Android unprivileged UID / SELinux; PRoot emulates bind paths only."),
            SyscallSupportEntry("unshare / clone namespaces / cgroups", "UNSUPPORTED", "Full Linux container namespaces (e.g., Docker).", "Unavailable to ordinary Android applications without root."),
            SyscallSupportEntry("NET_ADMIN / raw sockets / iptables", "UNSUPPORTED", "Kernel network administration and raw packet crafting.", "Blocked without CAP_NET_ADMIN; standard TCP/UDP/HTTP/HTTPS works normally."),
            SyscallSupportEntry("systemd PID 1", "UNSUPPORTED", "Expects cgroups v2, real PID 1, and privileged D-Bus.", "Use Direct Shell, BusyBox init, OpenRC, s6, or runit instead."),
        )
    }
}
