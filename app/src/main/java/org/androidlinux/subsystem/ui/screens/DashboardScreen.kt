// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.model.DistroCatalogItem
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmLogEntry
import org.androidlinux.subsystem.core.storage.StorageSummary
import org.androidlinux.subsystem.runtime.model.BridgeStatus
import org.androidlinux.subsystem.runtime.model.CompatibilityTier
import org.androidlinux.subsystem.runtime.model.LinuxProcessInfo
import org.androidlinux.subsystem.runtime.model.RuntimeIdentity
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import org.androidlinux.subsystem.ui.AppDestination
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.MetricTile
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.components.UserspaceTierPill
import org.androidlinux.subsystem.ui.components.VmStatusPill
import org.androidlinux.subsystem.ui.components.formatBytes
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun DashboardScreen(
    capabilities: DeviceCapabilities?,
    userspaceCompat: UserspaceCompatibilityReport?,
    bridgeStatus: BridgeStatus?,
    runningProcesses: List<LinuxProcessInfo>,
    storageSummary: StorageSummary?,
    vms: List<VmConfig>,
    catalog: List<DistroCatalogItem>,
    recentLogs: List<VmLogEntry>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onNavigate: (AppDestination) -> Unit,
    onCreateVmQuick: () -> Unit,
    onOpenVm: (VmConfig) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    val activeShellCount = runningProcesses.count { it.isAlive }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Hero Architecture Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(cs.surfaceContainerLowest),
            ) {
                val previewPainter = if (LocalInspectionMode.current) {
                    painterResource(R.drawable.img_hero_banner)
                } else null

                AsyncImage(
                    model = R.drawable.img_hero_banner,
                    contentDescription = stringResource(R.string.content_desc_hero_banner),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )

                // Dark scrim ensuring crisp contrast over the generated artwork
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color(0xEB080C11),
                                0.65f to Color(0xBF0B0F14),
                                1.0f to Color(0x330B0F14),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = "ARM64 · Shared Kernel",
                            color = cs.primary,
                            containerColor = Color(0xCC0A1F1B),
                        )
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("dashboard_refresh_button"),
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = cs.primary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.content_desc_refresh_capabilities),
                                    tint = Color(0xFFE6EDF5),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color(0xFFF3F7FC),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = RuntimeIdentity.EXECUTION_MODE_LABEL,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.primary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "PRoot userspace runtime on the existing Android Linux kernel — no root, AVF, or pKVM required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB5C3D4),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Host Compatibility Banner (Userspace Mode — AVF/pKVM NOT required)
        item {
            AlsCard(
                onClick = { onNavigate(AppDestination.Compatibility) },
                containerColor = cs.surfaceContainer,
                borderColor = when (userspaceCompat?.overallTier) {
                    CompatibilityTier.NATIVE_COMPATIBLE,
                    CompatibilityTier.PROOT_COMPATIBLE -> sem.success.copy(alpha = 0.45f)
                    CompatibilityTier.PARTIALLY_COMPATIBLE -> sem.warning.copy(alpha = 0.45f)
                    CompatibilityTier.BRIDGE_COMPATIBLE -> sem.info.copy(alpha = 0.45f)
                    else -> cs.error.copy(alpha = 0.45f)
                },
                modifier = Modifier.testTag("compatibility_summary_card"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = "Host Compatibility",
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface,
                            )
                            Text(
                                text = userspaceCompat?.let { "Android ${it.androidVersion} (API ${it.apiLevel}) · Kernel ${it.hostKernel.osVersion}" }
                                    ?: "Inspecting shared Android kernel...",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                    userspaceCompat?.let {
                        UserspaceTierPill(tier = it.overallTier)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = userspaceCompat?.summary ?: "Checking ARM64 ABI, PRoot binary, seccomp, and SELinux sandbox boundaries...",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Inspect syscall matrix & compatibility report",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.primary,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Userspace Telemetry Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricTile(
                        label = "Environments",
                        value = "${vms.size}",
                        detail = "${vms.count { it.rootfsPreparedPath != null }} rootfs ready",
                        icon = Icons.Rounded.Dns,
                        accentColor = cs.primary,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Active Shells",
                        value = "$activeShellCount",
                        detail = if (userspaceCompat?.prootExecutable == true) "PRoot ready" else "PRoot not bundled",
                        icon = Icons.Outlined.Terminal,
                        accentColor = cs.secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricTile(
                        label = "RootFS Storage",
                        value = storageSummary?.let { formatBytes(it.vmsDirBytes + it.distrosDirBytes + it.isosDirBytes) } ?: "0 B",
                        detail = storageSummary?.let { "${formatBytes(it.deviceAvailableBytes)} free" } ?: "Measuring...",
                        icon = Icons.Outlined.Storage,
                        accentColor = sem.info,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Bridge Status",
                        value = bridgeStatus?.networkTransport ?: "—",
                        detail = if (bridgeStatus?.storageReady == true) "SAF /mnt/shared OK" else "Initializing",
                        icon = Icons.Outlined.Hub,
                        accentColor = sem.warning,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Quick Actions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(title = "Quick Actions", subtitle = "No root · No AVF/pKVM required · Real host operations")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionButton(
                        label = stringResource(R.string.action_create_vm),
                        icon = Icons.Rounded.Add,
                        accent = cs.primary,
                        onClick = onCreateVmQuick,
                        modifier = Modifier.weight(1f).testTag("quick_create_vm"),
                    )
                    QuickActionButton(
                        label = stringResource(R.string.action_install_linux),
                        icon = Icons.Outlined.Download,
                        accent = cs.secondary,
                        onClick = { onNavigate(AppDestination.Distros) },
                        modifier = Modifier.weight(1f).testTag("quick_install_linux"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionButton(
                        label = stringResource(R.string.action_open_terminal),
                        icon = Icons.Outlined.Terminal,
                        accent = sem.success,
                        onClick = { onNavigate(AppDestination.Terminal) },
                        modifier = Modifier.weight(1f).testTag("quick_open_terminal"),
                    )
                    QuickActionButton(
                        label = stringResource(R.string.action_open_desktop),
                        icon = Icons.Outlined.DesktopWindows,
                        accent = sem.info,
                        onClick = { onNavigate(AppDestination.DesktopDisplay) },
                        modifier = Modifier.weight(1f).testTag("quick_open_desktop"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionButton(
                        label = stringResource(R.string.action_open_files),
                        icon = Icons.Outlined.FolderOpen,
                        accent = sem.warning,
                        onClick = { onNavigate(AppDestination.Files) },
                        modifier = Modifier.weight(1f).testTag("quick_open_files"),
                    )
                    QuickActionButton(
                        label = stringResource(R.string.action_host_compat),
                        icon = Icons.Rounded.Layers,
                        accent = cs.primary,
                        onClick = { onNavigate(AppDestination.Compatibility) },
                        modifier = Modifier.weight(1f).testTag("quick_host_compat"),
                    )
                }
            }
        }

        // Configured Linux Environments Snapshot
        item {
            SectionHeader(
                title = "Linux Environments",
                subtitle = "${catalog.size} official ARM64 distributions (musl & glibc isolated)",
                trailing = {
                    TextButton(onClick = { onNavigate(AppDestination.Vms) }) {
                        Text("View all")
                    }
                },
            )
        }

        if (vms.isEmpty()) {
            item {
                AlsCard(containerColor = cs.surfaceContainerLow) {
                    Text(
                        text = "No Linux environments configured yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Create an isolated ARM64 Linux environment (Alpine minirootfs recommended first) to prepare a rootfs and inspect ELF compatibility.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onCreateVmQuick,
                        modifier = Modifier.testTag("empty_dashboard_create_vm_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create First Environment")
                    }
                }
            }
        } else {
            items(vms.take(3), key = { it.id }) { vm ->
                val isShellRunning = runningProcesses.any { it.envId == vm.id && it.isAlive }
                AlsCard(
                    onClick = { onOpenVm(vm) },
                    modifier = Modifier.testTag("dashboard_vm_${vm.id}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vm.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${vm.distroName} · PRoot Userspace · ${if (vm.distroId.contains("alpine", true)) "musl" else "glibc"}${if (isShellRunning) " · Live PID" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        VmStatusPill(status = vm.status)
                    }
                }
            }
        }

        // Recent Activity / Real Telemetry Log
        item {
            SectionHeader(title = "Recent System Activity", subtitle = "Real runtime probe and environment logs")
        }

        item {
            AnimatedVisibility(visible = recentLogs.isNotEmpty()) {
                AlsCard(containerColor = cs.surfaceContainerLow) {
                    recentLogs.take(5).forEachIndexed { idx, entry ->
                        if (idx > 0) Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = entry.level,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = when (entry.level) {
                                    "ERROR" -> cs.error
                                    "WARN" -> sem.warning
                                    else -> cs.primary
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = entry.component,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Footer Honesty Note
        item {
            Text(
                text = "Shared Kernel: ${userspaceCompat?.hostKernel?.osVersion ?: "—"} · Thermal: ${capabilities?.thermalStatusLabel ?: "—"} · Battery: ${capabilities?.batteryPercent?.takeIf { it >= 0 }?.let { "$it%" } ?: "—"} · Apache-2.0",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
