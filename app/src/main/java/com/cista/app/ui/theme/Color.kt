package com.cista.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.cista.app.data.local.CistaThemePreset

// Semantic sync status accents (icons/indicators over dark or tinted surfaces)
val StatusBackedUp = Color(0xFF1F6E4A)
val StatusCloudOnly = Color(0xFF1E5A8A)
val StatusQueued = Color(0xFF8C5300)
val StatusError = Color(0xFFB3261E)
val StatusLocal = Color(0xFF52565E)

// Tactile Nintendo DSi mark accents
val DsiHeartColor = Color(0xFFD62B54)
val DsiCloverColor = Color(0xFF1C7E4A)
val DsiStarColor = Color(0xFFA86A00)

val DsiHeartColorDark = Color(0xFFFF7A96)
val DsiCloverColorDark = Color(0xFF63D999)
val DsiStarColorDark = Color(0xFFFFC95C)

@Immutable
data class CistaExtendedColors(
    val statusBackedUpFg: Color,
    val statusBackedUpBg: Color,
    val statusCloudOnlyFg: Color,
    val statusCloudOnlyBg: Color,
    val statusQueuedFg: Color,
    val statusQueuedBg: Color,
    val statusErrorFg: Color,
    val statusErrorBg: Color,
    val statusLocalFg: Color,
    val statusLocalBg: Color,
    val dateMilestoneFg: Color,
    val dateMilestoneBg: Color,
    val timestampRibbonFg: Color,
    val timestampRibbonBg: Color,
    val heroBackdrop: Color,
    val frameMatte: Color,
    val frameBorder: Color,
    val frameShadow: Color,
    val dsiHeart: Color,
    val dsiClover: Color,
    val dsiStar: Color,
    val scrim: Color,
    val onScrim: Color,
    val backdropGrainAlpha: Float,
    val isDark: Boolean
)

// 1. Estudio Neutro (Default — neutral architectural zinc canvas, burnt-amber camera accent)
val StudioNeutralLight = lightColorScheme(
    primary = Color(0xFFA34208),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE5D4),
    onPrimaryContainer = Color(0xFF3A1400),
    secondary = Color(0xFF3E444D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E9EE),
    onSecondaryContainer = Color(0xFF14171C),
    tertiary = Color(0xFF1B6443),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5EFE2),
    onTertiaryContainer = Color(0xFF0A2E1E),
    background = Color(0xFFF6F7F8),
    onBackground = Color(0xFF14161A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14161A),
    surfaceVariant = Color(0xFFECEEF1),
    onSurfaceVariant = Color(0xFF474C54),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F9FA),
    surfaceContainer = Color(0xFFF0F2F5),
    surfaceContainerHigh = Color(0xFFE8EBEF),
    surfaceContainerHighest = Color(0xFFDFE3E8),
    outline = Color(0xFF6F7580),
    outlineVariant = Color(0xFFC7CCD4),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF4A0D09)
)

val StudioNeutralDark = darkColorScheme(
    primary = Color(0xFFF49D66),
    onPrimary = Color(0xFF2E1000),
    primaryContainer = Color(0xFF6E2B04),
    onPrimaryContainer = Color(0xFFFFE4D2),
    secondary = Color(0xFFC4CAD4),
    onSecondary = Color(0xFF1B1F25),
    secondaryContainer = Color(0xFF2A2F37),
    onSecondaryContainer = Color(0xFFEDF0F5),
    tertiary = Color(0xFF6FD4A4),
    onTertiary = Color(0xFF062A19),
    tertiaryContainer = Color(0xFF154D34),
    onTertiaryContainer = Color(0xFFD1F6E3),
    background = Color(0xFF111214),
    onBackground = Color(0xFFF2F3F5),
    surface = Color(0xFF181A1D),
    onSurface = Color(0xFFF2F3F5),
    surfaceVariant = Color(0xFF25282D),
    onSurfaceVariant = Color(0xFFC2C7D0),
    surfaceContainerLowest = Color(0xFF0E0F11),
    surfaceContainerLow = Color(0xFF16181B),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF25292E),
    surfaceContainerHighest = Color(0xFF2F343A),
    outline = Color(0xFF7B818C),
    outlineVariant = Color(0xFF3E434B),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF56100C),
    errorContainer = Color(0xFF7A1D17),
    onErrorContainer = Color(0xFFFFDAD7)
)

