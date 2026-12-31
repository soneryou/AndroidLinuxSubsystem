# Linux Userspace Compatibility Architecture

**Application:** Android Linux Subsystem (`org.androidlinux.subsystem`)  
**Repository:** `https://github.com/soneryou/AndroidLinuxSubsystem`  
**License:** Apache-2.0  
**Primary Execution Mode:** `Linux Userspace Mode — Shared Android Kernel`

---

## 1. Overview

Android Linux Subsystem runs ARM64 / AArch64 Linux distribution userspace environments directly on the **existing Android Linux kernel**. It does **not** require root, Android Virtualization Framework (AVF), Protected KVM (pKVM), `MANAGE_VIRTUAL_MACHINE`, or QEMU.

```text
Android Host (Shared Linux Kernel)
    |
    v
Android Linux Subsystem (org.androidlinux.subsystem)
    |
    v
Linux Compatibility Runtime
    +-- ElfBinaryInspector    (ELF64 header + PT_INTERP / libc classifier)
    +-- CompatibilityEngine   (host kernel, ABI, PRoot, seccomp/SELinux probes)
    +-- FilesystemBridge      (files/linux/{distributions,shared,cache,runtime,logs})
    +-- LinuxProcessManager   (real ProcessBuilder child streams + lifecycle)
    +-- ProotBackend          (primary userspace backend, strict argv)
    +-- NativeRuntimeBackend  (Phase 5 research stub — refuses unimplemented exec)
    +-- AndroidApiBridges     (SAF Storage, Network, Clipboard, Audio, Notifications)
    |
    v
Isolated Distribution RootFS (per-distro musl / glibc)
    +-- Alpine Linux ARM64    (Priority #1, musl, apk, Direct Shell / OpenRC)
    +-- Debian ARM64          (glibc, apt)
    +-- Ubuntu ARM64          (glibc, apt)
    +-- Arch Linux ARM64      (glibc, pacman)
    +-- Fedora ARM64          (glibc, dnf)
```

---

## 2. Backend Comparison & Security Boundaries

| Property | PRoot Userspace (Primary) | Native Direct (Phase 5 Future) | Full VM (Legacy / Optional) |
| :--- | :--- | :--- | :--- |
| Kernel | Shared Android Linux kernel | Shared Android Linux kernel | Separate guest kernel |
| Root required | No | No | No (needs AVF/KVM auth) |
| AVF / pKVM required | No | No | Yes |
| Real host root granted | **No** (`-0` is fake userspace ID) | **No** | Guest-only root |
| libc isolation | Per-distro rootfs (`musl` / `glibc`) | Per-distro loader | Per-VM OS |
| Hardware isolation | Android app sandbox + SELinux | Android app sandbox + SELinux | Hypervisor (pKVM) |
| `systemd` PID 1 | **Unsupported** | **Unsupported** | Supported |
| Docker / kernel namespaces | **Unsupported** | **Unsupported** | Supported |
| `CAP_NET_ADMIN` / raw sockets | **Unsupported** | **Unsupported** | Supported in guest |

---

## 3. Target Device Honesty Matrix (`ITEL A666LN`, Android 13 / API 33, ARM64)

No physical `ITEL A666LN` device or ADB connection was available in this build environment. All hardware runtime tests must remain honestly marked `NOT RUN` until executed on the device:

| Check | Status | Notes |
| :--- | :--- | :--- |
| Host ABI (`arm64-v8a`) | `NOT RUN` | Device reported ARM64 in user compatibility report. |
| Shared Android kernel `/proc/version` | `NOT RUN` | Will display actual host kernel version when launched. |
| AVF / pKVM independence | `PASS` (unit/Robolectric) | Userspace mode never blocks on AVF or `MANAGE_VIRTUAL_MACHINE`. |
| Alpine ARM64 rootfs extraction | `PASS` (JVM test) | Tar-Slip protection & ELF64 inspection covered by unit tests. |
| Live interactive PRoot shell (`uname -m`, `id`, `pwd`) | `NOT RUN` | Requires bundling an NDK-built ARM64 `libproot.so` binary (`docs/PROOT_INTEGRATION.md`). |
| Native Direct Runtime execution | `UNSUPPORTED` | Phase 5 research target; honestly refuses execution. |
| `systemd` PID 1 / Docker / `NET_ADMIN` | `UNSUPPORTED` | Blocked by unprivileged Android sandbox / seccomp / SELinux. |
| X11 / Wayland desktop (`XFCE` / `LXQt`) | `EXPERIMENTAL` | Deferred until live PRoot terminal runtime is validated. |

---

## 4. Data Preservation

Existing `applicationId = "com.aistudio.linuxsubsystem.alskvm"`, Room database (`android_linux_subsystem.db` v2 with `MIGRATION_1_2`), DataStore (`als_settings`), `alpine-arm64.tar.gz`, and `disk.img` are preserved intact. Existing VM entries are mapped directly into **Linux Environments**.
