// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import org.androidlinux.subsystem.core.model.AvfAvailabilityState
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.CheckStatusPill
import org.androidlinux.subsystem.ui.components.CompatibilityPill
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun CompatibilityScreen(
    capabilities: DeviceCapabilities?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val cs = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("compat_back_btn")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.content_desc_back),
                    )
                }
                Text("Device Compatibility Report", style = MaterialTheme.typography.titleLarge)
            }
            IconButton(onClick = onRefresh, modifier = Modifier.testTag("compat_refresh_btn")) {
                if (isRefreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.content_desc_refresh_capabilities),
                    )
                }
            }
        }

        if (capabilities == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Inspecting AVF, pKVM, /dev/kvm, and crosvm...", style = MaterialTheme.typography.bodyMedium)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AlsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${capabilities.manufacturer} ${capabilities.deviceModel}",
                                style = MaterialTheme.typography.headlineSmall,
                                color = cs.onSurface,
                            )
                            Text(
                                text = "Android ${capabilities.androidVersion} (API ${capabilities.apiLevel}) · Board: ${capabilities.board} · HW: ${capabilities.hardware}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = cs.onSurfaceVariant,
                            )
                        }
                        CompatibilityPill(level = capabilities.overallLevel)
                    }
                    Spacer(Modifier.height(10.dp))
                    val sem = LocalAlsSemantics.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val avfColor = when (capabilities.avfState) {
                            AvfAvailabilityState.PROTECTED_SUPPORTED,
                            AvfAvailabilityState.NON_PROTECTED_SUPPORTED -> sem.success
                            AvfAvailabilityState.API_AVAILABLE_PERMISSION_DENIED,
                            AvfAvailabilityState.PROTECTED_UNSUPPORTED -> sem.warning
                            AvfAvailabilityState.UNAVAILABLE -> cs.error
                        }
                        val avfBg = when (capabilities.avfState) {
                            AvfAvailabilityState.PROTECTED_SUPPORTED,
                            AvfAvailabilityState.NON_PROTECTED_SUPPORTED -> sem.successContainer
                            AvfAvailabilityState.API_AVAILABLE_PERMISSION_DENIED,
                            AvfAvailabilityState.PROTECTED_UNSUPPORTED -> sem.warningContainer
                            AvfAvailabilityState.UNAVAILABLE -> cs.errorContainer
                        }
                        StatusPill(
                            text = capabilities.avfState.label,
                            color = avfColor,
                            containerColor = avfBg,
                        )
                        StatusPill(
                            text = if (capabilities.qemuExecutable) "QEMU TCG ready" else "QEMU TCG absent",
                            color = if (capabilities.qemuExecutable) sem.info else cs.onSurfaceVariant,
                            containerColor = if (capabilities.qemuExecutable) sem.infoContainer else cs.surfaceContainerHigh,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(capabilities.summary, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "VirtualizationService: ${if (capabilities.virtualizationServiceAvailable) "available" else "unavailable"} · MANAGE_VIRTUAL_MACHINE: ${if (capabilities.hasManageVmPermission) "granted" else "denied"}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = cs.onSurfaceVariant,
                    )
                    if (capabilities.cpuFeatures.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "CPU Flags: ${capabilities.cpuFeatures.joinToString(" ")}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }

            items(capabilities.checks, key = { it.id }) { check ->
                AlsCard(containerColor = cs.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = check.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        CheckStatusPill(status = check.status)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = check.observedValue,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = cs.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = check.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    check.remediation?.let { hint ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Note: $hint",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurface,
                        )
                    }
                }
            }
        }
    }
}