// 2. Nostalgia DSi (Tactile camera-table cool stone + warm amber timestamp spirit)
val NostalgiaDsiLight = lightColorScheme(
    primary = Color(0xFFA83E04),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE3CC),
    onPrimaryContainer = Color(0xFF3B1300),
    secondary = Color(0xFF285578),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCEBF7),
    onSecondaryContainer = Color(0xFF0E2638),
    tertiary = Color(0xFF1A6943),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD4F2E2),
    onTertiaryContainer = Color(0xFF082D1B),
    background = Color(0xFFECEEF1),
    onBackground = Color(0xFF16181C),
    surface = Color(0xFFFAFAFB),
    onSurface = Color(0xFF16181C),
    surfaceVariant = Color(0xFFE1E5EA),
    onSurfaceVariant = Color(0xFF424750),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F5F7),
    surfaceContainer = Color(0xFFE8EBEF),
    surfaceContainerHigh = Color(0xFFDDE2E8),
    surfaceContainerHighest = Color(0xFFD2D8E0),
    outline = Color(0xFF686F7A),
    outlineVariant = Color(0xFFBEC5CF),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF4A0D09)
)

val NostalgiaDsiDark = darkColorScheme(
    primary = Color(0xFFFFA55C),
    onPrimary = Color(0xFF331100),
    primaryContainer = Color(0xFF702800),
    onPrimaryContainer = Color(0xFFFFE4CE),
    secondary = Color(0xFF8CC5F2),
    onSecondary = Color(0xFF06233B),
    secondaryContainer = Color(0xFF1A3F5E),
    onSecondaryContainer = Color(0xFFD8EEFF),
    tertiary = Color(0xFF6FD8A3),
    onTertiary = Color(0xFF062B18),
    tertiaryContainer = Color(0xFF144E32),
    onTertiaryContainer = Color(0xFFCFF7E2),
    background = Color(0xFF121417),
    onBackground = Color(0xFFF2F4F7),
    surface = Color(0xFF1A1D21),
    onSurface = Color(0xFFF2F4F7),
    surfaceVariant = Color(0xFF262B31),
    onSurfaceVariant = Color(0xFFC3C9D2),
    surfaceContainerLowest = Color(0xFF0E1013),
    surfaceContainerLow = Color(0xFF171A1E),
    surfaceContainer = Color(0xFF1F2329),
    surfaceContainerHigh = Color(0xFF272C33),
    surfaceContainerHighest = Color(0xFF313740),
    outline = Color(0xFF7D8490),
    outlineVariant = Color(0xFF404650),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF56100C),
    errorContainer = Color(0xFF7A1D17),
    onErrorContainer = Color(0xFFFFDAD7)
)

// 3. Arcilla Editorial (Warm archival clay — evolved from legacy Terracotta with strict WCAG)
val EditorialClayLight = lightColorScheme(
    primary = Color(0xFF9F3D22),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFCE2DA),
    onPrimaryContainer = Color(0xFF3D1307),
    secondary = Color(0xFF554A42),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFECE4DC),
    onSecondaryContainer = Color(0xFF1E1915),
    tertiary = Color(0xFF1F6648),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD6EFE3),
    onTertiaryContainer = Color(0xFF0A2E1E),
    background = Color(0xFFF7F4F0),
    onBackground = Color(0xFF1B1714),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1714),
    surfaceVariant = Color(0xFFEDE7E0),
    onSurfaceVariant = Color(0xFF514840),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F4F0),
    surfaceContainer = Color(0xFFF0EAE3),
    surfaceContainerHigh = Color(0xFFE7DFD7),
    surfaceContainerHighest = Color(0xFFDDD4CA),
    outline = Color(0xFF766B61),
    outlineVariant = Color(0xFFCCC2B8),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF4A0D09)
)

