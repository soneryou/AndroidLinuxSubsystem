// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

// Brand & Semantic Palette
private val TealMintDark = Color(0xFF00D4AA)
private val TealOnDark = Color(0xFF00372C)
private val TealContainerDark = Color(0xFF004F40)
private val CobaltDark = Color(0xFF6C9EFF)
private val CobaltContainerDark = Color(0xFF1A315A)
private val AmberDark = Color(0xFFFFB74D)
private val CoralDark = Color(0xFFFF6B6B)
private val CoralContainerDark = Color(0xFF4F1B1D)

private val BgDark = Color(0xFF0B0F14)
private val SurfaceDark = Color(0xFF111720)
private val SurfaceHighDark = Color(0xFF171F2B)
private val SurfaceHighestDark = Color(0xFF202B3B)
private val OutlineDark = Color(0xFF2A384A)
private val OutlineVariantDark = Color(0xFF1E2938)
private val OnSurfaceDark = Color(0xFFE6EDF5)
private val OnSurfaceVariantDark = Color(0xFF8B9BB0)

private val TealMintLight = Color(0xFF006B55)
private val TealContainerLight = Color(0xFFCFF4EA)
private val CobaltLight = Color(0xFF2B5CD9)
private val CobaltContainerLight = Color(0xFFDFE8FF)
private val AmberLight = Color(0xFFB26A00)
private val CoralLight = Color(0xFFC62828)
private val CoralContainerLight = Color(0xFFFFE5E5)

private val BgLight = Color(0xFFF5F7FA)
private val SurfaceLight = Color(0xFFFFFFFF)
private val SurfaceHighLight = Color(0xFFEDF2F7)
private val SurfaceHighestLight = Color(0xFFE2E8F0)
private val OutlineLight = Color(0xFFCBD5E1)
private val OutlineVariantLight = Color(0xFFDCE4EE)
private val OnSurfaceLight = Color(0xFF0F1722)
private val OnSurfaceVariantLight = Color(0xFF526275)

@Immutable
data class AlsSemanticColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val terminalBg: Color,
    val terminalFg: Color,
    val terminalBorder: Color,
)

private val DarkSemantics = AlsSemanticColors(
    success = Color(0xFF2EE6A6),
    successContainer = Color(0xFF0C382B),
    warning = Color(0xFFFFB74D),
    warningContainer = Color(0xFF3E2909),
    info = Color(0xFF6C9EFF),
    infoContainer = Color(0xFF182C50),
    terminalBg = Color(0xFF070A0E),
    terminalFg = Color(0xFFD7E2EE),
    terminalBorder = Color(0xFF1F2B3A),
)

private val LightSemantics = AlsSemanticColors(
    success = Color(0xFF0D7A56),
    successContainer = Color(0xFFD5F5EA),
    warning = Color(0xFFA05B00),
    warningContainer = Color(0xFFFFF0D4),
    info = Color(0xFF2151C2),
    infoContainer = Color(0xFFE3ECFF),
    terminalBg = Color(0xFF0B1016),
    terminalFg = Color(0xFFDDE7F2),
    terminalBorder = Color(0xFF243040),
)

val LocalAlsSemantics = staticCompositionLocalOf { DarkSemantics }

private val AlsDarkColorScheme = darkColorScheme(
    primary = TealMintDark,
    onPrimary = TealOnDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = Color(0xFFB5F5E6),
    secondary = CobaltDark,
    onSecondary = Color(0xFF08234D),
    secondaryContainer = CobaltContainerDark,
    onSecondaryContainer = Color(0xFFD2E2FF),
    tertiary = AmberDark,
    onTertiary = Color(0xFF422500),
    error = CoralDark,
    onError = Color(0xFF420609),
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFFD6D6),
    background = BgDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceHighDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = Color(0xFF080C10),
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceHighDark,
    surfaceContainerHigh = Color(0xFF1B2432),
    surfaceContainerHighest = SurfaceHighestDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
)

private val AlsLightColorScheme = lightColorScheme(
    primary = TealMintLight,
    onPrimary = Color.White,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = Color(0xFF002118),
    secondary = CobaltLight,
    onSecondary = Color.White,
    secondaryContainer = CobaltContainerLight,
    onSecondaryContainer = Color(0xFF0A2463),
    tertiary = AmberLight,
    onTertiary = Color.White,
    error = CoralLight,
    onError = Color.White,
    errorContainer = CoralContainerLight,
    onErrorContainer = Color(0xFF520808),
    background = BgLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceHighLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = SurfaceHighLight,
    surfaceContainerHigh = Color(0xFFE6ECF3),
    surfaceContainerHighest = SurfaceHighestLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
)

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
)

val AlsTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
    ),
)

val AlsShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AndroidLinuxSubsystemTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) AlsDarkColorScheme else AlsLightColorScheme
    val semantics = if (darkTheme) DarkSemantics else LightSemantics
    CompositionLocalProvider(LocalAlsSemantics provides semantics) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AlsTypography,
            shapes = AlsShapes,
            content = content,
        )
    }
}
