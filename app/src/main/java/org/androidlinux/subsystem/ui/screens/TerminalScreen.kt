// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.androidlinux.subsystem.core.model.TerminalSession
import org.androidlinux.subsystem.core.terminal.AnsiParser
import org.androidlinux.subsystem.ui.components.StatusPill
import org.androidlinux.subsystem.ui.theme.JetBrainsMonoFontFamily
import org.androidlinux.subsystem.ui.theme.LocalAlsSemantics

@Composable
fun TerminalScreen(
    sessions: List<TerminalSession>,
    activeSessionId: String,
    onSelectSession: (String) -> Unit,
    onCreateSession: () -> Unit,
    onCloseSession: (String) -> Unit,
    onSubmitInput: (String) -> Unit,
    onClearBuffer: () -> Unit,
    onOpenCompatibility: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalAlsSemantics.current
    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.first()
    var inputText by remember { mutableStateOf("") }
    var ctrlArmed by remember { mutableStateOf(false) }
    var altArmed by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(activeSession.lines.size) {
        if (activeSession.lines.isNotEmpty()) {
            listState.animateScrollToItem(activeSession.lines.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Multi-Session Tabs Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            sessions.forEach { session ->
                val selected = session.id == activeSession.id
                FilterChip(
                    selected = selected,
                    onClick = { onSelectSession(session.id) },
                    label = {
                        Text(session.title, style = MaterialTheme.typography.labelMedium)
                    },
                    modifier = Modifier.testTag("term_tab_${session.id}"),
                )
            }
            if (sessions.size > 1) {
                IconButton(
                    onClick = { onCloseSession(activeSession.id) },
                    modifier = Modifier.testTag("term_close_tab_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close active console session",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onCreateSession,
                modifier = Modifier.testTag("term_new_tab_btn"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New console session", modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = onClearBuffer,
                modifier = Modifier.testTag("term_clear_btn"),
            ) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear terminal buffer", modifier = Modifier.size(20.dp))
            }
        }

        // Honest Connection Status Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = if (activeSession.connected) sem.successContainer else sem.warningContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, (if (activeSession.connected) sem.success else sem.warning).copy(alpha = 0.4f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    StatusPill(
                        text = if (activeSession.connected) "CONNECTED" else "DISCONNECTED",
                        color = if (activeSession.connected) sem.success else sem.warning,
                        containerColor = if (activeSession.connected) sem.successContainer else sem.warningContainer,
                    )
                    Text(
                        text = if (activeSession.connected) activeSession.statusBanner else activeSession.transport,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = cs.onSurface,
                        maxLines = 1,
                    )
                }
                if (!activeSession.connected) {
                    TextButton(onClick = onOpenCompatibility) {
                        Text("Compat", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // ANSI Terminal Viewport with live grid calculation
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(sem.terminalBg, RoundedCornerShape(12.dp))
                .padding(2.dp),
        ) {
            val cols = ((maxWidth.value - 24f) / 7.2f).toInt().coerceAtLeast(32)
            val rows = ((maxHeight.value - 24f) / 18f).toInt().coerceAtLeast(10)

            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(12.dp),
                color = sem.terminalBg,
                border = BorderStroke(1.dp, sem.terminalBorder),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(sem.terminalBorder.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "PTY ${cols}x${rows} · ANSI/VT100 · UTF-8",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = sem.terminalFg.copy(alpha = 0.7f),
                        )
                        if (sessions.size > 1) {
                            Text(
                                text = "Session ${sessions.indexOfFirst { it.id == activeSession.id } + 1}/${sessions.size}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = sem.terminalFg.copy(alpha = 0.7f),
                            )
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(activeSession.lines, key = { it.id }) { line ->
                            val parsed = remember(line.text, sem.terminalFg) {
                                AnsiParser.parse(line.text, sem.terminalFg)
                            }
                            Text(
                                text = parsed,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // Terminal Special Key Toolbar (48dp touch targets via Chip height)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("ESC", "TAB", "CTRL", "ALT", "↑", "↓", "←", "→", "|", "/", "~", "-").forEach { key ->
                val isModActive = (key == "CTRL" && ctrlArmed) || (key == "ALT" && altArmed)
                Surface(
                    onClick = {
                        when (key) {
                            "CTRL" -> ctrlArmed = !ctrlArmed
                            "ALT" -> altArmed = !altArmed
                            "ESC" -> onSubmitInput("<ESC>")
                            "TAB" -> inputText += "\t"
                            "↑", "↓", "←", "→" -> onSubmitInput("<$key>")
                            else -> inputText += key
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isModActive) cs.primaryContainer else cs.surfaceContainer,
                    border = BorderStroke(1.dp, if (isModActive) cs.primary else cs.outlineVariant),
                ) {
                    Text(
                        text = key,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (isModActive) cs.onPrimaryContainer else cs.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    )
                }
            }
        }

        // Command Input Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = if (activeSession.connected) "Send command to PRoot shell..." else "Disconnected — no live PRoot shell",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val prefix = buildString {
                            if (ctrlArmed) append("^")
                            if (altArmed) append("M-")
                        }
                        onSubmitInput(prefix + inputText)
                        inputText = ""
                        ctrlArmed = false
                        altArmed = false
                    },
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_input_field"),
            )
            Surface(
                onClick = {
                    val prefix = buildString {
                        if (ctrlArmed) append("^")
                        if (altArmed) append("M-")
                    }
                    onSubmitInput(prefix + inputText)
                    inputText = ""
                    ctrlArmed = false
                    altArmed = false
                },
                shape = RoundedCornerShape(12.dp),
                color = cs.primary,
                modifier = Modifier.size(52.dp).testTag("terminal_send_btn"),
            ) {
                BoxCenterIcon(
                    icon = Icons.AutoMirrored.Outlined.Send,
                    tint = cs.onPrimary,
                    contentDescription = "Send input",
                )
            }
        }
    }
}

@Composable
private fun BoxCenterIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    contentDescription: String,
) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
    }
}
