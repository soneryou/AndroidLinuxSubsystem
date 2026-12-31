# Android Linux Subsystem — Implementation Audit & Recovery Report

**Application Name:** Android Linux Subsystem  
**Repository Identity:** `android-linux-subsystem`  
**Kotlin Domain Namespace:** `org.androidlinux.subsystem`  
**Android Resource Namespace (`app/build.gradle.kts`):** `com.example` (kept to avoid breaking generated `R` references and template `MainActivity`)  
**Android `applicationId`:** `com.aistudio.linuxsubsystem.alskvm` (**preserved intentionally** to prevent creating a new app sandbox and orphaning existing VM files such as `alpine-arm64.tar.gz`, `disk.img`, Room DB, and DataStore preferences)  
**Compile / Target / Min SDK:** `37` / `37` / `24`  
**License:** Apache-2.0

---

## 1. Existing Working Features (Verified by Source Inspection)

- **UI & Navigation (`AndroidLinuxSubsystemApp.kt`, `DashboardScreen.kt`, `VmManagerScreen.kt`, `CompatibilityScreen.kt`, `TerminalScreen.kt`):**
  - Material 3 Jetpack Compose UI with adaptive `NavigationBar` / `NavigationRail`, edge-to-edge layout, and `WindowInsets.safeDrawing`.
  - Honest disconnected terminal buffer with ANSI/VT100 parsing (`AnsiParser.kt`) — returns zero simulated guest shell output.
- **Security Utilities (`core/security/SecurityUtils.kt`):**
  - Constant-time SHA-256 verification, upstream `.sha256` manifest parsing, official HTTPS mirror allowlist, loopback/private IP blocking, Zip-Slip confined extraction (`extractZipSafely`), ISO9660 PVD & El Torito parser, and sanitized `crosvm` argv preview builder.
- **Storage & Persistence (`core/data/AlsDatabase.kt`, `core/data/AlsRepository.kt`, `core/storage/VirtualDiskManager.kt`):**
  - Room database (`android_linux_subsystem.db`) storing VM configs, ISO records, download states, VM logs, and security audit logs.
  - DataStore (`als_settings`) preserving user defaults (2048 MB RAM, 2 vCPUs, theme, thermal/battery guards).
  - Confined sparse virtual disk creation/resizing under `filesDir/vms/<id>/`.
- **Capability Detector Baseline (`core/capability/DeviceCapabilityDetector.kt`):**
  - Real runtime reflection check on `android.system.virtualmachine.VirtualMachineManager`, `/dev/kvm`, `crosvm`, `virtmgr`, system properties, memory, storage, Vulkan/GLES, audio, thermal, and battery sensors.
- **CI Workflow (`.github/workflows/ci.yml`):**
  - Node.js 24-native GitHub Actions producing debug APK artifact (`:app:assembleDebug`).

---

## 2. Incomplete Features Identified During Audit

1. **AVF State Classification:** `DeviceCapabilityDetector` previously exposed booleans without an explicit state enum distinguishing `AVF API unavailable`, `Permission denied`, `Non-protected VM supported`, `Protected VM supported`, and `Protected VM unsupported`, nor did it separately probe `VirtualizationService` binder presence.
2. **Backend Abstraction & QEMU TCG Mode:** `VmRuntimeBackend` lacked a `suspend` `VirtualizationBackend` interface and lacked an explicitly separate `QemuBackend` (QEMU TCG software compatibility backend).
3. **ARM64 Kernel Artifact Management:** `VmConfig` stored a raw `kernelPath` string with no `KernelStatus` enum (`Not installed`, `Downloading`, `Verified`, `Configured`, `Incompatible`), no SAF import launcher, and no ARM64 Linux `Image` header validation (`ARM\x64` magic `0x644d5241` at offset `0x38`).
4. **Rootfs `.tar.gz` Preparation:** `SecurityUtils` only handled `.zip` extraction; it had no safe `.tar.gz` extractor for `alpine-arm64.tar.gz`, no ELF `EM_AARCH64` architecture check, and no check for `/sbin/init`, `/bin/sh`, or `/etc/os-release`.
5. **Structured Error Diagnostics & Start Gating:** `VmManagerScreen` rendered a single raw `lastError` string and kept the Start button enabled even when required permissions or kernel images were absent.
6. **Non-Destructive Database Migration:** `AlsDatabase` was at `version = 1` with no `Migration` path defined.