val EditorialClayDark = darkColorScheme(
    primary = Color(0xFFF29678),
    onPrimary = Color(0xFF330F04),
    primaryContainer = Color(0xFF6B2410),
    onPrimaryContainer = Color(0xFFFFDDD3),
    secondary = Color(0xFFD1C4B8),
    onSecondary = Color(0xFF261F19),
    secondaryContainer = Color(0xFF362E28),
    onSecondaryContainer = Color(0xFFF5EFE8),
    tertiary = Color(0xFF6ED2A2),
    onTertiary = Color(0xFF07291A),
    tertiaryContainer = Color(0xFF154D34),
    onTertiaryContainer = Color(0xFFCFF5E2),
    background = Color(0xFF14110F),
    onBackground = Color(0xFFF4EFE9),
    surface = Color(0xFF1C1815),
    onSurface = Color(0xFFF4EFE9),
    surfaceVariant = Color(0xFF2B2520),
    onSurfaceVariant = Color(0xFFCBC1B7),
    surfaceContainerLowest = Color(0xFF100E0C),
    surfaceContainerLow = Color(0xFF1A1613),
    surfaceContainer = Color(0xFF221D19),
    surfaceContainerHigh = Color(0xFF2B2520),
    surfaceContainerHighest = Color(0xFF352E28),
    outline = Color(0xFF877C71),
    outlineVariant = Color(0xFF473F38),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF56100C),
    errorContainer = Color(0xFF7A1D17),
    onErrorContainer = Color(0xFFFFDAD7)
)

// 4. Bosque Libélula (Botanical emerald & moss)
val DragonflyForestLight = lightColorScheme(
    primary = Color(0xFF1B6445),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3F0E1),
    onPrimaryContainer = Color(0xFF082D1D),
    secondary = Color(0xFF43594E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFE9E3),
    onSecondaryContainer = Color(0xFF14211A),
    tertiary = Color(0xFF9E4124),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFBE2DA),
    onTertiaryContainer = Color(0xFF3D1307),
    background = Color(0xFFF4F8F5),
    onBackground = Color(0xFF121C16),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121C16),
    surfaceVariant = Color(0xFFE4EDE7),
    onSurfaceVariant = Color(0xFF405248),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F8F4),
    surfaceContainer = Color(0xFFE8F0EB),
    surfaceContainerHigh = Color(0xFFDCE7E0),
    surfaceContainerHighest = Color(0xFFD0DDD5),
    outline = Color(0xFF63766B),
    outlineVariant = Color(0xFFBACBC1),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF4A0D09)
)

val DragonflyForestDark = darkColorScheme(
    primary = Color(0xFF72D9A9),
    onPrimary = Color(0xFF052B19),
    primaryContainer = Color(0xFF144E34),
    onPrimaryContainer = Color(0xFFC9F7E0),
    secondary = Color(0xFFB8CCC0),
    onSecondary = Color(0xFF1A2A21),
    secondaryContainer = Color(0xFF24372D),
    onSecondaryContainer = Color(0xFFEAF5EE),
    tertiary = Color(0xFFF29A7C),
    onTertiary = Color(0xFF330F04),
    tertiaryContainer = Color(0xFF6B2410),
    onTertiaryContainer = Color(0xFFFFDDD3),
    background = Color(0xFF0E1410),
    onBackground = Color(0xFFECF4EF),
    surface = Color(0xFF141D18),
    onSurface = Color(0xFFECF4EF),
    surfaceVariant = Color(0xFF202D25),
    onSurfaceVariant = Color(0xFFB9CCC0),
    surfaceContainerLowest = Color(0xFF0B100D),
    surfaceContainerLow = Color(0xFF131B16),
    surfaceContainer = Color(0xFF1A241E),
    surfaceContainerHigh = Color(0xFF222E27),
    surfaceContainerHighest = Color(0xFF2B3A31),
    outline = Color(0xFF73877B),
    outlineVariant = Color(0xFF384A40),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF56100C),
    errorContainer = Color(0xFF7A1D17),
    onErrorContainer = Color(0xFFFFDAD7)
)

// 5. Noche OLED (Pure #000000 AMOLED dark room with strong outline visibility)
val OledNightDark = darkColorScheme(
    primary = Color(0xFFF49D66),
    onPrimary = Color(0xFF2B0E00),
    primaryContainer = Color(0xFF6B2B05),
    onPrimaryContainer = Color(0xFFFFE4D2),
    secondary = Color(0xFFC8C8C8),
    onSecondary = Color(0xFF121212),
    secondaryContainer = Color(0xFF242424),
    onSecondaryContainer = Color(0xFFF5F5F5),
    tertiary = Color(0xFF6ED8A3),
    onTertiary = Color(0xFF042917),
    tertiaryContainer = Color(0xFF12472D),
    onTertiaryContainer = Color(0xFFCFF7E2),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFC7C7C7),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1F1F1F),
    surfaceContainerHighest = Color(0xFF292929),
    outline = Color(0xFF7A7A7A),
    outlineVariant = Color(0xFF3A3A3A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF4D0B07),
    errorContainer = Color(0xFF7A1812),
    onErrorContainer = Color(0xFFFFDAD6)
)

