# Alpine ARM64 Rootfs Preparation Guide

This document explains how Android Linux Subsystem handles `alpine-arm64.tar.gz` (and other ARM64 minirootfs archives) safely and honestly.

## Critical Distinction: Archive ≠ Bootable Disk Image

An Alpine minirootfs archive (`alpine-arm64.tar.gz`) is a **compressed userspace tarball**, **not** a bootable `ext4` or `qcow2` virtual disk image.

- **Archive only:** Raw `.tar.gz` stored in `files/distros/`. Cannot be attached directly to `--rwdisk` or `-drive format=raw`.
- **Prepared rootfs directory:** Safely extracted under `files/vms/<vmId>/rootfs/` by `RootfsPreparationManager` for inspection and ARM64 ELF validation.
- **Bootable rootfs disk image / initramfs:** Required for actual guest kernel boot (either an `ext4` filesystem image containing the rootfs or an `initramfs` cpio archive passed via `--initrd` / `-initrd`).

## Security Checks Applied During Extraction (`RootfsPreparationManager`)

1. **Tar-Slip / Path Traversal Prevention:** Blocks absolute paths (`/`), backslashes (`\`), `..` segments, and NUL bytes; verifies canonical destination remains inside `files/vms/<vmId>/rootfs/` via `SecurityUtils.resolveConfinedFile()`.
2. **Symlink & Device Node Safety:** Never calls `mknod` for char/block/FIFO device nodes; validates symlink targets do not escape rootfs and counts skipped special/metadata entries.
3. **Decompression Limits:** Enforces a maximum uncompressed size (default 2 GB) and entry count cap (default 60,000).
4. **ARM64 Architecture Verification:** Reads ELF headers (`0x7F 'E' 'L' 'F'`, little-endian `e_machine`) on `/bin/busybox`, `/bin/sh`, or `/sbin/init` and verifies `EM_AARCH64` (`183`).
5. **Init Presence Check:** Verifies `/sbin/init`, `/usr/sbin/init`, `/lib/systemd/systemd`, or `/bin/busybox` exists, plus `/etc/os-release`.

## Building a Bootable ext4 Disk Image (Host Script)

See `guest/scripts/prepare_alpine_arm64.sh` on a Linux host with `e2fsprogs` (`mkfs.ext4`) to package a verified `alpine-arm64.tar.gz` archive into an `ext4` rootfs disk image (`disk.img`) suitable for direct ARM64 kernel boot (`root=/dev/vda rw`).

## Rootfs Status States in UI

- `Not downloaded`: No rootfs archive linked.
- `Archive only`: `.tar.gz` exists locally, not yet extracted/verified.
- `Preparing`: Safe extraction and ELF validation running.
- `Verified`: Extracted rootfs passed ARM64 `EM_AARCH64` ELF check and contains init + shell binaries.
- `Incompatible`: Archive extraction failed, architecture is non-ARM64, or required guest binaries are missing.
