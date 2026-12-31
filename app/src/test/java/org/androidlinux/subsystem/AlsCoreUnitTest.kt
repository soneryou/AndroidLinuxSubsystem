// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.runBlocking
import org.androidlinux.subsystem.core.artifacts.KernelArtifactManager
import org.androidlinux.subsystem.core.artifacts.RootfsPreparationManager
import org.androidlinux.subsystem.core.model.AvfAvailabilityState
import org.androidlinux.subsystem.core.model.BackendType
import org.androidlinux.subsystem.core.model.CompatibilityLevel
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.model.DiagnosticCategory
import org.androidlinux.subsystem.core.model.DiskFormat
import org.androidlinux.subsystem.core.model.DisplayMode
import org.androidlinux.subsystem.core.model.KernelStatus
import org.androidlinux.subsystem.core.model.NetworkMode
import org.androidlinux.subsystem.core.model.RootfsStatus
import org.androidlinux.subsystem.core.model.VirtualizationMode
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmStatus
import org.androidlinux.subsystem.core.runtime.AvfBackend
import org.androidlinux.subsystem.core.runtime.CrosvmPocBackend
import org.androidlinux.subsystem.core.runtime.QemuBackend
import org.androidlinux.subsystem.core.runtime.StructuredDiagnostics
import org.androidlinux.subsystem.core.runtime.VmBootOutcome
import org.androidlinux.subsystem.core.runtime.VmRuntimeCoordinator
import org.androidlinux.subsystem.core.security.SecurityUtils
import org.androidlinux.subsystem.core.terminal.AnsiParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AlsCoreUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `sha256 computes known digest and compares in constant time`() {
        val data = "android-linux-subsystem".toByteArray(Charsets.UTF_8)
        val digest = SecurityUtils.computeSha256(ByteArrayInputStream(data), data.size.toLong())
        assertTrue(SecurityUtils.isValidSha256Hex(digest))
        assertTrue(SecurityUtils.digestsEqual(digest.uppercase(), digest))
        assertFalse(SecurityUtils.digestsEqual("0".repeat(64), digest))
    }

    @Test
    fun `parseSha256Manifest matches target file entry`() {
        val target = "alpine-minirootfs-3.21.3-aarch64.tar.gz"
        val expected = "a".repeat(64)
        val other = "b".repeat(64)
        val manifest = """
            # Upstream checksums
            $other  other-file.tar.gz
            $expected  $target
        """.trimIndent()
        assertEquals(expected, SecurityUtils.parseSha256Manifest(manifest, target))
    }

    @Test
    fun `validateDownloadUrl enforces https and official mirror allowlist`() {
        assertTrue(
            SecurityUtils.validateDownloadUrl(
                "https://dl-cdn.alpinelinux.org/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.3-aarch64.tar.gz",
            ).isSuccess,
        )
        assertTrue(
            SecurityUtils.validateDownloadUrl(
                "http://dl-cdn.alpinelinux.org/alpine/file.tar.gz",
            ).isFailure,
        )
        assertTrue(
            SecurityUtils.validateDownloadUrl(
                "https://localhost/image.iso",
                requireOfficialMirror = false,
            ).isFailure,
        )
        assertTrue(
            SecurityUtils.validateDownloadUrl(
                "https://example.invalid/evil.iso",
                requireOfficialMirror = true,
            ).isFailure,
        )
    }

    @Test
    fun `extractZipSafely blocks zip slip traversal`() {
        val bytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("../../escape.txt"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()

        val dest = tempFolder.newFolder("extract_dest")
        val failed = runCatching {
            SecurityUtils.extractZipSafely(ByteArrayInputStream(bytes), dest)
        }.isFailure
        assertTrue("Expected path traversal entry to be rejected", failed)
    }

    @Test
    fun `iso9660 parser detects valid primary volume descriptor and el torito`() {
        val image = ByteArray(18 * 2048)
        val pvdOffset = 16 * 2048
        image[pvdOffset] = 1
        "CD001".toByteArray(Charsets.US_ASCII).copyInto(image, pvdOffset + 1)
        "LINUX".toByteArray(Charsets.US_ASCII).copyInto(image, pvdOffset + 8)
        "ALPINE_ARM64_321".toByteArray(Charsets.US_ASCII).copyInto(image, pvdOffset + 40)
        // Little-endian volume space size = 100 blocks
        image[pvdOffset + 80] = 100
        // Little-endian block size = 2048
        image[pvdOffset + 128] = 0x00
        image[pvdOffset + 129] = 0x08

        val bootOffset = 17 * 2048
        image[bootOffset] = 0
        "CD001".toByteArray(Charsets.US_ASCII).copyInto(image, bootOffset + 1)
        "EL TORITO SPECIFICATION".toByteArray(Charsets.US_ASCII).copyInto(image, bootOffset + 7)

        val meta = SecurityUtils.inspectIso9660({ ByteArrayInputStream(image) }, "alpine-virt-3.21.3-aarch64.iso")
        assertTrue(meta.isIso9660)
        assertTrue(meta.hasElToritoBootRecord)
        assertEquals("ALPINE_ARM64_321", meta.volumeId)
        assertEquals("ARM64 (AArch64)", meta.detectedArchHint)
        assertEquals(100L * 2048L, meta.volumeSizeBytes)
    }

    @Test
    fun `vm name and resource validation enforces bounds`() {
        assertNull(SecurityUtils.validateVmName("Alpine Dev 01"))
        assertNotNull(SecurityUtils.validateVmName("a"))
        assertNotNull(SecurityUtils.validateVmName("../escape"))

        val issues = SecurityUtils.validateVmResources(
            ramMb = 256,
            cpuCores = 16,
            diskSizeGb = 0,
            deviceTotalRamMb = 4096,
            deviceCpuCores = 8,
            deviceAvailableStorageMb = 10_000,
        )
        assertTrue(issues.size >= 3)
    }

    @Test
    fun `ansi parser extracts colors and strips escape sequences`() {
        val raw = "\u001B[1;32mREADY\u001B[0m plain"
        assertEquals("READY plain", AnsiParser.stripAnsi(raw))
        val parsed = AnsiParser.parse(raw, Color.White)
        assertEquals("READY plain", parsed.text)
        assertTrue(parsed.spanStyles.isNotEmpty())
    }

    @Test
    fun `runtime coordinator rejects unprivileged boot honestly and blocks software fallback`() {
        val coordinator = VmRuntimeCoordinator()
        val caps = DeviceCapabilities(
            androidVersion = "14",
            apiLevel = 34,
            manufacturer = "Test",
            deviceModel = "Model",
            board = "board",
            hardware = "hw",
            supportedAbis = listOf("arm64-v8a"),
            isArm64 = true,
            cpuCores = 8,
            cpuFeatures = emptyList(),
            totalRamMb = 8192,
            availableRamMb = 4096,
            totalStorageMb = 64000,
            availableStorageMb = 32000,
            hasAvfFeature = true,
            hasAvfClass = true,
            hasProtectedVmCapability = true,
            hasNonProtectedVmCapability = false,
            hasManageVmPermission = false,
            hasUseCustomVmPermission = false,
            devKvmExists = false,
            devKvmAccessible = false,
            crosvmPath = null,
            crosvmExecutable = false,
            virtmgrExists = false,
            hypervisorVersion = null,
            protectedVmProp = null,
            nonProtectedVmProp = null,
            glEsVersion = "3.2",
            hasVulkan = true,
            vulkanVersion = "1.3.0",
            virglLibraryLoaded = false,
            audioTrackSupported = true,
            networkConnected = true,
            networkTransport = "Wi-Fi",
            thermalStatusLabel = "Nominal",
            thermalSeverity = 0,
            batteryPercent = 80,
            batteryTempC = 30f,
            isCharging = false,
            overallLevel = CompatibilityLevel.PARTIALLY_SUPPORTED,
            summary = "Test",
            checkedAtMillis = 0L,
            checks = emptyList(),
        )
        val disk = File(tempFolder.root, "disk.img").apply { createNewFile() }
        val vm = VmConfig(
            id = "vm_1",
            name = "Alpine Test",
            distroId = "alpine-arm64",
            distroName = "Alpine Linux",
            virtualizationMode = VirtualizationMode.PROTECTED_PKVM,
            status = VmStatus.INSTALLED,
            ramMb = 1024,
            cpuCores = 2,
            diskSizeGb = 2,
            diskPath = disk.absolutePath,
            diskFormat = DiskFormat.RAW_SPARSE,
            kernelPath = null,
            initrdPath = null,
            rootfsPath = null,
            isoId = null,
            networkMode = NetworkMode.VIRTIO_NET_NAT,
            displayMode = DisplayMode.HEADLESS,
            displayResolution = "1280x720",
            audioEnabled = false,
            clipboardEnabled = true,
            protectedVmRequested = true,
            guestAgentVsockPort = 1024,
            createdAtMillis = 0L,
            updatedAtMillis = 0L,
        )

        val outcome = runBlocking { coordinator.bootVm(vm, caps) }
        assertTrue(outcome is VmBootOutcome.Rejected)
        outcome as VmBootOutcome.Rejected
        assertEquals(VmStatus.UNSUPPORTED, outcome.status)
        assertTrue(outcome.reason.contains("MANAGE_VIRTUAL_MACHINE"))
        assertTrue(outcome.diagnostics.any { it.category == DiagnosticCategory.PERMISSION_MISSING })
        assertTrue(outcome.diagnostics.any { it.category == DiagnosticCategory.KERNEL_MISSING })

        // Explicit backend selection: QEMU_TCG never silently falls back to AVF
        val qemuVm = vm.copy(
            virtualizationMode = VirtualizationMode.SOFTWARE_EXPERIMENTAL,
            backendType = BackendType.QEMU_TCG,
        )
        assertTrue(coordinator.selectBackend(vm, caps) is AvfBackend)
        assertTrue(coordinator.selectBackend(qemuVm, caps) is QemuBackend)
        assertTrue(coordinator.selectBackend(vm.copy(backendType = BackendType.CROSVM_POC), caps) is CrosvmPocBackend)

        val swOutcome = runBlocking { coordinator.bootVm(qemuVm, caps) }
        assertTrue(swOutcome is VmBootOutcome.Rejected)
        assertEquals("qemu-tcg", (swOutcome as VmBootOutcome.Rejected).backend)
        assertEquals(VmStatus.UNSUPPORTED, swOutcome.status)
        assertTrue(swOutcome.reason.contains("QEMU TCG binary not installed"))
    }

    @Test
    fun `kernel artifact validator detects arm64 Image, Image_gz, ELF, and invalid headers`() {
        val arm64Image = ByteArray(128)
        // Little-endian magic 0x644d5241 ("ARM\x64") at offset 0x38
        arm64Image[0x38] = 0x41
        arm64Image[0x39] = 0x52
        arm64Image[0x3A] = 0x4D
        arm64Image[0x3B] = 0x64

        val rawMeta = KernelArtifactManager.inspectKernelStream(ByteArrayInputStream(arm64Image), arm64Image.size.toLong())
        assertTrue(rawMeta.isArm64LinuxImage)
        assertFalse(rawMeta.isGzipCompressed)
        assertEquals(KernelStatus.VERIFIED, rawMeta.status)
        assertEquals("0x644d5241", rawMeta.magicHex)

        val gzBytes = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(arm64Image) }
        }.toByteArray()
        val gzMeta = KernelArtifactManager.inspectKernelStream(ByteArrayInputStream(gzBytes), gzBytes.size.toLong())
        assertTrue(gzMeta.isArm64LinuxImage)
        assertTrue(gzMeta.isGzipCompressed)
        assertEquals(KernelStatus.VERIFIED, gzMeta.status)

        val elfBytes = ByteArray(64).apply {
            this[0] = 0x7F
            this[1] = 'E'.code.toByte()
            this[2] = 'L'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[18] = 183.toByte() // EM_AARCH64
        }
        val elfMeta = KernelArtifactManager.inspectKernelStream(ByteArrayInputStream(elfBytes), elfBytes.size.toLong())
        assertFalse(elfMeta.isArm64LinuxImage)
        assertEquals(KernelStatus.INCOMPATIBLE, elfMeta.status)

        val garbage = ByteArray(128) { 0x22 }
        val badMeta = KernelArtifactManager.inspectKernelStream(ByteArrayInputStream(garbage), garbage.size.toLong())
        assertFalse(badMeta.isArm64LinuxImage)
        assertEquals(KernelStatus.INCOMPATIBLE, badMeta.status)
    }

    @Test
    fun `rootfs preparation safely extracts arm64 tar_gz and blocks tar slip`() {
        val arm64Elf = ByteArray(64).apply {
            this[0] = 0x7F
            this[1] = 'E'.code.toByte()
            this[2] = 'L'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[18] = 183.toByte() // EM_AARCH64
        }
        val tarGzBytes = buildTestTarGz(
            listOf(
                "bin/busybox" to arm64Elf,
                "sbin/init" to arm64Elf,
                "etc/os-release" to "PRETTY_NAME=\"Alpine Linux v3.21\"\n".toByteArray(),
            ),
        )
        val archiveFile = tempFolder.newFile("alpine-arm64.tar.gz").apply { writeBytes(tarGzBytes) }
        val outDir = tempFolder.newFolder("rootfs_arm64")
        val manager = RootfsPreparationManager()
        val report = manager.prepareTarGzRootfs(archiveFile, outDir).getOrThrow()
        assertEquals(RootfsStatus.VERIFIED, report.status)
        assertTrue(report.isArm64)
        assertTrue(report.hasInit)
        assertTrue(report.hasBusyboxOrSh)
        assertEquals("Alpine Linux v3.21", report.osReleasePretty)
        assertTrue(report.note.contains("NOT a bootable"))

        // x86_64 ELF must be flagged INCOMPATIBLE
        val x86Elf = ByteArray(64).apply {
            this[0] = 0x7F
            this[1] = 'E'.code.toByte()
            this[2] = 'L'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[18] = 62 // EM_X86_64
        }
        val x86Archive = tempFolder.newFile("alpine-amd64.tar.gz").apply {
            writeBytes(buildTestTarGz(listOf("bin/busybox" to x86Elf, "sbin/init" to x86Elf)))
        }
        val x86Report = manager.prepareTarGzRootfs(x86Archive, tempFolder.newFolder("rootfs_x86")).getOrThrow()
        assertEquals(RootfsStatus.INCOMPATIBLE, x86Report.status)
        assertFalse(x86Report.isArm64)

        // Tar-Slip traversal must be rejected
        val evilArchive = tempFolder.newFile("evil.tar.gz").apply {
            writeBytes(buildTestTarGz(listOf("../../escape.txt" to "bad".toByteArray())))
        }
        val evilResult = manager.prepareTarGzRootfs(evilArchive, tempFolder.newFolder("rootfs_evil"))
        assertTrue("Expected Tar-Slip entry to be rejected", evilResult.isFailure)
    }

    @Test
    fun `structured diagnostics classifies missing AVF capability accurately`() {
        val caps = DeviceCapabilities(
            androidVersion = "14",
            apiLevel = 34,
            manufacturer = "Test",
            deviceModel = "Model",
            board = "board",
            hardware = "hw",
            supportedAbis = listOf("arm64-v8a"),
            isArm64 = true,
            cpuCores = 8,
            cpuFeatures = emptyList(),
            totalRamMb = 8192,
            availableRamMb = 4096,
            totalStorageMb = 64000,
            availableStorageMb = 32000,
            hasAvfFeature = false,
            hasAvfClass = false,
            hasProtectedVmCapability = false,
            hasNonProtectedVmCapability = false,
            hasManageVmPermission = false,
            hasUseCustomVmPermission = false,
            devKvmExists = false,
            devKvmAccessible = false,
            crosvmPath = null,
            crosvmExecutable = false,
            virtmgrExists = false,
            hypervisorVersion = null,
            protectedVmProp = null,
            nonProtectedVmProp = null,
            glEsVersion = "3.2",
            hasVulkan = false,
            vulkanVersion = null,
            virglLibraryLoaded = false,
            audioTrackSupported = true,
            networkConnected = true,
            networkTransport = "Wi-Fi",
            thermalStatusLabel = "Nominal",
            thermalSeverity = 0,
            batteryPercent = 90,
            batteryTempC = 28f,
            isCharging = false,
            overallLevel = CompatibilityLevel.UNSUPPORTED,
            summary = "Test",
            checkedAtMillis = 0L,
            checks = emptyList(),
            avfState = AvfAvailabilityState.UNAVAILABLE,
        )
        val vm = VmConfig(
            id = "vm_diag",
            name = "Alpine",
            distroId = "alpine-arm64",
            distroName = "Alpine Linux",
            virtualizationMode = VirtualizationMode.PROTECTED_PKVM,
            status = VmStatus.INSTALLED,
            ramMb = 2048,
            cpuCores = 2,
            diskSizeGb = 2,
            diskPath = "/missing/disk.img",
            diskFormat = DiskFormat.RAW_SPARSE,
            kernelPath = null,
            initrdPath = null,
            rootfsPath = null,
            isoId = null,
            networkMode = NetworkMode.VIRTIO_NET_NAT,
            displayMode = DisplayMode.HEADLESS,
            displayResolution = "1280x720",
            audioEnabled = false,
            clipboardEnabled = false,
            protectedVmRequested = true,
            guestAgentVsockPort = 1024,
            createdAtMillis = 0L,
            updatedAtMillis = 0L,
            backendType = BackendType.AVF,
        )
        val categories = StructuredDiagnostics.evaluate(vm, caps).map { it.category }.toSet()
        assertTrue(DiagnosticCategory.VM_CAPABILITY_UNAVAILABLE in categories)
        assertTrue(DiagnosticCategory.PERMISSION_MISSING in categories)
        assertTrue(DiagnosticCategory.KERNEL_MISSING in categories)
        assertTrue(DiagnosticCategory.ROOTFS_MISSING in categories)
        assertTrue(DiagnosticCategory.BOOT_CONFIG_INVALID in categories)
    }

    private fun buildTestTarGz(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gz ->
            entries.forEach { (name, data) ->
                val header = ByteArray(512)
                name.toByteArray(Charsets.UTF_8).copyInto(header, 0)
                "0000755\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 100)
                val sizeOct = "%011o".format(data.size).toByteArray(Charsets.US_ASCII)
                sizeOct.copyInto(header, 124)
                header[156] = '0'.code.toByte()
                "ustar\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 257)
                gz.write(header)
                gz.write(data)
                val rem = data.size % 512
                if (rem != 0) gz.write(ByteArray(512 - rem))
            }
            gz.write(ByteArray(1024))
        }
        return out.toByteArray()
    }
}
