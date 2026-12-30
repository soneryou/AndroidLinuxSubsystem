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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.androidlinux.subsystem.core.model.ChecksumStatus
import org.androidlinux.subsystem.core.model.DistroCatalogItem
import org.androidlinux.subsystem.core.model.IsoRecord
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.EmptyStatePanel
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.components.formatBytes
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun IsoManagerScreen(
    isos: List<IsoRecord>,
    catalog: List<DistroCatalogItem>,
    onImportIsoClick: () -> Unit,
    onVerifyIso: (IsoRecord, String?) -> Unit,
    onDeleteIso: (IsoRecord) -> Unit,
    onBrowseDistros: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    var verifyTarget by remember { mutableStateOf<IsoRecord?>(null) }
    var expectedSha by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                title = "ISO Manager",
                subtitle = "Zero-permission SAF import · ISO9660 & SHA-256 inspection",
                trailing = {
                    Button(
                        onClick = onImportIsoClick,
                        modifier = Modifier.testTag("iso_import_btn"),
                    ) {
                        Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import")
                    }
                },
            )
        }

        item {
            AlsCard(
                containerColor = sem.warningContainer.copy(alpha = 0.45f),
                borderColor = sem.warning.copy(alpha = 0.35f),
            ) {
                Text(
                    text = "ISO Boot Compatibility Note",
                    style = MaterialTheme.typography.titleSmall,
                    color = sem.warning,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Passing a raw ISO file directly to crosvm is not universally supported across ARM64 distributions. Most guests require extracting the ARM64 kernel and initrd from the ISO before booting the installer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurface,
                )
            }
        }

        if (isos.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.Album,
                    title = "No local ISO images imported",
                    description = "Select an ARM64 ISO file through Android's Storage Access Framework to inspect its ISO9660 Volume Descriptor, El Torito boot record, and SHA-256 checksum.",
                    action = {
                        Button(
                            onClick = onImportIsoClick,
                            modifier = Modifier.testTag("iso_empty_import_btn"),
                        ) {
                            Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import Local ISO")
                        }
                    },
                )
            }
        } else {
            items(isos, key = { it.id }) { iso ->
                val (badgeFg, badgeBg) = when (iso.checksumStatus) {
                    ChecksumStatus.VERIFIED -> sem.success to sem.successContainer
                    ChecksumStatus.COMPUTED -> sem.info to sem.infoContainer
                    ChecksumStatus.MISMATCH -> cs.error to cs.errorContainer
                    ChecksumStatus.VERIFYING -> sem.warning to sem.warningContainer
                    ChecksumStatus.UNVERIFIED -> cs.onSurfaceVariant to cs.surfaceContainerHighest
                }

                AlsCard(modifier = Modifier.testTag("iso_card_${iso.id}")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = iso.fileName,
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${formatBytes(iso.sizeBytes)} · ${iso.detectedArch}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = cs.onSurfaceVariant,
                            )
                        }
                        StatusPill(text = iso.checksumStatus.label, color = badgeFg, containerColor = badgeBg)
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "ISO9660: ${if (iso.isIso9660) "Valid (CD001)" else "Invalid / Raw"} · El Torito: ${if (iso.hasElToritoBootRecord) "Present" else "Absent"}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (iso.isIso9660) sem.success else sem.warning,
                    )
                    Text(
                        text = "Volume ID: ${iso.volumeId} · System: ${iso.systemId}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    iso.sha256?.let { hash ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "SHA-256: $hash",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                expectedSha = iso.expectedSha256.orEmpty()
                                verifyTarget = iso
                            },
                            modifier = Modifier.weight(1f).testTag("iso_verify_${iso.id}"),
                        ) {
                            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Verify SHA-256")
                        }
                        IconButton(
                            onClick = { onDeleteIso(iso) },
                            modifier = Modifier.testTag("iso_delete_${iso.id}"),
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove ISO record", tint = cs.error, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Official ISO Targets",
                subtitle = "ARM64 images available through the Distro Catalog",
                trailing = {
                    TextButton(onClick = onBrowseDistros) { Text("Open Catalog") }
                },
            )
        }

        items(catalog.filter { it.imageFormat.contains("ISO", ignoreCase = true) }, key = { "iso_target_${it.id}" }) { distro ->
            AlsCard(containerColor = cs.surfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${distro.name} ${distro.version}",
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                        )
                        Text(
                            text = "${distro.downloadSizeLabel} · https://${distro.officialMirrorHost}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    StatusPill(text = "Untested HW", color = cs.onSurfaceVariant, containerColor = cs.surfaceContainerHighest)
                }
            }
        }
    }

    verifyTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { verifyTarget = null },
            title = { Text("Verify ISO Checksum") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Compute SHA-256 for '${target.fileName}'. Optionally paste the official 64-hex digest from upstream SHA256SUMS.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = expectedSha,
                        onValueChange = { expectedSha = it },
                        label = { Text("Expected SHA-256 (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("iso_expected_sha_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onVerifyIso(target, expectedSha.ifBlank { null })
                        verifyTarget = null
                    },
                    modifier = Modifier.testTag("iso_verify_confirm_btn"),
                ) {
                    Text("Run SHA-256")
                }
            },
            dismissButton = {
                TextButton(onClick = { verifyTarget = null }) { Text("Cancel") }
            },
        )
    }
}