// Light fallback for OLED_NIGHT when user explicitly picks Claro mode
val OledNightLight = lightColorScheme(
    primary = Color(0xFF23262B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4E7EB),
    onPrimaryContainer = Color(0xFF121417),
    secondary = Color(0xFF474C54),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEBEDF0),
    onSecondaryContainer = Color(0xFF17191C),
    tertiary = Color(0xFF1B6443),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5EFE2),
    onTertiaryContainer = Color(0xFF0A2E1E),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF111214),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111214),
    surfaceVariant = Color(0xFFEEEEF0),
    onSurfaceVariant = Color(0xFF464A52),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F8),
    surfaceContainer = Color(0xFFEFEFF1),
    surfaceContainerHigh = Color(0xFFE7E7EA),
    surfaceContainerHighest = Color(0xFFDEDEE2),
    outline = Color(0xFF6E727A),
    outlineVariant = Color(0xFFC5C7CC),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF4A0D09)
)

// 6. Océano Pizarra (Deep slate blue)
val OceanSlateLight = lightColorScheme(
    primary = Color(0xFF1E5A8A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E9FA),
    onPrimaryContainer = Color(0xFF09253D),
    secondary = Color(0xFF455768),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFE8F0),
    onSecondaryContainer = Color(0xFF131E29),
    tertiary = Color(0xFF1B6443),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5EFE2),
    onTertiaryContainer = Color(0xFF0A2E1E),
    background = Color(0xFFF4F7FA),
    onBackground = Color(0xFF121A22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121A22),
    surfaceVariant = Color(0xFFE4ECF3),
    onSurfaceVariant = Color(0xFF41505F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F7FA),
    surfaceContainer = Color(0xFFE8EFF5),
    surfaceContainerHigh = Color(0xFFDDE6EF),
    surfaceContainerHighest = Color(0xFFD1DCE7),
    outline = Color(0xFF637486),
    outlineVariant = Color(0xFFBAC8D6),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF4A0D09)
)

val OceanSlateDark = darkColorScheme(
    primary = Color(0xFF83BFF4),
    onPrimary = Color(0xFF06233B),
    primaryContainer = Color(0xFF164368),
    onPrimaryContainer = Color(0xFFD4ECFF),
    secondary = Color(0xFFB9C9D8),
    onSecondary = Color(0xFF1B2834),
    secondaryContainer = Color(0xFF253443),
    onSecondaryContainer = Color(0xFFEAF2FA),
    tertiary = Color(0xFF6FD4A4),
    onTertiary = Color(0xFF062A19),
    tertiaryContainer = Color(0xFF154D34),
    onTertiaryContainer = Color(0xFFD1F6E3),
    background = Color(0xFF0D131A),
    onBackground = Color(0xFFEBF2F9),
    surface = Color(0xFF141D26),
    onSurface = Color(0xFFEBF2F9),
    surfaceVariant = Color(0xFF202C38),
    onSurfaceVariant = Color(0xFFBAC9D8),
    surfaceContainerLowest = Color(0xFF0A0F14),
    surfaceContainerLow = Color(0xFF121A22),
    surfaceContainer = Color(0xFF19242E),
    surfaceContainerHigh = Color(0xFF222F3C),
    surfaceContainerHighest = Color(0xFF2B3A49),
    outline = Color(0xFF738698),
    outlineVariant = Color(0xFF394B5C),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF56100C),
    errorContainer = Color(0xFF7A1D17),
    onErrorContainer = Color(0xFFFFDAD7)
)

// 7. Material You fallback (used on JVM tests / API < 31)
val MaterialYouFallbackLight = lightColorScheme(
    primary = Color(0xFF3C5370),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE7F7),
    onPrimaryContainer = Color(0xFF0F2138),
    secondary = Color(0xFF525A68),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4E7ED),
    onSecondaryContainer = Color(0xFF181C24),
    tertiary = Color(0xFF1B6443),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5EFE2),
    onTertiaryContainer = Color(0xFF0A2E1E),
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF15171C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF15171C),
    surfaceVariant = Color(0xFFE9ECF1),
    onSurfaceVariant = Color(0xFF454B57),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = Color(0xFFEEF0F4),
    surfaceContainerHigh = Color(0xFFE5E8EE),
    surfaceContainerHighest = Color(0xFFDCDFE7),
    outline = Color(0xFF6B7280),
    outlineVariant = Color(0xFFC3C9D4),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF4A0D09)
)

