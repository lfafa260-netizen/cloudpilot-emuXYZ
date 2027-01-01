package net.cloudpilotemu.android.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import net.cloudpilotemu.android.model.ThemeChoice

private val AppTypography =
    Typography(
        headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
        titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
        titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 16.sp),
        bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp),
        bodySmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 12.sp),
        labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 14.sp))

/**
 * Applies the selected appearance mode (System / Light / Dark) on top of
 * the selected color theme preset. See [THEME_PRESETS] for the presets.
 */
@Composable
fun CloudpilotTheme(
    themeChoice: ThemeChoice,
    presetId: String,
    content: @Composable () -> Unit
) {
    val darkTheme =
        when (themeChoice) {
            ThemeChoice.SYSTEM -> isSystemInDarkTheme()
            ThemeChoice.LIGHT -> false
            ThemeChoice.DARK -> true
        }
    val context = LocalContext.current
    val preset = themePresetById(presetId)
    // The dynamic preset has no fixed schemes; on Android versions below
    // 12 (where wallpaper-based dynamic color is unavailable) it falls
    // back to the default Indigo preset.
    val fallback = themePresetById(DEFAULT_THEME_PRESET_ID)
    val lightScheme = preset.lightScheme ?: fallback.lightScheme!!
    val darkScheme = preset.darkScheme ?: fallback.darkScheme!!
    val colorScheme =
        when {
            preset.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            darkTheme -> darkScheme
            else -> lightScheme
        }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(colorScheme = colorScheme, typography = AppTypography, content = content)
}
