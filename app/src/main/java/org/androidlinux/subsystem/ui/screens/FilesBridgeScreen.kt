// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.androidlinux.subsystem.runtime.model.BridgeStatus
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.EmptyStatePanel
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusCodePill
import org.androidlinux.subsystem.ui.components.formatBytes
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import java.io.File

@Composable
fun FilesBridgeScreen(
    sharedStoragePath: String,
    sharedFiles: List<File>,
    bridgeStatus: BridgeStatus?,
    procSysPolicy: List<Pair<String, String>>,
    onImportSharedFile: () -> Unit,
    onDeleteSharedFile: (File) -> Unit,
    onReadClipboard: () -> Unit,
    onWriteClipboardTest: (String) -> Unit,
    onOpenIsoManager: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                title = "Files & Host Bridges",
                subtitle = "SAF-confined /mnt/shared storage & Android API bridges",
                trailing = {
                    Button(
                        onClick = onImportSharedFile,
                        modifier = Modifier.testTag("files_import_btn"),
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import")
                    }
                },
            )
        }

        // Shared Directory Card
        item {
            AlsCard(containerColor = cs.surfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("App-Confined Shared Folder", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Host: $sharedStoragePath\nGuest bind: /mnt/shared (PRoot)",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurfaceVariant,
                        )
                    }
                    StatusCodePill(status = if (bridgeStatus?.storageReady == true) "READY" else "WARN")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Files are copied via the zero-permission Android Storage Access Framework (SAF). Broad external storage permissions are never requested.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenIsoManager,
                    modifier = Modifier.testTag("files_open_iso_btn"),
                ) {
                    Icon(Icons.Outlined.Album, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Legacy ISO Library")
                }
            }
        }

        // Shared Files List
        item {
            SectionHeader(
                title = "Shared Files (${sharedFiles.size})",
                subtitle = "Accessible inside Linux environments at /mnt/shared",
            )
        }

        if (sharedFiles.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.FolderOpen,
                    title = "No shared files yet",
                    description = "Import scripts, configs, or datasets via Android SAF to share them safely with your Linux userspace environments.",
                    action = {
                        Button(
                            onClick = onImportSharedFile,
                            modifier = Modifier.testTag("files_empty_import_btn"),
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import File via SAF")
                        }
                    },
                )
            }
        } else {
            items(sharedFiles, key = { it.absolutePath }) { file ->
                AlsCard(containerColor = cs.surfaceContainer) {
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
                                imageVector = Icons.Outlined.InsertDriveFile,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${formatBytes(file.length())} · /mnt/shared/${file.name}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = { onDeleteSharedFile(file) },
                            modifier = Modifier.testTag("files_delete_${file.name}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Delete shared file ${file.name}",
                                tint = cs.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        // Android API Bridge Status Cards
        item {
            SectionHeader(
                title = "Android Host API Bridges",
                subtitle = "Real host service states under normal Android permissions",
            )
        }

        item {
            BridgeRowCard(
                title = "Storage Bridge (SAF)",
                status = if (bridgeStatus?.storageReady == true) "READY" else "WARN",
                detail = "Confined directory files/linux/shared/ mapped to /mnt/shared. Never exposes arbitrary /sdcard paths without user selection.",
            )
        }
        item {
            BridgeRowCard(
                title = "Network Bridge (${bridgeStatus?.networkTransport ?: "Probing"})",
                status = if (bridgeStatus?.networkOnline == true) "READY" else "WARN",
                detail = "Uses Android host TCP/UDP/DNS stack directly. Raw sockets, iptables, and CAP_NET_ADMIN are restricted by the Android sandbox.",
            )
        }
        item {
            AlsCard(containerColor = cs.surfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Clipboard Bridge", style = MaterialTheme.typography.titleSmall)
                    StatusCodePill(status = if (bridgeStatus?.clipboardReady == true) "READY" else "WARN")
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Reads and writes plain text via Android ClipboardManager when triggered explicitly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onReadClipboard,
                        modifier = Modifier.weight(1f).testTag("bridge_clipboard_read_btn"),
                    ) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Read", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onWriteClipboardTest("uname -m && cat /etc/os-release") },
                        modifier = Modifier.weight(1f).testTag("bridge_clipboard_copy_btn"),
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy Probe", maxLines = 1)
                    }
                }
            }
        }
        item {
            BridgeRowCard(
                title = "Audio Bridge (AudioTrack / Mic)",
                status = if (bridgeStatus?.audioOutputReady == true) "READY" else "PARTIAL",
                detail = "Playback: ${if (bridgeStatus?.audioOutputReady == true) "AudioTrack available" else "Unavailable"} · Input (RECORD_AUDIO): ${if (bridgeStatus?.audioInputGranted == true) "Granted" else "Off (opt-in in Settings)"}.",
            )
        }
        item {
            BridgeRowCard(
                title = "Notification & Lifecycle Bridge",
                status = if (bridgeStatus?.foregroundServiceReady == true) "ACTIVE" else "INFO",
                detail = "Foreground Service (specialUse) ready · POST_NOTIFICATIONS: ${if (bridgeStatus?.notificationPermissionGranted == true) "Granted" else "Not granted"} · Bridge toggle: ${if (bridgeStatus?.notificationsEnabled == true) "On" else "Off"}.",
            )
        }

        // Virtual /proc and /sys Policy Table
        item {
            SectionHeader(
                title = "/proc, /sys & /dev Sandbox Policy",
                subtitle = "Honest visibility inside PRoot on Android 13+",
            )
        }

        items(procSysPolicy, key = { it.first }) { (path, policy) ->
            AlsCard(containerColor = cs.surfaceContainerLow) {
                Text(
                    text = path,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = cs.primary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = policy,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BridgeRowCard(
    title: String,
    status: String,
    detail: String,
) {
    AlsCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            StatusCodePill(status = status)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
