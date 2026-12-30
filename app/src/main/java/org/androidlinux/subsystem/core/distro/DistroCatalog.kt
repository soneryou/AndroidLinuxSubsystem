// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.distro

import org.androidlinux.subsystem.core.model.DistroCatalogItem

/**
 * Official ARM64 / AArch64 Linux distribution catalog pointing exclusively to
 * upstream HTTPS mirrors. No fabricated checksums are embedded; upstream .sha256
 * manifests are fetched alongside downloads and verified via streaming SHA-256.
 */
object DistroCatalog {

    val items: List<DistroCatalogItem> = listOf(
        DistroCatalogItem(
            id = "alpine-arm64",
            name = "Alpine Linux",
            version = "3.21.3 (aarch64)",
            architecture = "ARM64",
            packageManager = "apk",
            summary = "Priority Phase 0/1 proof-of-concept rootfs. Minimal musl + BusyBox footprint ideal for fast AVF/pKVM boot validation.",
            downloadSizeLabel = "~3.4 MB (minirootfs)",
            estimatedBytes = 3_565_158L,
            minStorageMb = 512,
            recommendedStorageMb = 2048,
            recommendedRamMb = 512,
            officialImageUrl = "https://dl-cdn.alpinelinux.org/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.3-aarch64.tar.gz",
            officialChecksumUrl = "https://dl-cdn.alpinelinux.org/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.3-aarch64.tar.gz.sha256",
            officialMirrorHost = "dl-cdn.alpinelinux.org",
            imageFormat = "tar.gz (minirootfs)",
            desktopPackagesHint = "xfce4, xorg-server, dbus, mesa-dri-gallium",
            isPocPriority = true,
            testedOnHardware = false,
        ),
        DistroCatalogItem(
            id = "ubuntu-arm64",
            name = "Ubuntu",
            version = "24.04.2 LTS (arm64)",
            architecture = "ARM64",
            packageManager = "apt",
            summary = "Official Ubuntu Server ARM64 live ISO image with wide developer package availability and systemd support.",
            downloadSizeLabel = "~2.7 GB (ISO)",
            estimatedBytes = 2_899_102_924L,
            minStorageMb = 8192,
            recommendedStorageMb = 16384,
            recommendedRamMb = 2048,
            officialImageUrl = "https://cdimage.ubuntu.com/releases/24.04/release/ubuntu-24.04.2-live-server-arm64.iso",
            officialChecksumUrl = "https://cdimage.ubuntu.com/releases/24.04/release/SHA256SUMS",
            officialMirrorHost = "cdimage.ubuntu.com",
            imageFormat = "ISO9660 (arm64)",
            desktopPackagesHint = "xfce4, xfce4-goodies, lightdm",
            isPocPriority = false,
            testedOnHardware = false,
        ),
        DistroCatalogItem(
            id = "debian-arm64",
            name = "Debian",
            version = "12.9 Bookworm (arm64)",
            architecture = "ARM64",
            packageManager = "apt",
            summary = "Stable, conservative ARM64 base distribution suited for headless builds, server tooling, and lightweight XFCE/LXQt desktops.",
            downloadSizeLabel = "~640 MB (netinst ISO)",
            estimatedBytes = 671_088_640L,
            minStorageMb = 4096,
            recommendedStorageMb = 8192,
            recommendedRamMb = 2048,
            officialImageUrl = "https://cdimage.debian.org/debian-cd/current/arm64/iso-cd/debian-12.9.0-arm64-netinst.iso",
            officialChecksumUrl = "https://cdimage.debian.org/debian-cd/current/arm64/iso-cd/SHA256SUMS",
            officialMirrorHost = "cdimage.debian.org",
            imageFormat = "ISO9660 (netinst)",
            desktopPackagesHint = "task-xfce-desktop, task-lxqt-desktop",
            isPocPriority = false,
            testedOnHardware = false,
        ),
        DistroCatalogItem(
            id = "fedora-arm64",
            name = "Fedora",
            version = "41 Workstation (aarch64)",
            architecture = "ARM64",
            packageManager = "dnf",
            summary = "Modern AArch64 kernel and Wayland-first tooling with up-to-date compilers, Podman, and Mesa graphics stack.",
            downloadSizeLabel = "~2.3 GB (ISO)",
            estimatedBytes = 2_469_606_195L,
            minStorageMb = 8192,
            recommendedStorageMb = 16384,
            recommendedRamMb = 2048,
            officialImageUrl = "https://download.fedoraproject.org/pub/fedora/linux/releases/41/Server/aarch64/iso/Fedora-Server-dvd-aarch64-41-1.4.iso",
            officialChecksumUrl = "https://download.fedoraproject.org/pub/fedora/linux/releases/41/Server/aarch64/iso/Fedora-Server-41-1.4-aarch64-CHECKSUM",
            officialMirrorHost = "download.fedoraproject.org",
            imageFormat = "ISO9660 (aarch64)",
            desktopPackagesHint = "@xfce-desktop-environment",
            isPocPriority = false,
            testedOnHardware = false,
        ),
        DistroCatalogItem(
            id = "arch-arm64",
            name = "Arch Linux ARM",
            version = "Rolling (aarch64)",
            architecture = "ARM64",
            packageManager = "pacman",
            summary = "Rolling-release generic AArch64 rootfs tarball for advanced Linux users building custom minimal ARM64 environments.",
            downloadSizeLabel = "~560 MB (rootfs)",
            estimatedBytes = 587_202_560L,
            minStorageMb = 4096,
            recommendedStorageMb = 8192,
            recommendedRamMb = 2048,
            officialImageUrl = "https://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz",
            officialChecksumUrl = "https://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz.md5",
            officialMirrorHost = "os.archlinuxarm.org",
            imageFormat = "tar.gz (rootfs)",
            desktopPackagesHint = "xfce4, lxqt, sway, mesa",
            isPocPriority = false,
            testedOnHardware = false,
        ),
    )

    fun findById(id: String): DistroCatalogItem? = items.firstOrNull { it.id == id }
}
