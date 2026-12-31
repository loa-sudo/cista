package com.cista.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.cista.app.data.local.AppearanceMode
import com.cista.app.data.local.CistaThemePreset

val LocalCistaExtendedColors = staticCompositionLocalOf<CistaExtendedColors> {
    DefaultLightExtendedColors
}

val LocalReducedMotion = staticCompositionLocalOf { false }

object CistaThemeDefaults {
    val colors: CistaExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalCistaExtendedColors.current

    val reducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReducedMotion.current
}

@Composable
fun CistaTheme(
    preset: CistaThemePreset = CistaThemePreset.STUDIO_NEUTRAL,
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
    val scheme: ColorScheme = remember(preset, useDark, context) {
        if (preset == CistaThemePreset.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            colorSchemeForPreset(preset, useDark)
        }
    }
    val extendedColors = remember(preset, useDark) {
        extendedColorsForPreset(preset, useDark)
    }
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = context.findActivity() ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(activity.window, view)
            insetsController.isAppearanceLightStatusBars = !useDark
            insetsController.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(
        LocalCistaExtendedColors provides extendedColors,
        LocalReducedMotion provides reducedMotion
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = CistaTypography,
            shapes = CistaShapes,
            content = content
        )
    }
}

private tailrec fun Context.findActivity(): Activity? {
    return when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
