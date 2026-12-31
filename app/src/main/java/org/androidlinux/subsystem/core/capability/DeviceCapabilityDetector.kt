// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.capability

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.core.content.ContextCompat
import org.androidlinux.subsystem.core.model.AvfAvailabilityState
import org.androidlinux.subsystem.core.model.CapabilityCheckItem
import org.androidlinux.subsystem.core.model.CheckStatus
import org.androidlinux.subsystem.core.model.CompatibilityLevel
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import java.io.File

/**
 * Capability-driven runtime probe for AVF, pKVM, crosvm, QEMU TCG compatibility binary,
 * graphics, audio, memory, storage, battery, and thermal readiness.
 *
 * Never relies solely on device model names, never bypasses platform permissions,
 * and never fabricates support.
 */
class DeviceCapabilityDetector(private val context: Context) {

    fun inspect(): DeviceCapabilities {
        val pm = context.packageManager
        val apiLevel = Build.VERSION.SDK_INT
        val abis = Build.SUPPORTED_ABIS.toList()
        val isArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val cpuFeatures = readCpuFeatures()

        val activityManager = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val totalRamMb = (memInfo.totalMem / BYTES_PER_MB).coerceAtLeast(0L)
        val availableRamMb = (memInfo.availMem / BYTES_PER_MB).coerceAtLeast(0L)

        val statFs = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val totalStorageMb = statFs?.let { (it.totalBytes / BYTES_PER_MB).coerceAtLeast(0L) } ?: 0L
        val availableStorageMb = statFs?.let { (it.availableBytes / BYTES_PER_MB).coerceAtLeast(0L) } ?: 0L

        val hasAvfFeature = pm.hasSystemFeature(FEATURE_SOFTWARE_VIRTUALIZATION_FRAMEWORK)
        val hasManageVmPerm = ContextCompat.checkSelfPermission(
            context,
            PERM_MANAGE_VIRTUAL_MACHINE,
        ) == PackageManager.PERMISSION_GRANTED
        val hasUseCustomVmPerm = ContextCompat.checkSelfPermission(
            context,
            PERM_USE_CUSTOM_VIRTUAL_MACHINE,
        ) == PackageManager.PERMISSION_GRANTED
        val avfProbe = probeAvfManager()
        val virtualizationServiceAvailable = probeVirtualizationService()

        val avfState = classifyAvfState(
            avfProbe = avfProbe,
            hasManageVmPerm = hasManageVmPerm,
        )

        val kvmFile = File("/dev/kvm")
        val devKvmExists = runCatching { kvmFile.exists() }.getOrDefault(false)
        val devKvmAccessible = runCatching {
            kvmFile.exists() && kvmFile.canRead() && kvmFile.canWrite()
        }.getOrDefault(false)

        val crosvmCandidates = listOf(
            "/apex/com.android.virt/bin/crosvm",
            "/system/bin/crosvm",
            "/vendor/bin/crosvm",
        )
        val crosvmFile = crosvmCandidates.map(::File).firstOrNull {
            runCatching { it.exists() }.getOrDefault(false)
        }
        val crosvmExecutable = crosvmFile?.let {
            runCatching { it.canExecute() }.getOrDefault(false)
        } ?: false
        val virtmgrExists = runCatching {
            File("/apex/com.android.virt/bin/virtmgr").exists()
        }.getOrDefault(false)

        val qemuCandidates = buildList {
            context.applicationInfo?.nativeLibraryDir?.let {
                add(File(it, "libqemu-system-aarch64.so"))
            }
            add(File(context.filesDir, "bin/qemu-system-aarch64"))
            add(File("/system/bin/qemu-system-aarch64"))
            add(File("/vendor/bin/qemu-system-aarch64"))
        }
        val qemuFile = qemuCandidates.firstOrNull {
            runCatching { it.exists() && it.isFile }.getOrDefault(false)
        }
        val qemuExecutable = qemuFile?.let {
            runCatching { it.canExecute() }.getOrDefault(false)
        } ?: false

        val hypervisorVersion = readSystemProperty("ro.boot.hypervisor.version")
        val protectedVmProp = readSystemProperty("ro.boot.hypervisor.protected_vm.supported")
        val nonProtectedVmProp = readSystemProperty("ro.boot.hypervisor.vm.supported")

        val glEsVersion = activityManager?.deviceConfigurationInfo?.glEsVersion ?: "unknown"
        val hasVulkan = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        val vulkanVersion = if (hasVulkan) {
            pm.systemAvailableFeatures
                .firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
                ?.version
                ?.let { decodeVulkanVersion(it) }
        } else {
            null
        }
        val virglLoaded = probeNativeLibrary("virglrenderer")
        val audioSupported = probeAudioTrack()
        val (netConnected, netTransport) = probeNetwork()
        val (thermalLabel, thermalSeverity) = probeThermal()
        val (batteryPct, batteryTempC, isCharging) = probeBattery()

        val checks = buildChecks(
            apiLevel = apiLevel,
            isArm64 = isArm64,
            abis = abis,
            cpuCores = cpuCores,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            availableStorageMb = availableStorageMb,
            hasAvfFeature = hasAvfFeature,
            avfProbe = avfProbe,
            avfState = avfState,
            virtualizationServiceAvailable = virtualizationServiceAvailable,
            hasManageVmPerm = hasManageVmPerm,
            hasUseCustomVmPerm = hasUseCustomVmPerm,
            devKvmExists = devKvmExists,
            devKvmAccessible = devKvmAccessible,
            crosvmPath = crosvmFile?.absolutePath,
            crosvmExecutable = crosvmExecutable,
            qemuPath = qemuFile?.absolutePath,
            qemuExecutable = qemuExecutable,
            virtmgrExists = virtmgrExists,
            hypervisorVersion = hypervisorVersion,
            protectedVmProp = protectedVmProp,
            nonProtectedVmProp = nonProtectedVmProp,
            glEsVersion = glEsVersion,
            vulkanVersion = vulkanVersion,
            virglLoaded = virglLoaded,
            audioSupported = audioSupported,
        )

        val canUseDirectCrosvm = isArm64 && devKvmAccessible && crosvmExecutable

        val overallLevel: CompatibilityLevel
        val summary: String
        when {
            !isArm64 -> {
                overallLevel = CompatibilityLevel.UNSUPPORTED
                summary = "Non-ARM64 device ABI (${abis.joinToString()}). Native AVF/pKVM targets ARM64 / AArch64 only."
            }
            avfState == AvfAvailabilityState.PROTECTED_SUPPORTED -> {
                overallLevel = CompatibilityLevel.FULLY_SUPPORTED
                summary = "AVF API available, MANAGE_VIRTUAL_MACHINE granted, and Protected VM (pKVM) capability is reported."
            }
            avfState == AvfAvailabilityState.NON_PROTECTED_SUPPORTED -> {
                overallLevel = CompatibilityLevel.PARTIALLY_SUPPORTED
                summary = "AVF non-protected VM is supported and authorized. Protected VM (pKVM) isolation is not reported."
            }
            avfState == AvfAvailabilityState.PROTECTED_UNSUPPORTED -> {
                overallLevel = CompatibilityLevel.PARTIALLY_SUPPORTED
                summary = "AVF manager is accessible, but neither protected nor non-protected VM capabilities are reported by firmware."
            }
            avfState == AvfAvailabilityState.API_AVAILABLE_PERMISSION_DENIED -> {
                overallLevel = CompatibilityLevel.PARTIALLY_SUPPORTED
                summary = "AVF API class is exposed, but this app lacks privileged MANAGE_VIRTUAL_MACHINE authorization (system/OEM requirement)."
            }
            canUseDirectCrosvm -> {
                overallLevel = CompatibilityLevel.EXPERIMENTAL_SUPPORT
                summary = "Direct crosvm + /dev/kvm access detected (development PoC path). Official AVF API is unavailable or unauthorized."
            }
            qemuExecutable -> {
                overallLevel = CompatibilityLevel.EXPERIMENTAL_SUPPORT
                summary = "AVF is unavailable. A user-supplied qemu-system-aarch64 binary was detected for QEMU TCG compatibility mode (no pKVM protection or HW acceleration)."
            }
            devKvmExists || virtmgrExists || crosvmFile != null -> {
                overallLevel = CompatibilityLevel.UNSUPPORTED
                summary = "AVF API is unavailable to this app. Hypervisor binaries exist on disk, but unprivileged access is denied by SELinux/Android policy."
            }
            else -> {
                overallLevel = CompatibilityLevel.UNSUPPORTED
                summary = "AVF API unavailable and no accessible pKVM, /dev/kvm, crosvm, or QEMU TCG binary was detected on this runtime."
            }
        }

        return DeviceCapabilities(
            androidVersion = Build.VERSION.RELEASE ?: "unknown",
            apiLevel = apiLevel,
            manufacturer = Build.MANUFACTURER ?: "unknown",
            deviceModel = Build.MODEL ?: "unknown",
            board = Build.BOARD ?: "unknown",
            hardware = Build.HARDWARE ?: "unknown",
            supportedAbis = abis,
            isArm64 = isArm64,
            cpuCores = cpuCores,
            cpuFeatures = cpuFeatures,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            totalStorageMb = totalStorageMb,
            availableStorageMb = availableStorageMb,
            hasAvfFeature = hasAvfFeature,
            hasAvfClass = avfProbe.classPresent,
            hasProtectedVmCapability = avfProbe.protectedVmSupported,
            hasNonProtectedVmCapability = avfProbe.nonProtectedVmSupported,
            hasManageVmPermission = hasManageVmPerm,
            hasUseCustomVmPermission = hasUseCustomVmPerm,
            devKvmExists = devKvmExists,
            devKvmAccessible = devKvmAccessible,
            crosvmPath = crosvmFile?.absolutePath,
            crosvmExecutable = crosvmExecutable,
            virtmgrExists = virtmgrExists,
            hypervisorVersion = hypervisorVersion,
            protectedVmProp = protectedVmProp,
            nonProtectedVmProp = nonProtectedVmProp,
            glEsVersion = glEsVersion,
            hasVulkan = hasVulkan,
            vulkanVersion = vulkanVersion,
            virglLibraryLoaded = virglLoaded,
            audioTrackSupported = audioSupported,
            networkConnected = netConnected,
            networkTransport = netTransport,
            thermalStatusLabel = thermalLabel,
            thermalSeverity = thermalSeverity,
            batteryPercent = batteryPct,
            batteryTempC = batteryTempC,
            isCharging = isCharging,
            overallLevel = overallLevel,
            summary = summary,
            checkedAtMillis = System.currentTimeMillis(),
            checks = checks,
            avfState = avfState,
            virtualizationServiceAvailable = virtualizationServiceAvailable,
            qemuBinaryPath = qemuFile?.absolutePath,
            qemuExecutable = qemuExecutable,
        )
    }

