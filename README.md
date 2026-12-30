# Android Linux Subsystem

Open-source, capability-driven ARM64 Linux virtualization platform for Android based on the Android Virtualization Framework (AVF), Protected KVM (pKVM), and crosvm.

- **License:** Apache License, Version 2.0 (`Apache-2.0`)
- **Repository:** `android-linux-subsystem`
- **Package Namespace:** `org.androidlinux.subsystem`
- **Application ID:** `com.aistudio.linuxsubsystem.alskvm`
- **Primary Architecture:** ARM64 / AArch64

## Features Offered

### Core Virtualization & Diagnostics
- **Runtime Device Compatibility Probe** — Inspects Android API level, CPU ABI (`arm64-v8a`), core count, CPU flags, `android.software.virtualization_framework`, `VirtualMachineManager` reflection capabilities, `MANAGE_VIRTUAL_MACHINE` / `USE_CUSTOM_VIRTUAL_MACHINE` permissions, `/dev/kvm`, `crosvm`, `virtmgr`, hypervisor system properties, host memory/storage budgets, OpenGL ES / Vulkan, `AudioTrack`, battery level/temperature, and thermal status.
- **Explicit Backend Architecture** — Decoupled `VmRuntimeBackend` interface (`AvfBackend`, `CrosvmPocBackend`) with strict pre-flight validation. Distinguishes **Protected VM (pKVM)**, **Non-Protected Hardware VM**, and explicitly rejects unsupported software fallback.
- **Foreground Lifecycle Service** — `VmForegroundService` (`specialUse`) with wake lock cleanup and notification channels for active image downloads and VM lifecycle monitoring.

### Linux Distribution & ISO Management
- **Official ARM64 Distribution Catalog** — Alpine Linux `3.21.3` (PoC priority), Ubuntu `24.04.2 LTS`, Debian `12.9`, Fedora `41`, and Arch Linux ARM over official HTTPS mirrors only.
- **Resumable Verified Downloads** — OkHttp streaming downloads with HTTP `Range` pause/resume, cancellation, upstream `.sha256` manifest lookup, constant-time SHA-256 verification, and manual checksum comparison.
- **Zero-Permission SAF ISO Manager** — Imports local ISO files via Android's Storage Access Framework (`OpenDocument`), parses ISO9660 Primary Volume Descriptors (`CD001`) and sector-17 El Torito boot records, warns on non-ARM64 images, and computes/verifies SHA-256 digests without broad storage permissions.

### Virtual Machine & Storage Management
- **Multi-VM Lifecycle Manager** — Persistent Room-backed VM records with create, configure, start (preflight-validated), stop, force-stop, restart, delete, per-VM logs, and sanitized read-only `crosvm` argv preview.
- **Confined Sparse Virtual Disks** — Allocates raw sparse `.img` disks (`RandomAccessFile.setLength`) strictly inside app-managed storage, supports expand-only resizing, tracks storage breakdown across VMs/distros/ISOs, and exports VM configuration JSON via SAF (`CreateDocument`).

### Terminal & Desktop Display
- **Multi-Session ANSI/VT100 Terminal** — Real SGR color parser (16/256/24-bit truecolor, bold, italic, underline, dim, reset), live PTY grid calculation, tab switching/closing, clear buffer, special key toolbar (`ESC`, `TAB`, `CTRL`, `ALT`, arrow keys), and honest disconnected status when no guest shell is attached.
- **Native Desktop Display Host** — Real `SurfaceView` container prepared for the `virtio-gpu → virglrenderer → ANGLE → SurfaceView` pipeline (no VNC/SPICE primary backend), resolution presets, pointer/touch mode toggle, fullscreen toggle, and stage-by-stage readiness reporting.

### Security, Preferences & Community Readiness
- **Safety & Resource Guards** — Material 3 Dark/Light/System theme toggle, configurable default RAM/vCPU allocation, thermal throttling guard, battery-aware idle guard, optional `RECORD_AUDIO` runtime permission prompt for future `virtio-snd` input, and persistent security audit log.
- **Security Utilities** — Official HTTPS mirror allowlist blocking cleartext HTTP/loopback/private hosts, path-traversal-resistant ZIP extraction (`SafeArchiveExtractor` checks), constant-time digest matching, and VM name/resource bounds validation.
- **Adaptive UI** — Edge-to-edge Jetpack Compose Material 3 layout switching automatically between `NavigationBar` on phones and `NavigationRail` on tablets/foldables, styled with bundled `Space Grotesk`, `Inter`, and `JetBrains Mono` fonts.

