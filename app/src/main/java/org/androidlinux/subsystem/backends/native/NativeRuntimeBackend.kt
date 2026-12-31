// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.backends.native

import org.androidlinux.subsystem.backends.proot.UserspaceBackend
import org.androidlinux.subsystem.runtime.elf.ElfBinaryInspector
import org.androidlinux.subsystem.runtime.model.LibcType
import org.androidlinux.subsystem.runtime.model.UserspaceBackendType
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import org.androidlinux.subsystem.runtime.model.UserspaceEnvSpec
import java.io.File

/**
 * Future Phase 5 backend exploring direct ARM64 Linux ELF execution with reduced ptrace overhead.
 *
 * Honesty rules:
 * - Never pretends Android Bionic and GNU glibc are interchangeable.
 * - Does not implement fake syscall stubs that silently return success.
 * - Only allows direct execution when an explicit compatible dynamic loader exists inside the rootfs.
 */
class NativeRuntimeBackend : UserspaceBackend {

    override val backendType: UserspaceBackendType = UserspaceBackendType.NATIVE_DIRECT

    override fun isAvailable(compat: UserspaceCompatibilityReport): Boolean =
        false // Phase 5 experimental research target; PRoot is the reliable primary backend.

    override fun buildEnvironmentVariables(spec: UserspaceEnvSpec): Map<String, String> = mapOf(
        "HOME" to "/root",
        "TERM" to "xterm-256color",
        "PATH" to "/usr/local/bin:/usr/bin:/bin",
        "ALS_EXECUTION_MODE" to "native-direct-experimental",
    )

    override fun buildLaunchCommand(
        spec: UserspaceEnvSpec,
        compat: UserspaceCompatibilityReport,
        command: String?,
    ): Result<List<String>> = Result.failure(
        UnsupportedOperationException(
            "Native Direct Runtime (Phase 5) is not yet enabled. Use the PRoot backend for reliable ARM64 rootfs execution. " +
                "Direct glibc/musl launching without PRoot requires a verified custom ELF loader and explicit dynamic linker translation.",
        ),
    )

    fun evaluateBinaryCompatibility(binary: File): String {
        val report = ElfBinaryInspector.inspectFile(binary)
        return when {
            !report.isValidElf -> "Not a valid ELF binary: ${report.notes}"
            !report.isArm64 -> "Unsupported architecture (${report.architecture}); host is ARM64."
            report.libcType == LibcType.BIONIC -> "Native-compatible (Android Bionic linker: ${report.dynamicLinker})."
            report.libcType == LibcType.MUSL -> "Requires PRoot or rootfs musl dynamic loader (${report.dynamicLinker}) — not interchangeable with Bionic."
            report.libcType == LibcType.GLIBC -> "Requires PRoot or rootfs GNU glibc loader (${report.dynamicLinker}) — not interchangeable with Bionic."
            else -> "Static/unknown libc ELF; validate syscalls under PRoot before native testing."
        }
    }
}
