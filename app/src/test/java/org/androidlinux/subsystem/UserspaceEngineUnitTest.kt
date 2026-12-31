// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem

import org.androidlinux.subsystem.backends.native.NativeRuntimeBackend
import org.androidlinux.subsystem.backends.proot.ProotBackend
import org.androidlinux.subsystem.runtime.compat.CompatibilityEngine
import org.androidlinux.subsystem.runtime.elf.ElfBinaryInspector
import org.androidlinux.subsystem.runtime.fs.FilesystemBridge
import org.androidlinux.subsystem.runtime.model.CompatibilityTier
import org.androidlinux.subsystem.runtime.model.HostKernelInfo
import org.androidlinux.subsystem.runtime.model.InitStrategy
import org.androidlinux.subsystem.runtime.model.LibcType
import org.androidlinux.subsystem.runtime.model.UserspaceBackendType
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import org.androidlinux.subsystem.runtime.model.UserspaceEnvSpec
import org.androidlinux.subsystem.runtime.model.UserspaceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class UserspaceEngineUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun elfInspector_detectsArm64MuslDynamicLinker() {
        val file = writeSyntheticElf64(
            name = "busybox-musl",
            eMachine = 183, // EM_AARCH64
            interp = "/lib/ld-musl-aarch64.so.1",
        )
        val report = ElfBinaryInspector.inspectFile(file)
        assertTrue(report.isValidElf)
        assertTrue(report.is64Bit)
        assertTrue(report.isArm64)
        assertEquals(LibcType.MUSL, report.libcType)
        assertEquals("/lib/ld-musl-aarch64.so.1", report.dynamicLinker)
        assertEquals(CompatibilityTier.PROOT_COMPATIBLE, report.compatibilityTier)
    }

    @Test
    fun elfInspector_detectsArm64GlibcDynamicLinker() {
        val file = writeSyntheticElf64(
            name = "bash-glibc",
            eMachine = 183,
            interp = "/lib/ld-linux-aarch64.so.1",
        )
        val report = ElfBinaryInspector.inspectFile(file)
        assertTrue(report.isValidElf)
        assertTrue(report.isArm64)
        assertEquals(LibcType.GLIBC, report.libcType)
        assertEquals(CompatibilityTier.PROOT_COMPATIBLE, report.compatibilityTier)
    }

    @Test
    fun elfInspector_detectsBionicLinker() {
        val file = writeSyntheticElf64(
            name = "android-bin",
            eMachine = 183,
            interp = "/system/bin/linker64",
        )
        val report = ElfBinaryInspector.inspectFile(file)
        assertTrue(report.isValidElf)
        assertEquals(LibcType.BIONIC, report.libcType)
    }

    @Test
    fun elfInspector_handlesStaticArm64Binary() {
        val file = writeSyntheticElf64(
            name = "static-aarch64",
            eMachine = 183,
            interp = null,
        )
        val report = ElfBinaryInspector.inspectFile(file)
        assertTrue(report.isValidElf)
        assertTrue(report.isArm64)
        assertNull(report.dynamicLinker)
    }

    @Test
    fun elfInspector_rejectsX86_64AndNonElf() {
        val x86File = writeSyntheticElf64(name = "amd64-bin", eMachine = 62, interp = null)
        val x86Report = ElfBinaryInspector.inspectFile(x86File)
        assertTrue(x86Report.isValidElf)
        assertFalse(x86Report.isArm64)
        assertEquals(CompatibilityTier.UNSUPPORTED, x86Report.compatibilityTier)

        val script = tempFolder.newFile("hello.sh").apply { writeText("#!/bin/sh\necho hi\n") }
        val scriptReport = ElfBinaryInspector.inspectFile(script)
        assertFalse(scriptReport.isValidElf)
    }

    @Test
    fun filesystemBridge_createsFhsSkeletonAndBlocksTraversal() {
        val bridge = FilesystemBridge(tempFolder.root)
        val rootfs = bridge.ensureRootfsSkeleton("alpine-test_1")

        assertTrue(File(rootfs, "bin").isDirectory)
        assertTrue(File(rootfs, "etc/resolv.conf").isFile)
        assertTrue(File(rootfs, "etc/hosts").isFile)
        assertTrue(File(rootfs, "mnt/shared").isDirectory)

        val resolved = bridge.translateGuestPath("alpine-test_1", "/etc/resolv.conf")
        assertTrue(resolved.canonicalPath.startsWith(rootfs.canonicalPath))

        var blocked = false
        try {
            bridge.translateGuestPath("alpine-test_1", "/etc/../../secret")
        } catch (_: IllegalArgumentException) {
            blocked = true
        }
        assertTrue("Path traversal must be rejected", blocked)

        assertTrue(bridge.getRootfsSizeBytes("alpine-test_1") > 0L)
        assertTrue(bridge.deleteEnvironmentRootfs("alpine-test_1"))
        assertFalse(rootfs.exists())
    }

    @Test
    fun prootBackend_buildsStrictArgvAndRejectsMissingBinaryHonestly() {
        val bridge = FilesystemBridge(tempFolder.root)
        val rootfs = bridge.ensureRootfsSkeleton("alpine_env")
        File(rootfs, "bin/sh").apply {
            parentFile?.mkdirs()
            writeText("#!/bin/sh")
        }
        val backend = ProotBackend(bridge)
        val spec = UserspaceEnvSpec(
            id = "alpine_env",
            name = "Alpine",
            distroId = "alpine-arm64",
            distroName = "Alpine Linux",
            rootfsDirPath = rootfs.absolutePath,
            archivePath = null,
            backendType = UserspaceBackendType.PROOT,
            libcType = LibcType.MUSL,
            initStrategy = InitStrategy.OPENRC,
            shellPath = "/bin/sh",
            workingDir = "/root",
            fakeRoot = true,
            bindSharedStorage = true,
            status = UserspaceStatus.STOPPED,
        )

        val missingCompat = sampleCompat(prootPath = null, executable = false)
        assertFalse(backend.isAvailable(missingCompat))
        val failResult = backend.buildLaunchCommand(spec, missingCompat)
        assertTrue(failResult.isFailure)
        assertTrue(failResult.exceptionOrNull()?.message.orEmpty().contains("not bundled", ignoreCase = true))

        val readyCompat = sampleCompat(prootPath = "/data/app/lib/arm64/libproot.so", executable = true)
        assertTrue(backend.isAvailable(readyCompat))
        val argv = backend.buildLaunchCommand(spec, readyCompat).getOrThrow()
        assertEquals("/data/app/lib/arm64/libproot.so", argv.first())
        assertTrue(argv.contains("--kill-on-exit"))
        assertTrue(argv.contains("-0"))
        assertTrue(argv.contains(rootfs.absolutePath))
        assertTrue(argv.any { it.endsWith(":/mnt/shared") })

        val preview = backend.buildArgvPreview(spec)
        assertEquals("proot", preview.first())
    }

    @Test
    fun nativeRuntimeBackend_refusesPhase5LaunchHonestly() {
        val native = NativeRuntimeBackend()
        val compat = sampleCompat(prootPath = null, executable = false)
        val spec = UserspaceEnvSpec(
            id = "test_native",
            name = "Native Test",
            distroId = "alpine-arm64",
            distroName = "Alpine Linux",
            rootfsDirPath = tempFolder.root.absolutePath,
            archivePath = null,
            backendType = UserspaceBackendType.NATIVE_DIRECT,
            libcType = LibcType.MUSL,
            initStrategy = InitStrategy.DIRECT_SHELL,
            shellPath = "/bin/sh",
            workingDir = "/root",
            fakeRoot = false,
            bindSharedStorage = false,
            status = UserspaceStatus.STOPPED,
        )
        assertFalse(native.isAvailable(compat))
        assertTrue(native.buildLaunchCommand(spec, compat).isFailure)
    }

    private fun sampleCompat(prootPath: String?, executable: Boolean): UserspaceCompatibilityReport =
        UserspaceCompatibilityReport(
            overallTier = if (executable) CompatibilityTier.PROOT_COMPATIBLE else CompatibilityTier.PARTIALLY_COMPATIBLE,
            summary = "test",
            hostKernel = HostKernelInfo("5.15.0", "aarch64", "Linux version 5.15.0"),
            isArm64 = true,
            supportedAbis = listOf("arm64-v8a"),
            androidVersion = "13",
            apiLevel = 33,
            prootBinaryPath = prootPath,
            prootExecutable = executable,
            nativeLoaderReady = true,
            ptraceNote = "ptrace",
            seccompNote = "seccomp",
            selinuxNote = "selinux",
            checks = emptyList(),
            syscallMatrix = CompatibilityEngine.defaultSyscallMatrix(),
            checkedAtMillis = 0L,
        )

    private fun writeSyntheticElf64(name: String, eMachine: Int, interp: String?): File {
        val interpBytes = interp?.let { (it + "\u0000").toByteArray(Charsets.US_ASCII) } ?: ByteArray(0)
        val phOffset = 64
        val phEntSize = 56
        val phNum = if (interpBytes.isNotEmpty()) 1 else 0
        val dataOffset = phOffset + phEntSize * phNum
        val totalSize = dataOffset + interpBytes.size

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        // ELF magic + class=ELF64(2) + data=LE(1) + version=1
        buf.put(0x7F.toByte()).put('E'.code.toByte()).put('L'.code.toByte()).put('F'.code.toByte())
        buf.put(2.toByte()).put(1.toByte()).put(1.toByte())
        buf.position(16)
        buf.putShort(3.toShort()) // e_type = ET_DYN
        buf.putShort(eMachine.toShort()) // e_machine
        buf.putInt(1) // e_version
        buf.putLong(0L) // e_entry
        buf.putLong(phOffset.toLong()) // e_phoff
        buf.putLong(0L) // e_shoff
        buf.putInt(0) // e_flags
        buf.putShort(64.toShort()) // e_ehsize
        buf.putShort(phEntSize.toShort()) // e_phentsize
        buf.putShort(phNum.toShort()) // e_phnum

        if (interpBytes.isNotEmpty()) {
            buf.position(phOffset)
            buf.putInt(3) // p_type = PT_INTERP
            buf.putInt(4) // p_flags = PF_R
            buf.putLong(dataOffset.toLong()) // p_offset
            buf.putLong(0L) // p_vaddr
            buf.putLong(0L) // p_paddr
            buf.putLong(interpBytes.size.toLong()) // p_filesz
            buf.putLong(interpBytes.size.toLong()) // p_memsz
            buf.putLong(1L) // p_align
            buf.position(dataOffset)
            buf.put(interpBytes)
        }

        return tempFolder.newFile(name).apply { writeBytes(buf.array()) }
    }
}
