#!/usr/bin/env sh
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Android Linux Subsystem Contributors
#
# Reproducible Phase 0 PoC helper script for downloading and verifying
# Alpine Linux ARM64 minirootfs on a developer workstation.
# This script never runs exploits or modifies Android system partitions.

set -eu

ALPINE_VER="3.21.3"
ALPINE_SERIES="v3.21"
ARCHIVE="alpine-minirootfs-${ALPINE_VER}-aarch64.tar.gz"
BASE_URL="https://dl-cdn.alpinelinux.org/alpine/${ALPINE_SERIES}/releases/aarch64"

echo "Downloading ${ARCHIVE} and official SHA-256 checksum..."
curl -fL -o "${ARCHIVE}" "${BASE_URL}/${ARCHIVE}"
curl -fL -o "${ARCHIVE}.sha256" "${BASE_URL}/${ARCHIVE}.sha256"

echo "Verifying SHA-256 integrity..."
sha256sum -c "${ARCHIVE}.sha256"

echo "Verified ${ARCHIVE}. Next: prepare an ARM64 kernel and ext4 rootfs image for AVF/crosvm."
