package net.cloudpilotemu.android.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/**
 * A named color theme: a fixed set of Material 3 light/dark color schemes
 * derived from one seed color.
 *
 * Themes here are purely color-template presets (the user asked for
 * exactly that): picking a preset re-skins the whole app — primary,
 * secondary and tertiary accents plus harmonized neutral surfaces — in
 * both its light and dark variants. The separate "Appearance" setting
 * (System / Light / Dark) decides which variant is active.
 *
 * The schemes are generated from each seed with a tonal mapping close to
 * Material 3's own (primary at tone 40/80, containers at 90/30, neutral
 * surfaces derived from the seed hue at very low saturation), so every
 * preset stays harmonious without hand-tuning ~40 colors per preset.
 */
data class ThemePreset(
    val id: String,
    val name: String,
    val description: String,
    /** True for the "Dynamic You" preset, which follows the wallpaper. */
    val dynamic: Boolean = false,
    val lightScheme: ColorScheme? = null,
    val darkScheme: ColorScheme? = null,
    /** Representative colors (primary, secondary, tertiary) for previews. */
    val preview: List<Color>
)

private fun seedHsl(seed: Color): FloatArray {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.toArgb(), hsl)
    return hsl
}

private fun hsl(hue: Float, saturation: Float, lightness: Float): Color =
    Color.hsl(
        ((hue % 360f) + 360f) % 360f,
        saturation.coerceIn(0f, 1f),
        lightness.coerceIn(0f, 1f))

private val lightError = Color(0xFFBA1A1A)
private val lightOnError = Color.White
private val lightErrorContainer = Color(0xFFFFDAD6)
private val lightOnErrorContainer = Color(0xFF410002)
private val darkError = Color(0xFFFFB4AB)
private val darkOnError = Color(0xFF690005)
private val darkErrorContainer = Color(0xFF93000A)
private val darkOnErrorContainer = Color(0xFFFFDAD6)

private fun buildLightScheme(h: Float, s: Float, tertiaryShift: Float): ColorScheme {
    val th = h + tertiaryShift
    return lightColorScheme(
        primary = hsl(h, s, 0.40f),
        onPrimary = hsl(h, s, 1.00f),
        primaryContainer = hsl(h, s * 0.55f, 0.90f),
        onPrimaryContainer = hsl(h, s, 0.12f),
        secondary = hsl(h, s * 0.45f, 0.40f),
        onSecondary = hsl(h, s, 1.00f),
        secondaryContainer = hsl(h, s * 0.30f, 0.90f),
        onSecondaryContainer = hsl(h, s * 0.50f, 0.14f),
        tertiary = hsl(th, s, 0.40f),
        onTertiary = hsl(th, s, 1.00f),
        tertiaryContainer = hsl(th, s * 0.50f, 0.90f),
        onTertiaryContainer = hsl(th, s, 0.14f),
        error = lightError,
        onError = lightOnError,
        errorContainer = lightErrorContainer,
        onErrorContainer = lightOnErrorContainer,
        background = hsl(h, s * 0.06f, 0.985f),
        onBackground = hsl(h, s * 0.08f, 0.10f),
        surface = hsl(h, s * 0.04f, 0.995f),
        onSurface = hsl(h, s * 0.08f, 0.10f),
        surfaceVariant = hsl(h, s * 0.10f, 0.94f),
        onSurfaceVariant = hsl(h, s * 0.12f, 0.32f),
        outline = hsl(h, s * 0.08f, 0.78f),
        outlineVariant = hsl(h, s * 0.08f, 0.88f),
        inverseSurface = hsl(h, s * 0.10f, 0.20f),
        inverseOnSurface = hsl(h, s * 0.05f, 0.95f),
        inversePrimary = hsl(h, s, 0.80f),
        surfaceDim = hsl(h, s * 0.05f, 0.94f),
        surfaceBright = hsl(h, s * 0.04f, 1.00f),
        surfaceContainerLowest = hsl(h, s * 0.04f, 1.00f),
        surfaceContainerLow = hsl(h, s * 0.05f, 0.97f),
        surfaceContainer = hsl(h, s * 0.05f, 0.95f),
        surfaceContainerHigh = hsl(h, s * 0.06f, 0.93f),
        surfaceContainerHighest = hsl(h, s * 0.07f, 0.91f))
}

