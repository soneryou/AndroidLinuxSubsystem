// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.backends.proot

import org.androidlinux.subsystem.runtime.fs.FilesystemBridge
import org.androidlinux.subsystem.runtime.model.UserspaceBackendType
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import org.androidlinux.subsystem.runtime.model.UserspaceEnvSpec
import org.androidlinux.subsystem.runtime.model.UserspaceStatus
import java.io.File

/**
 * Common interface for Linux userspace execution backends running on the shared Android kernel.
 * Never fabricates guest kernel execution or fake shell replies.
 */
interface UserspaceBackend {
    val backendType: UserspaceBackendType
    fun isAvailable(compat: UserspaceCompatibilityReport): Boolean
    fun buildLaunchCommand(spec: UserspaceEnvSpec, compat: UserspaceCompatibilityReport, command: String? = null): Result<List<String>>
    fun buildEnvironmentVariables(spec: UserspaceEnvSpec): Map<String, String>
}

/**
 * Primary Linux Userspace Compatibility Backend using upstream PRoot.
 *
 * Security & honesty guarantees:
 * - Never grants real Android host root (PRoot `-0` is userspace identity emulation only).
 * - Never claims PRoot provides a separate Linux kernel or hardware VM isolation.
 * - Never executes arbitrary concatenated host shell strings; constructs strict argv lists.
 * - Confines shared storage strictly to `files/linux/shared` (populated via SAF).
 */
class ProotBackend(
    private val fsBridge: FilesystemBridge,
) : UserspaceBackend {

    override val backendType: UserspaceBackendType = UserspaceBackendType.PROOT

    override fun isAvailable(compat: UserspaceCompatibilityReport): Boolean =
        compat.isArm64 && compat.prootExecutable && !compat.prootBinaryPath.isNullOrBlank()

    override fun buildEnvironmentVariables(spec: UserspaceEnvSpec): Map<String, String> = mapOf(
        "HOME" to "/root",
        "TERM" to "xterm-256color",
        "LANG" to "C.UTF-8",
        "TMPDIR" to "/tmp",
        "PATH" to "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
        "USER" to if (spec.fakeRoot) "root" else "user",
        "PROOT_TMP_DIR" to fsBridge.runtimeRoot.absolutePath,
        "PROOT_NO_SECCOMP" to "1",
        "ALS_EXECUTION_MODE" to "linux-userspace-shared-kernel",
        "ALS_DISTRO_ID" to spec.distroId,
    )

    override fun buildLaunchCommand(
        spec: UserspaceEnvSpec,
        compat: UserspaceCompatibilityReport,
        command: String?,
    ): Result<List<String>> = runCatching {
        require(compat.isArm64) {
            "PRoot backend requires an ARM64 Android host device."
        }
        val prootPath = compat.prootBinaryPath
        require(!prootPath.isNullOrBlank() && compat.prootExecutable) {
            "PRoot native binary is not bundled or executable on this build (${prootPath ?: "absent"}). " +
                "Build ARM64 proot via Android NDK (see docs/PROOT_INTEGRATION.md) to run live Linux shells."
        }
        val rootfsDir = File(spec.rootfsDirPath)
        require(rootfsDir.exists() && rootfsDir.isDirectory) {
            "Distribution rootfs directory does not exist: ${spec.rootfsDirPath}. Extract and prepare the rootfs first."
        }
        val shell = resolveGuestShell(rootfsDir, spec.shellPath)
            ?: error("No shell binary found inside rootfs (checked ${spec.shellPath}, /bin/ash, /bin/bash, /bin/sh).")

        buildList {
            add(prootPath)
            add("--kill-on-exit")
            if (spec.fakeRoot) add("-0")
            add("-r")
            add(rootfsDir.absolutePath)
            // Safe host pseudo-filesystem bindings permitted by Android sandbox
            add("-b"); add("/dev")
            add("-b"); add("/proc")
            add("-b"); add("/sys")
            if (spec.bindSharedStorage) {
                add("-b")
                add("${fsBridge.sharedRoot.absolutePath}:/mnt/shared")
            }
            add("-w")
            add(spec.workingDir.ifBlank { "/root" })
            add(shell)
            if (!command.isNullOrBlank()) {
                add("-c")
                add(command)
            } else {
                add("-i")
            }
        }
    }

    /** Produces a safe read-only preview of the PRoot invocation for diagnostics. */
    fun buildArgvPreview(spec: UserspaceEnvSpec): List<String> = buildList {
        add("proot")
        add("--kill-on-exit")
        if (spec.fakeRoot) add("-0")
        add("-r"); add(spec.rootfsDirPath)
        add("-b"); add("/dev")
        add("-b"); add("/proc")
        add("-b"); add("/sys")
        if (spec.bindSharedStorage) {
            add("-b"); add("${fsBridge.sharedRoot.absolutePath}:/mnt/shared")
        }
        add("-w"); add(spec.workingDir.ifBlank { "/root" })
        add(spec.shellPath.ifBlank { "/bin/sh" })
        add("-i")
    }

    fun evaluateReadiness(spec: UserspaceEnvSpec, compat: UserspaceCompatibilityReport): Pair<UserspaceStatus, String> {
        val rootfs = File(spec.rootfsDirPath)
        return when {
            !compat.isArm64 -> UserspaceStatus.UNSUPPORTED to "Device ABI is not ARM64."
            !rootfs.exists() || !rootfs.isDirectory -> UserspaceStatus.NOT_INSTALLED to "Rootfs not extracted yet. Run Prepare RootFS first."
            !isAvailable(compat) -> UserspaceStatus.UNSUPPORTED to "PRoot ARM64 binary not bundled yet. See docs/PROOT_INTEGRATION.md."
            resolveGuestShell(rootfs, spec.shellPath) == null -> UserspaceStatus.FAILED to "No shell binary found inside prepared rootfs."
            else -> UserspaceStatus.STOPPED to "Ready to launch via PRoot (shared Android kernel)."
        }
    }

    companion object {
        private val SHELL_CANDIDATES = listOf("/bin/bash", "/bin/ash", "/bin/sh", "/usr/bin/bash", "/usr/bin/sh")

        fun resolveGuestShell(rootfsDir: File, preferred: String): String? {
            val ordered = buildList {
                if (preferred.isNotBlank()) add(preferred)
                addAll(SHELL_CANDIDATES)
            }.distinct()
            return ordered.firstOrNull { rel ->
                val target = File(rootfsDir, rel.removePrefix("/"))
                target.exists()
            }
        }
    }
}
