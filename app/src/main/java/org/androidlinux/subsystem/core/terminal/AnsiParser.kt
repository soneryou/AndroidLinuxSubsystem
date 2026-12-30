// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.terminal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * Real ANSI/VT100 SGR escape sequence parser for guest virtio-console / vsock streams.
 * Supports 16-color, 256-color (xterm), 24-bit truecolor, bold, italic, underline, dim, and reset.
 */
object AnsiParser {

    private val ESC_REGEX = Regex("\u001B\\[([0-9;]*)([A-Za-z])")

    private val standard16 = arrayOf(
        Color(0xFF1A2029), // 0 Black
        Color(0xFFFF6B6B), // 1 Red
        Color(0xFF2EE6A6), // 2 Green
        Color(0xFFFFB74D), // 3 Yellow
        Color(0xFF6C9EFF), // 4 Blue
        Color(0xFFD09CFF), // 5 Magenta
        Color(0xFF4FD8EB), // 6 Cyan
        Color(0xFFCFD8E3), // 7 White
        Color(0xFF56657A), // 8 Bright Black
        Color(0xFFFF8A8A), // 9 Bright Red
        Color(0xFF66F2C0), // 10 Bright Green
        Color(0xFFFFD180), // 11 Bright Yellow
        Color(0xFF94B8FF), // 12 Bright Blue
        Color(0xFFE0BEFF), // 13 Bright Magenta
        Color(0xFF80E8F5), // 14 Bright Cyan
        Color(0xFFFFFFFF), // 15 Bright White
    )

    fun parse(input: String, defaultColor: Color): AnnotatedString {
        if (!input.contains('\u001B')) {
            return AnnotatedString(input, SpanStyle(color = defaultColor))
        }

        return buildAnnotatedString {
            var cursor = 0
            var fg: Color? = defaultColor
            var bg: Color? = null
            var bold = false
            var italic = false
            var underline = false
            var dim = false

            fun currentStyle(): SpanStyle {
                val effectiveFg = if (dim) (fg ?: defaultColor).copy(alpha = 0.6f) else fg
                return SpanStyle(
                    color = effectiveFg ?: Color.Unspecified,
                    background = bg ?: Color.Unspecified,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = if (underline) TextDecoration.Underline else TextDecoration.None,
                )
            }

            ESC_REGEX.findAll(input).forEach { match ->
                if (match.range.first > cursor) {
                    pushStyle(currentStyle())
                    append(input.substring(cursor, match.range.first))
                    pop()
                }
                val cmd = match.groupValues[2]
                if (cmd == "m") {
                    val rawParams = match.groupValues[1]
                    val codes = if (rawParams.isEmpty()) listOf(0) else rawParams.split(';').mapNotNull { it.toIntOrNull() }
                    var i = 0
                    while (i < codes.size) {
                        when (val code = codes[i]) {
                            0 -> {
                                fg = defaultColor
                                bg = null
                                bold = false
                                italic = false
                                underline = false
                                dim = false
                            }
                            1 -> bold = true
                            2 -> dim = true
                            3 -> italic = true
                            4 -> underline = true
                            22 -> {
                                bold = false
                                dim = false
                            }
                            23 -> italic = false
                            24 -> underline = false
                            39 -> fg = defaultColor
                            49 -> bg = null
                            in 30..37 -> fg = standard16[code - 30]
                            in 90..97 -> fg = standard16[code - 90 + 8]
                            in 40..47 -> bg = standard16[code - 40]
                            in 100..107 -> bg = standard16[code - 100 + 8]
                            38, 48 -> {
                                val isFg = code == 38
                                if (i + 2 < codes.size && codes[i + 1] == 5) {
                                    val color = xterm256Color(codes[i + 2])
                                    if (isFg) fg = color else bg = color
                                    i += 2
                                } else if (i + 4 < codes.size && codes[i + 1] == 2) {
                                    val color = Color(
                                        red = codes[i + 2].coerceIn(0, 255),
                                        green = codes[i + 3].coerceIn(0, 255),
                                        blue = codes[i + 4].coerceIn(0, 255),
                                    )
                                    if (isFg) fg = color else bg = color
                                    i += 4
                                }
                            }
                        }
                        i++
                    }
                }
                cursor = match.range.last + 1
            }

            if (cursor < input.length) {
                pushStyle(currentStyle())
                append(input.substring(cursor))
                pop()
            }
        }
    }

    fun stripAnsi(input: String): String = ESC_REGEX.replace(input, "")

    private fun xterm256Color(index: Int): Color {
        val idx = index.coerceIn(0, 255)
        if (idx < 16) return standard16[idx]
        if (idx in 16..231) {
            val n = idx - 16
            val r = (n / 36)
            val g = ((n % 36) / 6)
            val b = n % 6
            val steps = intArrayOf(0, 95, 135, 175, 215, 255)
            return Color(steps[r], steps[g], steps[b])
        }
        val gray = 8 + (idx - 232) * 10
        return Color(gray, gray, gray)
    }
}
