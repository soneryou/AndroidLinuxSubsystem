// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.androidlinux.subsystem.core.data.ThemePreference
import org.androidlinux.subsystem.core.model.VmConfig
import org.androidlinux.subsystem.ui.screens.CompatibilityScreen
import org.androidlinux.subsystem.ui.screens.CreateVmDialog
import org.androidlinux.subsystem.ui.screens.DashboardScreen
import org.androidlinux.subsystem.ui.screens.DesktopDisplayScreen
import org.androidlinux.subsystem.ui.screens.DistroManagerScreen
import org.androidlinux.subsystem.ui.screens.FilesBridgeScreen
import org.androidlinux.subsystem.ui.screens.IsoManagerScreen
import org.androidlinux.subsystem.ui.screens.SettingsScreen
import org.androidlinux.subsystem.ui.screens.TerminalScreen
import org.androidlinux.subsystem.ui.screens.VmManagerScreen
import org.androidlinux.subsystem.ui.theme.AndroidLinuxSubsystemTheme

private data class NavTab(
    val destination: AppDestination,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val primaryTabs = listOf(
    NavTab(AppDestination.Home, "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    NavTab(AppDestination.Distros, "Distros", Icons.Filled.Layers, Icons.Outlined.Layers, "nav_distros"),
    NavTab(AppDestination.Vms, "Envs", Icons.Filled.Dns, Icons.Outlined.Dns, "nav_vms"),
    NavTab(AppDestination.Terminal, "Term", Icons.Filled.Terminal, Icons.Outlined.Terminal, "nav_terminal"),
    NavTab(AppDestination.Files, "Files", Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen, "nav_files"),
    NavTab(AppDestination.Settings, "More", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings"),
)

private val railTabs = primaryTabs.dropLast(1) + listOf(
    NavTab(AppDestination.DesktopDisplay, "Desktop", Icons.Filled.DesktopWindows, Icons.Outlined.DesktopWindows, "nav_desktop"),
    primaryTabs.last(),
)

@Composable
fun AndroidLinuxSubsystemApp(viewModel: AlsViewModel) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
    val userspaceCompat by viewModel.userspaceCompat.collectAsStateWithLifecycle()
    val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
    val runningProcesses by viewModel.runningProcesses.collectAsStateWithLifecycle()
    val sharedFiles by viewModel.sharedFiles.collectAsStateWithLifecycle()
    val envBackends by viewModel.envBackends.collectAsStateWithLifecycle()
    val envElfReports by viewModel.envElfReports.collectAsStateWithLifecycle()
    val notificationBridgeEnabled by viewModel.notificationBridgeEnabled.collectAsStateWithLifecycle()
    val clipboardBridgeEnabled by viewModel.clipboardBridgeEnabled.collectAsStateWithLifecycle()
    val storageSummary by viewModel.storageSummary.collectAsStateWithLifecycle()
    val vms by viewModel.vms.collectAsStateWithLifecycle()
    val isos by viewModel.isos.collectAsStateWithLifecycle()
    val distroInstalls by viewModel.distroInstalls.collectAsStateWithLifecycle()
    val recentLogs by viewModel.recentLogs.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val terminalSessions by viewModel.terminalSessions.collectAsStateWithLifecycle()
    val activeTerminalId by viewModel.activeTerminalId.collectAsStateWithLifecycle()
    val activeDownloadIds by viewModel.activeDownloadIds.collectAsStateWithLifecycle()
    val activeDestination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val selectedVmId by viewModel.selectedVmIdForDetail.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

    val isDark = when (prefs.theme) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }

    var showCreateVmDialog by remember { mutableStateOf(false) }
    var createVmInitialDistroId by remember { mutableStateOf<String?>(null) }
    var exportTargetVm by remember { mutableStateOf<VmConfig?>(null) }
    var kernelTargetVm by remember { mutableStateOf<VmConfig?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeSnackbar()
        }
    }

    // Zero-permission Android SAF launchers
    val isoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importIso(uri)
            viewModel.navigateTo(AppDestination.IsoManager)
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val vm = exportTargetVm
        if (uri != null && vm != null) {
            viewModel.exportVmConfig(vm, uri)
        }
        exportTargetVm = null
    }

    val kernelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val vm = kernelTargetVm
        if (uri != null && vm != null) {
            viewModel.importKernel(vm, uri)
        }
        kernelTargetVm = null
    }

    val sharedFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importSharedFile(uri)
        }
    }

    AndroidLinuxSubsystemTheme(darkTheme = isDark) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val isSecondaryScreen = activeDestination is AppDestination.DesktopDisplay ||
                activeDestination is AppDestination.Compatibility

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && !isSecondaryScreen) {
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            primaryTabs.forEach { tab ->
                                val selected = activeDestination == tab.destination
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.navigateTo(tab.destination) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail && !isSecondaryScreen) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            railTabs.forEach { tab ->
                                val selected = activeDestination == tab.destination
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.navigateTo(tab.destination) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (activeDestination) {
                            AppDestination.Home -> DashboardScreen(
                                capabilities = capabilities,
                                userspaceCompat = userspaceCompat,
                                bridgeStatus = bridgeStatus,
                                runningProcesses = runningProcesses,
                                storageSummary = storageSummary,
                                vms = vms,
                                catalog = viewModel.catalog,
                                recentLogs = recentLogs,
                                isRefreshing = isRefreshing,
                                onRefresh = { viewModel.refreshSystemState() },
                                onNavigate = { viewModel.navigateTo(it) },
                                onCreateVmQuick = {
                                    createVmInitialDistroId = "alpine-arm64"
                                    showCreateVmDialog = true
                                },
                                onOpenVm = { vm ->
                                    viewModel.selectVmDetail(vm.id)
                                    viewModel.navigateTo(AppDestination.Vms)
                                },
                            )

                            AppDestination.Distros -> DistroManagerScreen(
                                catalog = viewModel.catalog,
                                installs = distroInstalls,
                                activeDownloadIds = activeDownloadIds,
                                onDownloadOrResume = { viewModel.startOrResumeDownload(it) },
                                onCancelDownload = { viewModel.cancelDownload(it) },
                                onVerify = { d, hash -> viewModel.verifyDownloadedDistro(d, hash) },
                                onRemove = { viewModel.removeDistroInstall(it) },
                                onCreateVmFromDistro = { d ->
                                    createVmInitialDistroId = d.id
                                    showCreateVmDialog = true
                                },
                            )

                            AppDestination.Vms -> VmManagerScreen(
                                vms = vms,
                                catalog = viewModel.catalog,
                                isos = isos,
                                logs = recentLogs,
                                capabilities = capabilities,
                                userspaceCompat = userspaceCompat,
                                runningProcesses = runningProcesses,
                                envBackends = envBackends,
                                envElfReports = envElfReports,
                                selectedVmId = selectedVmId,
                                buildProotArgvPreview = { vm -> viewModel.buildProotArgvPreview(vm) },
                                onSelectVm = { viewModel.selectVmDetail(it) },
                                onCreateVmClick = {
                                    createVmInitialDistroId = "alpine-arm64"
                                    showCreateVmDialog = true
                                },
                                onStartEnvironment = { viewModel.startUserspaceShell(it) },
                                onStopEnvironment = { vm, force -> viewModel.stopUserspaceEnv(vm, force) },
                                onRestartVm = { viewModel.startUserspaceShell(it) },
                                onResizeDisk = { vm, size -> viewModel.resizeVmDisk(vm, size) },
                                onDeleteVm = { viewModel.deleteVm(it) },
                                onExportConfig = { vm ->
                                    exportTargetVm = vm
                                    exportJsonLauncher.launch("${vm.id}-config.json")
                                },
                                onOpenTerminal = { vm ->
                                    viewModel.createTerminalSession(vm)
                                    viewModel.navigateTo(AppDestination.Terminal)
                                },
                                onPrepareRootfs = { vm -> viewModel.prepareUserspaceRootfs(vm) },
                                onInspectElf = { vm -> viewModel.inspectEnvElf(vm) },
                                onChangeUserspaceBackend = { envId, bt -> viewModel.setUserspaceBackend(envId, bt) },
                                onChangeBackend = { vm, backend -> viewModel.changeVmBackend(vm, backend) },
                            )

                            AppDestination.Terminal -> TerminalScreen(
                                sessions = terminalSessions,
                                activeSessionId = activeTerminalId,
                                onSelectSession = { viewModel.selectTerminalSession(it) },
                                onCreateSession = { viewModel.createTerminalSession(null) },
                                onCloseSession = { viewModel.closeTerminalSession(it) },
                                onSubmitInput = { viewModel.submitTerminalInput(it) },
                                onClearBuffer = { viewModel.clearActiveTerminal() },
                                onOpenCompatibility = { viewModel.navigateTo(AppDestination.Compatibility) },
                            )

                            AppDestination.Files -> FilesBridgeScreen(
                                sharedStoragePath = viewModel.sharedStoragePath,
                                sharedFiles = sharedFiles,
                                bridgeStatus = bridgeStatus,
                                procSysPolicy = viewModel.procSysPolicy,
                                onImportSharedFile = { sharedFilePickerLauncher.launch(arrayOf("*/*")) },
                                onDeleteSharedFile = { viewModel.deleteSharedFile(it) },
                                onReadClipboard = { viewModel.readClipboardToMessage() },
                                onWriteClipboardTest = { viewModel.writeClipboardTest(it) },
                                onOpenIsoManager = { viewModel.navigateTo(AppDestination.IsoManager) },
                            )

                            AppDestination.IsoManager -> IsoManagerScreen(
                                isos = isos,
                                catalog = viewModel.catalog,
                                onImportIsoClick = {
                                    isoPickerLauncher.launch(arrayOf("application/octet-stream", "application/x-iso9660-image", "*/*"))
                                },
                                onVerifyIso = { iso, hash -> viewModel.verifyIso(iso, hash) },
                                onDeleteIso = { viewModel.deleteIso(it) },
                                onBrowseDistros = { viewModel.navigateTo(AppDestination.Distros) },
                            )

                            AppDestination.Settings -> SettingsScreen(
                                preferences = prefs,
                                capabilities = capabilities,
                                storageSummary = storageSummary,
                                auditLogs = auditLogs,
                                notificationBridgeEnabled = notificationBridgeEnabled,
                                clipboardBridgeEnabled = clipboardBridgeEnabled,
                                onToggleNotificationBridge = { viewModel.toggleNotificationBridge(it) },
                                onToggleClipboardBridge = { viewModel.toggleClipboardBridge(it) },
                                onUpdateTheme = { viewModel.updateTheme(it) },
                                onUpdateDefaults = { r, c, p -> viewModel.updateDefaults(r, c, p) },
                                onUpdateGuards = { t, b, d -> viewModel.updateGuards(t, b, d) },
                                onClearLogs = { viewModel.clearLogs() },
                                onOpenCompatibility = { viewModel.navigateTo(AppDestination.Compatibility) },
                                onShowMessage = { viewModel.showMessage(it) },
                            )

                            AppDestination.DesktopDisplay -> DesktopDisplayScreen(
                                capabilities = capabilities,
                                onBack = { viewModel.navigateTo(AppDestination.Home) },
                            )

                            AppDestination.Compatibility -> CompatibilityScreen(
                                userspaceCompat = userspaceCompat,
                                capabilities = capabilities,
                                isRefreshing = isRefreshing,
                                onRefresh = { viewModel.refreshSystemState() },
                                onBack = { viewModel.navigateTo(AppDestination.Home) },
                            )
                        }
                    }
                }
            }
        }

        if (showCreateVmDialog) {
            CreateVmDialog(
                catalog = viewModel.catalog,
                isos = isos,
                capabilities = capabilities,
                initialDistroId = createVmInitialDistroId,
                defaultRamMb = prefs.defaultRamMb,
                defaultCpuCores = prefs.defaultCpuCores,
                preferProtectedVm = prefs.preferProtectedVm,
                onDismiss = { showCreateVmDialog = false },
                onCreate = { name, distro, mode, ramMb, cpuCores, diskSizeGb, diskFormat, networkMode, displayMode, res, audio, clip, isoId, kernel, initrd ->
                    viewModel.createVm(
                        name = name,
                        distro = distro,
                        mode = mode,
                        ramMb = ramMb,
                        cpuCores = cpuCores,
                        diskSizeGb = diskSizeGb,
                        diskFormat = diskFormat,
                        networkMode = networkMode,
                        displayMode = displayMode,
                        displayResolution = res,
                        audioEnabled = audio,
                        clipboardEnabled = clip,
                        isoId = isoId,
                        kernelPath = kernel,
                        initrdPath = initrd,
                    ) { ok ->
                        if (ok) {
                            showCreateVmDialog = false
                            viewModel.navigateTo(AppDestination.Vms)
                        }
                    }
                },
            )
        }
    }
}
