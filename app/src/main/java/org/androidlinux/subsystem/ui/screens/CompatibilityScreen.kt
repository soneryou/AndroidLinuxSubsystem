// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.runtime.model.RuntimeIdentity
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.CheckStatusPill
import org.androidlinux.subsystem.ui.components.CompatibilityPill
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusCodePill
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.components.UserspaceTierPill
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun CompatibilityScreen(
    userspaceCompat: UserspaceCompatibilityReport?,
    capabilities: DeviceCapabilities?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    var showLegacyAvf by remember { mutableStateOf(false) }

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
                Text("Host Compatibility", style = MaterialTheme.typography.titleLarge)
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

        if (userspaceCompat == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Inspecting shared Android kernel & PRoot readiness...", style = MaterialTheme.typography.bodyMedium)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Primary Userspace Compatibility Summary
            item {
                AlsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = RuntimeIdentity.EXECUTION_MODE_LABEL,
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface,
                            )
                            Text(
                                text = "Android ${userspaceCompat.androidVersion} (API ${userspaceCompat.apiLevel}) · Kernel ${userspaceCompat.hostKernel.osVersion}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = cs.onSurfaceVariant,
                            )
                        }
                        UserspaceTierPill(tier = userspaceCompat.overallTier)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            text = "AVF / pKVM: Not Required",
                            color = sem.success,
                            containerColor = sem.successContainer,
                        )
                        StatusPill(
                            text = if (userspaceCompat.prootExecutable) "PRoot Ready" else "PRoot Absent",
                            color = if (userspaceCompat.prootExecutable) sem.success else sem.warning,
                            containerColor = if (userspaceCompat.prootExecutable) sem.successContainer else sem.warningContainer,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(userspaceCompat.summary, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    userspaceCompat.hostKernel.procVersion?.let { procVer ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "/proc/version: $procVer",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.primary,
                        )
                    }
                }
            }

            // Runtime Constraints Card
            item {
                AlsCard(containerColor = cs.surfaceContainerLow) {
                    Text("Sandbox & Interception Notes", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text("• ptrace: ${userspaceCompat.ptraceNote}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text("• seccomp: ${userspaceCompat.seccompNote}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text("• SELinux: ${userspaceCompat.selinuxNote}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }

            // Userspace Checks
            item {
                SectionHeader(title = "Userspace Readiness Checks", subtitle = "No root or privileged VM permissions needed")
            }

            items(userspaceCompat.checks, key = { it.id }) { check ->
                AlsCard(containerColor = cs.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = check.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        StatusCodePill(status = check.status)
                    }
                    Spacer(Modifier.height(4.dp))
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
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Next step: $hint",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurface,
                        )
                    }
                }
            }

            // Syscall Compatibility Matrix
            item {
                SectionHeader(
                    title = "Syscall Compatibility Matrix",
                    subtitle = "Linux ARM64 userspace behavior on shared Android kernel",
                )
            }

            items(userspaceCompat.syscallMatrix, key = { it.syscall }) { entry ->
                AlsCard(containerColor = cs.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.syscall,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        StatusCodePill(status = entry.status)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(entry.semantics, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Limit: ${entry.limitation}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            // Optional Collapsed Legacy AVF Hardware Probe
            if (capabilities != null) {
                item {
                    OutlinedButton(
                        onClick = { showLegacyAvf = !showLegacyAvf },
                        modifier = Modifier.fillMaxWidth().testTag("compat_toggle_legacy_avf"),
                    ) {
                        Text(if (showLegacyAvf) "Hide Optional Legacy AVF Probe" else "Show Optional Legacy AVF Probe (Not Required)")
                        Icon(
                            imageVector = if (showLegacyAvf) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                        )
                    }
                }

                item {
                    AnimatedVisibility(visible = showLegacyAvf) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AlsCard(containerColor = cs.surfaceContainerLowest) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Legacy AVF / pKVM Probe (Optional)",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = "${capabilities.manufacturer} ${capabilities.deviceModel} · ${capabilities.avfState.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                        )
                                    }
                                    CompatibilityPill(level = capabilities.overallLevel)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Hardware virtualization is NOT required for Linux Userspace Mode. These probes remain available purely for optional OEM/research diagnostics.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }

                            capabilities.checks.forEach { check ->
                                AlsCard(containerColor = cs.surfaceContainerLowest) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(check.title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                        CheckStatusPill(status = check.status)
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = check.observedValue,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = cs.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
