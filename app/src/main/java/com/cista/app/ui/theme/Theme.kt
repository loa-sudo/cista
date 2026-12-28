package com.cista.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Warm editorial neutral + terracotta palette for "Cista."
val TerracottaPrimary = Color(0xFFC45B3B)
val TerracottaDark = Color(0xFFE48464)
val WarmBackgroundLight = Color(0xFFFAF8F5)
val WarmSurfaceLight = Color(0xFFFFFFFF)
val WarmSurfaceVariantLight = Color(0xFFF0ECE6)
val InkOnLight = Color(0xFF1C1917)
val MutedOnLight = Color(0xFF6B645C)

val WarmBackgroundDark = Color(0xFF141210)
val WarmSurfaceDark = Color(0xFF1E1B18)
val WarmSurfaceVariantDark = Color(0xFF2B2622)
val InkOnDark = Color(0xFFF5F0E8)
val MutedOnDark = Color(0xFFA89F95)

// Semantic sync status colors
val StatusBackedUp = Color(0xFF2E7D5A)
val StatusCloudOnly = Color(0xFF3A6FA3)
val StatusQueued = Color(0xFFC9821E)
val StatusError = Color(0xFFC63D3D)
val StatusLocal = Color(0xFF6B645C)

private val CistaLightColors = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE6DE),
    onPrimaryContainer = Color(0xFF4A1B0D),
    secondary = Color(0xFF5A524A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E3DB),
    onSecondaryContainer = InkOnLight,
    tertiary = StatusBackedUp,
    onTertiary = Color.White,
    background = WarmBackgroundLight,
    onBackground = InkOnLight,
    surface = WarmSurfaceLight,
    onSurface = InkOnLight,
    surfaceVariant = WarmSurfaceVariantLight,
    onSurfaceVariant = MutedOnLight,
    outline = Color(0xFFD9D1C7),
    error = StatusError,
    onError = Color.White
)

private val CistaDarkColors = darkColorScheme(
    primary = TerracottaDark,
    onPrimary = Color(0xFF2E0F06),
    primaryContainer = Color(0xFF5A2515),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = Color(0xFFC9BFB5),
    onSecondary = Color(0xFF28231E),
    secondaryContainer = Color(0xFF332D27),
    onSecondaryContainer = InkOnDark,
    tertiary = Color(0xFF68C297),
    onTertiary = Color(0xFF0A291B),
    background = WarmBackgroundDark,
    onBackground = InkOnDark,
    surface = WarmSurfaceDark,
    onSurface = InkOnDark,
    surfaceVariant = WarmSurfaceVariantDark,
    onSurfaceVariant = MutedOnDark,
    outline = Color(0xFF433C35),
    error = Color(0xFFF27D7D),
    onError = Color(0xFF3A0A0A)
)

private val CistaTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    )
)

@Composable
fun CistaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) CistaDarkColors else CistaLightColors,
        typography = CistaTypography,
        content = content
    )
}