val MaterialYouFallbackDark = darkColorScheme(
    primary = Color(0xFF9EB9DC),
    onPrimary = Color(0xFF0F243D),
    primaryContainer = Color(0xFF284260),
    onPrimaryContainer = Color(0xFFDCE9FA),
    secondary = Color(0xFFC3C9D4),
    onSecondary = Color(0xFF1E222A),
    secondaryContainer = Color(0xFF2C313B),
    onSecondaryContainer = Color(0xFFEDF0F5),
    tertiary = Color(0xFF6FD4A4),
    onTertiary = Color(0xFF062A19),
    tertiaryContainer = Color(0xFF154D34),
    onTertiaryContainer = Color(0xFFD1F6E3),
    background = Color(0xFF111317),
    onBackground = Color(0xFFF0F2F5),
    surface = Color(0xFF171A20),
    onSurface = Color(0xFFF0F2F5),
    surfaceVariant = Color(0xFF242933),
    onSurfaceVariant = Color(0xFFC1C7D2),
    surfaceContainerLowest = Color(0xFF0D0F12),
    surfaceContainerLow = Color(0xFF15181E),
    surfaceContainer = Color(0xFF1D2129),
    surfaceContainerHigh = Color(0xFF252A33),
    surfaceContainerHighest = Color(0xFF2E3440),
    outline = Color(0xFF7B8391),
    outlineVariant = Color(0xFF3E4552),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF56100C),
    errorContainer = Color(0xFF7A1D17),
    onErrorContainer = Color(0xFFFFDAD7)
)

val DefaultLightExtendedColors = CistaExtendedColors(
    statusBackedUpFg = Color(0xFF0F4C30),
    statusBackedUpBg = Color(0xFFD8F0E3),
    statusCloudOnlyFg = Color(0xFF0E4068),
    statusCloudOnlyBg = Color(0xFFD9ECFA),
    statusQueuedFg = Color(0xFF643A00),
    statusQueuedBg = Color(0xFFFBE9CE),
    statusErrorFg = Color(0xFF7F1610),
    statusErrorBg = Color(0xFFFCE0DE),
    statusLocalFg = Color(0xFF353941),
    statusLocalBg = Color(0xFFE5E8EC),
    dateMilestoneFg = Color(0xFFF8F9FA),
    dateMilestoneBg = Color(0xFF17191D),
    timestampRibbonFg = Color(0xFFFFFFFF),
    timestampRibbonBg = Color(0xFF9E3B04),
    heroBackdrop = Color(0xFFECEEF1),
    frameMatte = Color(0xFFFFFFFF),
    frameBorder = Color(0xFF6F7580),
    frameShadow = Color(0x2E14161A),
    dsiHeart = DsiHeartColor,
    dsiClover = DsiCloverColor,
    dsiStar = DsiStarColor,
    scrim = Color(0xB80E1013),
    onScrim = Color(0xFFFFFFFF),
    backdropGrainAlpha = 0.025f,
    isDark = false
)

val DefaultDarkExtendedColors = CistaExtendedColors(
    statusBackedUpFg = Color(0xFFCFF5E2),
    statusBackedUpBg = Color(0xFF134830),
    statusCloudOnlyFg = Color(0xFFD4ECFF),
    statusCloudOnlyBg = Color(0xFF143F61),
    statusQueuedFg = Color(0xFFFFE5C2),
    statusQueuedBg = Color(0xFF5A3706),
    statusErrorFg = Color(0xFFFFDAD6),
    statusErrorBg = Color(0xFF731C16),
    statusLocalFg = Color(0xFFE6E9EE),
    statusLocalBg = Color(0xFF2B2F36),
    dateMilestoneFg = Color(0xFF121417),
    dateMilestoneBg = Color(0xFFF1F3F6),
    timestampRibbonFg = Color(0xFFFFFFFF),
    timestampRibbonBg = Color(0xFFA83E04),
    heroBackdrop = Color(0xFF14161A),
    frameMatte = Color(0xFFF5F6F8),
    frameBorder = Color(0xFF7B818C),
    frameShadow = Color(0x66000000),
    dsiHeart = DsiHeartColorDark,
    dsiClover = DsiCloverColorDark,
    dsiStar = DsiStarColorDark,
    scrim = Color(0xCC000000),
    onScrim = Color(0xFFFFFFFF),
    backdropGrainAlpha = 0.02f,
    isDark = true
)