## Engineering Principles

- **Real Virtualization First:** Built for real ARM64 Linux kernels inside AVF/pKVM/crosvm VMs with virtio devices (`virtio-blk`, `virtio-console`, `virtio-vsock`, `virtio-net`, `virtio-gpu`).
- **No Fake States or Silent Fallbacks:** Never simulates VM boot progress, shell output, or GPU desktops, and never silently falls back to `proot`, `chroot`, or QEMU TCG.
- **Least-Privilege Security:** Never requests broad storage permissions; host Android filesystems are never exposed to guests by default.

## Tech Stack & Build Requirements

| Component | Version / Configuration |
| --- | --- |
| Gradle | `9.3.1` |
| Android Gradle Plugin (AGP) | `9.1.1` |
| Kotlin | `2.4.21` (Compose + KSP `2.3.14`) |
| Compile / Target SDK | API `37` |
| Min SDK | API `24` |
| Robolectric | `4.16.1` (pinned to SDK `36` in `app/src/test/resources/robolectric.properties`) |
| JDK (CI / Build) | Eclipse Temurin JDK `21` (Java 11 bytecode target) |
| Node.js (CI Tooling) | Node.js `24` |
| Rust Workspace | Stable (`native/rust/`: `vm-core`, `guest-agent-proto`) |

## Building & Testing Locally

```bash
# Run JVM unit & Robolectric tests (API 36)
./gradlew :app:testDebugUnitTest

# Build Debug APK (ensure debug.keystore exists in repo root)
./gradlew :app:assembleDebug
```

If Robolectric downloads are slow or blocked in your network, pass a Maven Central mirror:

```bash
./gradlew :app:testDebugUnitTest \
  -Drobolectric.dependency.repo.url=https://maven-central.storage-download.googleapis.com/maven2
```

## GitHub Actions CI

The workflow at `.github/workflows/ci.yml` runs on pushes/PRs to `main` and manual dispatch (`workflow_dispatch`) using current Node 24-native GitHub Actions (`checkout@v7`, `setup-node@v7`, `setup-java@v6`, `setup-android@v4`, `setup-gradle@v6`, `cache@v6`, and `upload-artifact@v7`):

- Validates `metadata.json` and required project files on **Node.js 24**.
- Configures **Temurin JDK 21**, **Android SDK** (`platform-tools`, `platforms;android-36`, newest available `build-tools` & `platforms;android-37`), and **Gradle** with automatic wrapper validation and build caching.
- Caches Robolectric jars and configures the Maven mirror via repository variable `ROBOLECTRIC_MIRROR_URL` (defaults to Google's Maven Central mirror).
- Decodes `debug.keystore` from `debug.keystore.base64` when present (or generates an ephemeral CI keystore), runs `:app:testDebugUnitTest`, compiles `:app:assembleDebug`, inspects the APK with `aapt2`, and uploads the unzipped `.apk` directly (`archive: false`) plus test reports.
- Checks the Rust workspace (`native/rust/`).

## Known Technical Limitations

- `MANAGE_VIRTUAL_MACHINE` is restricted to privileged/system or OEM-authorized apps on production Android builds.
- Protected VM (pKVM) booting requires signed guest kernels and OEM firmware support.
- Native `libvirglrenderer.so` and guest `virtio-snd` forwarding remain Phase 2 milestones.
- Physical AVF/pKVM hardware tests are **NOT RUN** in standard CI or cloud containers and require compatible ARM64 Android hardware.

## Repository Layout

- `app/` — Kotlin + Jetpack Compose Android host application
- `native/rust/` — Modular Rust crates (`vm-core`, `guest-agent-proto`)
- `guest/scripts/` — Reproducible Alpine ARM64 rootfs download/checksum script
- `docs/architecture/` — Architecture and security boundary documentation
- `.github/workflows/ci.yml` — Automated CI pipeline for APK compilation, Robolectric tests, and Rust checks
