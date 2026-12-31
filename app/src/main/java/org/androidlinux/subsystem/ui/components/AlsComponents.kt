// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.androidlinux.subsystem.core.model.CheckStatus
import org.androidlinux.subsystem.core.model.CompatibilityLevel
import org.androidlinux.subsystem.core.model.VmStatus
import org.androidlinux.subsystem.runtime.model.CompatibilityTier
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun AlsCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content,
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    showDot: Boolean = true,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                ),
                color = color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun VmStatusPill(status: VmStatus, modifier: Modifier = Modifier) {
    val sem = LocalAlsSemantics.current
    val cs = MaterialTheme.colorScheme
    val (fg, bg) = when (status) {
        VmStatus.RUNNING -> sem.success to sem.successContainer
        VmStatus.BOOTING, VmStatus.PREPARING, VmStatus.VERIFYING, VmStatus.DOWNLOADING -> sem.info to sem.infoContainer
        VmStatus.SUSPENDED, VmStatus.STOPPING -> sem.warning to sem.warningContainer
        VmStatus.FAILED, VmStatus.UNSUPPORTED -> cs.error to cs.errorContainer
        VmStatus.INSTALLED, VmStatus.STOPPED -> cs.onSurfaceVariant to cs.surfaceContainerHighest
    }
    StatusPill(text = status.label, color = fg, containerColor = bg, modifier = modifier)
}

@Composable
fun CompatibilityPill(level: CompatibilityLevel, modifier: Modifier = Modifier) {
    val sem = LocalAlsSemantics.current
    val cs = MaterialTheme.colorScheme
    val (fg, bg) = when (level) {
        CompatibilityLevel.FULLY_SUPPORTED -> sem.success to sem.successContainer
        CompatibilityLevel.PARTIALLY_SUPPORTED -> sem.warning to sem.warningContainer
        CompatibilityLevel.EXPERIMENTAL_SUPPORT -> sem.info to sem.infoContainer
        CompatibilityLevel.UNSUPPORTED -> cs.error to cs.errorContainer
    }
    StatusPill(text = level.label, color = fg, containerColor = bg, modifier = modifier)
}

@Composable
fun UserspaceTierPill(tier: CompatibilityTier, modifier: Modifier = Modifier) {
    val sem = LocalAlsSemantics.current
    val cs = MaterialTheme.colorScheme
    val (fg, bg) = when (tier) {
        CompatibilityTier.NATIVE_COMPATIBLE,
        CompatibilityTier.PROOT_COMPATIBLE -> sem.success to sem.successContainer
        CompatibilityTier.BRIDGE_COMPATIBLE -> sem.info to sem.infoContainer
        CompatibilityTier.PARTIALLY_COMPATIBLE -> sem.warning to sem.warningContainer
        CompatibilityTier.UNSUPPORTED -> cs.error to cs.errorContainer
    }
    StatusPill(text = tier.label, color = fg, containerColor = bg, modifier = modifier)
}

@Composable
fun StatusCodePill(status: String, modifier: Modifier = Modifier) {
    val sem = LocalAlsSemantics.current
    val cs = MaterialTheme.colorScheme
    val upper = status.uppercase()
    val (fg, bg) = when (upper) {
        "PASS", "READY", "ACTIVE", "ON" -> sem.success to sem.successContainer
        "WARN", "EXPERIMENTAL", "PARTIAL" -> sem.warning to sem.warningContainer
        "FAIL", "UNSUPPORTED", "ERROR", "BLOCKED" -> cs.error to cs.errorContainer
        else -> sem.info to sem.infoContainer
    }
    StatusPill(text = upper, color = fg, containerColor = bg, modifier = modifier)
}

@Composable
fun CheckStatusPill(status: CheckStatus, modifier: Modifier = Modifier) {
    val sem = LocalAlsSemantics.current
    val cs = MaterialTheme.colorScheme
    val (label, fg, bg) = when (status) {
        CheckStatus.PASS -> Triple("PASS", sem.success, sem.successContainer)
        CheckStatus.WARN -> Triple("WARN", sem.warning, sem.warningContainer)
        CheckStatus.FAIL -> Triple("FAIL", cs.error, cs.errorContainer)
        CheckStatus.INFO -> Triple("INFO", sem.info, sem.infoContainer)
    }
    StatusPill(text = label, color = fg, containerColor = bg, modifier = modifier)
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    AlsCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (detail != null) {
            Spacer(Modifier.size(2.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    AlsCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.size(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (action != null) {
                Spacer(Modifier.size(16.dp))
                action()
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format("%.2f GB", gb)
        mb >= 1.0 -> String.format("%.1f MB", mb)
        kb >= 1.0 -> String.format("%.0f KB", kb)
        else -> "$bytes B"
    }
}
