package net.cloudpilotemu.android.model

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeChoice(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class OrientationChoice(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape"),
    SENSOR("Automatic")
}

enum class StretchMode(val label: String) {
    FIT("Fit screen"),
    FILL("Fill screen"),
    INTEGER("Integer scaling")
}

/**
 * Global application settings, persisted in SharedPreferences.
 *
 * Mirrors the former web app's KVS service defaults: volume 0.5, clipboard
 * integration off, network redirection off, etc. Per-session settings
 * (speed, audio, orientation, hotsync name) live in [SessionMeta] instead.
 */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("cloudpilot-settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(loadTheme())
    val theme: StateFlow<ThemeChoice> = _theme

    /** Id of the selected color theme preset (see ui.theme.THEME_PRESETS). */
    private val _themePreset = MutableStateFlow(loadThemePreset())
    val themePreset: StateFlow<String> = _themePreset

    private val _orientation = MutableStateFlow(loadOrientation())
    val orientation: StateFlow<OrientationChoice> = _orientation

    private val _stretch = MutableStateFlow(loadStretch())
    val stretch: StateFlow<StretchMode> = _stretch

    private val _volume = MutableStateFlow(loadFloat("volume", 0.5f))
    val volume: StateFlow<Float> = _volume

    private val _clipboardIntegration = MutableStateFlow(loadBoolean("clipboardIntegration", false))
    val clipboardIntegration: StateFlow<Boolean> = _clipboardIntegration

    private val _networkRedirection = MutableStateFlow(loadBoolean("networkRedirection", false))
    val networkRedirection: StateFlow<Boolean> = _networkRedirection

    private val _proxyServer = MutableStateFlow(prefs.getString("proxyServer", "") ?: "")
    val proxyServer: StateFlow<String> = _proxyServer

    private val _keepScreenOn = MutableStateFlow(loadBoolean("keepScreenOn", true))
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn

    private val _showHints = MutableStateFlow(loadBoolean("showHints", true))
    val showHints: StateFlow<Boolean> = _showHints

    private val _hapticFeedback = MutableStateFlow(loadBoolean("hapticFeedback", true))
    val hapticFeedback: StateFlow<Boolean> = _hapticFeedback

    fun setTheme(value: ThemeChoice) {
        _theme.value = value
        prefs.edit().putString("theme", value.name).apply()
    }

    fun setThemePreset(presetId: String) {
        _themePreset.value = presetId
        prefs.edit().putString("themePreset", presetId).apply()
    }

    fun setOrientation(value: OrientationChoice) {
        _orientation.value = value
        prefs.edit().putString("orientation", value.name).apply()
    }

    fun setStretch(value: StretchMode) {
        _stretch.value = value
        prefs.edit().putString("stretch", value.name).apply()
    }

    fun setVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _volume.value = clamped
        prefs.edit().putFloat("volume", clamped).apply()
    }

    fun setClipboardIntegration(value: Boolean) {
        _clipboardIntegration.value = value
        prefs.edit().putBoolean("clipboardIntegration", value).apply()
    }

    fun setNetworkRedirection(value: Boolean) {
        _networkRedirection.value = value
        prefs.edit().putBoolean("networkRedirection", value).apply()
    }

    fun setProxyServer(value: String) {
        _proxyServer.value = value
        prefs.edit().putString("proxyServer", value).apply()
    }

    fun setKeepScreenOn(value: Boolean) {
        _keepScreenOn.value = value
        prefs.edit().putBoolean("keepScreenOn", value).apply()
    }

    fun setShowHints(value: Boolean) {
        _showHints.value = value
        prefs.edit().putBoolean("showHints", value).apply()
    }

    fun setHapticFeedback(value: Boolean) {
        _hapticFeedback.value = value
        prefs.edit().putBoolean("hapticFeedback", value).apply()
    }

    private fun loadThemePreset(): String =
        prefs.getString("themePreset", "indigo") ?: "indigo"

    private fun loadTheme(): ThemeChoice =
        runCatching { ThemeChoice.valueOf(prefs.getString("theme", ThemeChoice.SYSTEM.name)!!) }
            .getOrDefault(ThemeChoice.SYSTEM)

    private fun loadOrientation(): OrientationChoice =
        runCatching {
            OrientationChoice.valueOf(prefs.getString("orientation", OrientationChoice.SENSOR.name)!!)
        }.getOrDefault(OrientationChoice.SENSOR)

    private fun loadStretch(): StretchMode =
        runCatching { StretchMode.valueOf(prefs.getString("stretch", StretchMode.FIT.name)!!) }
            .getOrDefault(StretchMode.FIT)

    private fun loadFloat(key: String, def: Float): Float = prefs.getFloat(key, def)

    private fun loadBoolean(key: String, def: Boolean): Boolean = prefs.getBoolean(key, def)
}
