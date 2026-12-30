// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.storage

import android.content.Context
import android.net.Uri
import android.os.StatFs
import org.androidlinux.subsystem.core.model.DiskFormat
import org.androidlinux.subsystem.core.security.SecurityUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile

data class StorageSummary(
    val vmsDirBytes: Long,
    val distrosDirBytes: Long,
    val isosDirBytes: Long,
    val deviceAvailableBytes: Long,
    val deviceTotalBytes: Long,
)

/**
 * Manages application-scoped virtual disk images, rootfs directories, and SAF export/import.
 * Never exposes Android host filesystems to guest VMs by default.
 */
class VirtualDiskManager(private val context: Context) {

    val vmsRoot: File
        get() = File(context.filesDir, "vms").apply { if (!exists()) mkdirs() }

    val distrosRoot: File
        get() = File(context.filesDir, "distros").apply { if (!exists()) mkdirs() }

    val isosRoot: File
        get() = File(context.filesDir, "isos").apply { if (!exists()) mkdirs() }

    fun createVirtualDisk(
        vmId: String,
        sizeGb: Int,
        format: DiskFormat = DiskFormat.RAW_SPARSE,
    ): Result<File> = runCatching {
        require(sizeGb in 1..64) { "Disk size must be between 1 GB and 64 GB." }
        val safeVmId = vmId.replace(Regex("[^A-Za-z0-9_-]"), "")
        require(safeVmId.isNotBlank()) { "Invalid VM identifier." }

        val vmDir = SecurityUtils.resolveConfinedFile(vmsRoot, safeVmId)
        if (!vmDir.exists()) vmDir.mkdirs()

        val diskFile = SecurityUtils.resolveConfinedFile(vmDir, "disk.${format.extension}")
        val targetBytes = sizeGb.toLong() * 1024L * 1024L * 1024L

        val statFs = StatFs(context.filesDir.absolutePath)
        val freeBytes = statFs.availableBytes
        // Allow sparse allocation as long as at least 64 MB of real space is available for metadata/overhead
        require(freeBytes >= 64L * 1024L * 1024L) {
            "Insufficient free storage (${freeBytes / (1024 * 1024)} MB free). Need at least 64 MB headroom."
        }

        RandomAccessFile(diskFile, "rw").use { raf ->
            raf.setLength(targetBytes)
        }
        diskFile
    }

    fun resizeVirtualDisk(diskPath: String, newSizeGb: Int): Result<Long> = runCatching {
        require(newSizeGb in 1..64) { "Disk size must be between 1 GB and 64 GB." }
        val file = verifyConfinedVmFile(diskPath)
        require(file.exists()) { "Virtual disk image not found." }
        val newBytes = newSizeGb.toLong() * 1024L * 1024L * 1024L
        require(newBytes >= file.length()) {
            "Shrinking raw disk images in-place is disabled to protect guest filesystems."
        }
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(newBytes)
        }
        newBytes
    }

    fun deleteVmStorage(vmId: String): Boolean {
        return runCatching {
            val safeVmId = vmId.replace(Regex("[^A-Za-z0-9_-]"), "")
            val vmDir = SecurityUtils.resolveConfinedFile(vmsRoot, safeVmId)
            if (vmDir.exists()) vmDir.deleteRecursively() else true
        }.getOrDefault(false)
    }

    fun getStorageSummary(): StorageSummary {
        val statFs = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        return StorageSummary(
            vmsDirBytes = directorySize(vmsRoot),
            distrosDirBytes = directorySize(distrosRoot),
            isosDirBytes = directorySize(isosRoot),
            deviceAvailableBytes = statFs?.availableBytes ?: 0L,
            deviceTotalBytes = statFs?.totalBytes ?: 0L,
        )
    }

    fun exportFileToSaf(sourcePath: String, destinationUri: Uri): Result<Long> = runCatching {
        val source = verifyConfinedFile(sourcePath)
        require(source.exists()) { "Source file does not exist." }
        val output = context.contentResolver.openOutputStream(destinationUri)
            ?: error("Unable to open destination SAF stream.")
        var copied = 0L
        output.use { out ->
            FileInputStream(source).use { inp ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = inp.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                    copied += read
                }
            }
        }
        copied
    }

    fun exportJsonToSaf(jsonContent: String, destinationUri: Uri): Result<Unit> = runCatching {
        val output = context.contentResolver.openOutputStream(destinationUri)
            ?: error("Unable to open destination SAF stream.")
        output.use { it.write(jsonContent.toByteArray(Charsets.UTF_8)) }
    }

    fun copyUriToLocalIso(uri: Uri, targetFileName: String): Result<File> = runCatching {
        val cleanName = targetFileName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(96)
            .ifBlank { "imported_${System.currentTimeMillis()}.iso" }
        val dest = SecurityUtils.resolveConfinedFile(isosRoot, cleanName)
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Unable to open selected document.")
        input.use { inp ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = inp.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                }
            }
        }
        dest
    }

    private fun verifyConfinedVmFile(path: String): File {
        val candidate = File(path).canonicalFile
        val rootPath = vmsRoot.canonicalPath + File.separator
        require(candidate.path.startsWith(rootPath)) { "Disk path escapes managed VM storage." }
        return candidate
    }

    private fun verifyConfinedFile(path: String): File {
        val candidate = File(path).canonicalFile
        val filesPath = context.filesDir.canonicalPath + File.separator
        require(candidate.path.startsWith(filesPath)) { "File path escapes app-managed storage." }
        return candidate
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
