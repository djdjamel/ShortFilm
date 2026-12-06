package com.shortfilm.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val CinemaObsidian = Color(0xFF0A0C10)
val CinemaSurface = Color(0xFF131720)
val CinemaSurfaceVariant = Color(0xFF1C2230)
val CinemaSurfaceElevated = Color(0xFF252D3F)
val CinemaGold = Color(0xFFE8A838)
val CinemaGoldSoft = Color(0xFF4A3714)
val CinemaTeal = Color(0xFF3AAFA9)
val CinemaCrimson = Color(0xFFE24A4A)
val CinemaIvory = Color(0xFFF4F1EA)
val CinemaSilver = Color(0xFF9EA7B8)
val CinemaOutline = Color(0xFF2E374B)
val CinemaSuccess = Color(0xFF4CAF7D)

private val ShortFilmDarkColorScheme = darkColorScheme(
    primary = CinemaGold,
    onPrimary = Color(0xFF1A1204),
    primaryContainer = CinemaGoldSoft,
    onPrimaryContainer = Color(0xFFFFDF9E),
    secondary = CinemaTeal,
    onSecondary = Color(0xFF041F1E),
    secondaryContainer = Color(0xFF163D3B),
    onSecondaryContainer = Color(0xFFB5F2EE),
    tertiary = CinemaCrimson,
    onTertiary = Color.White,
    background = CinemaObsidian,
    onBackground = CinemaIvory,
    surface = CinemaSurface,
    onSurface = CinemaIvory,
    surfaceVariant = CinemaSurfaceVariant,
    onSurfaceVariant = CinemaSilver,
    outline = CinemaOutline
)

private val ShortFilmTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun ShortFilmTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ShortFilmDarkColorScheme,
        typography = ShortFilmTypography,
        content = content
    )
}

fun parseHexColorOrDefault(hex: String, fallback: Color = CinemaGold): Color {
    val clean = hex.trim().removePrefix("#")
    val parsed = clean.toLongOrNull(16) ?: return fallback
    return when (clean.length) {
        6 -> Color(0xFF000000 or parsed)
        8 -> Color(parsed)
        else -> fallback
    }
}
