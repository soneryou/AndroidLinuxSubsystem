// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.security

import org.androidlinux.subsystem.core.model.IsoMetadata
import org.androidlinux.subsystem.core.model.ResourceLimits
import org.androidlinux.subsystem.core.model.VmConfig
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.coroutines.cancellation.CancellationException

/**
 * Security utilities enforcing image verification, official HTTPS mirror validation,
 * safe archive extraction (path-traversal resistant), ISO9660 inspection, and VM config bounds.
 */
object SecurityUtils {

    private val SHA256_REGEX = Regex("^[a-fA-F0-9]{64}$")
    private val VM_NAME_REGEX = Regex("^[A-Za-z0-9._ -]{2,48}$")

    val OFFICIAL_MIRROR_HOSTS = setOf(
        "dl-cdn.alpinelinux.org",
        "cdimage.ubuntu.com",
        "cloud-images.ubuntu.com",
        "cdimage.debian.org",
        "download.fedoraproject.org",
        "os.archlinuxarm.org",
    )

    fun isValidSha256Hex(value: String): Boolean = SHA256_REGEX.matches(value.trim())

    fun computeSha256(
        inputStream: InputStream,
        totalBytesHint: Long = 0L,
        isCancelled: () -> Boolean = { false },
        onProgress: (bytesRead: Long, totalHint: Long) -> Unit = { _, _ -> },
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var totalRead = 0L
        while (true) {
            if (isCancelled()) throw CancellationException("Checksum verification cancelled")
            val read = inputStream.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
            totalRead += read
            onProgress(totalRead, totalBytesHint)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun computeFileSha256(
        file: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (bytesRead: Long, totalHint: Long) -> Unit = { _, _ -> },
    ): String {
        BufferedInputStream(FileInputStream(file)).use { stream ->
            return computeSha256(stream, file.length(), isCancelled, onProgress)
        }
    }

    /** Constant-time digest comparison to avoid timing side channels. */
    fun digestsEqual(expectedHex: String, actualHex: String): Boolean {
        val a = expectedHex.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        val b = actualHex.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(a, b)
    }

    /** Extracts a matching 64-hex SHA-256 hash from an upstream `.sha256` manifest file. */
    fun parseSha256Manifest(manifestText: String, targetFileName: String? = null): String? {
        val lines = manifestText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()

        if (targetFileName != null) {
            lines.firstOrNull { it.contains(targetFileName, ignoreCase = true) }?.let { matched ->
                SHA256_REGEX.find(matched.split(Regex("\\s+")).firstOrNull().orEmpty())?.let {
                    return it.value.lowercase(Locale.ROOT)
                }
                Regex("([a-fA-F0-9]{64})").find(matched)?.let {
                    return it.groupValues[1].lowercase(Locale.ROOT)
                }
            }
        }
        return lines.firstNotNullOfOrNull { line ->
            Regex("\\b([a-fA-F0-9]{64})\\b").find(line)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
        }
    }

    /**
     * Enforces HTTPS and blocks loopback, private, and link-local addresses.
     * Optionally restricts hosts to the official distribution mirror allowlist.
     */
    fun validateDownloadUrl(rawUrl: String, requireOfficialMirror: Boolean = true): Result<URI> {
        return runCatching {
            val uri = URI(rawUrl.trim())
            require(uri.scheme.equals("https", ignoreCase = true)) {
                "Only HTTPS image URLs are allowed."
            }
            val host = uri.host?.lowercase(Locale.ROOT)
                ?: error("Download URL is missing a valid host.")
            require(host != "localhost" && !host.endsWith(".local")) {
                "Loopback and local hosts are blocked."
            }
            if (requireOfficialMirror) {
                require(host in OFFICIAL_MIRROR_HOSTS) {
                    "Host '$host' is not in the official distribution mirror allowlist."
                }
            }
            val resolved = runCatching { InetAddress.getAllByName(host) }.getOrNull()
            resolved?.forEach { addr ->
                require(!addr.isLoopbackAddress && !addr.isSiteLocalAddress && !addr.isLinkLocalAddress && !addr.isAnyLocalAddress) {
                    "Private or loopback destination address is not permitted."
                }
            }
            uri
        }
    }

    /** Resolves child path safely inside baseDir, blocking path traversal. */
    fun resolveConfinedFile(baseDir: File, relativeName: String): File {
        require(!relativeName.contains('\u0000')) { "Invalid null byte in file name." }
        val baseCanonical = baseDir.canonicalFile
        val target = File(baseCanonical, relativeName).canonicalFile
        val prefix = if (baseCanonical.path.endsWith(File.separator)) {
            baseCanonical.path
        } else {
            baseCanonical.path + File.separator
        }
        require(target.path.startsWith(prefix)) {
            "Path escapes confined directory: $relativeName"
        }
        return target
    }

    /**
     * Safely extracts ZIP archives strictly within destDir with decompression limits.
     */
    fun extractZipSafely(
        zipInput: InputStream,
        destDir: File,
        maxTotalBytes: Long = 2L * 1024L * 1024L * 1024L,
        maxEntryCount: Int = 50_000,
    ): Int {
        if (!destDir.exists()) destDir.mkdirs()
        var extractedFiles = 0
        var totalBytesWritten = 0L
        val buffer = ByteArray(16 * 1024)

        ZipInputStream(BufferedInputStream(zipInput)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                extractedFiles++
                require(extractedFiles <= maxEntryCount) {
                    "Archive exceeded maximum entry limit ($maxEntryCount)."
                }
                val entryName = entry.name
                require(!entryName.startsWith("/") && !entryName.startsWith("\\") && !entryName.contains("..")) {
                    "Blocked unsafe archive entry path: $entryName"
                }
                val outFile = resolveConfinedFile(destDir, entryName)
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read == -1) break
                            totalBytesWritten += read
                            require(totalBytesWritten <= maxTotalBytes) {
                                "Archive exceeded maximum uncompressed size limit."
                            }
                            fos.write(buffer, 0, read)
                        }
                    }
                }
                zis.closeEntry()
            }
        }
        return extractedFiles
    }

    fun validateVmName(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.length < 2) return "VM name must be at least 2 characters."
        if (trimmed.length > 48) return "VM name must be 48 characters or fewer."
        if (!VM_NAME_REGEX.matches(trimmed)) return "Use only letters, numbers, spaces, '-', '_', or '.'."
        return null
    }

    fun validateVmResources(
        ramMb: Int,
        cpuCores: Int,
        diskSizeGb: Int,
        deviceTotalRamMb: Long,
        deviceCpuCores: Int,
        deviceAvailableStorageMb: Long,
        limits: ResourceLimits = ResourceLimits(),
    ): List<String> {
        val issues = mutableListOf<String>()
        if (ramMb < limits.minRamMb || ramMb > limits.maxRamMb) {
            issues += "RAM must be between ${limits.minRamMb} MB and ${limits.maxRamMb} MB."
        }
        if (deviceTotalRamMb > 0 && ramMb > (deviceTotalRamMb * 0.75).toLong()) {
            issues += "Requested RAM (${ramMb} MB) exceeds 75% of device memory (${deviceTotalRamMb} MB)."
        }
        if (cpuCores < 1 || cpuCores > deviceCpuCores.coerceAtLeast(1)) {
            issues += "vCPU count must be between 1 and $deviceCpuCores on this device."
        }
        val neededMb = diskSizeGb * 1024L
        if (diskSizeGb < 1 || diskSizeGb > 64) {
            issues += "Virtual disk size must be between 1 GB and 64 GB."
        }
        if (deviceAvailableStorageMb in 1 until neededMb) {
            issues += "Available storage (${deviceAvailableStorageMb} MB) is smaller than requested virtual disk ($diskSizeGb GB). Sparse creation reserves metadata first; keep headroom."
        }
        return issues
    }

    /** Builds a sanitized, allowlisted crosvm CLI preview for diagnostics only (never shell-evaluated). */
    fun buildCrosvmArgvPreview(config: VmConfig): List<String> {
        val argv = mutableListOf(
            "/apex/com.android.virt/bin/crosvm",
            "run",
            "--mem", config.ramMb.toString(),
            "--cpus", config.cpuCores.toString(),
            "--disable-sandbox=false",
        )
        if (config.protectedVmRequested) {
            argv += "--protected-vm"
        }
        if (!config.kernelPath.isNullOrBlank()) {
            argv += listOf("--kernel", config.kernelPath)
        } else {
            argv += listOf("--kernel", "<arm64-kernel-image-required>")
        }
        if (!config.initrdPath.isNullOrBlank()) {
            argv += listOf("--initrd", config.initrdPath)
        }
        if (config.diskPath.isNotBlank()) {
            argv += listOf("--rwdisk", config.diskPath)
        }
        argv += listOf("--cid", config.guestAgentVsockPort.coerceAtLeast(3).toString())
        argv += listOf("--params", "console=hvc0 root=/dev/vda rw")
        return argv
    }

    /**
     * Parses ISO9660 Primary Volume Descriptor (sector 16 = offset 32768) and checks
     * sector 17 for an El Torito boot record volume descriptor.
     */
    fun inspectIso9660(streamProvider: () -> InputStream?, fileNameHint: String = ""): IsoMetadata {
        val stream = streamProvider() ?: return IsoMetadata(
            isIso9660 = false,
            volumeId = "",
            systemId = "",
            publisherId = "",
            volumeSizeBytes = 0L,
            hasElToritoBootRecord = false,
            detectedArchHint = detectArchHint(fileNameHint, ""),
            notes = "Unable to open stream for ISO9660 inspection.",
        )

        return stream.use { input ->
            val pvdOffset = 16L * 2048L
            var skipped = 0L
            while (skipped < pvdOffset) {
                val s = input.skip(pvdOffset - skipped)
                if (s <= 0) {
                    if (input.read() == -1) {
                        return@use IsoMetadata(
                            isIso9660 = false,
                            volumeId = "",
                            systemId = "",
                            publisherId = "",
                            volumeSizeBytes = 0L,
                            hasElToritoBootRecord = false,
                            detectedArchHint = detectArchHint(fileNameHint, ""),
                            notes = "File is smaller than ISO9660 Primary Volume Descriptor offset (32 KB).",
                        )
                    }
                    skipped += 1
                } else {
                    skipped += s
                }
            }

            val pvd = ByteArray(2048)
            val pvdRead = readFully(input, pvd)
            if (pvdRead < 2048) {
                return@use IsoMetadata(
                    isIso9660 = false,
                    volumeId = "",
                    systemId = "",
                    publisherId = "",
                    volumeSizeBytes = 0L,
                    hasElToritoBootRecord = false,
                    detectedArchHint = detectArchHint(fileNameHint, ""),
                    notes = "Truncated Primary Volume Descriptor.",
                )
            }

            val magic = String(pvd, 1, 5, Charsets.US_ASCII)
            val typeCode = pvd[0].toInt() and 0xFF
            if (magic != "CD001" || typeCode != 1) {
                return@use IsoMetadata(
                    isIso9660 = false,
                    volumeId = "",
                    systemId = "",
                    publisherId = "",
                    volumeSizeBytes = 0L,
                    hasElToritoBootRecord = false,
                    detectedArchHint = detectArchHint(fileNameHint, ""),
                    notes = "Missing ISO9660 CD001 primary volume descriptor signature.",
                )
            }

            val systemId = String(pvd, 8, 32, Charsets.US_ASCII).trim { it <= ' ' || it == '\u0000' }
            val volumeId = String(pvd, 40, 32, Charsets.US_ASCII).trim { it <= ' ' || it == '\u0000' }
            val publisherId = String(pvd, 318, 128, Charsets.US_ASCII).trim { it <= ' ' || it == '\u0000' }
            val volumeSpaceBlocks = readUInt32LE(pvd, 80)
            val blockSize = readUInt16LE(pvd, 128).coerceAtLeast(2048)
            val volumeSizeBytes = volumeSpaceBlocks * blockSize.toLong()

            val sector17 = ByteArray(2048)
            val s17Read = readFully(input, sector17)
            val hasElTorito = if (s17Read >= 40) {
                val bootType = sector17[0].toInt() and 0xFF
                val bootMagic = String(sector17, 1, 5, Charsets.US_ASCII)
                val bootSpec = String(sector17, 7, 23, Charsets.US_ASCII).trim()
                bootType == 0 && bootMagic == "CD001" && bootSpec.contains("EL TORITO", ignoreCase = true)
            } else {
                false
            }

            val archHint = detectArchHint(fileNameHint, volumeId)
            val notes = buildString {
                append("Valid ISO9660 PVD detected. ")
                if (hasElTorito) append("El Torito boot record present. ")
                else append("No El Torito descriptor in sector 17 (may require extracted kernel/initrd for crosvm). ")
                if (archHint.contains("x86", ignoreCase = true)) {
                    append("Warning: x86/x86_64 ISO is NOT natively supported by ARM64 AVF/pKVM.")
                } else {
                    append("Note: Direct ISO boot depends on VMM configuration; kernel/initrd extraction may be needed.")
                }
            }

            IsoMetadata(
                isIso9660 = true,
                volumeId = volumeId,
                systemId = systemId,
                publisherId = publisherId,
                volumeSizeBytes = volumeSizeBytes,
                hasElToritoBootRecord = hasElTorito,
                detectedArchHint = archHint,
                notes = notes,
            )
        }
    }

    private fun detectArchHint(fileName: String, volumeId: String): String {
        val combined = "$fileName $volumeId".lowercase(Locale.ROOT)
        return when {
            combined.contains("arm64") || combined.contains("aarch64") -> "ARM64 (AArch64)"
            combined.contains("amd64") || combined.contains("x86_64") || combined.contains("x64") -> "x86_64 (Unsupported)"
            combined.contains("i386") || combined.contains("i686") || combined.contains("x86") -> "x86 (Unsupported)"
            combined.contains("riscv") -> "RISC-V (Unsupported)"
            else -> "Unknown — verify ARM64"
        }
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

    private fun readUInt32LE(data: ByteArray, offset: Int): Long {
        return (data[offset].toLong() and 0xFF) or
            ((data[offset + 1].toLong() and 0xFF) shl 8) or
            ((data[offset + 2].toLong() and 0xFF) shl 16) or
            ((data[offset + 3].toLong() and 0xFF) shl 24)
    }

    private fun readUInt16LE(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8)
    }
}
