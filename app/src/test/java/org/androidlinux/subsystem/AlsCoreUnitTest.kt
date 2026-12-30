// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem

import androidx.compose.ui.graphics.Color
import org.androidlinux.subsystem.core.model.CompatibilityLevel
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.model.DiskFormat
import org.androidlinux.subsystem.core.model.DisplayMode
import org.androidlinux.subsystem.core.model.NetworkMode
import org.androidlinux.subsystem.core.model.VirtualizationMode
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmStatus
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

        val outcome = coordinator.bootVm(vm, caps)
        assertTrue(outcome is VmBootOutcome.Rejected)
        outcome as VmBootOutcome.Rejected
        assertEquals(VmStatus.UNSUPPORTED, outcome.status)
        assertTrue(outcome.reason.contains("MANAGE_VIRTUAL_MACHINE"))

        val swOutcome = coordinator.bootVm(vm.copy(virtualizationMode = VirtualizationMode.SOFTWARE_EXPERIMENTAL), caps)
        assertTrue(swOutcome is VmBootOutcome.Rejected)
        assertEquals(VmStatus.UNSUPPORTED, (swOutcome as VmBootOutcome.Rejected).status)
    }
}
