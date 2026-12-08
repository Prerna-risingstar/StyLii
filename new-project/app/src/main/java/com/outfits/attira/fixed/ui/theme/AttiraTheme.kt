package com.outfits.attira.fixed.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class AttiraPalette(
    val paper: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val dockBackground: Color,
    val centerFabBg: Color,
    val centerFabInk: Color,
    val floorLine: Color,
    val railBar: Color,
    val success: Color,
    val warmGlow: Color,
    val isDark: Boolean
)

val AttiraDarkPalette = AttiraPalette(
    paper = Color(0xFF0C0B0D),
    surface = Color(0xFF141315),
    surfaceElevated = Color(0xFF1D1B1F),
    border = Color(0xFF2B282E),
    ink = Color(0xFFF3EEE6),
    inkMuted = Color(0xFF9C958C),
    accent = Color(0xFFC5123F),
    accentSoft = Color(0xFF331820),
    dockBackground = Color(0xFF1A181B),
    centerFabBg = Color(0xFFF3EEE6),
    centerFabInk = Color(0xFF141315),
    floorLine = Color(0xFF3A363D),
    railBar = Color(0xFF66615C),
    success = Color(0xFF4CAF7D),
    warmGlow = Color(0xFF302B28),
    isDark = true
)

val AttiraLightPalette = AttiraPalette(
    paper = Color(0xFFF7F4EE),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEFEAE0),
    border = Color(0xFFE0D9CE),
    ink = Color(0xFF171514),
    inkMuted = Color(0xFF716A61),
    accent = Color(0xFFC5123F),
    accentSoft = Color(0xFFFCE8ED),
    dockBackground = Color(0xFFF0ECE4),
    centerFabBg = Color(0xFF171514),
    centerFabInk = Color(0xFFF7F4EE),
    floorLine = Color(0xFFD2C9BC),
    railBar = Color(0xFFA8A095),
    success = Color(0xFF2E7D52),
    warmGlow = Color(0xFFE8DFD3),
    isDark = false
)

val LocalAttiraPalette = staticCompositionLocalOf { AttiraDarkPalette }

object AttiraTypography {
    val DisplayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp
    )

    val DisplayMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp
    )

    val CardTitle = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 25.sp
    )

    val Body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    )

    val MicroLabel = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.6.sp
    )
}

@Composable
fun AttiraTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) AttiraDarkPalette else AttiraLightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            background = palette.paper,
            surface = palette.surface,
            primary = palette.accent,
            onPrimary = Color.White,
            onBackground = palette.ink,
            onSurface = palette.ink,
            outline = palette.border
        )
    } else {
        lightColorScheme(
            background = palette.paper,
            surface = palette.surface,
            primary = palette.accent,
            onPrimary = Color.White,
            onBackground = palette.ink,
            onSurface = palette.ink,
            outline = palette.border
        )
    }

    CompositionLocalProvider(LocalAttiraPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
