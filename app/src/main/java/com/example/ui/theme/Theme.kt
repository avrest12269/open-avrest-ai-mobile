package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

val LocalAvrestColors = staticCompositionLocalOf { OledBlackPalette }

private val AvrestShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OpenAvrestTheme(
    themeMode: AppThemeMode = AppThemeMode.OLED_BLACK,
    isRtl: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = when (themeMode) {
        AppThemeMode.OLED_BLACK -> OledBlackPalette
        AppThemeMode.NEON_MIDNIGHT -> NeonMidnightPalette
        AppThemeMode.ELECTRIC_DARK -> ElectricDarkPalette
    }

    val colorScheme = darkColorScheme(
        primary = palette.neonPurple,
        onPrimary = Color.White,
        primaryContainer = palette.userBubbleTop,
        onPrimaryContainer = Color.White,
        secondary = palette.electricBlue,
        onSecondary = Color.White,
        secondaryContainer = palette.surfaceElevated,
        onSecondaryContainer = palette.textPrimary,
        tertiary = palette.cyanGlow,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.borderSubtle,
        outlineVariant = palette.borderAccent,
        error = palette.errorColor,
        onError = Color.Black,
    )

    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalAvrestColors provides palette,
        LocalLayoutDirection provides layoutDirection,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildAvrestTypography(useRtlFont = isRtl),
            shapes = AvrestShapes,
            content = content,
        )
    }
}
