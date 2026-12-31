// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import org.androidlinux.subsystem.core.model.CheckStatus
import org.androidlinux.subsystem.core.model.DeviceCapabilities
import org.androidlinux.subsystem.ui.components.AlsCard
import org.androidlinux.subsystem.ui.components.CheckStatusPill
import org.androidlinux.subsystem.ui.components.SectionHeader
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun DesktopDisplayScreen(
    capabilities: DeviceCapabilities?,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    var selectedResolution by remember { mutableStateOf("1280x720") }
    var mouseMode by remember { mutableStateOf(true) }
    var fullscreen by remember { mutableStateOf(false) }
    var surfaceW by remember { mutableIntStateOf(0) }
    var surfaceH by remember { mutableIntStateOf(0) }

    val resolutions = listOf("1024x768", "1280x720", "1600x900", "1920x1080")

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("desktop_back_btn")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.content_desc_back),
                    )
                }
                Column {
                    Text("Linux Desktop Display", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "X11 / Wayland → Graphics Bridge → SurfaceView",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = { fullscreen = !fullscreen },
                modifier = Modifier.testTag("desktop_fullscreen_btn"),
            ) {
                Icon(
                    imageVector = if (fullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    contentDescription = "Toggle fullscreen preview",
                )
            }
        }

        // Live SurfaceView Viewport (ready for ANativeWindow / JNI bridge)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fullscreen) Modifier.weight(1f) else Modifier.aspectRatio(16f / 9f))
                .padding(horizontal = if (fullscreen) 0.dp else 16.dp)
                .clip(RoundedCornerShape(if (fullscreen) 0.dp else 16.dp))
                .background(Color(0xFF070A0E)),
        ) {
            if (!LocalInspectionMode.current) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    surfaceW = holder.surfaceFrame.width()
                                    surfaceH = holder.surfaceFrame.height()
                                }

                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                    surfaceW = width
                                    surfaceH = height
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    surfaceW = 0
                                    surfaceH = 0
                                }
                            })
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_desktop_pipeline)
            } else null

            AsyncImage(
                model = R.drawable.img_desktop_pipeline,
                contentDescription = stringResource(R.string.content_desc_desktop_pipeline),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                alpha = 0.35f,
                modifier = Modifier.fillMaxSize(),
            )

            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xD90B0F14),
                border = BorderStroke(1.dp, cs.outline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "No Active Display Stream",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFE6EDF5),
                    )
                    Text(
                        text = "SurfaceView ready (${surfaceW}×${surfaceH} px). Target desktop: $selectedResolution (XFCE / LXQt).",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = Color(0xFFB5C3D4),
                    )
                    Text(
                        text = "Planned: X11/Wayland server (Termux:X11 / Weston) after terminal runtime is stable.",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.primary,
                    )
                }
            }
        }

        if (!fullscreen) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SectionHeader(title = "Display Controls", subtitle = "Target resolution and input routing")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        resolutions.forEach { res ->
                            FilterChip(
                                selected = selectedResolution == res,
                                onClick = { selectedResolution = res },
                                label = { Text(res, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = mouseMode,
                            onClick = { mouseMode = true },
                            label = { Text("Pointer / Mouse") },
                            leadingIcon = { Icon(Icons.Outlined.Mouse, null, Modifier.size(16.dp)) },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = !mouseMode,
                            onClick = { mouseMode = false },
                            label = { Text("Direct Touch") },
                            leadingIcon = { Icon(Icons.Outlined.TouchApp, null, Modifier.size(16.dp)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                item {
                    SectionHeader(
                        title = "Graphics Bridge Readiness",
                        subtitle = "Phase 3 X11 / Wayland compatibility stages (deferred until terminal works)",
                    )
                }

                item {
                    PipelineStageCard(
                        stage = "1. Android SurfaceView / ANativeWindow",
                        detail = if (surfaceW > 0) "Active surface bound at ${surfaceW}×${surfaceH} px." else "Waiting for SurfaceHolder creation.",
                        status = if (surfaceW > 0) CheckStatus.PASS else CheckStatus.INFO,
                    )
                }
                item {
                    PipelineStageCard(
                        stage = "2. Host Graphics API (GLES / Vulkan)",
                        detail = capabilities?.let { "GLES ${it.glEsVersion} · Vulkan ${it.vulkanVersion ?: "Unavailable"} (software fallback always supported)" } ?: "Probing...",
                        status = if (capabilities?.hasVulkan == true) CheckStatus.PASS else CheckStatus.INFO,
                    )
                }
                item {
                    PipelineStageCard(
                        stage = "3. X11 / Wayland Compatibility Server",
                        detail = "Integration target: Termux:X11 or Weston socket bridge. Hardware GPU acceleration is NOT claimed until validated on device.",
                        status = CheckStatus.WARN,
                    )
                }
                item {
                    PipelineStageCard(
                        stage = "4. Lightweight Desktop (XFCE / LXQt)",
                        detail = "Install inside a working PRoot userspace environment once live terminal execution is validated.",
                        status = CheckStatus.INFO,
                    )
                }
            }
        }
    }
}

@Composable
private fun PipelineStageCard(
    stage: String,
    detail: String,
    status: CheckStatus,
) {
    AlsCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stage,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            CheckStatusPill(status = status)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