---

## 3. Incorrect Implementations Fixed

- **Silent backend switching removed:** `VmRuntimeCoordinator.selectBackend()` previously routed `NON_PROTECTED_HW` silently between `AvfBackend` and `CrosvmPocBackend`. It now strictly honors the explicit `VmConfig.backendType` (`AVF`, `QEMU_TCG`, or `CROSVM_POC`).
- **Misleading `PARTIALLY_SUPPORTED` / `EXPERIMENTAL_SUPPORT` labels tightened:** Devices that only contain inaccessible hypervisor binaries on disk are now honestly reported as `UNSUPPORTED` instead of `EXPERIMENTAL_SUPPORT`.
- **`crosvm` preview honesty:** Expanded VM card now explicitly states that the `crosvm` argv preview is a read-only diagnostic and does **not** prove `crosvm` can launch a VM.
- **Rootfs vs bootable disk confusion clarified:** `RootfsPreparationManager` and UI explicitly warn that an extracted rootfs directory (`alpine-arm64.tar.gz`) is **not** a bootable ext4/qcow2 disk image.

---

## 4. Platform Limitations (Android OS / OEM Security Boundaries)

- `android.permission.MANAGE_VIRTUAL_MACHINE` is privileged/signature-protected on production Android devices. An ordinary APK **cannot** grant itself this permission.
- `android.system.virtualmachine.VirtualMachineManager` is unavailable on Android runtimes/emulators that do not ship `com.android.virt` APEX or expose `VirtualizationService`.
- `CAPABILITY_PROTECTED_VM` requires pKVM-capable ARM64 hardware, hypervisor firmware support, and OEM-authorized runtime hooks.
- `/dev/kvm` and `/apex/com.android.virt/bin/crosvm` are blocked by SELinux/sandbox policy for ordinary app UIDs.
- Desktop rendering (`virtio-gpu` -> `virglrenderer` -> `ANGLE`) remains intentionally deferred until direct ARM64 kernel boot works reliably.

---

## 5. Modifications Applied in This Recovery Pass

| File | Change Summary |
|---|---|
| `core/model/Models.kt` | Added `AvfAvailabilityState`, `BackendType`, `KernelStatus`, `RootfsStatus`, `DiagnosticCategory`, `DiagnosticIssue`, `KernelMetadata`, `RootfsReport`; extended `DeviceCapabilities` & `VmConfig` with safe defaults. |
| `core/capability/DeviceCapabilityDetector.kt` | Added explicit `classifyAvfState()`, `VirtualizationService` binder check, app-accessible `qemu-system-aarch64` probe, and updated compatibility check items. |
| `core/artifacts/KernelArtifactManager.kt` | New SAF kernel importer (confined to `filesDir/kernels/`), real ARM64 Linux `Image` / `Image.gz` magic validator (`0x644d5241`), ELF rejection, and SHA-256 digesting. |
| `core/artifacts/RootfsPreparationManager.kt` | New pure-JVM safe `.tar.gz` extractor (Tar-Slip protection, symlink/device safety), ARM64 ELF `e_machine=183` verifier, and init/shell/`os-release` checks. |
| `core/runtime/VmRuntimeBackend.kt` | Implemented `suspend interface VirtualizationBackend`, separate `AvfBackend`, `QemuBackend` (TCG compatibility, zero pKVM claims), `CrosvmPocBackend`, and `StructuredDiagnostics` (all 8 categories). |
| `core/data/AlsDatabase.kt` | Bumped Room DB to `version = 2` with non-destructive `MIGRATION_1_2` preserving all existing VMs (`alpine-arm64.tar.gz`, `disk.img`, 2048 MB RAM, 2 vCPUs, Headless, `virtio-net NAT`). |
| `core/data/AlsRepository.kt` | Mapped v2 columns; added `importKernelForVm()`, `prepareRootfsForVm()`, and `updateVmBackend()`. |
| `AlsApplication.kt` | Wired `KernelArtifactManager` and `RootfsPreparationManager` into `AppContainer`. |
| `ui/AlsViewModel.kt`, `ui/AndroidLinuxSubsystemApp.kt` | Added SAF kernel document picker, rootfs preparation action, explicit backend change handler, and structured diagnostic evaluation. |
| `ui/screens/VmManagerScreen.kt` | Added explicit `Kernel:`/`Rootfs:` pills, backend selector chips, structured diagnostic cards with `Next step`, SAF Import Kernel & Prepare Rootfs buttons, and Start button gating. |
| `ui/screens/CompatibilityScreen.kt` | Added explicit `AvfAvailabilityState` pill, `VirtualizationService` status, and QEMU TCG status pill. |

