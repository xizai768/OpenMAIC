package com.openmaic.nativeapp.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.openmaic.nativeapp.settings.ThemeMode

/**
 * Semantic colors for the app's own surfaces. Screens read these instead of
 * hard-coded colors so light and dark themes stay in sync.
 */
@Immutable
data class AppColors(
    val ink: Color,
    val muted: Color,
    val canvas: Color,
    val accent: Color,
    val onAccent: Color,
    val surface: Color,
    val accentSoft: Color,
    val warnSurface: Color,
    val warnText: Color,
    val errorSurface: Color,
    val errorText: Color,
    val field: Color,
    val outline: Color,
    val heroStart: Color,
    val heroEnd: Color,
)

val LightAppColors = AppColors(
    ink = Color(0xFF17212B),
    muted = Color(0xFF687783),
    canvas = Color(0xFFF5F7F8),
    accent = Color(0xFF256D68),
    onAccent = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFE7F1EF),
    warnSurface = Color(0xFFFFF4E5),
    warnText = Color(0xFF9B4A00),
    errorSurface = Color(0xFFFBEAEA),
    errorText = Color(0xFFB3261E),
    field = Color(0xFFF3F6F5),
    outline = Color(0xFFE2E8EA),
    heroStart = Color(0xFFDCEFEC),
    heroEnd = Color(0xFFF5FAF8),
)

val DarkAppColors = AppColors(
    ink = Color(0xFFE8F0F0),
    muted = Color(0xFF93A6AE),
    canvas = Color(0xFF0E1518),
    accent = Color(0xFF6FD3CA),
    onAccent = Color(0xFF04201E),
    surface = Color(0xFF192326),
    accentSoft = Color(0xFF173632),
    warnSurface = Color(0xFF3A2B17),
    warnText = Color(0xFFF2B872),
    errorSurface = Color(0xFF3B1E1D),
    errorText = Color(0xFFF4B4AE),
    field = Color(0xFF223035),
    outline = Color(0xFF2C3C42),
    heroStart = Color(0xFF183631),
    heroEnd = Color(0xFF162226),
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

val Ink: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.ink

val Muted: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.muted

val Canvas: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.canvas

val Accent: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.accent

val OnAccent: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.onAccent

val CardSurface: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.surface

val AccentSoft: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.accentSoft

val WarnSurface: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.warnSurface

val WarnText: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.warnText

val ErrorSurface: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.errorSurface

val ErrorText: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.errorText

val FieldSurface: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.field

val Hairline: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.outline

val HeroStart: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.heroStart

val HeroEnd: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.heroEnd

@Composable
fun OpenMaicTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (darkTheme) DarkAppColors else LightAppColors
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.ink,
            secondary = colors.accent,
            onSecondary = colors.onAccent,
            secondaryContainer = colors.accentSoft,
            onSecondaryContainer = colors.ink,
            tertiary = colors.accent,
            onTertiary = colors.onAccent,
            background = colors.canvas,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.field,
            onSurfaceVariant = colors.muted,
            surfaceContainerLowest = colors.canvas,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface,
            surfaceContainerHighest = colors.field,
            outline = colors.outline,
            outlineVariant = colors.outline,
            error = colors.errorText,
            onError = Color(0xFF2B0B0A),
            errorContainer = colors.errorSurface,
            onErrorContainer = colors.errorText,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.ink,
            secondary = colors.accent,
            onSecondary = colors.onAccent,
            secondaryContainer = colors.accentSoft,
            onSecondaryContainer = colors.ink,
            tertiary = colors.accent,
            onTertiary = colors.onAccent,
            background = colors.canvas,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.field,
            onSurfaceVariant = colors.muted,
            surfaceContainerLowest = colors.canvas,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface,
            surfaceContainerHighest = colors.field,
            outline = colors.outline,
            outlineVariant = colors.outline,
            error = colors.errorText,
            onError = Color.White,
            errorContainer = colors.errorSurface,
            onErrorContainer = colors.errorText,
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
            // Edge-to-edge on Android 15 ignores these colors, but older
            // releases still paint the system bars from them.
            @Suppress("DEPRECATION")
            run {
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
            }
        }
    }
    CompositionLocalProvider(LocalAppColors provides colors) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
