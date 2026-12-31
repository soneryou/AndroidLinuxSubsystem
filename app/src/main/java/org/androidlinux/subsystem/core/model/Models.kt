// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.model

import androidx.compose.runtime.Immutable

enum class VmStatus(val label: String) {
    INSTALLED("Installed"),
    DOWNLOADING("Downloading"),
    VERIFYING("Verifying"),
    PREPARING("Preparing"),
    BOOTING("Booting"),
    RUNNING("Running"),
    SUSPENDED("Suspended"),
    STOPPING("Stopping"),
    STOPPED("Stopped"),
    FAILED("Failed"),
    UNSUPPORTED("Unsupported"),
}

enum class AvfAvailabilityState(val label: String) {
    UNAVAILABLE("AVF API unavailable"),
    API_AVAILABLE_PERMISSION_DENIED("Permission denied"),
    NON_PROTECTED_SUPPORTED("Non-protected VM supported"),
    PROTECTED_SUPPORTED("Protected VM supported"),
    PROTECTED_UNSUPPORTED("Protected VM unsupported"),
}

enum class BackendType(
    val backendId: String,
    val displayName: String,
    val shortLabel: String,
    val description: String,
) {
    AVF(
        backendId = "avf-pkvm",
        displayName = "Android Virtualization Framework (AVF)",
        shortLabel = "AVF / pKVM",
        description = "Official AVF/pKVM backend. Requires VirtualMachineManager, MANAGE_VIRTUAL_MACHINE, and OEM/platform authorization.",
    ),
    QEMU_TCG(
        backendId = "qemu-tcg",
        displayName = "QEMU TCG Compatibility (Software)",
        shortLabel = "QEMU TCG",
        description = "Explicitly separate software emulation backend. Does NOT claim pKVM protection or hardware acceleration. Requires a compatible qemu-system-aarch64 binary.",
    ),
    CROSVM_POC(
        backendId = "crosvm-poc",
        displayName = "crosvm Direct PoC (Dev Only)",
        shortLabel = "crosvm PoC",
        description = "Diagnostic/developer backend for environments with direct /dev/kvm and executable crosvm access. Command preview does not prove launch.",
    ),
}

enum class KernelStatus(val label: String) {
    NOT_INSTALLED("Not installed"),
    DOWNLOADING("Downloading"),
    VERIFIED("Verified"),
    CONFIGURED("Configured"),
    INCOMPATIBLE("Incompatible"),
}

enum class RootfsStatus(val label: String) {
    NOT_DOWNLOADED("Not downloaded"),
    ARCHIVE_ONLY("Archive only"),
    PREPARING("Preparing"),
    VERIFIED("Verified"),
    INCOMPATIBLE("Incompatible"),
}

enum class DiagnosticCategory(val label: String) {
    PLATFORM_UNSUPPORTED("Platform unsupported"),
    PERMISSION_MISSING("Permission missing"),
    VM_CAPABILITY_UNAVAILABLE("VM capability unavailable"),
    KERNEL_MISSING("Kernel missing"),
    ROOTFS_MISSING("Rootfs missing"),
    BOOT_CONFIG_INVALID("Boot configuration invalid"),
    VM_LAUNCH_FAILED("VM launch failed"),
    GUEST_COMM_UNAVAILABLE("Guest communication unavailable"),
}

@Immutable
data class DiagnosticIssue(
    val category: DiagnosticCategory,
    val title: String,
    val detail: String,
    val nextStep: String,
    val isBlocker: Boolean = true,
)

@Immutable
data class KernelMetadata(
    val isArm64LinuxImage: Boolean,
    val isGzipCompressed: Boolean,
    val fileSizeBytes: Long,
    val sha256: String?,
    val magicHex: String,
    val textOffset: Long,
    val imageSizeField: Long,
    val flags: Long,
    val status: KernelStatus,
    val note: String,
)

@Immutable
data class RootfsReport(
    val extractedFileCount: Int,
    val symlinkCount: Int,
    val skippedSpecialCount: Int,
    val hasBusyboxOrSh: Boolean,
    val hasInit: Boolean,
    val hasEtcOsRelease: Boolean,
    val osReleasePretty: String?,
    val elfArch: String,
    val isArm64: Boolean,
    val status: RootfsStatus,
    val note: String,
    val preparedDirPath: String?,
)

