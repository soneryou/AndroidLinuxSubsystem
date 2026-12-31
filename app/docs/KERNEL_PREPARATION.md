# ARM64 Linux Kernel Preparation Guide

Direct VM boot under AVF, `crosvm`, or `QEMU TCG` requires a compatible **ARM64 (AArch64) Linux kernel image**. This repository does **not** invent or hardcode unverified third-party kernel download URLs.

## 1. Required Image Format

- **Architecture:** ARM64 (`AArch64`)
- **Format:** Uncompressed Linux boot `Image` (preferred for AVF/`crosvm` and QEMU ARM64)
  - Magic bytes at offset `0x38` (56): `ARM\x64` (`0x644d5241`, little-endian)
- **Not directly accepted by `KernelArtifactManager`:**
  - ELF `vmlinux` binaries (must be converted to raw `Image` via `objcopy` or built with the `Image` target)
  - x86 / x86_64 `bzImage` kernels
- **`Image.gz` note:** `KernelArtifactManager` recognizes gzip-compressed ARM64 `Image.gz` headers and verifies the inner `0x644d5241` magic, though some VMM configurations require decompressing (`gunzip`) to raw `Image` prior to boot.

## 2. Required Kernel Drivers / Config Options

When building an ARM64 guest kernel for this project, enable at minimum:

```text
CONFIG_VIRTIO=y
CONFIG_VIRTIO_PCI=y
CONFIG_VIRTIO_MMIO=y
CONFIG_VIRTIO_BLK=y
CONFIG_VIRTIO_NET=y
CONFIG_VIRTIO_CONSOLE=y
CONFIG_VSOCKETS=y
CONFIG_VIRTIO_VSOCKETS=y
CONFIG_EXT4_FS=y
CONFIG_DEVTMPFS=y
CONFIG_DEVTMPFS_MOUNT=y
CONFIG_SERIAL_AMBA_PL011=y
CONFIG_SERIAL_AMBA_PL011_CONSOLE=y
```

### Recommended Kernel Command Line Arguments
- **AVF / `crosvm`:** `console=hvc0 root=/dev/vda rw`
- **QEMU TCG (`-machine virt`):** `console=ttyAMA0 root=/dev/vda rw`

## 3. Reproducible Host Build Example (Linux Host)

Run on a Linux build machine (or CI runner) with an AArch64 cross-toolchain and official upstream Linux kernel source obtained from `https://kernel.org`:

```bash
export ARCH=arm64
export CROSS_COMPILE=aarch64-linux-gnu-
make defconfig
# Enable virtio, ext4, vsock, and serial console options above
make -j$(nproc) Image
# Output artifact: arch/arm64/boot/Image
sha256sum arch/arm64/boot/Image > Image.sha256
```

## 4. Importing Into the App

1. Transfer the built `Image` file to device storage.
2. Open **VMs** → expand your VM → tap **Import Kernel**.
3. Select the `Image` file via Android's zero-permission Storage Access Framework (SAF) picker.
4. `KernelArtifactManager` copies the file into app-confined storage (`files/kernels/`), validates the `0x644d5241` header magic, computes SHA-256, and updates status to **Verified** (or **Incompatible** with details).

## 5. Kernel Status States in UI

- `Not installed`: No kernel path configured.
- `Downloading`: Active transfer in progress.
- `Verified`: File exists and passed ARM64 Linux `Image` magic header validation.
- `Configured`: Legacy path persisted prior to header validation.
- `Incompatible`: File failed ARM64 `Image` magic check (e.g., ELF, x86, truncated, or corrupt).
