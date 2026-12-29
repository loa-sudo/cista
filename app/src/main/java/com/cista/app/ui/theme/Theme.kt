package com.cista.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cista.app.data.local.AppearanceMode
import com.cista.app.data.local.CistaThemePreset

// Semantic sync status colors
val StatusBackedUp = Color(0xFF2E7D5A)
val StatusCloudOnly = Color(0xFF3A6FA3)
val StatusQueued = Color(0xFFC9821E)
val StatusError = Color(0xFFC63D3D)
val StatusLocal = Color(0xFF6B645C)

// Nintendo DSi mark colors
val DsiHeartColor = Color(0xFFFF4F73)
val DsiCloverColor = Color(0xFF34B36E)
val DsiStarColor = Color(0xFFF5B72F)

// 1. Terracota (Editorial warm)
private val TerracottaLight = lightColorScheme(
    primary = Color(0xFFC45B3B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE6DE),
    onPrimaryContainer = Color(0xFF4A1B0D),
    secondary = Color(0xFF5A524A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E3DB),
    onSecondaryContainer = Color(0xFF1C1917),
    tertiary = StatusBackedUp,
    onTertiary = Color.White,
    background = Color(0xFFFAF8F5),
    onBackground = Color(0xFF1C1917),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1917),
    surfaceVariant = Color(0xFFF0ECE6),
    onSurfaceVariant = Color(0xFF6B645C),
    outline = Color(0xFFD9D1C7),
    error = StatusError,
    onError = Color.White
)

private val TerracottaDark = darkColorScheme(
    primary = Color(0xFFE48464),
    onPrimary = Color(0xFF2E0F06),
    primaryContainer = Color(0xFF5A2515),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = Color(0xFFC9BFB5),
    onSecondary = Color(0xFF28231E),
    secondaryContainer = Color(0xFF332D27),
    onSecondaryContainer = Color(0xFFF5F0E8),
    tertiary = Color(0xFF68C297),
    onTertiary = Color(0xFF0A291B),
    background = Color(0xFF141210),
    onBackground = Color(0xFFF5F0E8),
    surface = Color(0xFF1E1B18),
    onSurface = Color(0xFFF5F0E8),
    surfaceVariant = Color(0xFF2B2622),
    onSurfaceVariant = Color(0xFFA89F95),
    outline = Color(0xFF433C35),
    error = Color(0xFFF27D7D),
    onError = Color(0xFF3A0A0A)
)

// 2. Bosque Libélula (Sage & Emerald)
private val ForestLight = lightColorScheme(
    primary = Color(0xFF2F7D5B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F2E4),
    onPrimaryContainer = Color(0xFF0C3322),
    secondary = Color(0xFF4C6156),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1EAE4),
    onSecondaryContainer = Color(0xFF16211B),
    tertiary = Color(0xFFC45B3B),
    onTertiary = Color.White,
    background = Color(0xFFF6FAF7),
    onBackground = Color(0xFF141E19),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141E19),
    surfaceVariant = Color(0xFFE8F0EB),
    onSurfaceVariant = Color(0xFF52635A),
    outline = Color(0xFFC7D6CE),
    error = StatusError,
    onError = Color.White
)

private val ForestDark = darkColorScheme(
    primary = Color(0xFF6CD1A1),
    onPrimary = Color(0xFF072B1B),
    primaryContainer = Color(0xFF194B35),
    onPrimaryContainer = Color(0xFFC9F7DF),
    secondary = Color(0xFFB5C9BE),
    onSecondary = Color(0xFF1D2C24),
    secondaryContainer = Color(0xFF26382F),
    onSecondaryContainer = Color(0xFFEBF5EF),
    tertiary = Color(0xFFE48464),
    onTertiary = Color(0xFF2E0F06),
    background = Color(0xFF0F1512),
    onBackground = Color(0xFFEBF5EF),
    surface = Color(0xFF161F1B),
    onSurface = Color(0xFFEBF5EF),
    surfaceVariant = Color(0xFF212E28),
    onSurfaceVariant = Color(0xFF98ACA1),
    outline = Color(0xFF36483F),
    error = Color(0xFFF27D7D),
    onError = Color(0xFF3A0A0A)
)