enum class VirtualizationMode(
    val displayName: String,
    val shortLabel: String,
    val description: String,
) {
    PROTECTED_PKVM(
        displayName = "Protected VM (pKVM)",
        shortLabel = "pKVM",
        description = "Hardware-enforced memory isolation via Protected KVM and AVF. Requires platform permission and signed boot artifacts.",
    ),
    NON_PROTECTED_HW(
        displayName = "Non-Protected Hardware VM",
        shortLabel = "HW VM",
        description = "Hardware-accelerated KVM/AVF compatibility mode without pKVM memory protection.",
    ),
    SOFTWARE_EXPERIMENTAL(
        displayName = "QEMU TCG Compatibility (Software)",
        shortLabel = "TCG",
        description = "Explicit software emulation mode via QEMU TCG when a user-supplied binary is present. Never claims pKVM protection or hardware acceleration.",
    ),
}

enum class CompatibilityLevel(val label: String) {
    FULLY_SUPPORTED("Fully Supported"),
    PARTIALLY_SUPPORTED("Partially Supported"),
    EXPERIMENTAL_SUPPORT("Experimental Support"),
    UNSUPPORTED("Unsupported"),
}

enum class CheckStatus {
    PASS,
    WARN,
    FAIL,
    INFO,
}

@Immutable
data class CapabilityCheckItem(
    val id: String,
    val title: String,
    val status: CheckStatus,
    val observedValue: String,
    val detail: String,
    val remediation: String? = null,
    val isCritical: Boolean = false,
)

@Immutable
data class DeviceCapabilities(
    val androidVersion: String,
    val apiLevel: Int,
    val manufacturer: String,
    val deviceModel: String,
    val board: String,
    val hardware: String,
    val supportedAbis: List<String>,
    val isArm64: Boolean,
    val cpuCores: Int,
    val cpuFeatures: List<String>,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val totalStorageMb: Long,
    val availableStorageMb: Long,
    val hasAvfFeature: Boolean,
    val hasAvfClass: Boolean,
    val hasProtectedVmCapability: Boolean,
    val hasNonProtectedVmCapability: Boolean,
    val hasManageVmPermission: Boolean,
    val hasUseCustomVmPermission: Boolean,
    val devKvmExists: Boolean,
    val devKvmAccessible: Boolean,
    val crosvmPath: String?,
    val crosvmExecutable: Boolean,
    val virtmgrExists: Boolean,
    val hypervisorVersion: String?,
    val protectedVmProp: String?,
    val nonProtectedVmProp: String?,
    val glEsVersion: String,
    val hasVulkan: Boolean,
    val vulkanVersion: String?,
    val virglLibraryLoaded: Boolean,
    val audioTrackSupported: Boolean,
    val networkConnected: Boolean,
    val networkTransport: String,
    val thermalStatusLabel: String,
    val thermalSeverity: Int,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val isCharging: Boolean,
    val overallLevel: CompatibilityLevel,
    val summary: String,
    val checkedAtMillis: Long,
    val checks: List<CapabilityCheckItem>,
    val avfState: AvfAvailabilityState = AvfAvailabilityState.UNAVAILABLE,
    val virtualizationServiceAvailable: Boolean = false,
    val qemuBinaryPath: String? = null,
    val qemuExecutable: Boolean = false,
)

