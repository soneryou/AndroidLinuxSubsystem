# PRoot Integration Guide

**Backend ID:** `proot`  
**Role:** Primary userspace execution backend for Android Linux Subsystem (`Linux Userspace Mode — Shared Android Kernel`)

---

## 1. Current Bundling Status

This repository does **not** ship a prebuilt `libproot.so` ARM64 binary yet, and the app does **not** download arbitrary native executables from the internet at runtime (in compliance with Google Play Dynamic Code Loading policy).

At runtime, `CompatibilityEngine` inspects these locations in order:
1. `<nativeLibraryDir>/libproot.so` (recommended for APK/AAB packaging via `jniLibs/arm64-v8a/`)
2. `<nativeLibraryDir>/proot`
3. `files/linux/runtime/bin/proot` (developer local testing only)
4. `files/bin/proot`

When no executable `proot` binary is present, the app honestly reports **`Partially compatible`** / **`PRoot: Not bundled`**. RootFS extraction, FHS skeleton creation, ELF64 inspection, and host bridge checks continue to function normally.

---

## 2. How PRoot Operates in Android Linux Subsystem

`ProotBackend` constructs a strict allowlisted `argv` array (never concatenated host shell strings):

```text
<prootPath>
  --kill-on-exit
  -0
  -r <files/linux/distributions/<envId>>
  -b /dev
  -b /proc
  -b /sys
  -b <files/linux/shared>:/mnt/shared
  -w /root
  <shell>
  -i
```

Environment variables passed to the child process include:
- `PROOT_TMP_DIR=<files/linux/runtime>`
- `PROOT_NO_SECCOMP=1`
- `TERM=xterm-256color`
- `LANG=C.UTF-8`
- `ALS_EXECUTION_MODE=linux-userspace-shared-kernel`

### Honest Caveats
- `-0` emulates UID/GID `0` **in userspace only** so package managers (`apk`, `apt`, `pacman`, `dnf`) can manage files inside the rootfs. It **never** grants real Android host root.
- `uname -r` reports the **shared Android Linux kernel** version.
- `ptrace` syscall interception adds measurable CPU overhead compared to native Android execution.
- Android `seccomp-bpf` and `SELinux` policies remain enforced by the kernel; `mount`, `mknod`, `unshare`, cgroups v2, and `CAP_NET_ADMIN` remain unavailable.

---

## 3. Reproducible Android NDK Build Outline

To bundle a real ARM64 `libproot.so` binary with this app:

1. **Dependencies:** Android NDK r26+, `make`, `autoconf`, `libtalloc` cross-compiled for `aarch64-linux-android`.
2. **Source:** Obtain upstream PRoot (or Termux's Android-patched PRoot fork, which includes Android `seccomp`/loader fixes and `GPL-2.0` licensing notices).
3. **Target API:** Match `minSdk` (`aarch64-linux-android24-clang`).
4. **Output:** Build the ARM64 binary and package it as:
   ```text
   app/src/main/jniLibs/arm64-v8a/libproot.so
   ```
   Ensure `android.packaging.jniLibs.useLegacyPackaging = true` in `app/build.gradle.kts` so Android extracts `libproot.so` with execute permissions into `applicationInfo.nativeLibraryDir`.
5. **Licensing:** Include upstream PRoot (`GPL-2.0`) and `talloc` (`LGPL-3.0`) license texts and corresponding source references in `THIRD_PARTY_NOTICES.md`.

---

## 4. Verification Commands (Once PRoot Is Bundled)

After launching Alpine Linux ARM64 in the app's Terminal tab, run:

```sh
uname -m          # Expected: aarch64
uname -r          # Expected: Android host kernel version (shared kernel)
cat /etc/os-release
id                # Expected: uid=0(root) (userspace emulation via -0)
pwd               # Expected: /root
ls /              # Expected: standard FHS layout + /mnt/shared
ls /mnt/shared    # Expected: files imported via Android SAF
```