    private data class AvfProbeResult(
        val classPresent: Boolean,
        val managerObtained: Boolean,
        val permissionDenied: Boolean,
        val protectedVmSupported: Boolean,
        val nonProtectedVmSupported: Boolean,
        val rawError: String?,
    )

    private fun classifyAvfState(
        avfProbe: AvfProbeResult,
        hasManageVmPerm: Boolean,
    ): AvfAvailabilityState {
        return when {
            !avfProbe.classPresent -> AvfAvailabilityState.UNAVAILABLE
            avfProbe.permissionDenied || !hasManageVmPerm -> AvfAvailabilityState.API_AVAILABLE_PERMISSION_DENIED
            !avfProbe.managerObtained -> AvfAvailabilityState.UNAVAILABLE
            avfProbe.protectedVmSupported -> AvfAvailabilityState.PROTECTED_SUPPORTED
            avfProbe.nonProtectedVmSupported -> AvfAvailabilityState.NON_PROTECTED_SUPPORTED
            else -> AvfAvailabilityState.PROTECTED_UNSUPPORTED
        }
    }

    private fun probeAvfManager(): AvfProbeResult {
        return try {
            val clazz = Class.forName("android.system.virtualmachine.VirtualMachineManager")
            val manager = context.getSystemService(clazz)
                ?: return AvfProbeResult(
                    classPresent = true,
                    managerObtained = false,
                    permissionDenied = false,
                    protectedVmSupported = false,
                    nonProtectedVmSupported = false,
                    rawError = "VirtualMachineManager class exists, but system service returned null (feature disabled or VirtualizationService unavailable).",
                )
            val capabilitiesMethod = clazz.getMethod("getCapabilities")
            val caps = capabilitiesMethod.invoke(manager) as? Int ?: 0
            val capProtected = clazz.getField("CAPABILITY_PROTECTED_VM").getInt(null)
            val capNonProtected = clazz.getField("CAPABILITY_NON_PROTECTED_VM").getInt(null)
            AvfProbeResult(
                classPresent = true,
                managerObtained = true,
                permissionDenied = false,
                protectedVmSupported = (caps and capProtected) != 0,
                nonProtectedVmSupported = (caps and capNonProtected) != 0,
                rawError = null,
            )
        } catch (t: ClassNotFoundException) {
            AvfProbeResult(false, false, false, false, false, "VirtualMachineManager not exposed on API ${Build.VERSION.SDK_INT}.")
        } catch (t: SecurityException) {
            AvfProbeResult(true, false, true, false, false, "SecurityException: ${t.message ?: "MANAGE_VIRTUAL_MACHINE denied"}")
        } catch (t: Throwable) {
            val cause = t.cause
            val denied = cause is SecurityException || (t.message?.contains("permission", ignoreCase = true) == true)
            AvfProbeResult(true, false, denied, false, false, cause?.message ?: t.message ?: t::class.java.simpleName)
        }
    }

