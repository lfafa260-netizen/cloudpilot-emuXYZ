package net.cloudpilotemu.android.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import net.cloudpilotemu.android.model.ThemeChoice

// CloudpilotEmu brand: deep indigo/violet primary (the original web theme
// used Ionic's #3880ff blue; the Android app uses a Material 3 baseline
// built around a single saturated primary with the classic Palm "graffiti
// green" silkscreen area reserved for the emulation canvas chrome).
private val LightColors =
    lightColorScheme(
        primary = Color(0xFF3D5AFE),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF4059D9),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFF00695C),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFB2DFDB),
        onSecondaryContainer = Color(0xFF00332C),
        tertiary = Color(0xFF6A1B9A),
        onTertiary = Color.White,
        error = Color(0xFFB00020),
        background = Color(0xFFF6F7FB),
        onBackground = Color(0xFF12141C),
        surface = Color.White,
        onSurface = Color(0xFF12141C),
        surfaceVariant = Color(0xFFE4E7F2),
        onSurfaceVariant = Color(0xFF44485E))

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF8FA6FF),
        onPrimary = Color(0xFF0A1B63),
        primaryContainer = Color(0xFF2A3A8F),
        onPrimaryContainer = Color(0xFFDCE4FF),
        secondary = Color(0xFF80CBC4),
        onSecondary = Color(0xFF00332C),
        secondaryContainer = Color(0xFF00574E),
        onSecondaryContainer = Color(0xFFB2DFDB),
        tertiary = Color(0xFFCE93D8),
        onTertiary = Color(0xFF38004D),
        background = Color(0xFF0D0F16),
        onBackground = Color(0xFFE3E6F5),
        surface = Color(0xFF161A26),
        onSurface = Color(0xFFE3E6F5),
        surfaceVariant = Color(0xFF242A3D),
        onSurfaceVariant = Color(0xFFAEB4CC))

private val AppTypography =
    Typography(
        headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
        titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
        titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 16.sp),
        bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp),
        bodySmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 12.sp),
        labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 14.sp))

@Composable
fun CloudpilotTheme(themeChoice: ThemeChoice, content: @Composable () -> Unit) {
    val darkTheme =
        when (themeChoice) {
            ThemeChoice.SYSTEM -> isSystemInDarkTheme()
            ThemeChoice.LIGHT -> false
            ThemeChoice.DARK -> true
        }
    val context = LocalContext.current
    val colorScheme =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            if (darkTheme) DarkColors else LightColors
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
