package net.cloudpilotemu.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import net.cloudpilotemu.android.model.OrientationChoice
import net.cloudpilotemu.android.model.StretchMode
import net.cloudpilotemu.android.model.ThemeChoice
import net.cloudpilotemu.android.ui.AppViewModel
import net.cloudpilotemu.android.ui.theme.THEME_PRESETS
import net.cloudpilotemu.android.ui.theme.ThemePreset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val settings = viewModel.settings
    val theme by settings.theme.collectAsState()
    val themePresetId by settings.themePreset.collectAsState()
    val orientation by settings.orientation.collectAsState()
    val stretch by settings.stretch.collectAsState()
    val volume by settings.volume.collectAsState()
    val clipboard by settings.clipboardIntegration.collectAsState()
    val network by settings.networkRedirection.collectAsState()
    val proxy by settings.proxyServer.collectAsState()
    val keepScreenOn by settings.keepScreenOn.collectAsState()
    val showHints by settings.showHints.collectAsState()
    val haptics by settings.hapticFeedback.collectAsState()

    var proxyDraft by remember(proxy) { mutableStateOf(proxy) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface))
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = false,
                    onClick = onBack,
                    icon = { Icon(Icons.Filled.List, contentDescription = null) },
                    label = { Text("Sessions") })
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Settings") })
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenAbout,
                    icon = { Icon(Icons.Filled.Info, contentDescription = null) },
                    label = { Text("About") })
            }
        }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
            item { SectionTitle("Appearance") }
            item {
                SettingRowChoice(
                    title = "Appearance",
                    value = theme.label,
                    options = ThemeChoice.entries.map { it to it.label },
                    selected = theme,
                    onSelect = { settings.setTheme(it) })
            }
            item {
                SettingRowChoice(
                    title = "Display orientation",
                    value = orientation.label,
                    options = OrientationChoice.entries.map { it to it.label },
                    selected = orientation,
                    onSelect = { settings.setOrientation(it) })
            }
            item {
                SettingRowChoice(
                    title = "Screen scaling",
                    value = stretch.label,
                    options = StretchMode.entries.map { it to it.label },
                    selected = stretch,
                    onSelect = { settings.setStretch(it) })
            }

            item { SectionTitle("Color theme") }
            item {
                Text(
                    "Color schemes apply to the whole app. Use the Appearance setting above to switch between light and dark variants.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 10.dp))
            }
            items(THEME_PRESETS.chunked(2)) { rowPresets ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowPresets.forEach { preset ->
                        ThemePresetCard(
                            preset = preset,
                            selected = preset.id == themePresetId,
                            modifier = Modifier.weight(1f),
                            onClick = { settings.setThemePreset(preset.id) })
                    }
                    if (rowPresets.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            item { SectionTitle("Audio") }
            item {
                Column {
                    Text("Volume: ${(volume * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = volume,
                        onValueChange = { settings.setVolume(it) },
                        valueRange = 0f..1f)
                }
            }

            item { SectionTitle("Integration") }
            item {
                SwitchRow(
                    title = "Clipboard integration",
                    subtitle = "Copy and paste between Android and Palm OS",
                    checked = clipboard,
                    onCheckedChange = { settings.setClipboardIntegration(it) })
            }
            item {
                SwitchRow(
                    title = "Network redirection",
                    subtitle = "Use the CloudpilotEmu network backend on your PC",
                    checked = network,
                    onCheckedChange = { settings.setNetworkRedirection(it) })
            }
            item {
                Column(Modifier.padding(vertical = 6.dp)) {
                    OutlinedTextField(
                        value = proxyDraft,
                        onValueChange = {
                            proxyDraft = it
                            settings.setProxyServer(it)
                        },
                        label = { Text("Proxy server address") },
                        placeholder = { Text("192.168.1.10 or http://192.168.1.10:8666") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    Text(
                        "Address of the network backend running on your PC (default ports 8666/8667).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                }
            }

            item { SectionTitle("Device") }
            item {
                SwitchRow(
                    title = "Keep screen on",
                    subtitle = "Prevent the display from sleeping while emulating",
                    checked = keepScreenOn,
                    onCheckedChange = { settings.setKeepScreenOn(it) })
            }
            item {
                SwitchRow(
                    title = "Show hints",
                    subtitle = "Show tips on the emulation screen",
                    checked = showHints,
                    onCheckedChange = { settings.setShowHints(it) })
            }
            item {
                SwitchRow(
                    title = "Haptic feedback",
                    subtitle = "Vibrate on hard-button presses",
                    checked = haptics,
                    onCheckedChange = { settings.setHapticFeedback(it) })
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun <T : Enum<T>> SettingRowChoice(
    title: String,
    value: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f))
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Change $title")
            }
            androidx.compose.material3.DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }) {
                options.forEach { (option, label) ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label) },
                        leadingIcon = {
                            if (option == selected) {
                                Icon(Icons.Filled.Check, contentDescription = null)
                            }
                        },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        })
                }
            }
        }
    }
}


@Composable
private fun ThemePresetCard(
    preset: ThemePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor =
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor)) {
        Box(Modifier.padding(12.dp)) {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    preset.preview.forEach { color ->
                        Box(
                            Modifier.size(20.dp).clip(CircleShape).background(color))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    preset.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1)
                Text(
                    preset.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2)
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
