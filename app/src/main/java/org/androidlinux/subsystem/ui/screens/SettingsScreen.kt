// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.androidlinux.subsystem.core.data.ThemePreference
import org.androidlinux.subsystem.core.data.UserPreferences
import org.androidlinux.subsystem.core.model.AuditLogEntry
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.storage.StorageSummary
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.components.formatBytes
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    capabilities: DeviceCapabilities?,
    storageSummary: StorageSummary?,
    auditLogs: List<AuditLogEntry>,
    notificationBridgeEnabled: Boolean,
    clipboardBridgeEnabled: Boolean,
    onToggleNotificationBridge: (Boolean) -> Unit,
    onToggleClipboardBridge: (Boolean) -> Unit,
    onUpdateTheme: (ThemePreference) -> Unit,
    onUpdateDefaults: (ramMb: Int, cpuCores: Int, preferProtected: Boolean) -> Unit,
    onUpdateGuards: (thermalGuard: Boolean, batteryGuard: Boolean, devPoc: Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onOpenCompatibility: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    var showLicenseDialog by remember { mutableStateOf(false) }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGranted = granted
        onShowMessage(if (granted) "RECORD_AUDIO granted for optional future virtio-snd input." else "Microphone access denied. Audio input remains disabled.")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(title = "Settings", subtitle = "Preferences, security boundaries, and Apache-2.0 notices")
        }

        // Theme Selector
        item {
            AlsCard {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { pref ->
                        FilterChip(
                            selected = preferences.theme == pref,
                            onClick = { onUpdateTheme(pref) },
                            label = { Text(pref.label) },
                            modifier = Modifier.weight(1f).testTag("settings_theme_${pref.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        // Default VM Resources
        item {
            AlsCard {
                Text("Default VM Allocation", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Default RAM: ${preferences.defaultRamMb} MB",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = cs.primary,
                )
                Slider(
                    value = preferences.defaultRamMb.toFloat(),
                    onValueChange = {
                        val snapped = ((it / 256f).roundToInt() * 256).coerceIn(512, 4096)
                        onUpdateDefaults(snapped, preferences.defaultCpuCores, preferences.preferProtectedVm)
                    },
                    valueRange = 512f..4096f,
                )
                Text(
                    "Default vCPUs: ${preferences.defaultCpuCores}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = cs.primary,
                )
                Slider(
                    value = preferences.defaultCpuCores.toFloat(),
                    onValueChange = {
                        onUpdateDefaults(preferences.defaultRamMb, it.roundToInt().coerceIn(1, 8), preferences.preferProtectedVm)
                    },
                    valueRange = 1f..8f,
                    steps = 6,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Prefer Protected VM (pKVM)", style = MaterialTheme.typography.bodyMedium)
                        Text("Request hardware memory isolation by default", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    Switch(
                        checked = preferences.preferProtectedVm,
                        onCheckedChange = { onUpdateDefaults(preferences.defaultRamMb, preferences.defaultCpuCores, it) },
                    )
                }
            }
        }

        // Android Host API Bridge Toggles
        item {
            AlsCard {
                Text("Android Host API Bridges", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Clipboard Bridge",
                    subtitle = "Allow explicit plain-text clipboard read/write for Linux environments",
                    checked = clipboardBridgeEnabled,
                    onCheckedChange = onToggleClipboardBridge,
                )
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Notification Bridge (Opt-In)",
                    subtitle = "Allow Linux environment events to emit Android notifications (requires POST_NOTIFICATIONS)",
                    checked = notificationBridgeEnabled,
                    onCheckedChange = onToggleNotificationBridge,
                )
            }
        }

        // Thermal, Battery & Security Guards
        item {
            AlsCard {
                Text("Safety & Resource Guards", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Thermal Throttling Guard",
                    subtitle = "Warn/pause heavy sessions at Severe/Critical thermal states (Current: ${capabilities?.thermalStatusLabel ?: "—"})",
                    checked = preferences.thermalGuardEnabled,
                    onCheckedChange = { onUpdateGuards(it, preferences.batterySaverSuspendEnabled, preferences.developerPocMode) },
                )
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Battery-Aware Idle Suspend",
                    subtitle = "Warn/pause when battery is critically low (Current: ${capabilities?.batteryPercent?.takeIf { it >= 0 }?.let { "$it%" } ?: "—"})",
                    checked = preferences.batterySaverSuspendEnabled,
                    onCheckedChange = { onUpdateGuards(preferences.thermalGuardEnabled, it, preferences.developerPocMode) },
                )
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Developer Diagnostics",
                    subtitle = "Expose PRoot argv preview & legacy AVF probes (never escalates privileges)",
                    checked = preferences.developerPocMode,
                    onCheckedChange = { onUpdateGuards(preferences.thermalGuardEnabled, preferences.batterySaverSuspendEnabled, it) },
                )
            }
        }

        // Optional Microphone Permission (virtio-snd)
        item {
            AlsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Audio Input (virtio-snd)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (micGranted) "RECORD_AUDIO permission granted" else "Requires explicit permission before guest microphone forwarding",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        text = if (micGranted) "GRANTED" else "OFF",
                        color = if (micGranted) sem.success else cs.onSurfaceVariant,
                        containerColor = if (micGranted) sem.successContainer else cs.surfaceContainerHighest,
                    )
                }
                if (!micGranted) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.testTag("settings_mic_permission_btn"),
                    ) {
                        Text("Request Microphone Permission")
                    }
                }
            }
        }

        // Storage Summary
        item {
            AlsCard {
                Text("Confined App Storage", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = storageSummary?.let {
                        "VMs: ${formatBytes(it.vmsDirBytes)} · Distros: ${formatBytes(it.distrosDirBytes)} · ISOs: ${formatBytes(it.isosDirBytes)}\nDevice Free: ${formatBytes(it.deviceAvailableBytes)} / ${formatBytes(it.deviceTotalBytes)}"
                    } ?: "Calculating...",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenCompatibility,
                        modifier = Modifier.weight(1f),
                    ) { Text("Compatibility") }
                    OutlinedButton(
                        onClick = onClearLogs,
                        modifier = Modifier.weight(1f),
                    ) { Text("Clear Logs") }
                }
            }
        }

        // Open Source & License Info
        item {
            AlsCard {
                Text("Android Linux Subsystem v0.3.0", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Mode: Linux Userspace Mode — Shared Android Kernel\nLicense: Apache License 2.0 (SPDX: Apache-2.0)\nNamespace: org.androidlinux.subsystem\nRepository: android-linux-subsystem",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showLicenseDialog = true },
                    modifier = Modifier.testTag("settings_license_btn"),
                ) {
                    Text("View License & Third-Party Notices")
                }
            }
        }

        // Security Audit Log Trail
        if (auditLogs.isNotEmpty()) {
            item {
                SectionHeader(title = "Security Audit Log", subtitle = "Recent privilege-boundary & verification events")
            }
            items(auditLogs.take(15), key = { it.id }) { entry ->
                AlsCard(containerColor = cs.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${entry.component} · ${entry.action}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = if (entry.allowed) "OK" else "BLOCKED",
                            color = if (entry.allowed) sem.success else cs.error,
                            containerColor = if (entry.allowed) sem.successContainer else cs.errorContainer,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text("Apache License 2.0 & Notices") },
            text = {
                Text(
                    text = "Original Android Linux Subsystem code is licensed under the Apache License, Version 2.0 (Apache-2.0).\n\n" +
                        "Linux Userspace Mode runs ARM64 Linux distributions directly on the shared Android Linux kernel using PRoot — no root, AVF, or pKVM required. External projects (PRoot, Alpine Linux, Debian, Ubuntu, Arch Linux ARM, Fedora, Mesa, OkHttp, Coil, AndroidX) retain their respective upstream licenses. See LICENSE, NOTICE, and docs/PROOT_INTEGRATION.md.",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenseDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
