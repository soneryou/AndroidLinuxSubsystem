# Virtualization Backend Architecture

Android Linux Subsystem separates VM lifecycle control behind the `suspend` `VirtualizationBackend` interface (`core/runtime/VmRuntimeBackend.kt`) so the Compose UI never depends directly on a single hypervisor API and **never silently falls back** between incompatible backends.

## Interface Contract

```kotlin
interface VirtualizationBackend {
    val backendType: BackendType
    suspend fun detectCapabilities(): VmCapabilities
    suspend fun createVm(config: VmConfig): VmResult
    suspend fun startVm(vmId: String): VmResult
    suspend fun stopVm(vmId: String): VmResult
    suspend fun getVmState(vmId: String): VmState
    suspend fun getVmLogs(vmId: String): List<VmLog>
}
```

## Available Backends (Explicit Selection Only)

### 1. `AvfBackend` (`BackendType.AVF` — `avf-pkvm`)
- **Purpose:** Primary production backend targeting official Android Virtualization Framework (`android.system.virtualmachine.VirtualMachineManager`).
- **Requirements:**
  - ARM64 (`arm64-v8a`) device running Android 13 (API 33)+
  - `VirtualMachineManager` & `VirtualizationService` exposed by OEM firmware
  - Privileged permission `android.permission.MANAGE_VIRTUAL_MACHINE`
  - `CAPABILITY_PROTECTED_VM` (for protected pKVM) or `CAPABILITY_NON_PROTECTED_VM` (for non-protected HW VM)
  - Verified ARM64 Linux kernel `Image` + bootable disk image
- **Honesty Rule:** Never bypasses permission restrictions and never claims a VM is running unless an authorized AVF handle exists.

### 2. `QemuBackend` (`BackendType.QEMU_TCG` — `qemu-tcg`)
- **Purpose:** Explicitly separate **software emulation compatibility backend** for devices without AVF authorization.
- **Disclosures:**
  - Does **NOT** claim pKVM protection or hardware virtualization acceleration.
  - Never silently activated when AVF fails — the user must explicitly select `QEMU TCG`.
  - Probes only app-accessible locations (`nativeLibraryDir/libqemu-system-aarch64.so`, `files/bin/qemu-system-aarch64`, `/system/bin/qemu-system-aarch64`, `/vendor/bin/qemu-system-aarch64`).
  - Launches via allowlisted `ProcessBuilder(argv)` without shell string concatenation and only reports `RUNNING` when the OS process remains alive after startup.

### 3. `CrosvmPocBackend` (`BackendType.CROSVM_POC` — `crosvm-poc`)
- **Purpose:** Developer diagnostic backend for environments where `/dev/kvm` and an executable `crosvm` binary are explicitly accessible.
- **Honesty Rule:** Displaying a sanitized `crosvm` command preview does **not** prove `crosvm` can execute or launch a VM on Android.

## Structured Diagnostic Categories

Every preflight failure and launch rejection maps to one of 8 actionable categories in `StructuredDiagnostics`:

1. `PLATFORM_UNSUPPORTED`
2. `PERMISSION_MISSING`
3. `VM_CAPABILITY_UNAVAILABLE`
4. `KERNEL_MISSING`
5. `ROOTFS_MISSING`
6. `BOOT_CONFIG_INVALID`
7. `VM_LAUNCH_FAILED`
8. `GUEST_COMM_UNAVAILABLE`

The **Start** button in `VmManagerScreen` is gated whenever blocking diagnostics exist.