val NostalgiaDsiLightExtendedColors = DefaultLightExtendedColors.copy(
    heroBackdrop = Color(0xFFE4E7EC),
    frameMatte = Color(0xFFFCFCFD),
    dateMilestoneBg = Color(0xFF15181C),
    dateMilestoneFg = Color(0xFFFAFAFC),
    timestampRibbonBg = Color(0xFFA33C03),
    timestampRibbonFg = Color(0xFFFFFFFF),
    backdropGrainAlpha = 0.03f
)

val EditorialClayLightExtendedColors = DefaultLightExtendedColors.copy(
    heroBackdrop = Color(0xFFECE5DD),
    frameMatte = Color(0xFFFFFDFA),
    frameBorder = Color(0xFF766B61),
    dateMilestoneBg = Color(0xFF221C18),
    dateMilestoneFg = Color(0xFFFAF6F1),
    timestampRibbonBg = Color(0xFF963519),
    timestampRibbonFg = Color(0xFFFFFFFF),
    backdropGrainAlpha = 0.03f
)

val DragonflyForestLightExtendedColors = DefaultLightExtendedColors.copy(
    heroBackdrop = Color(0xFFE3ECE6),
    frameBorder = Color(0xFF63766B),
    dateMilestoneBg = Color(0xFF14211A),
    dateMilestoneFg = Color(0xFFF3F8F4),
    timestampRibbonBg = Color(0xFF1B5E3F),
    timestampRibbonFg = Color(0xFFFFFFFF),
    backdropGrainAlpha = 0.025f
)

val OceanSlateLightExtendedColors = DefaultLightExtendedColors.copy(
    heroBackdrop = Color(0xFFE2EBF3),
    frameBorder = Color(0xFF637486),
    dateMilestoneBg = Color(0xFF13202D),
    dateMilestoneFg = Color(0xFFF3F7FA),
    timestampRibbonBg = Color(0xFF194F7B),
    timestampRibbonFg = Color(0xFFFFFFFF),
    backdropGrainAlpha = 0.025f
)

val OledNightDarkExtendedColors = DefaultDarkExtendedColors.copy(
    heroBackdrop = Color(0xFF000000),
    frameMatte = Color(0xFFECEEF0),
    frameBorder = Color(0xFF7A7A7A),
    dateMilestoneBg = Color(0xFFF5F5F5),
    dateMilestoneFg = Color(0xFF000000),
    timestampRibbonBg = Color(0xFFA83E04),
    timestampRibbonFg = Color(0xFFFFFFFF),
    backdropGrainAlpha = 0.0f
)

fun colorSchemeForPreset(preset: CistaThemePreset, darkTheme: Boolean): ColorScheme {
    return when (preset) {
        CistaThemePreset.STUDIO_NEUTRAL -> if (darkTheme) StudioNeutralDark else StudioNeutralLight
        CistaThemePreset.NOSTALGIA_DSI -> if (darkTheme) NostalgiaDsiDark else NostalgiaDsiLight
        CistaThemePreset.EDITORIAL_CLAY -> if (darkTheme) EditorialClayDark else EditorialClayLight
        CistaThemePreset.DRAGONFLY_FOREST -> if (darkTheme) DragonflyForestDark else DragonflyForestLight
        CistaThemePreset.OLED_NIGHT -> if (darkTheme) OledNightDark else OledNightLight
        CistaThemePreset.OCEAN_SLATE -> if (darkTheme) OceanSlateDark else OceanSlateLight
        CistaThemePreset.MATERIAL_YOU -> if (darkTheme) MaterialYouFallbackDark else MaterialYouFallbackLight
    }
}

fun extendedColorsForPreset(preset: CistaThemePreset, darkTheme: Boolean): CistaExtendedColors {
    return when {
        preset == CistaThemePreset.OLED_NIGHT && darkTheme -> OledNightDarkExtendedColors
        darkTheme -> DefaultDarkExtendedColors
        preset == CistaThemePreset.NOSTALGIA_DSI -> NostalgiaDsiLightExtendedColors
        preset == CistaThemePreset.EDITORIAL_CLAY -> EditorialClayLightExtendedColors
        preset == CistaThemePreset.DRAGONFLY_FOREST -> DragonflyForestLightExtendedColors
        preset == CistaThemePreset.OCEAN_SLATE -> OceanSlateLightExtendedColors
        else -> DefaultLightExtendedColors
    }
}