private fun buildDarkScheme(
    h: Float,
    s: Float,
    tertiaryShift: Float,
    amoled: Boolean
): ColorScheme {
    val th = h + tertiaryShift
    val bgL = if (amoled) 0.00f else 0.07f
    val surfaceL = if (amoled) 0.00f else 0.10f
    val dimL = if (amoled) 0.00f else 0.07f
    val brightL = if (amoled) 0.05f else 0.16f
    val lowL = if (amoled) 0.03f else 0.14f
    val contL = if (amoled) 0.05f else 0.17f
    val highL = if (amoled) 0.08f else 0.21f
    val highestL = if (amoled) 0.11f else 0.25f
    return darkColorScheme(
        primary = hsl(h, s, 0.80f),
        onPrimary = hsl(h, s, 0.16f),
        primaryContainer = hsl(h, s * 0.65f, 0.30f),
        onPrimaryContainer = hsl(h, s * 0.35f, 0.92f),
        secondary = hsl(h, s * 0.45f, 0.80f),
        onSecondary = hsl(h, s * 0.45f, 0.16f),
        secondaryContainer = hsl(h, s * 0.35f, 0.28f),
        onSecondaryContainer = hsl(h, s * 0.30f, 0.92f),
        tertiary = hsl(th, s, 0.80f),
        onTertiary = hsl(th, s, 0.16f),
        tertiaryContainer = hsl(th, s * 0.55f, 0.30f),
        onTertiaryContainer = hsl(th, s * 0.35f, 0.92f),
        error = darkError,
        onError = darkOnError,
        errorContainer = darkErrorContainer,
        onErrorContainer = darkOnErrorContainer,
        background = hsl(h, s * 0.08f, bgL),
        onBackground = hsl(h, s * 0.08f, 0.92f),
        surface = hsl(h, s * 0.05f, surfaceL),
        onSurface = hsl(h, s * 0.08f, 0.92f),
        surfaceVariant = hsl(h, s * 0.10f, if (amoled) 0.10f else 0.20f),
        onSurfaceVariant = hsl(h, s * 0.12f, 0.78f),
        outline = hsl(h, s * 0.08f, 0.42f),
        outlineVariant = hsl(h, s * 0.08f, 0.30f),
        inverseSurface = hsl(h, s * 0.06f, 0.92f),
        inverseOnSurface = hsl(h, s * 0.08f, 0.14f),
        inversePrimary = hsl(h, s, 0.40f),
        surfaceDim = hsl(h, s * 0.05f, dimL),
        surfaceBright = hsl(h, s * 0.05f, brightL),
        surfaceContainerLowest = hsl(h, s * 0.05f, if (amoled) 0.00f else 0.08f),
        surfaceContainerLow = hsl(h, s * 0.06f, lowL),
        surfaceContainer = hsl(h, s * 0.06f, contL),
        surfaceContainerHigh = hsl(h, s * 0.07f, highL),
        surfaceContainerHighest = hsl(h, s * 0.08f, highestL))
}

private fun preset(
    id: String,
    name: String,
    description: String,
    seedHex: Long,
    tertiaryShift: Float = 60f,
    saturationScale: Float = 1f,
    amoled: Boolean = false
): ThemePreset {
    val seed = Color(seedHex)
    val hsl = seedHsl(seed)
    val h = hsl[0]
    // Keep a minimum chroma so muted seeds still read as their hue family,
    // unless the preset explicitly wants a near-monochrome look.
    val s = (hsl[1] * saturationScale).coerceIn(0.06f, 1f)
    val light = buildLightScheme(h, s, tertiaryShift)
    val dark = buildDarkScheme(h, s, tertiaryShift, amoled)
    return ThemePreset(
        id = id,
        name = name,
        description = description,
        dynamic = false,
        lightScheme = light,
        darkScheme = dark,
        preview = listOf(light.primary, light.secondary, light.tertiary))
}

/** A pleasant pink-leaning preview for the system dynamic preset. */
private val dynamicPreset =
    ThemePreset(
        id = "dynamic",
        name = "Dynamic You",
        description = "Matches your wallpaper (Android 12+)",
        dynamic = true,
        lightScheme = null,
        darkScheme = null,
        preview = listOf(Color(0xFF3D5AFE), Color(0xFF00BFA5), Color(0xFFFF5DA2)))

/** All available color theme presets, in display order. */
val THEME_PRESETS: List<ThemePreset> =
    listOf(
        preset("indigo", "Indigo", "The CloudpilotEmu brand blue", 0xFF3D5AFE),
        dynamicPreset,
        preset("ocean", "Ocean Blue", "Deep sea blue with teal accents", 0xFF0277BD, tertiaryShift = 60f),
        preset("lagoon", "Lagoon Teal", "Calm teal with a blue counterpoint", 0xFF009688, tertiaryShift = -60f),
        preset("emerald", "Emerald", "Fresh green fields", 0xFF00A676, tertiaryShift = 55f),
        preset("matcha", "Matcha", "Soft tea green, warm and earthy", 0xFF7CB342, tertiaryShift = 80f),
        preset("amber", "Amber Gold", "Golden honey with ember accents", 0xFFFFB300, tertiaryShift = -30f),
        preset("sunset", "Sunset Coral", "Warm coral dusk, teal evenings", 0xFFFB6F4C, tertiaryShift = 150f),
        preset("crimson", "Crimson", "Bold red with orange sparks", 0xFFD32F2F, tertiaryShift = 45f),
        preset("sakura", "Sakura Pink", "Soft cherry blossom pink", 0xFFF06292, tertiaryShift = 35f),
        preset("bubblegum", "Bubblegum", "Full-saturation hot pink", 0xFFFF5DA2, tertiaryShift = 55f),
        preset("rosewood", "Rosewood", "Deep raspberry pink, elegant", 0xFFC2185B, tertiaryShift = 45f),
        preset("lavender", "Lavender Haze", "Gentle violet with blue depth", 0xFF7E57C2, tertiaryShift = -55f),
        preset("violet", "Violet Storm", "Electric violet, magenta charged", 0xFF6A1FB5, tertiaryShift = 90f),
        preset("cyber", "Cyber Neon", "Cyan circuits, magenta signals", 0xFF00B8D4, tertiaryShift = 140f),
        preset("slate", "Slate Mono", "Quiet gray-blue, almost monochrome", 0xFF607D8B, saturationScale = 0.65f),
        preset(
            "midnight",
            "Midnight AMOLED",
            "True-black dark mode, deep blue light mode",
            0xFF304FFE,
            tertiaryShift = 280f,
            amoled = true))

const val DEFAULT_THEME_PRESET_ID = "indigo"

fun themePresetById(id: String): ThemePreset =
    THEME_PRESETS.firstOrNull { it.id == id } ?: THEME_PRESETS.first { it.id == DEFAULT_THEME_PRESET_ID }