    @SuppressLint("PrivateApi")
    private fun probeVirtualizationService(): Boolean {
        val binder = runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val checkService = smClass.getMethod("checkService", String::class.java)
            checkService.invoke(null, "android.system.virtualizationservice") != null
        }.getOrDefault(false)
        if (binder) return true
        return runCatching {
            File("/apex/com.android.virt/bin/virtmgr").exists()
        }.getOrDefault(false)
    }

    private fun readCpuFeatures(): List<String> {
        return runCatching {
            val line = File("/proc/cpuinfo").useLines { lines ->
                lines.firstOrNull { it.startsWith("Features") || it.startsWith("flags") }
            }
            line?.substringAfter(":")?.trim()?.split(Regex("\\s+"))?.filter { it.isNotBlank() }?.take(18)
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String? {
        return runCatching {
            val spClass = Class.forName("android.os.SystemProperties")
            val getMethod = spClass.getMethod("get", String::class.java)
            (getMethod.invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun probeNativeLibrary(libName: String): Boolean {
        return try {
            System.loadLibrary(libName)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun probeAudioTrack(): Boolean {
        return runCatching {
            val minBuf = AudioTrack.getMinBufferSize(
                48000,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            minBuf > 0 && AudioAttributes.USAGE_MEDIA >= 0
        }.getOrDefault(false)
    }

    private fun probeNetwork(): Pair<Boolean, String> {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false to "Unavailable"
            val network = cm.activeNetwork ?: return false to "Offline"
            val caps = cm.getNetworkCapabilities(network) ?: return false to "Offline"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> true to "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> true to "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> true to "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> true to "VPN"
                else -> caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) to "Connected"
            }
        }.getOrDefault(false to "Unknown")
    }

    private fun probeThermal(): Pair<String, Int> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return "Unavailable (< API 29)" to 0
        }
        return runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            val status = pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            val label = when (status) {
                PowerManager.THERMAL_STATUS_NONE -> "Nominal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> "Unknown ($status)"
            }
            label to status
        }.getOrDefault("Unavailable" to 0)
    }

    private fun probeBattery(): Triple<Int, Float, Boolean> {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return Triple(-1, 0f, false)
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val pct = if (level >= 0) ((level * 100) / scale) else -1
            val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            Triple(pct, tempTenths / 10f, charging)
        }.getOrDefault(Triple(-1, 0f, false))
    }

    private fun decodeVulkanVersion(raw: Int): String {
        val major = (raw ushr 22) and 0x7F
        val minor = (raw ushr 12) and 0x3FF
        val patch = raw and 0xFFF
        return "$major.$minor.$patch"
    }

    private fun buildChecks(
        apiLevel: Int,
        isArm64: Boolean,
        abis: List<String>,
        cpuCores: Int,
        totalRamMb: Long,
        availableRamMb: Long,
        availableStorageMb: Long,
        hasAvfFeature: Boolean,
        avfProbe: AvfProbeResult,
        avfState: AvfAvailabilityState,
        virtualizationServiceAvailable: Boolean,
        hasManageVmPerm: Boolean,
        hasUseCustomVmPerm: Boolean,
        devKvmExists: Boolean,
        devKvmAccessible: Boolean,
        crosvmPath: String?,
        crosvmExecutable: Boolean,
        qemuPath: String?,
        qemuExecutable: Boolean,
        virtmgrExists: Boolean,
        hypervisorVersion: String?,
        protectedVmProp: String?,
        nonProtectedVmProp: String?,
        glEsVersion: String,
        vulkanVersion: String?,
        virglLoaded: Boolean,
        audioSupported: Boolean,
    ): List<CapabilityCheckItem> = listOf(
        CapabilityCheckItem(
            id = "android_api",
            title = "Android Platform Version",
            status = if (apiLevel >= Build.VERSION_CODES.TIRAMISU) CheckStatus.PASS else CheckStatus.WARN,
            observedValue = "Android ${Build.VERSION.RELEASE} (API $apiLevel)",
            detail = if (apiLevel >= 33) {
                "Android 13+ baseline supports Android Virtualization Framework APIs when enabled by the OEM."
            } else {
                "AVF requires Android 13 (API 33) or newer."
            },
            remediation = if (apiLevel < 33) "Upgrade to an Android 13+ device with AVF enabled." else null,
            isCritical = true,
        ),
        CapabilityCheckItem(
            id = "arm64_abi",
            title = "CPU Architecture (ARM64 / AArch64)",
            status = if (isArm64) CheckStatus.PASS else CheckStatus.FAIL,
            observedValue = abis.joinToString(", ").ifEmpty { "Unknown" } + " · $cpuCores cores",
            detail = if (isArm64) {
                "Native ARM64 execution environment matches guest Linux distribution targets."
            } else {
                "This build targets ARM64 guests only. x86/x86_64 native execution is not claimed."
            },
            isCritical = true,
        ),
        CapabilityCheckItem(
            id = "avf_api",
            title = "Android Virtualization Framework",
            status = when (avfState) {
                AvfAvailabilityState.PROTECTED_SUPPORTED,
                AvfAvailabilityState.NON_PROTECTED_SUPPORTED -> CheckStatus.PASS
                AvfAvailabilityState.API_AVAILABLE_PERMISSION_DENIED,
                AvfAvailabilityState.PROTECTED_UNSUPPORTED -> CheckStatus.WARN
                AvfAvailabilityState.UNAVAILABLE -> CheckStatus.FAIL
            },
            observedValue = avfState.label,
            detail = buildString {
                append("class=${avfProbe.classPresent} · feature=$hasAvfFeature · ")
                append("VirtualizationService=${if (virtualizationServiceAvailable) "available" else "unavailable"} · ")
                append("protected=${avfProbe.protectedVmSupported} · non-protected=${avfProbe.nonProtectedVmSupported}")
                avfProbe.rawError?.let { append(" ($it)") }
            },
            remediation = when (avfState) {
                AvfAvailabilityState.UNAVAILABLE -> "OEM firmware must expose com.android.virt APEX and VirtualMachineManager."
                AvfAvailabilityState.API_AVAILABLE_PERMISSION_DENIED -> "Ordinary apps cannot grant MANAGE_VIRTUAL_MACHINE; system-app or OEM authorization is required."
                AvfAvailabilityState.PROTECTED_UNSUPPORTED -> "Firmware does not advertise protected or non-protected VM capabilities."
                else -> null
            },
            isCritical = true,
        ),
        CapabilityCheckItem(
            id = "pkvm_support",
            title = "Protected KVM (pKVM)",
            status = when {
                avfState == AvfAvailabilityState.PROTECTED_SUPPORTED || protectedVmProp == "1" -> CheckStatus.PASS
                avfState == AvfAvailabilityState.NON_PROTECTED_SUPPORTED || nonProtectedVmProp == "1" -> CheckStatus.WARN
                else -> CheckStatus.FAIL
            },
            observedValue = listOfNotNull(
                avfState.label,
                hypervisorVersion?.let { "hv=$it" },
                protectedVmProp?.let { "pvm=$it" },
                nonProtectedVmProp?.let { "vm=$it" },
            ).joinToString(" · "),
            detail = "Protected VMs require pKVM firmware support, CAPABILITY_PROTECTED_VM, and signed guest kernel boot artifacts.",
            remediation = "Never claim pKVM isolation unless verified on device hardware and firmware.",
        ),
        CapabilityCheckItem(
            id = "manage_vm_perm",
            title = "MANAGE_VIRTUAL_MACHINE Permission",
            status = if (hasManageVmPerm) CheckStatus.PASS else CheckStatus.FAIL,
            observedValue = "MANAGE=${if (hasManageVmPerm) "GRANTED" else "DENIED"} · CUSTOM=${if (hasUseCustomVmPerm) "GRANTED" else "DENIED"}",
            detail = "On production Android builds this permission is restricted to privileged/system or OEM-authorized apps.",
            remediation = "Do not attempt to bypass privileged permission checks. Production requires official system/OEM integration.",
            isCritical = true,
        ),
        CapabilityCheckItem(
            id = "crosvm_kvm",
            title = "crosvm VMM & /dev/kvm Access",
            status = when {
                devKvmAccessible && crosvmExecutable -> CheckStatus.PASS
                devKvmExists || crosvmPath != null || virtmgrExists -> CheckStatus.WARN
                else -> CheckStatus.FAIL
            },
            observedValue = "kvm=${if (devKvmAccessible) "rw" else if (devKvmExists) "exists/denied" else "absent"} · crosvm=${crosvmPath ?: "absent"}",
            detail = "virtmgr present=$virtmgrExists. A crosvm argv preview does NOT prove crosvm can launch a VM.",
            remediation = "Unprivileged apps cannot directly invoke /dev/kvm unless granted by device policy.",
        ),
        CapabilityCheckItem(
            id = "qemu_tcg",
            title = "QEMU TCG Compatibility Backend",
            status = if (qemuExecutable) CheckStatus.INFO else CheckStatus.WARN,
            observedValue = if (qemuExecutable) "Executable: $qemuPath" else "Not installed",
            detail = "Explicitly separate software emulation backend. Does NOT claim pKVM protection or hardware acceleration and never silently replaces AVF.",
            remediation = if (!qemuExecutable) "Optional: place an Android-compatible qemu-system-aarch64 binary in app files/bin/qemu-system-aarch64." else null,
        ),
        CapabilityCheckItem(
            id = "memory_budget",
            title = "Device Memory Budget",
            status = when {
                totalRamMb >= 6000 && availableRamMb >= 2048 -> CheckStatus.PASS
                totalRamMb >= 3500 && availableRamMb >= 1024 -> CheckStatus.WARN
                else -> CheckStatus.FAIL
            },
            observedValue = "${availableRamMb} MB free / ${totalRamMb} MB total",
            detail = "Default VM target is 2048 MB RAM (minimum 512 MB, maximum configurable 4096 MB).",
        ),
        CapabilityCheckItem(
            id = "storage_budget",
            title = "App-Managed Storage Space",
            status = when {
                availableStorageMb >= 8192 -> CheckStatus.PASS
                availableStorageMb >= 1024 -> CheckStatus.WARN
                else -> CheckStatus.FAIL
            },
            observedValue = "${availableStorageMb} MB free",
            detail = "Minimal Alpine rootfs target: 512 MB. Desktop environments recommend 8 GB or more.",
        ),
        CapabilityCheckItem(
            id = "gpu_pipeline",
            title = "GPU Virtualization Pipeline",
            status = when {
                virglLoaded && vulkanVersion != null -> CheckStatus.PASS
                vulkanVersion != null -> CheckStatus.WARN
                else -> CheckStatus.INFO
            },
            observedValue = "GLES $glEsVersion · Vulkan ${vulkanVersion ?: "N/A"} · virglrenderer=${if (virglLoaded) "loaded" else "absent"}",
            detail = "Target pipeline: virtio-gpu -> virglrenderer -> ANGLE -> SurfaceView. Not prioritized until direct kernel boot works.",
            remediation = if (!virglLoaded) "Deferred until direct ARM64 kernel boot is verified." else null,
        ),
        CapabilityCheckItem(
            id = "audio_bridge",
            title = "Audio Bridge (virtio-snd -> AudioTrack)",
            status = if (audioSupported) CheckStatus.INFO else CheckStatus.WARN,
            observedValue = if (audioSupported) "Host AudioTrack ready · virtio-snd pending" else "AudioTrack unavailable",
            detail = "Microphone forwarding requires explicit RECORD_AUDIO consent when enabled by the user.",
        ),
    )

    companion object {
        private const val BYTES_PER_MB = 1024L * 1024L
        private const val FEATURE_SOFTWARE_VIRTUALIZATION_FRAMEWORK =
            "android.software.virtualization_framework"
        private const val PERM_MANAGE_VIRTUAL_MACHINE =
            "android.permission.MANAGE_VIRTUAL_MACHINE"
        private const val PERM_USE_CUSTOM_VIRTUAL_MACHINE =
            "android.permission.USE_CUSTOM_VIRTUAL_MACHINE"
    }
}
