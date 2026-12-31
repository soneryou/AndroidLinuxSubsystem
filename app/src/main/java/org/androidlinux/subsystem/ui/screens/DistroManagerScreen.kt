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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.androidlinux.subsystem.core.model.DistroCatalogItem
import org.androidlinux.subsystem.core.model.DistroDownloadProgress
import org.androidlinux.subsystem.core.model.DistroInstallState
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.components.formatBytes
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun DistroManagerScreen(
    catalog: List<DistroCatalogItem>,
    installs: Map<String, DistroDownloadProgress>,
    activeDownloadIds: Set<String>,
    onDownloadOrResume: (DistroCatalogItem) -> Unit,
    onCancelDownload: (DistroCatalogItem) -> Unit,
    onVerify: (DistroCatalogItem, String?) -> Unit,
    onRemove: (DistroCatalogItem) -> Unit,
    onCreateVmFromDistro: (DistroCatalogItem) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    var verifyTarget by remember { mutableStateOf<DistroCatalogItem?>(null) }
    var expectedHashInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                title = "Distribution Catalog",
                subtitle = "Official ARM64 / AArch64 HTTPS mirrors · SHA-256 verified",
            )
        }

        item {
            AlsCard(
                containerColor = sem.infoContainer.copy(alpha = 0.55f),
                borderColor = sem.info.copy(alpha = 0.35f),
            ) {
                Text(
                    text = "Linux Userspace Mode — Shared Android Kernel",
                    style = MaterialTheme.typography.titleSmall,
                    color = sem.info,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Alpine Linux ARM64 (musl minirootfs) is prioritized #1 for PRoot userspace environments — no root, AVF, or pKVM required. Debian, Ubuntu, Arch, and Fedora keep isolated glibc rootfs layouts. No image is claimed as tested on physical ITEL A666LN hardware yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurface,
                )
            }
        }

        items(catalog, key = { it.id }) { distro ->
            val progress = installs[distro.id]
            val isDownloading = distro.id in activeDownloadIds || progress?.state == DistroInstallState.DOWNLOADING
            val state = when {
                isDownloading -> DistroInstallState.DOWNLOADING
                else -> progress?.state ?: DistroInstallState.AVAILABLE
            }
            val monogram = distro.name.take(2).uppercase()
            val accent = when {
                distro.id.startsWith("alpine") -> cs.primary
                distro.id.startsWith("ubuntu") -> sem.warning
                distro.id.startsWith("debian") -> cs.error
                distro.id.startsWith("fedora") -> cs.secondary
                else -> sem.info
            }

            AlsCard(modifier = Modifier.testTag("distro_card_${distro.id}")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = monogram,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = accent,
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = distro.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = state.label,
                                color = when (state) {
                                    DistroInstallState.INSTALLED -> sem.success
                                    DistroInstallState.DOWNLOADING, DistroInstallState.VERIFYING -> sem.info
                                    DistroInstallState.PAUSED -> sem.warning
                                    DistroInstallState.FAILED -> cs.error
                                    DistroInstallState.AVAILABLE -> cs.onSurfaceVariant
                                },
                                containerColor = when (state) {
                                    DistroInstallState.INSTALLED -> sem.successContainer
                                    DistroInstallState.DOWNLOADING, DistroInstallState.VERIFYING -> sem.infoContainer
                                    DistroInstallState.PAUSED -> sem.warningContainer
                                    DistroInstallState.FAILED -> cs.errorContainer
                                    DistroInstallState.AVAILABLE -> cs.surfaceContainerHighest
                                },
                            )
                        }

                        Text(
                            text = "${distro.version} · ${distro.packageManager} · ${distro.imageFormat}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = distro.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Spec Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpecChip(label = distro.architecture, modifier = Modifier.weight(1f))
                    SpecChip(label = distro.downloadSizeLabel, modifier = Modifier.weight(1.3f))
                    SpecChip(label = "${distro.recommendedRamMb} MB RAM", modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpecChip(label = "Min ${distro.minStorageMb} MB disk", modifier = Modifier.weight(1f))
                    SpecChip(
                        label = if (distro.isPocPriority) "PoC Priority" else "Untested HW",
                        modifier = Modifier.weight(1f),
                    )
                }

                // Mirror & Checksum Details
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Mirror: https://${distro.officialMirrorHost}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                AnimatedVisibility(visible = isDownloading || state == DistroInstallState.VERIFYING) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        val total = (progress?.totalBytes ?: distro.estimatedBytes).coerceAtLeast(1L)
                        val done = progress?.bytesDownloaded ?: 0L
                        val fraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        if (state == DistroInstallState.VERIFYING) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Computing SHA-256 integrity digest...",
                                style = MaterialTheme.typography.labelSmall,
                                color = sem.info,
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${formatBytes(done)} / ${formatBytes(total)} (${(fraction * 100).toInt()}%)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }

                progress?.computedSha256?.let { sha ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${if (progress.checksumVerified) "Verified SHA-256" else "Computed SHA-256"}: ${sha.take(24)}...",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (progress.checksumVerified) sem.success else cs.onSurfaceVariant,
                    )
                }

                progress?.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state == DistroInstallState.FAILED) cs.error else sem.warning,
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        isDownloading -> {
                            OutlinedButton(
                                onClick = { onCancelDownload(distro) },
                                modifier = Modifier.weight(1f).testTag("distro_pause_${distro.id}"),
                            ) {
                                Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pause")
                            }
                        }
                        state == DistroInstallState.PAUSED -> {
                            Button(
                                onClick = { onDownloadOrResume(distro) },
                                modifier = Modifier.weight(1f).testTag("distro_resume_${distro.id}"),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Resume")
                            }
                            IconButton(
                                onClick = { onRemove(distro) },
                                modifier = Modifier.testTag("distro_discard_${distro.id}"),
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Cancel and remove partial download", modifier = Modifier.size(20.dp))
                            }
                        }
                        state == DistroInstallState.INSTALLED -> {
                            Button(
                                onClick = { onCreateVmFromDistro(distro) },
                                modifier = Modifier.weight(1f).testTag("distro_create_vm_${distro.id}"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create Env")
                            }
                            IconButton(
                                onClick = {
                                    expectedHashInput = progress?.expectedSha256.orEmpty()
                                    verifyTarget = distro
                                },
                                modifier = Modifier.testTag("distro_verify_${distro.id}"),
                            ) {
                                Icon(Icons.Outlined.VerifiedUser, contentDescription = "Verify SHA-256", modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = { onRemove(distro) },
                                modifier = Modifier.testTag("distro_remove_${distro.id}"),
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Remove image", tint = cs.error, modifier = Modifier.size(20.dp))
                            }
                        }
                        else -> {
                            Button(
                                onClick = { onDownloadOrResume(distro) },
                                modifier = Modifier.weight(1f).testTag("distro_download_${distro.id}"),
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download")
                            }
                            OutlinedButton(
                                onClick = { onCreateVmFromDistro(distro) },
                                modifier = Modifier.testTag("distro_new_vm_${distro.id}"),
                            ) {
                                Text("New Env")
                            }
                        }
                    }
                }
            }
        }
    }

    verifyTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { verifyTarget = null },
            title = { Text("Verify ${target.name} SHA-256") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Leave blank to recompute the local file's SHA-256 digest, or paste an official 64-character hex checksum to compare.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = expectedHashInput,
                        onValueChange = { expectedHashInput = it },
                        label = { Text("Expected SHA-256 (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("distro_verify_hash_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onVerify(target, expectedHashInput.ifBlank { null })
                        verifyTarget = null
                    },
                    modifier = Modifier.testTag("distro_verify_confirm_btn"),
                ) {
                    Text("Verify")
                }
            },
            dismissButton = {
                TextButton(onClick = { verifyTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SpecChip(label: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}
