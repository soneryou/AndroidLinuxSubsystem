# Architecture & Security Boundary

Android Linux Subsystem separates the unprivileged Jetpack Compose UI from the virtualization backend:

1. **UI & ViewModel (`org.androidlinux.subsystem.ui`)** — Jetpack Compose Material 3 interface, adaptive `NavigationBar` / `NavigationRail`, ANSI/VT100 terminal viewport, and `SurfaceView` display bridge host.
2. **Core Domain (`org.androidlinux.subsystem.core`)**
   - `DeviceCapabilityDetector`: Runtime capability probe for API level, ABI, AVF, pKVM, `MANAGE_VIRTUAL_MACHINE`, `/dev/kvm`, `crosvm`, Vulkan/GLES, `AudioTrack`, network, battery, and thermal status.
   - `VmRuntimeBackend`: Explicit interface (`AvfBackend`, `CrosvmPocBackend`) with preflight blockers and **zero silent fallback** to proot/chroot/QEMU TCG.
   - `SecurityUtils`: Official HTTPS mirror allowlist, streaming SHA-256 verification, constant-time comparison, path-traversal-safe archive extraction, ISO9660/El Torito parser, and VM config bounds.
   - `VirtualDiskManager`: Confined sparse raw `.img` disk allocation, expand-only resize, and zero-permission SAF export/import.
   - `ImageDownloadManager`: OkHttp streaming HTTPS downloader with HTTP `Range` resume and upstream `.sha256` manifest checks.
3. **Production vs Development PoC Path**
   - **Production:** Official AVF integration via OEM/system-authorized `MANAGE_VIRTUAL_MACHINE` access and signed pVM guest artifacts.
   - **Development PoC:** Documented ADB-assisted testing on compatible hardware where explicitly permitted by the developer.
