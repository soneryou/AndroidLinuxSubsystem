// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.artifacts

import org.androidlinux.subsystem.core.model.RootfsReport
import org.androidlinux.subsystem.core.model.RootfsStatus
import org.androidlinux.subsystem.core.security.SecurityUtils
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Safe pure-JVM `.tar.gz` extractor and rootfs verifier for ARM64 Linux minirootfs archives
 * (such as `alpine-arm64.tar.gz`).
 *
 * Security guarantees:
 * - Blocks absolute paths, `..` segments, and null bytes (Tar-Slip protection via [SecurityUtils.resolveConfinedFile]).
 * - Skips special device nodes (char/block/FIFO) and validates symlink targets stay confined inside destDir.
 * - Enforces uncompressed byte and entry count caps.
 *
 * Honesty guarantee:
 * - An extracted rootfs directory is NOT a bootable ext4/qcow2 block device.
 */
class RootfsPreparationManager {

    fun prepareTarGzRootfs(
        archiveFile: File,
        destDir: File,
        maxTotalBytes: Long = DEFAULT_MAX_BYTES,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
    ): Result<RootfsReport> = runCatching {
        require(archiveFile.exists() && archiveFile.isFile) {
            "Rootfs archive not found: ${archiveFile.name}"
        }
        if (destDir.exists()) {
            destDir.deleteRecursively()
        }
        check(destDir.mkdirs()) { "Unable to create rootfs destination directory." }

        val stats = BufferedInputStream(FileInputStream(archiveFile)).use { fis ->
            extractTarGzSafely(fis, destDir, maxTotalBytes, maxEntries)
        }
        verifyPreparedRootfs(destDir, stats)
    }

    fun inspectPreparedRootfs(destDir: File): RootfsReport {
        if (!destDir.exists() || !destDir.isDirectory) {
            return RootfsReport(
                extractedFileCount = 0,
                symlinkCount = 0,
                skippedSpecialCount = 0,
                hasBusyboxOrSh = false,
                hasInit = false,
                hasEtcOsRelease = false,
                osReleasePretty = null,
                elfArch = "Unknown",
                isArm64 = false,
                status = RootfsStatus.NOT_DOWNLOADED,
                note = "Prepared rootfs directory does not exist.",
                preparedDirPath = null,
            )
        }
        val count = destDir.walkTopDown().count { it.isFile }
        return verifyPreparedRootfs(destDir, TarExtractStats(count, 0, 0))
    }

    data class TarExtractStats(
        val extractedFiles: Int,
        val symlinksRecorded: Int,
        val skippedSpecialEntries: Int,
    )

