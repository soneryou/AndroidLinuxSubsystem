// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.androidlinux.subsystem.core.model.BackendType
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.core.model.DiagnosticIssue
import org.androidlinux.subsystem.core.model.DiskFormat
import org.androidlinux.subsystem.core.model.DisplayMode
import org.androidlinux.subsystem.core.model.DistroCatalogItem
import org.androidlinux.subsystem.core.model.IsoRecord
import org.androidlinux.subsystem.core.model.KernelStatus
import org.androidlinux.subsystem.core.model.NetworkMode
import org.androidlinux.subsystem.core.model.RootfsStatus
import org.androidlinux.subsystem.core.model.VirtualizationMode
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.core.model.VmLogEntry
import org.androidlinux.subsystem.core.model.VmStatus
import org.androidlinux.subsystem.core.security.SecurityUtils
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.EmptyStatePanel
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.components.VmStatusPill
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics
import kotlin.math.roundToInt

@Composable
fun VmManagerScreen(
    vms: List<VmConfig>,
    catalog: List<DistroCatalogItem>,
    isos: List<IsoRecord>,
    logs: List<VmLogEntry>,
    capabilities: DeviceCapabilities?,
    selectedVmId: String?,
    evaluateDiagnostics: (VmConfig) -> List<DiagnosticIssue>,
    onSelectVm: (String?) -> Unit,
    onCreateVmClick: () -> Unit,
    onStartVm: (VmConfig) -> Unit,
    onStopVm: (VmConfig, Boolean) -> Unit,
    onRestartVm: (VmConfig) -> Unit,
    onResizeDisk: (VmConfig, Int) -> Unit,
    onDeleteVm: (VmConfig) -> Unit,
    onExportConfig: (VmConfig) -> Unit,
    onOpenTerminal: (VmConfig) -> Unit,
    onImportKernel: (VmConfig) -> Unit,
    onPrepareRootfs: (VmConfig) -> Unit,
    onChangeBackend: (VmConfig, BackendType) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    var deleteCandidate by remember { mutableStateOf<VmConfig?>(null) }
    var resizeCandidate by remember { mutableStateOf<VmConfig?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                title = "Virtual Machines",
                subtitle = "${vms.size} configured · AVF / pKVM / crosvm lifecycle",
                trailing = {
                    Button(
                        onClick = onCreateVmClick,
                        modifier = Modifier.testTag("vm_manager_create_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New VM")
                    }
                },
            )
        }

        if (vms.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Rounded.Dns,
                    title = "No virtual machines yet",
                    description = "Allocate a confined sparse disk image, choose an ARM64 distribution, and configure CPU, RAM, networking, and pKVM isolation.",
                    action = {
                        Button(
                            onClick = onCreateVmClick,
                            modifier = Modifier.testTag("vm_empty_create_btn"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create Virtual Machine")
                        }
                    },
                )
            }
        } else {
            items(vms, key = { it.id }) { vm ->
                val expanded = selectedVmId == vm.id
                val vmLogs = logs.filter { it.vmId == vm.id }.take(5)
                val diagnostics = remember(vm, capabilities) { evaluateDiagnostics(vm) }
                val blockingDiagnostics = diagnostics.filter { it.isBlocker }

                AlsCard(
                    onClick = { onSelectVm(if (expanded) null else vm.id) },
                    borderColor = if (expanded) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant,
                    modifier = Modifier.testTag("vm_card_${vm.id}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vm.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${vm.distroName} · ${vm.backendType.shortLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        VmStatusPill(status = vm.status)
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${vm.ramMb} MB RAM",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurface,
                        )
                        Text("·", color = cs.onSurfaceVariant)
                        Text(
                            text = "${vm.cpuCores} vCPUs",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurface,
                        )
                        Text("·", color = cs.onSurfaceVariant)
                        Text(
                            text = "${vm.diskSizeGb} GB ${vm.diskFormat.extension}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurface,
                        )
                    }

                    // Explicit Kernel & Rootfs status pills
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val kernelColor = when (vm.kernelStatus) {
                            KernelStatus.VERIFIED, KernelStatus.CONFIGURED -> sem.success
                            KernelStatus.DOWNLOADING -> sem.info
                            KernelStatus.INCOMPATIBLE, KernelStatus.NOT_INSTALLED -> sem.warning
                        }
                        val kernelBg = when (vm.kernelStatus) {
                            KernelStatus.VERIFIED, KernelStatus.CONFIGURED -> sem.successContainer
                            KernelStatus.DOWNLOADING -> sem.infoContainer
                            KernelStatus.INCOMPATIBLE, KernelStatus.NOT_INSTALLED -> sem.warningContainer
                        }
                        StatusPill(
                            text = "Kernel: ${vm.kernelStatus.label}",
                            color = kernelColor,
                            containerColor = kernelBg,
                        )

                        val rootfsColor = when (vm.rootfsStatus) {
                            RootfsStatus.VERIFIED -> sem.success
                            RootfsStatus.PREPARING -> sem.info
                            RootfsStatus.INCOMPATIBLE -> cs.error
                            RootfsStatus.ARCHIVE_ONLY, RootfsStatus.NOT_DOWNLOADED -> sem.warning
                        }
                        val rootfsBg = when (vm.rootfsStatus) {
                            RootfsStatus.VERIFIED -> sem.successContainer
                            RootfsStatus.PREPARING -> sem.infoContainer
                            RootfsStatus.INCOMPATIBLE -> cs.errorContainer
                            RootfsStatus.ARCHIVE_ONLY, RootfsStatus.NOT_DOWNLOADED -> sem.warningContainer
                        }
                        StatusPill(
                            text = "Rootfs: ${vm.rootfsStatus.label}",
                            color = rootfsColor,
                            containerColor = rootfsBg,
                        )
                    }

                    if (vm.backendType == BackendType.QEMU_TCG) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = sem.infoContainer,
                            border = BorderStroke(1.dp, sem.info.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                text = "QEMU TCG compatibility mode selected — software emulation only. Does NOT provide pKVM isolation or hardware acceleration.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurface,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }

                    if (diagnostics.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            diagnostics.take(if (expanded) diagnostics.size else 2).forEach { issue ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (issue.isBlocker) cs.errorContainer else sem.warningContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        (if (issue.isBlocker) cs.error else sem.warning).copy(alpha = 0.35f),
                                    ),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                        Text(
                                            text = "${issue.category.label} · ${issue.title}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (issue.isBlocker) cs.onErrorContainer else cs.onSurface,
                                        )
                                        Text(
                                            text = issue.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (issue.isBlocker) cs.onErrorContainer else cs.onSurfaceVariant,
                                        )
                                        if (expanded) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Next step: ${issue.nextStep}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.primary,
                                            )
                                        }
                                    }
                                }
                            }
                            if (!expanded && diagnostics.size > 2) {
                                Text(
                                    text = "+${diagnostics.size - 2} more diagnostic(s) — tap card to expand",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    // Primary Lifecycle Controls (Start gated honestly when prerequisites missing)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (vm.status == VmStatus.RUNNING || vm.status == VmStatus.BOOTING) {
                            Button(
                                onClick = { onStopVm(vm, false) },
                                modifier = Modifier.weight(1f).testTag("vm_stop_${vm.id}"),
                                colors = ButtonDefaults.buttonColors(containerColor = sem.warning),
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stop")
                            }
                            OutlinedButton(
                                onClick = { onStopVm(vm, true) },
                                modifier = Modifier.testTag("vm_force_stop_${vm.id}"),
                            ) {
                                Text("Force")
                            }
                        } else {
                            Button(
                                onClick = { onStartVm(vm) },
                                enabled = blockingDiagnostics.isEmpty(),
                                modifier = Modifier.weight(1f).testTag("vm_start_${vm.id}"),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (blockingDiagnostics.isEmpty()) "Start" else "Blocked (${blockingDiagnostics.size})")
                            }
                            IconButton(
                                onClick = { onRestartVm(vm) },
                                enabled = blockingDiagnostics.isEmpty(),
                                modifier = Modifier.testTag("vm_restart_${vm.id}"),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Restart VM", modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(
                            onClick = { onOpenTerminal(vm) },
                            modifier = Modifier.testTag("vm_terminal_${vm.id}"),
                        ) {
                            Icon(Icons.Outlined.Terminal, contentDescription = "Open terminal session", modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { deleteCandidate = vm },
                            modifier = Modifier.testTag("vm_delete_${vm.id}"),
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete VM", tint = cs.error, modifier = Modifier.size(20.dp))
                        }
                    }

                    AnimatedVisibility(visible = expanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(color = cs.outlineVariant)

                            Text(
                                text = "Virtualization Backend (Explicit — Zero Silent Fallback)",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                BackendType.entries.forEach { bt ->
                                    FilterChip(
                                        selected = vm.backendType == bt,
                                        onClick = { onChangeBackend(vm, bt) },
                                        label = {
                                            Text(
                                                bt.shortLabel,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        },
                                        modifier = Modifier.weight(1f).testTag("vm_backend_${bt.name.lowercase()}_${vm.id}"),
                                    )
                                }
                            }

                            // Kernel & Rootfs Preparation Controls
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onImportKernel(vm) },
                                    modifier = Modifier.weight(1f).testTag("vm_import_kernel_${vm.id}"),
                                ) {
                                    Text("Import Kernel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { onPrepareRootfs(vm) },
                                    enabled = !vm.rootfsPath.isNullOrBlank(),
                                    modifier = Modifier.weight(1f).testTag("vm_prepare_rootfs_${vm.id}"),
                                ) {
                                    Text("Prepare Rootfs", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            DetailLine("VM ID", vm.id)
                            DetailLine("Virtual Disk", vm.diskPath)
                            DetailLine("Kernel Image", vm.kernelPath ?: "Not configured")
                            vm.kernelSha256?.let { DetailLine("Kernel SHA-256", it.take(24) + "...") }
                            DetailLine("Rootfs Archive", vm.rootfsPath ?: "Not downloaded")
                            vm.rootfsPreparedPath?.let { DetailLine("Prepared Rootfs Dir", "$it (not a bootable disk image)") }
                            DetailLine("Networking", vm.networkMode.label)
                            DetailLine("Display", "${vm.displayMode.label} (${vm.displayResolution})")
                            DetailLine("Audio / Clipboard", "Audio=${if (vm.audioEnabled) "On" else "Off"} · Clipboard=${if (vm.clipboardEnabled) "On" else "Off"}")
                            DetailLine("Protected pKVM", if (vm.protectedVmRequested && vm.backendType == BackendType.AVF) "Requested (requires platform auth)" else "Disabled / not claimed")

                            // Sanitized crosvm argv diagnostic preview
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "crosvm Argv Preview (Read-Only Diagnostic — Does NOT Prove Launch)",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = sem.terminalBg,
                                border = BorderStroke(1.dp, sem.terminalBorder),
                            ) {
                                Text(
                                    text = SecurityUtils.buildCrosvmArgvPreview(vm).joinToString(" "),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = sem.terminalFg,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { resizeCandidate = vm },
                                    modifier = Modifier.weight(1f).testTag("vm_resize_${vm.id}"),
                                ) {
                                    Text("Resize Disk")
                                }
                                OutlinedButton(
                                    onClick = { onExportConfig(vm) },
                                    modifier = Modifier.weight(1f).testTag("vm_export_${vm.id}"),
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Export JSON")
                                }
                            }

                            if (vmLogs.isNotEmpty()) {
                                Text(
                                    text = "Recent VM Logs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                )
                                vmLogs.forEach { entry ->
                                    Text(
                                        text = "[${entry.level}] ${entry.component}: ${entry.message}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = if (entry.level == "WARN" || entry.level == "ERROR") cs.error else cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete '${target.name}'?") },
            text = {
                Text("This permanently deletes the VM configuration and its confined virtual disk (${target.diskSizeGb} GB sparse image) from app storage.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteVm(target)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cs.error),
                    modifier = Modifier.testTag("vm_delete_confirm_btn"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            },
        )
    }

    resizeCandidate?.let { target ->
        var newSize by remember(target.id) { mutableIntStateOf(target.diskSizeGb.coerceAtLeast(1)) }
        AlertDialog(
            onDismissRequest = { resizeCandidate = null },
            title = { Text("Resize Virtual Disk") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Current: ${target.diskSizeGb} GB → New: $newSize GB (expand-only to preserve guest filesystems).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = newSize.toFloat(),
                        onValueChange = { newSize = it.roundToInt().coerceAtLeast(target.diskSizeGb) },
                        valueRange = target.diskSizeGb.toFloat()..64f,
                        steps = (64 - target.diskSizeGb).coerceAtLeast(0),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResizeDisk(target, newSize)
                        resizeCandidate = null
                    },
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { resizeCandidate = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun CreateVmDialog(
    catalog: List<DistroCatalogItem>,
    isos: List<IsoRecord>,
    capabilities: DeviceCapabilities?,
    initialDistroId: String?,
    defaultRamMb: Int,
    defaultCpuCores: Int,
    preferProtectedVm: Boolean,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        distro: DistroCatalogItem,
        mode: VirtualizationMode,
        ramMb: Int,
        cpuCores: Int,
        diskSizeGb: Int,
        diskFormat: DiskFormat,
        networkMode: NetworkMode,
        displayMode: DisplayMode,
        displayResolution: String,
        audioEnabled: Boolean,
        clipboardEnabled: Boolean,
        isoId: String?,
        kernelPath: String?,
        initrdPath: String?,
    ) -> Unit,
) {
    val initialDistro = catalog.firstOrNull { it.id == initialDistroId } ?: catalog.first()
    var name by remember { mutableStateOf("${initialDistro.name} ARM64") }
    var selectedDistro by remember { mutableStateOf(initialDistro) }
    var mode by remember {
        mutableStateOf(if (preferProtectedVm) VirtualizationMode.PROTECTED_PKVM else VirtualizationMode.NON_PROTECTED_HW)
    }
    var ramSlider by remember { mutableFloatStateOf(defaultRamMb.coerceIn(512, 4096).toFloat()) }
    val maxCores = (capabilities?.cpuCores ?: 4).coerceIn(1, 8)
    var cpuCores by remember { mutableIntStateOf(defaultCpuCores.coerceIn(1, maxCores)) }
    var diskSizeGb by remember { mutableIntStateOf(if (initialDistro.isPocPriority) 2 else 8) }
    var diskFormat by remember { mutableStateOf(DiskFormat.RAW_SPARSE) }
    var networkMode by remember { mutableStateOf(NetworkMode.VIRTIO_NET_NAT) }
    var displayMode by remember { mutableStateOf(DisplayMode.HEADLESS) }
    var resolution by remember { mutableStateOf("1280x720") }
    var audioEnabled by remember { mutableStateOf(false) }
    var clipboardEnabled by remember { mutableStateOf(true) }
    var kernelPath by remember { mutableStateOf("") }
    var initrdPath by remember { mutableStateOf("") }
    var selectedIsoId by remember { mutableStateOf<String?>(null) }

    val ramMb = ((ramSlider / 128f).roundToInt() * 128).coerceIn(512, 4096)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Virtual Machine") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("VM Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_vm_name_input"),
                )

                Text("Distribution", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    catalog.take(3).forEach { d ->
                        FilterChip(
                            selected = selectedDistro.id == d.id,
                            onClick = { selectedDistro = d },
                            label = { Text(d.name.substringBefore(" "), maxLines = 1) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    catalog.drop(3).forEach { d ->
                        FilterChip(
                            selected = selectedDistro.id == d.id,
                            onClick = { selectedDistro = d },
                            label = { Text(d.name.substringBefore(" "), maxLines = 1) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Text("Virtualization Mode", style = MaterialTheme.typography.titleSmall)
                VirtualizationMode.entries.forEach { vmMode ->
                    FilterChip(
                        selected = mode == vmMode,
                        onClick = { mode = vmMode },
                        label = { Text(vmMode.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text(
                    "RAM: $ramMb MB (target 512–4096 MB)",
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = ramSlider,
                    onValueChange = { ramSlider = it },
                    valueRange = 512f..4096f,
                )

                Text(
                    "vCPUs: $cpuCores (host max: $maxCores)",
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = cpuCores.toFloat(),
                    onValueChange = { cpuCores = it.roundToInt().coerceIn(1, maxCores) },
                    valueRange = 1f..maxCores.toFloat().coerceAtLeast(1f),
                    steps = (maxCores - 2).coerceAtLeast(0),
                )

                Text(
                    "Virtual Disk: $diskSizeGb GB (${diskFormat.label})",
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = diskSizeGb.toFloat(),
                    onValueChange = { diskSizeGb = it.roundToInt().coerceIn(1, 32) },
                    valueRange = 1f..32f,
                )

                Text("Display Backend", style = MaterialTheme.typography.titleSmall)
                DisplayMode.entries.forEach { dm ->
                    FilterChip(
                        selected = displayMode == dm,
                        onClick = { displayMode = dm },
                        label = { Text(dm.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text("Networking", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NetworkMode.entries.forEach { nm ->
                        FilterChip(
                            selected = networkMode == nm,
                            onClick = { networkMode = nm },
                            label = { Text(nm.label.substringBefore(" "), maxLines = 1) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (isos.isNotEmpty()) {
                    Text("Attach Imported ISO (Optional)", style = MaterialTheme.typography.titleSmall)
                    isos.take(3).forEach { iso ->
                        FilterChip(
                            selected = selectedIsoId == iso.id,
                            onClick = { selectedIsoId = if (selectedIsoId == iso.id) null else iso.id },
                            label = { Text(iso.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                OutlinedTextField(
                    value = kernelPath,
                    onValueChange = { kernelPath = it },
                    label = { Text("Kernel Image Path (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = initrdPath,
                    onValueChange = { initrdPath = it },
                    label = { Text("Initrd Path (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Clipboard Integration", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = clipboardEnabled, onCheckedChange = { clipboardEnabled = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("virtio-snd Audio (Experimental)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = audioEnabled, onCheckedChange = { audioEnabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        name,
                        selectedDistro,
                        mode,
                        ramMb,
                        cpuCores,
                        diskSizeGb,
                        diskFormat,
                        networkMode,
                        displayMode,
                        resolution,
                        audioEnabled,
                        clipboardEnabled,
                        selectedIsoId,
                        kernelPath.ifBlank { null },
                        initrdPath.ifBlank { null },
                    )
                },
                modifier = Modifier.testTag("create_vm_submit_btn"),
            ) {
                Text("Create VM")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
