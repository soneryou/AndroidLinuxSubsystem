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
import org.androidlinux.subsystem.runtime.model.ElfInspectionReport
import org.androidlinux.subsystem.runtime.model.InitStrategy
import org.androidlinux.subsystem.runtime.model.LibcType
import org.androidlinux.subsystem.runtime.model.LinuxProcessInfo
import org.androidlinux.subsystem.runtime.model.UserspaceBackendType
import org.androidlinux.subsystem.runtime.model.UserspaceCompatibilityReport
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.EmptyStatePanel
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusCodePill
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
    userspaceCompat: UserspaceCompatibilityReport?,
    runningProcesses: List<LinuxProcessInfo>,
    envBackends: Map<String, UserspaceBackendType>,
    envElfReports: Map<String, ElfInspectionReport>,
    selectedVmId: String?,
    buildProotArgvPreview: (VmConfig) -> List<String>,
    onSelectVm: (String?) -> Unit,
    onCreateVmClick: () -> Unit,
    onStartEnvironment: (VmConfig) -> Unit,
    onStopEnvironment: (VmConfig, Boolean) -> Unit,
    onRestartVm: (VmConfig) -> Unit,
    onResizeDisk: (VmConfig, Int) -> Unit,
    onDeleteVm: (VmConfig) -> Unit,
    onExportConfig: (VmConfig) -> Unit,
    onOpenTerminal: (VmConfig) -> Unit,
    onPrepareRootfs: (VmConfig) -> Unit,
    onInspectElf: (VmConfig) -> Unit,
    onChangeUserspaceBackend: (String, UserspaceBackendType) -> Unit,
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
                title = "Linux Environment Manager",
                subtitle = "${vms.size} configured · PRoot userspace on shared Android kernel",
                trailing = {
                    Button(
                        onClick = onCreateVmClick,
                        modifier = Modifier.testTag("vm_manager_create_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Env")
                    }
                },
            )
        }

        if (vms.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Rounded.Dns,
                    title = "No Linux environments yet",
                    description = "Create an isolated ARM64 Linux environment (Alpine minirootfs recommended first) using PRoot on the shared Android kernel — no root, AVF, or pKVM required.",
                    action = {
                        Button(
                            onClick = onCreateVmClick,
                            modifier = Modifier.testTag("vm_empty_create_btn"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create Environment")
                        }
                    },
                )
            }
        } else {
            items(vms, key = { it.id }) { vm ->
                val expanded = selectedVmId == vm.id
                val vmLogs = logs.filter { it.vmId == vm.id }.take(5)
                val activeProcess = runningProcesses.firstOrNull { it.envId == vm.id && it.isAlive }
                val isRunning = activeProcess != null || vm.status == VmStatus.RUNNING
                val selectedBackend = envBackends[vm.id] ?: UserspaceBackendType.PROOT
                val libcLabel = if (vm.distroId.contains("alpine", ignoreCase = true)) LibcType.MUSL.label else LibcType.GLIBC.label
                val initStrategy = if (vm.distroId.contains("alpine", ignoreCase = true)) InitStrategy.OPENRC else InitStrategy.DIRECT_SHELL
                val elfReport = envElfReports[vm.id]
                val prootReady = userspaceCompat?.prootExecutable == true
                val rootfsReady = vm.rootfsPreparedPath != null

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
                                text = "${vm.distroName} · ${selectedBackend.shortLabel} · $libcLabel · ${initStrategy.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        if (activeProcess != null) {
                            StatusCodePill(status = "ACTIVE")
                        } else {
                            VmStatusPill(status = vm.status)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (activeProcess != null) "PID ${activeProcess.pid}" else "Shared Kernel",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.primary,
                        )
                        Text("·", color = cs.onSurfaceVariant)
                        Text(
                            text = "Storage: ${vm.diskSizeGb} GB",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurface,
                        )
                        Text("·", color = cs.onSurfaceVariant)
                        Text(
                            text = "AVF: Not required",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = sem.success,
                        )
                    }

                    // Explicit RootFS & Host Compatibility pills
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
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
                            text = "RootFS: ${vm.rootfsStatus.label}",
                            color = rootfsColor,
                            containerColor = rootfsBg,
                        )
                        StatusPill(
                            text = if (prootReady) "PRoot: Ready" else "PRoot: Not bundled",
                            color = if (prootReady) sem.success else sem.warning,
                            containerColor = if (prootReady) sem.successContainer else sem.warningContainer,
                        )
                    }

                    if (!prootReady && selectedBackend == UserspaceBackendType.PROOT) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = sem.warningContainer,
                            border = BorderStroke(1.dp, sem.warning.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                text = "Host Compatibility: PRoot native binary is not bundled in this build yet. RootFS extraction and ELF inspection work now; bundle ARM64 libproot.so (docs/PROOT_INTEGRATION.md) to launch live shells.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurface,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }

                    if (selectedBackend == UserspaceBackendType.NATIVE_DIRECT) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = sem.infoContainer,
                            border = BorderStroke(1.dp, sem.info.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                text = "Native Direct Runtime (Phase 5 research target) — does not launch unimplemented stubs. Select PRoot for the primary userspace backend.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurface,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }

                    elfReport?.let { elf ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cs.surfaceContainerLowest,
                            border = BorderStroke(1.dp, cs.outlineVariant),
                        ) {
                            Text(
                                text = "ELF: ${elf.fileName} · ${elf.architecture} · ${elf.libcType.label} · ${elf.compatibilityTier.label}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = cs.primary,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    // Primary Environment Lifecycle Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isRunning) {
                            Button(
                                onClick = { onStopEnvironment(vm, false) },
                                modifier = Modifier.weight(1f).testTag("vm_stop_${vm.id}"),
                                colors = ButtonDefaults.buttonColors(containerColor = sem.warning),
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stop Environment")
                            }
                            OutlinedButton(
                                onClick = { onStopEnvironment(vm, true) },
                                modifier = Modifier.testTag("vm_force_stop_${vm.id}"),
                            ) {
                                Text("Kill")
                            }
                        } else {
                            Button(
                                onClick = { onStartEnvironment(vm) },
                                enabled = rootfsReady && prootReady && selectedBackend == UserspaceBackendType.PROOT,
                                modifier = Modifier.weight(1f).testTag("vm_start_${vm.id}"),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    when {
                                        !rootfsReady -> "Prepare RootFS"
                                        !prootReady -> "PRoot Missing"
                                        selectedBackend != UserspaceBackendType.PROOT -> "Phase 5 Stub"
                                        else -> "Start Environment"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onRestartVm(vm) },
                                enabled = rootfsReady && prootReady,
                                modifier = Modifier.testTag("vm_restart_${vm.id}"),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Restart environment", modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(
                            onClick = { onOpenTerminal(vm) },
                            modifier = Modifier.testTag("vm_terminal_${vm.id}"),
                        ) {
                            Icon(Icons.Outlined.Terminal, contentDescription = "Open shell session", modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { deleteCandidate = vm },
                            modifier = Modifier.testTag("vm_delete_${vm.id}"),
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete environment", tint = cs.error, modifier = Modifier.size(20.dp))
                        }
                    }

                    AnimatedVisibility(visible = expanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(color = cs.outlineVariant)

                            Text(
                                text = "Userspace Backend",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                UserspaceBackendType.entries.forEach { bt ->
                                    FilterChip(
                                        selected = selectedBackend == bt,
                                        onClick = { onChangeUserspaceBackend(vm.id, bt) },
                                        label = {
                                            Text(
                                                bt.shortLabel,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        },
                                        modifier = Modifier.weight(1f).testTag("env_backend_${bt.name.lowercase()}_${vm.id}"),
                                    )
                                }
                            }

                            // RootFS & ELF Controls
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onPrepareRootfs(vm) },
                                    enabled = !vm.rootfsPath.isNullOrBlank(),
                                    modifier = Modifier.weight(1f).testTag("vm_prepare_rootfs_${vm.id}"),
                                ) {
                                    Text("Prepare RootFS", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { onInspectElf(vm) },
                                    modifier = Modifier.weight(1f).testTag("vm_inspect_elf_${vm.id}"),
                                ) {
                                    Text("Inspect ELF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            DetailLine("Environment ID", vm.id)
                            DetailLine("RootFS Archive", vm.rootfsPath ?: "Not downloaded")
                            vm.rootfsPreparedPath?.let { DetailLine("Extracted RootFS Dir", it) }
                            DetailLine("RootFS Storage File (Preserved)", "${vm.diskPath} (${vm.diskSizeGb} GB ${vm.diskFormat.extension})")
                            DetailLine("Runtime Compatibility", "Shared Android Kernel (${userspaceCompat?.hostKernel?.osVersion ?: "probing"})")
                            DetailLine("Host Compatibility", "No root · No AVF/pKVM required · PRoot -0 fake root only")
                            DetailLine("Init Strategy", "${initStrategy.label} — ${initStrategy.notes}")
                            DetailLine("Networking", "Android host TCP/UDP/DNS bridge (NET_ADMIN unsupported)")

                            // Sanitized PRoot argv diagnostic preview
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "PRoot Argv Preview (Read-Only Diagnostic)",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = sem.terminalBg,
                                border = BorderStroke(1.dp, sem.terminalBorder),
                            ) {
                                Text(
                                    text = buildProotArgvPreview(vm).joinToString(" "),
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
                                    Text("Resize Storage")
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
                                    text = "Recent Environment Logs",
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
        title = { Text("Create Linux Environment") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Environment Name") },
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
                Text("Create Environment")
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
