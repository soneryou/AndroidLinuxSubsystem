// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.artifacts

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.androidlinux.subsystem.core.model.KernelMetadata
import org.androidlinux.subsystem.core.model.KernelStatus
import org.androidlinux.subsystem.core.security.SecurityUtils
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Manages user-provided ARM64 Linux kernel images strictly confined inside app storage.
 *
 * Validates the real ARM64 Linux boot Image header (magic `ARM\x64` = `0x644d5241` at offset `0x38`)
 * for both raw `Image` and gzip-compressed `Image.gz` payloads.
 * Never fabricates download URLs or checksums.
 */
class KernelArtifactManager(private val context: Context) {

    val kernelsRoot: File
        get() = File(context.filesDir, "kernels").apply { if (!exists()) mkdirs() }

    /**
     * Copies a kernel image selected via Android Storage Access Framework into app-confined storage,
     * validates its ARM64 Linux Image header, and computes its SHA-256 digest.
     */
    fun importFromSaf(uri: Uri): Result<Pair<File, KernelMetadata>> = runCatching {
        val rawName = queryDisplayName(uri)
        val safeName = sanitizeKernelFileName(rawName)
        val destFile = SecurityUtils.resolveConfinedFile(kernelsRoot, safeName)
        val tmpFile = SecurityUtils.resolveConfinedFile(kernelsRoot, "$safeName.importing")

        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected kernel document stream.")
            input.use { src ->
                FileOutputStream(tmpFile).use { dst ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = src.read(buffer)
                        if (read == -1) break
                        total += read
                        require(total <= MAX_KERNEL_BYTES) {
                            "Kernel file exceeds maximum supported size (256 MB)."
                        }
                        dst.write(buffer, 0, read)
                    }
                    dst.flush()
                }
            }

