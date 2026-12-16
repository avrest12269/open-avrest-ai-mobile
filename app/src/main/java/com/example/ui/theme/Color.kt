package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

enum class AppThemeMode(val id: String) {
    OLED_BLACK("oled_black"),
    NEON_MIDNIGHT("neon_midnight"),
    ELECTRIC_DARK("electric_dark");

    companion object {
        fun fromId(raw: String?): AppThemeMode =
            entries.firstOrNull { it.id == raw } ?: OLED_BLACK
    }
}

data class AvrestColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceGlass: Color,
    val sidebarBackground: Color,
    val userBubbleTop: Color,
    val userBubbleBottom: Color,
    val aiBubbleBackground: Color,
    val neonPurple: Color,
    val electricBlue: Color,
    val cyanGlow: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val borderSubtle: Color,
    val borderAccent: Color,
    val errorColor: Color,
    val successColor: Color,
) {
    val accentGradient: Brush
        get() = Brush.linearGradient(listOf(neonPurple, electricBlue))

    val accentHorizontalGradient: Brush
        get() = Brush.horizontalGradient(listOf(neonPurple, electricBlue, cyanGlow))

    val userBubbleGradient: Brush
        get() = Brush.linearGradient(listOf(userBubbleTop, userBubbleBottom))
}

val OledBlackPalette = AvrestColors(
    background = Color(0xFF030307),
    surface = Color(0xFF0A0A12),
    surfaceElevated = Color(0xFF121220),
    surfaceGlass = Color(0xCC11111D),
    sidebarBackground = Color(0xFF06060C),
    userBubbleTop = Color(0xFF6D28D9),
    userBubbleBottom = Color(0xFF2563EB),
    aiBubbleBackground = Color(0xFF0E0E18),
    neonPurple = Color(0xFFA855F7),
    electricBlue = Color(0xFF3B82F6),
    cyanGlow = Color(0xFF38BDF8),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFF64748B),
    borderSubtle = Color(0xFF1E1E2E),
    borderAccent = Color(0xFF7C3AED),
    errorColor = Color(0xFFF87171),
    successColor = Color(0xFF34D399),
)

val NeonMidnightPalette = AvrestColors(
    background = Color(0xFF080814),
    surface = Color(0xFF111124),
    surfaceElevated = Color(0xFF191932),
    surfaceGlass = Color(0xCC15152C),
    sidebarBackground = Color(0xFF0B0B1B),
    userBubbleTop = Color(0xFF9333EA),
    userBubbleBottom = Color(0xFF3B82F6),
    aiBubbleBackground = Color(0xFF131328),
    neonPurple = Color(0xFFC084FC),
    electricBlue = Color(0xFF60A5FA),
    cyanGlow = Color(0xFF22D3EE),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFFD1D5DB),
    textMuted = Color(0xFF7C85A2),
    borderSubtle = Color(0xFF272748),
    borderAccent = Color(0xFFA855F7),
    errorColor = Color(0xFFFB7185),
    successColor = Color(0xFF4ADE80),
)

val ElectricDarkPalette = AvrestColors(
    background = Color(0xFF050912),
    surface = Color(0xFF0C1322),
    surfaceElevated = Color(0xFF141E33),
    surfaceGlass = Color(0xCC0E1629),
    sidebarBackground = Color(0xFF070D19),
    userBubbleTop = Color(0xFF4F46E5),
    userBubbleBottom = Color(0xFF0284C7),
    aiBubbleBackground = Color(0xFF0F182B),
    neonPurple = Color(0xFF818CF8),
    electricBlue = Color(0xFF0EA5E9),
    cyanGlow = Color(0xFF22D3EE),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFF6E83A3),
    borderSubtle = Color(0xFF1E2D4A),
    borderAccent = Color(0xFF38BDF8),
    errorColor = Color(0xFFF87171),
    successColor = Color(0xFF2DD4BF),
)
