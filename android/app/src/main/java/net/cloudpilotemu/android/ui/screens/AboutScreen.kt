package net.cloudpilotemu.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.cloudpilotemu.android.BuildConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLicenses: () -> Unit
) {
    val context = LocalContext.current
    val versionName = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: BuildConfig.VERSION_NAME

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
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
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text("Sessions") })
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenSettings,
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Settings") })
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Icon(Icons.Filled.Info, contentDescription = null) },
                    label = { Text("About") })
            }
        }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text("CloudpilotEmu", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text("Version $versionName", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))

            Text(
                "CloudpilotEmu is an emulator for classic Palm OS handheld devices. It runs PalmOS 1.0 through 4.2 on the Dragonball CPU (POSE core) and PalmOS 5 devices on ARM (the uARM core, including the paravirtualized rePalm).",
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "This Android port is fully native: a Kotlin/Jetpack Compose UI on top of the original C++ emulation cores (libcpemu / libuarm), built with the Android NDK. No WebView is involved.",
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "Features include Graffiti silkscreen input, hard buttons and D-pads, installable applications (.prc/.pdb), database backup to ZIP, savestates and memory images, FAT SD-card/Memory-Stick images that can be browsed and edited, clipboard integration, PWM speaker audio (Dragonball) and PCM audio (OS5), and network redirection through the CloudpilotEmu network backend.",
                style = MaterialTheme.typography.bodyMedium)

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text("License", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "CloudpilotEmu is free software released under the GNU General Public License version 2. The Palm OS Emulator (POSE) core, the ARM/uARM core, the dosfstools FAT utilities and the other bundled components retain their respective licenses; see the LICENSE file in the source distribution and the 'Open-source licenses' entry below for details.",
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onOpenLicenses) { Text("Open-source licenses") }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text("Credits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Original work by the CloudpilotEmu project (based on the Palm OS Emulator by Palm, Inc. and the PACE-based ARM emulation work). Android port: Kotlin/Jetpack Compose UI with the same native cores, for arm64-v8a and armeabi-v7a.",
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "Third-party components: UAE m68k core (GPL), ChaN FatFs (zlib-style), dosfstools (GPL), miniz (MIT), OkHttp (Apache-2.0), Jetpack Compose / Material 3 (Apache-2.0).",
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "You need a Palm OS ROM image for your device. ROM images are copyrighted by Palm; please only use images you are entitled to use.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