enum class DistroInstallState(val label: String) {
    AVAILABLE("Available"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    VERIFYING("Verifying"),
    INSTALLED("Installed"),
    FAILED("Failed"),
}

@Immutable
data class DistroCatalogItem(
    val id: String,
    val name: String,
    val version: String,
    val architecture: String,
    val packageManager: String,
    val summary: String,
    val downloadSizeLabel: String,
    val estimatedBytes: Long,
    val minStorageMb: Int,
    val recommendedStorageMb: Int,
    val recommendedRamMb: Int,
    val officialImageUrl: String,
    val officialChecksumUrl: String,
    val officialMirrorHost: String,
    val imageFormat: String,
    val desktopPackagesHint: String,
    val isPocPriority: Boolean,
    val testedOnHardware: Boolean,
)

@Immutable
data class DistroDownloadProgress(
    val distroId: String,
    val state: DistroInstallState,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val computedSha256: String? = null,
    val expectedSha256: String? = null,
    val checksumVerified: Boolean = false,
    val localPath: String? = null,
    val errorMessage: String? = null,
)

enum class NetworkMode(val label: String) {
    VIRTIO_NET_NAT("virtio-net (NAT)"),
    VSOCK_ONLY("virtio-vsock only"),
    OFFLINE("Disabled (Offline)"),
}

enum class DisplayMode(val label: String) {
    HEADLESS("Headless (Console only)"),
    VIRTIO_GPU_VIRGL("virtio-gpu + virglrenderer (Experimental)"),
    SOFTWARE_FRAMEBUFFER("Software Framebuffer (Planned)"),
}

enum class DiskFormat(val label: String, val extension: String) {
    RAW_SPARSE("Raw Sparse Image (.img)", "img"),
    QCOW2_DOCUMENTED("qcow2 (Requires VMM support)", "qcow2"),
}

enum class ChecksumStatus(val label: String) {
    UNVERIFIED("Unverified"),
    VERIFYING("Verifying"),
    VERIFIED("SHA-256 Verified"),
    MISMATCH("Checksum Mismatch"),
    COMPUTED("Hash Computed"),
}

@Immutable
data class IsoMetadata(
    val isIso9660: Boolean,
    val volumeId: String,
    val systemId: String,
    val publisherId: String,
    val volumeSizeBytes: Long,
    val hasElToritoBootRecord: Boolean,
    val detectedArchHint: String,
    val notes: String,
)

@Immutable
data class VmConfig(
    val id: String,
    val name: String,
    val distroId: String,
    val distroName: String,
    val virtualizationMode: VirtualizationMode,
    val status: VmStatus,
    val ramMb: Int,
    val cpuCores: Int,
    val diskSizeGb: Int,
    val diskPath: String,
    val diskFormat: DiskFormat,
    val kernelPath: String?,
    val initrdPath: String?,
    val rootfsPath: String?,
    val isoId: String?,
    val networkMode: NetworkMode,
    val displayMode: DisplayMode,
    val displayResolution: String,
    val audioEnabled: Boolean,
    val clipboardEnabled: Boolean,
    val protectedVmRequested: Boolean,
    val guestAgentVsockPort: Int,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val lastError: String? = null,
    val lastStatusDetail: String? = null,
    val backendType: BackendType = when (virtualizationMode) {
        VirtualizationMode.SOFTWARE_EXPERIMENTAL -> BackendType.QEMU_TCG
        else -> BackendType.AVF
    },
    val kernelStatus: KernelStatus = if (kernelPath.isNullOrBlank()) KernelStatus.NOT_INSTALLED else KernelStatus.CONFIGURED,
    val kernelSha256: String? = null,
    val rootfsStatus: RootfsStatus = if (rootfsPath.isNullOrBlank()) RootfsStatus.NOT_DOWNLOADED else RootfsStatus.ARCHIVE_ONLY,
    val rootfsPreparedPath: String? = null,
    val lastDiagnosticCategory: DiagnosticCategory? = null,
)

@Immutable
data class IsoRecord(
    val id: String,
    val fileName: String,
    val displayName: String,
    val sourceUri: String,
    val localPath: String?,
    val sizeBytes: Long,
    val sha256: String?,
    val expectedSha256: String?,
    val checksumStatus: ChecksumStatus,
    val isIso9660: Boolean,
    val volumeId: String,
    val systemId: String,
    val publisherId: String,
    val hasElToritoBootRecord: Boolean,
    val detectedArch: String,
    val testedStatus: String,
    val importedAtMillis: Long,
)

@Immutable
data class TerminalLine(
    val id: Long,
    val text: String,
    val isError: Boolean = false,
    val isSystem: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis(),
)

@Immutable
data class TerminalSession(
    val id: String,
    val vmId: String?,
    val title: String,
    val transport: String,
    val connected: Boolean,
    val statusBanner: String,
    val lines: List<TerminalLine>,
    val cols: Int = 80,
    val rows: Int = 24,
)

@Immutable
data class VmLogEntry(
    val id: Long = 0,
    val vmId: String?,
    val level: String,
    val component: String,
    val message: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

@Immutable
data class AuditLogEntry(
    val id: Long = 0,
    val component: String,
    val action: String,
    val allowed: Boolean,
    val detail: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

@Immutable
data class ResourceLimits(
    val defaultRamMb: Int = 2048,
    val minRamMb: Int = 512,
    val maxRamMb: Int = 4096,
    val defaultCpuCores: Int = 2,
    val minStorageMb: Int = 512,
    val desktopRecommendedStorageGb: Int = 8,
)
