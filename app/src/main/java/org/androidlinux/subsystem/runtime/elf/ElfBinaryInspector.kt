// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.runtime.elf

import org.androidlinux.subsystem.runtime.model.CompatibilityTier
import org.androidlinux.subsystem.runtime.model.ElfInspectionReport
import org.androidlinux.subsystem.runtime.model.LibcType
import java.io.File
import java.io.RandomAccessFile

/**
 * Pure-JVM ARM64 ELF64 binary inspector.
 *
 * Reads the real ELF header and PT_INTERP program header to identify architecture,
 * dynamic linker path, and libc family (musl vs glibc vs Android Bionic).
 * Never pretends Android Bionic and GNU glibc are interchangeable.
 */
object ElfBinaryInspector {

    private const val ELF_CLASS_64 = 2
    private const val ELF_DATA_LE = 1
    private const val EM_AARCH64 = 183
    private const val EM_X86_64 = 62
    private const val EM_386 = 3
    private const val EM_ARM = 40
    private const val PT_INTERP = 3L
    private const val MAX_INTERP_LEN = 256

    fun inspectFile(file: File): ElfInspectionReport {
        if (!file.exists() || !file.isFile || file.length() < 64L) {
            return ElfInspectionReport(
                fileName = file.name,
                isValidElf = false,
                is64Bit = false,
                isLittleEndian = false,
                architecture = "Unknown",
                isArm64 = false,
                elfType = "Not an ELF binary",
                dynamicLinker = null,
                libcType = LibcType.UNKNOWN,
                compatibilityTier = CompatibilityTier.UNSUPPORTED,
                notes = "File missing, unreadable, or smaller than the 64-byte ELF64 header.",
            )
        }

        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val ehdr = ByteArray(64)
                raf.readFully(ehdr)
                val isElf = ehdr[0] == 0x7F.toByte() &&
                    ehdr[1] == 'E'.code.toByte() &&
                    ehdr[2] == 'L'.code.toByte() &&
                    ehdr[3] == 'F'.code.toByte()

                if (!isElf) {
                    return@use ElfInspectionReport(
                        fileName = file.name,
                        isValidElf = false,
                        is64Bit = false,
                        isLittleEndian = false,
                        architecture = "Non-ELF",
                        isArm64 = false,
                        elfType = "Script / Data",
                        dynamicLinker = null,
                        libcType = LibcType.UNKNOWN,
                        compatibilityTier = CompatibilityTier.UNSUPPORTED,
                        notes = "Missing ELF magic bytes (0x7F 45 4C 46). Scripts require a valid shebang interpreter inside the rootfs.",
                    )
                }

                val is64 = (ehdr[4].toInt() and 0xFF) == ELF_CLASS_64
                val isLe = (ehdr[5].toInt() and 0xFF) == ELF_DATA_LE
                val eType = readUInt16(ehdr, 16, isLe)
                val eMachine = readUInt16(ehdr, 18, isLe)

                val archName = when (eMachine) {
                    EM_AARCH64 -> "ARM64 (AArch64)"
                    EM_X86_64 -> "x86_64"
                    EM_386 -> "x86 (i386)"
                    EM_ARM -> "ARMv7 (32-bit)"
                    else -> "e_machine=$eMachine"
                }
                val isArm64 = is64 && isLe && eMachine == EM_AARCH64

                val typeName = when (eType) {
                    2 -> "ET_EXEC (Static/Fixed Executable)"
                    3 -> "ET_DYN (PIE / Shared Object)"
                    else -> "ELF type=$eType"
                }

                var interpreter: String? = null
                if (is64 && isLe) {
                    val ePhoff = readUInt64LE(ehdr, 32)
                    val ePhentsize = readUInt16(ehdr, 54, true)
                    val ePhnum = readUInt16(ehdr, 56, true).coerceAtMost(64)
                    if (ePhentsize >= 56 && ePhoff > 0L && ePhoff < file.length()) {
                        val phdr = ByteArray(56)
                        for (i in 0 until ePhnum) {
                            val offset = ePhoff + i.toLong() * ePhentsize.toLong()
                            if (offset + 56 > file.length()) break
                            raf.seek(offset)
                            raf.readFully(phdr)
                            val pType = readUInt32LE(phdr, 0)
                            if (pType == PT_INTERP) {
                                val pOffset = readUInt64LE(phdr, 8)
                                val pFileSz = readUInt64LE(phdr, 32).coerceIn(0L, MAX_INTERP_LEN.toLong()).toInt()
                                if (pOffset > 0L && pOffset + pFileSz <= file.length() && pFileSz > 0) {
                                    val interpBuf = ByteArray(pFileSz)
                                    raf.seek(pOffset)
                                    raf.readFully(interpBuf)
                                    interpreter = String(interpBuf, Charsets.UTF_8)
                                        .substringBefore('\u0000')
                                        .trim()
                                        .ifBlank { null }
                                }
                                break
                            }
                        }
                    }
                }

                val libcType = classifyLibc(interpreter, file.name)
                val tier = when {
                    !isArm64 -> CompatibilityTier.UNSUPPORTED
                    libcType == LibcType.BIONIC -> CompatibilityTier.NATIVE_COMPATIBLE
                    libcType == LibcType.MUSL || libcType == LibcType.GLIBC -> CompatibilityTier.PROOT_COMPATIBLE
                    interpreter == null -> CompatibilityTier.PROOT_COMPATIBLE
                    else -> CompatibilityTier.PARTIALLY_COMPATIBLE
                }

                val notes = buildString {
                    when {
                        !isArm64 -> append("Binary targets $archName; incompatible with ARM64 native userspace execution.")
                        libcType == LibcType.MUSL -> append("Uses musl dynamic loader ($interpreter). Requires Alpine/musl rootfs libraries — NOT interchangeable with Android Bionic.")
                        libcType == LibcType.GLIBC -> append("Uses GNU glibc loader ($interpreter). Requires Debian/Ubuntu/Arch/Fedora rootfs libraries — NOT interchangeable with Android Bionic.")
                        libcType == LibcType.BIONIC -> append("Uses Android Bionic linker ($interpreter). Runs natively on Android host.")
                        interpreter == null -> append("Static ELF binary (no PT_INTERP). Can execute directly on compatible ARM64 kernels or inside PRoot.")
                        else -> append("Custom ELF interpreter ($interpreter). Verify library availability inside the distribution rootfs.")
                    }
                }

                ElfInspectionReport(
                    fileName = file.name,
                    isValidElf = true,
                    is64Bit = is64,
                    isLittleEndian = isLe,
                    architecture = archName,
                    isArm64 = isArm64,
                    elfType = typeName,
                    dynamicLinker = interpreter,
                    libcType = libcType,
                    compatibilityTier = tier,
                    notes = notes,
                )
            }
        }.getOrElse { err ->
            ElfInspectionReport(
                fileName = file.name,
                isValidElf = false,
                is64Bit = false,
                isLittleEndian = false,
                architecture = "Unreadable",
                isArm64 = false,
                elfType = "Error",
                dynamicLinker = null,
                libcType = LibcType.UNKNOWN,
                compatibilityTier = CompatibilityTier.UNSUPPORTED,
                notes = "Failed to inspect ELF headers: ${err.message}",
            )
        }
    }

    fun classifyLibc(interpreter: String?, fileNameHint: String = ""): LibcType {
        val interp = interpreter.orEmpty().lowercase()
        return when {
            interp.contains("ld-musl") -> LibcType.MUSL
            interp.contains("ld-linux-aarch64") || interp.contains("ld-linux") -> LibcType.GLIBC
            interp.contains("/system/bin/linker") || interp.contains("bionic") -> LibcType.BIONIC
            fileNameHint.contains("musl", ignoreCase = true) -> LibcType.MUSL
            fileNameHint.contains("glibc", ignoreCase = true) -> LibcType.GLIBC
            else -> LibcType.UNKNOWN
        }
    }

    private fun readUInt16(data: ByteArray, offset: Int, le: Boolean): Int {
        return if (le) {
            (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
        } else {
            ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
        }
    }

    private fun readUInt32LE(data: ByteArray, offset: Int): Long =
        (data[offset].toLong() and 0xFF) or
            ((data[offset + 1].toLong() and 0xFF) shl 8) or
            ((data[offset + 2].toLong() and 0xFF) shl 16) or
            ((data[offset + 3].toLong() and 0xFF) shl 24)

    private fun readUInt64LE(data: ByteArray, offset: Int): Long =
        readUInt32LE(data, offset) or (readUInt32LE(data, offset + 4) shl 32)
}