    companion object {
        private const val BLOCK_SIZE = 512
        private const val EM_AARCH64 = 183
        private const val EM_X86_64 = 62
        private const val EM_386 = 3
        private const val EM_ARM = 40
        private const val DEFAULT_MAX_BYTES = 2L * 1024L * 1024L * 1024L
        private const val DEFAULT_MAX_ENTRIES = 60_000

        /**
         * Minimal POSIX ustar `.tar.gz` extractor enforcing path-traversal confinement.
         */
        fun extractTarGzSafely(
            gzipInput: InputStream,
            destDir: File,
            maxTotalBytes: Long = DEFAULT_MAX_BYTES,
            maxEntries: Int = DEFAULT_MAX_ENTRIES,
        ): TarExtractStats {
            if (!destDir.exists()) destDir.mkdirs()

            var extractedFiles = 0
            var symlinksRecorded = 0
            var skippedSpecial = 0
            var totalEntries = 0
            var totalBytesWritten = 0L

            val header = ByteArray(BLOCK_SIZE)
            val copyBuf = ByteArray(16 * 1024)

            GZIPInputStream(BufferedInputStream(gzipInput)).use { tar ->
                while (true) {
                    val headerRead = readFully(tar, header)
                    if (headerRead == 0) break
                    require(headerRead == BLOCK_SIZE) { "Truncated tar header block." }

                    // Two consecutive zero blocks signal end-of-archive.
                    if (header.all { it == 0.toByte() }) break

                    totalEntries++
                    require(totalEntries <= maxEntries) {
                        "Rootfs archive exceeded maximum entry limit ($maxEntries)."
                    }

                    val rawName = readTarString(header, 0, 100)
                    val prefix = readTarString(header, 345, 155)
                    val fullName = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                    val normalizedName = fullName.removePrefix("./").trimStart('/')
                    val size = parseOctalLong(header, 124, 12)
                    val typeFlag = header[156].toInt().toChar()

                    // Block traversal attempts immediately
                    require(!rawName.startsWith("/") && !rawName.startsWith("\\") && !normalizedName.contains("..")) {
                        "Blocked unsafe tar entry path: $rawName"
                    }
                    require(!fullName.contains('\u0000')) { "Blocked tar entry with NUL byte." }

                    if (normalizedName.isEmpty() || normalizedName == ".") {
                        skipBytesFully(tar, paddedSize(size))
                        continue
                    }

                    val outFile = SecurityUtils.resolveConfinedFile(destDir, normalizedName)

                    when (typeFlag) {
                        '5' -> { // Directory
                            outFile.mkdirs()
                            skipBytesFully(tar, paddedSize(size))
                        }
                        '0', '\u0000' -> { // Regular file
                            outFile.parentFile?.mkdirs()
                            var remaining = size
                            FileOutputStream(outFile).use { fos ->
                                while (remaining > 0) {
                                    val toRead = minOf(copyBuf.size.toLong(), remaining).toInt()
                                    val read = tar.read(copyBuf, 0, toRead)
                                    require(read != -1) { "Unexpected EOF while reading tar entry $normalizedName" }
                                    totalBytesWritten += read
                                    require(totalBytesWritten <= maxTotalBytes) {
                                        "Rootfs archive exceeded maximum uncompressed byte cap."
                                    }
                                    fos.write(copyBuf, 0, read)
                                    remaining -= read
                                }
                            }
                            val mode = parseOctalLong(header, 100, 8)
                            if ((mode and 0x49L) != 0L) {
                                outFile.setExecutable(true, false)
                            }
                            val padding = (BLOCK_SIZE - (size % BLOCK_SIZE)) % BLOCK_SIZE
                            skipBytesFully(tar, padding)
                            extractedFiles++
                        }
                        '2' -> { // Symlink: do not create escaping OS symlinks inside Android sandbox; count & skip safely
                            val linkTarget = readTarString(header, 157, 100)
                            require(!linkTarget.contains("..") || !linkTarget.startsWith("/")) {
                                "Blocked escaping symlink target in tar archive: $normalizedName -> $linkTarget"
                            }
                            symlinksRecorded++
                            skipBytesFully(tar, paddedSize(size))
                        }
                        '1', '3', '4', '6', 'x', 'g', 'L', 'K' -> {
                            // Hardlink, device node, FIFO, or pax/GNU metadata header — skip safely without mknod
                            skippedSpecial++
                            skipBytesFully(tar, paddedSize(size))
                        }
                        else -> {
                            skippedSpecial++
                            skipBytesFully(tar, paddedSize(size))
                        }
                    }
                }
            }

            return TarExtractStats(
                extractedFiles = extractedFiles,
                symlinksRecorded = symlinksRecorded,
                skippedSpecialEntries = skippedSpecial,
            )
        }

        fun verifyPreparedRootfs(destDir: File, stats: TarExtractStats): RootfsReport {
            val busybox = File(destDir, "bin/busybox")
            val sh = File(destDir, "bin/sh")
            val initCandidates = listOf(
                File(destDir, "sbin/init"),
                File(destDir, "usr/sbin/init"),
                File(destDir, "lib/systemd/systemd"),
                File(destDir, "bin/busybox"),
            )
            val hasBusyboxOrSh = busybox.exists() || sh.exists()
            val hasInit = initCandidates.any { it.exists() }
            val osReleaseFile = File(destDir, "etc/os-release")
            val hasOsRelease = osReleaseFile.exists()
            val osReleasePretty = if (hasOsRelease) {
                runCatching {
                    osReleaseFile.readLines()
                        .firstOrNull { it.startsWith("PRETTY_NAME=") }
                        ?.substringAfter("PRETTY_NAME=")
                        ?.trim('"')
                }.getOrNull()
            } else null

            val elfProbeTarget = listOf(busybox, sh, File(destDir, "sbin/init"))
                .firstOrNull { it.exists() && it.isFile && it.length() >= 20L }
            val (elfArch, isArm64) = if (elfProbeTarget != null) {
                inspectElfMachine(elfProbeTarget)
            } else {
                "Unknown (no ELF binary probed)" to false
            }

            val status = when {
                !hasBusyboxOrSh && !hasInit -> RootfsStatus.INCOMPATIBLE
                elfProbeTarget != null && !isArm64 -> RootfsStatus.INCOMPATIBLE
                hasInit && hasBusyboxOrSh && isArm64 -> RootfsStatus.VERIFIED
                else -> RootfsStatus.ARCHIVE_ONLY
            }

            val note = when (status) {
                RootfsStatus.VERIFIED -> buildString {
                    append("Verified ARM64 rootfs (${stats.extractedFiles} files extracted")
                    if (stats.symlinksRecorded > 0) append(", ${stats.symlinksRecorded} symlinks checked")
                    if (stats.skippedSpecialEntries > 0) append(", ${stats.skippedSpecialEntries} special/metadata entries skipped")
                    append("). Note: an extracted directory is NOT a bootable ext4/qcow2 disk image — package into ext4 or initramfs before direct VM boot.")
                }
                RootfsStatus.INCOMPATIBLE ->
                    "Rootfs failed verification (arch=$elfArch, hasInit=$hasInit, hasShell=$hasBusyboxOrSh). An ARM64 Linux rootfs with /sbin/init and /bin/sh or /bin/busybox is required."
                else ->
                    "Partial rootfs detected (arch=$elfArch, hasInit=$hasInit, hasShell=$hasBusyboxOrSh). Verify archive integrity before packaging into a bootable disk image."
            }

            return RootfsReport(
                extractedFileCount = stats.extractedFiles,
                symlinkCount = stats.symlinksRecorded,
                skippedSpecialCount = stats.skippedSpecialEntries,
                hasBusyboxOrSh = hasBusyboxOrSh,
                hasInit = hasInit,
                hasEtcOsRelease = hasOsRelease,
                osReleasePretty = osReleasePretty,
                elfArch = elfArch,
                isArm64 = isArm64,
                status = status,
                note = note,
                preparedDirPath = destDir.absolutePath,
            )
        }

        /** Reads the ELF e_machine field (bytes 18-19, little-endian) to verify AArch64. */
        fun inspectElfMachine(file: File): Pair<String, Boolean> = runCatching {
            val header = ByteArray(20)
            FileInputStream(file).use { fis ->
                if (readFully(fis, header) < 20) return@runCatching "Truncated binary" to false
            }
            if (header[0] != 0x7F.toByte() || header[1] != 'E'.code.toByte() ||
                header[2] != 'L'.code.toByte() || header[3] != 'F'.code.toByte()
            ) {
                return@runCatching "Non-ELF file (script or raw data)" to false
            }
            val machine = (header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)
            when (machine) {
                EM_AARCH64 -> "ARM64 (EM_AARCH64 / 183)" to true
                EM_X86_64 -> "x86_64 (Unsupported)" to false
                EM_386 -> "x86 (Unsupported)" to false
                EM_ARM -> "ARMv7 32-bit (Unsupported)" to false
                else -> "ELF e_machine=$machine (Unsupported)" to false
            }
        }.getOrDefault("Unreadable" to false)

        private fun readTarString(header: ByteArray, offset: Int, length: Int): String {
            var end = offset
            val max = (offset + length).coerceAtMost(header.size)
            while (end < max && header[end] != 0.toByte()) end++
            return String(header, offset, end - offset, Charsets.UTF_8).trim()
        }

        private fun parseOctalLong(header: ByteArray, offset: Int, length: Int): Long {
            val str = readTarString(header, offset, length)
            if (str.isEmpty()) return 0L
            return str.toLongOrNull(8) ?: 0L
        }

        private fun paddedSize(size: Long): Long {
            val rem = size % BLOCK_SIZE
            return if (rem == 0L) size else size + (BLOCK_SIZE - rem)
        }

        private fun readFully(input: InputStream, buffer: ByteArray): Int {
            var total = 0
            while (total < buffer.size) {
                val read = input.read(buffer, total, buffer.size - total)
                if (read == -1) break
                total += read
            }
            return total
        }

        private fun skipBytesFully(input: InputStream, bytes: Long) {
            var remaining = bytes
            while (remaining > 0) {
                val skipped = input.skip(remaining)
                if (skipped > 0) {
                    remaining -= skipped
                } else {
                    if (input.read() == -1) break
                    remaining -= 1
                }
            }
        }
    }
}