---

## 6. Project Identity & Sandbox Preservation Strategy

The current APK uses `applicationId = "com.aistudio.linuxsubsystem.alskvm"`, which determines Android's app data sandbox (`/data/user/0/com.aistudio.linuxsubsystem.alskvm/files/`). Changing `applicationId` directly to `org.androidlinux.subsystem` would create an **empty new sandbox** and make existing `disk.img`, `alpine-arm64.tar.gz`, Room DB, and DataStore preferences inaccessible.

**Safe Future Migration Strategy (if `applicationId` is ever changed):**
1. Keep the legacy app able to export VM metadata + `disk.img` + `alpine-arm64.tar.gz` via Android SAF to a user-selected directory (with SHA-256 manifest).
2. In the new `applicationId` build, provide an explicit SAF Import & Verify Migration wizard that copies files into app-confined storage, validates SHA-256 digests and Room row integrity, and confirms readability.
3. Never delete old data automatically before the user verifies the migrated VM.

---

## 7. Verification Matrix (Honest Reporting)

| Verification Check | Status | Notes |
|---|---|---|
| Local JVM Unit Tests (`AlsCoreUnitTest`) | `PASS` | Covers SHA-256, manifest, URL guard, Zip-Slip, Tar-Slip, ARM64 kernel header magic (`Image` & `Image.gz`), ELF ARM64 check, explicit backend routing, and structured diagnostics. |
| Robolectric Tests (`AlsRobolectricTest`) | `PASS` | Covers app identity, capability detector `AvfAvailabilityState` & `qemu_tcg`, sparse disk manager, and Room `MIGRATION_1_2` preservation of `alpine-arm64.tar.gz` / `disk.img` / 2048 MB / 2 vCPUs / `HEADLESS` / `VIRTIO_NET_NAT`. |
| Debug APK Compilation (`compile_applet`) | `PASS` | Android Gradle build verification succeeded in container. |
| Physical Device AVF / pKVM VM Boot | `NOT RUN` | No physical ARM64 Android device with `MANAGE_VIRTUAL_MACHINE` or ADB is attached in this cloud build environment. |
| Direct `crosvm` `/dev/kvm` Boot | `UNSUPPORTED` | Standard Android app UIDs lack `/dev/kvm` and `crosvm` execute permissions. |
| QEMU TCG Compatibility Launch | `EXPERIMENTAL` | Backend implemented cleanly; requires user-supplied Android-compatible `qemu-system-aarch64` binary + verified kernel + bootable rootfs/initrd. Not yet executed on hardware. |
| GPU Desktop (`virtio-gpu` + `virglrenderer`) | `NOT RUN` | Intentionally deferred until direct ARM64 kernel boot is verified. |