// 3. Noche OLED (Pure #000000 black for AMOLED photography viewing)
private val OledNightScheme = darkColorScheme(
    primary = Color(0xFFE88B6B),
    onPrimary = Color(0xFF210802),
    primaryContainer = Color(0xFF3B1A10),
    onPrimaryContainer = Color(0xFFFFDFD5),
    secondary = Color(0xFFBDBDBD),
    onSecondary = Color(0xFF121212),
    secondaryContainer = Color(0xFF1A1A1A),
    onSecondaryContainer = Color(0xFFF2F2F2),
    tertiary = Color(0xFF63C796),
    onTertiary = Color(0xFF002112),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF171717),
    onSurfaceVariant = Color(0xFFA0A0A0),
    outline = Color(0xFF2E2E2E),
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF2E0000)
)

// 4. Océano Pizarra (Clean deep slate blue)
private val OceanLight = lightColorScheme(
    primary = Color(0xFF2D6A9F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8ECFF),
    onPrimaryContainer = Color(0xFF0C2A45),
    secondary = Color(0xFF4E6070),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E9F0),
    onSecondaryContainer = Color(0xFF16202A),
    tertiary = StatusBackedUp,
    onTertiary = Color.White,
    background = Color(0xFFF6F9FC),
    onBackground = Color(0xFF141C24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141C24),
    surfaceVariant = Color(0xFFE8EFF6),
    onSurfaceVariant = Color(0xFF536373),
    outline = Color(0xFFC8D5E2),
    error = StatusError,
    onError = Color.White
)

private val OceanDark = darkColorScheme(
    primary = Color(0xFF7CB8EE),
    onPrimary = Color(0xFF08243D),
    primaryContainer = Color(0xFF1A4266),
    onPrimaryContainer = Color(0xFFD5EBFF),
    secondary = Color(0xFFB5C5D4),
    onSecondary = Color(0xFF1D2935),
    secondaryContainer = Color(0xFF243342),
    onSecondaryContainer = Color(0xFFEAF2FA),
    tertiary = Color(0xFF68C297),
    onTertiary = Color(0xFF0A291B),
    background = Color(0xFF0E141B),
    onBackground = Color(0xFFEAF2FA),
    surface = Color(0xFF151E28),
    onSurface = Color(0xFFEAF2FA),
    surfaceVariant = Color(0xFF202C3A),
    onSurfaceVariant = Color(0xFF96A8B9),
    outline = Color(0xFF344659),
    error = Color(0xFFF27D7D),
    onError = Color(0xFF3A0A0A)
)

private val CistaTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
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
    preset: CistaThemePreset = CistaThemePreset.TERRACOTTA,
    appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when {
        preset == CistaThemePreset.OLED_NIGHT && appearanceMode != AppearanceMode.LIGHT -> true
        appearanceMode == AppearanceMode.DARK -> true
        appearanceMode == AppearanceMode.LIGHT -> false
        else -> systemDark
    }

    val context = LocalContext.current
    val scheme: ColorScheme = when (preset) {
        CistaThemePreset.TERRACOTTA -> if (useDark) TerracottaDark else TerracottaLight
        CistaThemePreset.DRAGONFLY_FOREST -> if (useDark) ForestDark else ForestLight
        CistaThemePreset.OLED_NIGHT -> if (useDark) OledNightScheme else TerracottaLight
        CistaThemePreset.OCEAN_SLATE -> if (useDark) OceanDark else OceanLight
        CistaThemePreset.MATERIAL_YOU -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (useDark) TerracottaDark else TerracottaLight
            }
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = CistaTypography,
        content = content
    )
}