            if (destFile.exists()) destFile.delete()
            check(tmpFile.renameTo(destFile)) { "Failed to finalize imported kernel file." }
        } finally {
            if (tmpFile.exists()) tmpFile.delete()
        }

        val metadata = inspectKernelFile(destFile)
        destFile to metadata
    }

    /** Inspects an existing kernel file on disk and returns honest verification metadata. */
    fun inspectKernelFile(file: File): KernelMetadata {
        if (!file.exists() || !file.isFile || file.length() == 0L) {
            return KernelMetadata(
                isArm64LinuxImage = false,
                isGzipCompressed = false,
                fileSizeBytes = 0L,
                sha256 = null,
                magicHex = "N/A",
                textOffset = 0L,
                imageSizeField = 0L,
                flags = 0L,
                status = KernelStatus.NOT_INSTALLED,
                note = "Kernel file does not exist or is empty.",
            )
        }

        val headerMeta = BufferedInputStream(FileInputStream(file)).use { stream ->
            inspectKernelStream(stream, file.length())
        }
        val sha256 = runCatching { SecurityUtils.computeFileSha256(file) }.getOrNull()
        return headerMeta.copy(sha256 = sha256)
    }

    private fun queryDisplayName(uri: Uri): String {
        var name = "Image"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        }
        return name
    }

    companion object {
        const val ARM64_IMAGE_MAGIC = 0x644d5241L // "ARM\x64" little-endian at offset 0x38
        private const val HEADER_SIZE = 64
        private const val MAX_KERNEL_BYTES = 256L * 1024L * 1024L

        fun sanitizeKernelFileName(raw: String): String {
            val cleaned = raw.substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('_')
            return cleaned.ifBlank { "Image-arm64" }.take(80)
        }

        /**
         * Pure-JVM validator for ARM64 Linux kernel `Image` and `Image.gz` streams.
         */
        fun inspectKernelStream(input: InputStream, fileSizeBytes: Long): KernelMetadata {
            val buffered = if (input.markSupported()) input else BufferedInputStream(input, 128)
            buffered.mark(HEADER_SIZE + 8)
            val prefix = ByteArray(2)
            val prefixRead = readFully(buffered, prefix)
            if (prefixRead < 2) {
                return KernelMetadata(
                    isArm64LinuxImage = false,
                    isGzipCompressed = false,
                    fileSizeBytes = fileSizeBytes,
                    sha256 = null,
                    magicHex = "0x0",
                    textOffset = 0L,
                    imageSizeField = 0L,
                    flags = 0L,
                    status = KernelStatus.INCOMPATIBLE,
                    note = "File is too small to be a valid ARM64 Linux kernel image.",
                )
            }
            buffered.reset()

            val isGzip = (prefix[0].toInt() and 0xFF) == 0x1F && (prefix[1].toInt() and 0xFF) == 0x8B
            val header = ByteArray(HEADER_SIZE)
            val headerRead = if (isGzip) {
                runCatching {
                    GZIPInputStream(buffered).use { gz -> readFully(gz, header) }
                }.getOrDefault(0)
            } else {
                readFully(buffered, header)
            }

            if (headerRead < HEADER_SIZE) {
                return KernelMetadata(
                    isArm64LinuxImage = false,
                    isGzipCompressed = isGzip,
                    fileSizeBytes = fileSizeBytes,
                    sha256 = null,
                    magicHex = "truncated",
                    textOffset = 0L,
                    imageSizeField = 0L,
                    flags = 0L,
                    status = KernelStatus.INCOMPATIBLE,
                    note = if (isGzip) {
                        "Gzip archive is truncated or corrupt; expected an uncompressed ARM64 Image >= 64 bytes."
                    } else {
                        "File is shorter than the 64-byte ARM64 Linux Image header."
                    },
                )
            }

            // Detect ELF binary accidentally passed instead of raw ARM64 boot Image
            if (header[0] == 0x7F.toByte() && header[1] == 'E'.code.toByte() &&
                header[2] == 'L'.code.toByte() && header[3] == 'F'.code.toByte()
            ) {
                val eMachine = readUInt16LE(header, 18)
                return KernelMetadata(
                    isArm64LinuxImage = false,
                    isGzipCompressed = isGzip,
                    fileSizeBytes = fileSizeBytes,
                    sha256 = null,
                    magicHex = "ELF (e_machine=$eMachine)",
                    textOffset = 0L,
                    imageSizeField = 0L,
                    flags = 0L,
                    status = KernelStatus.INCOMPATIBLE,
                    note = "ELF vmlinux/executable detected. Direct crosvm/QEMU ARM64 boot expects an uncompressed ARM64 Linux `Image` (or `Image.gz`), not an ELF binary.",
                )
            }

            // Detect x86 bzImage header ("HdrS" at 0x202 not readable here, check MZ/x86 PE fallback hint)
            val magic = readUInt32LE(header, 0x38)
            val magicHex = "0x%08x".format(magic)
            val textOffset = readUInt64LE(header, 0x08)
            val imageSize = readUInt64LE(header, 0x10)
            val flags = readUInt64LE(header, 0x18)

            val isValidArm64 = magic == ARM64_IMAGE_MAGIC
            val note = when {
                isValidArm64 && !isGzip ->
                    "Valid uncompressed ARM64 Linux kernel Image header (ARM\\x64 magic verified)."
                isValidArm64 && isGzip ->
                    "Valid gzip-compressed ARM64 Linux Image.gz. Note: AVF/crosvm may require gunzipping to raw `Image` before direct boot."
                else ->
                    "Missing ARM64 Linux Image magic 0x644d5241 at offset 0x38 (found $magicHex). File is not a bootable ARM64 Linux kernel Image."
            }

            return KernelMetadata(
                isArm64LinuxImage = isValidArm64,
                isGzipCompressed = isGzip,
                fileSizeBytes = fileSizeBytes,
                sha256 = null,
                magicHex = magicHex,
                textOffset = textOffset,
                imageSizeField = imageSize,
                flags = flags,
                status = if (isValidArm64) KernelStatus.VERIFIED else KernelStatus.INCOMPATIBLE,
                note = note,
            )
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

        private fun readUInt16LE(data: ByteArray, offset: Int): Int =
            (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

        private fun readUInt32LE(data: ByteArray, offset: Int): Long =
            (data[offset].toLong() and 0xFF) or
                ((data[offset + 1].toLong() and 0xFF) shl 8) or
                ((data[offset + 2].toLong() and 0xFF) shl 16) or
                ((data[offset + 3].toLong() and 0xFF) shl 24)

        private fun readUInt64LE(data: ByteArray, offset: Int): Long =
            readUInt32LE(data, offset) or (readUInt32LE(data, offset + 4) shl 32)
    }
}
