package net.cloudpilotemu.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import net.cloudpilotemu.android.BuildConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit, onOpenLicenses: () -> Unit = {}) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        Icon(
                            androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back")
                    }
                })
        }) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)
                .padding(16.dp)) {

            // ---------- brand header ----------
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(vertical = 28.dp),
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center) {
                        Icon(
                            androidx.compose.material.icons.Icons.Filled.Smartphone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(38.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "CloudpilotEmu for Android",
                        style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "by Sawyer",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------- about the project ----------
            AboutSection(
                icon = androidx.compose.material.icons.Icons.Filled.PhoneAndroid,
                title = "About this project") {
                Text(
                    "CloudpilotEmu for Android is a Palm OS emulator for Android phones and tablets. " +
                        "It runs original Palm OS ROMs (versions 1.0 through 5.4) and rePalm, the modern " +
                        "open-source reimplementation of Palm OS 5, directly on your device - no WebView, " +
                        "no wrapper: the emulator cores run as native code (NDK) under a fully native " +
                        "Kotlin and Jetpack Compose interface.")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Features include multiple device profiles (PalmPilot, Visor, Tungsten, TX and more), " +
                        "memory cards, local networking proxies, clipboard sync, savestates, and the " +
                        "classic Graffiti silkscreen with its hardware buttons.")
            }

            // ---------- fork credit ----------
            AboutSection(
                icon = androidx.compose.material.icons.Icons.Filled.Code,
                title = "A fork, with gratitude") {
                Text(
                    "This app is a fork of the original CloudpilotEmu project - over time, it has " +
                        "gradually evolved into a native Android port. The emulator cores by " +
                        "Sven Peter (Cloudpilot) and the uARM authors, as well as the Palm OS ROM " +
                        "handling and device definitions of the original project, are the foundation " +
                        "this work stands on. All respect and credit for the original work belongs " +
                        "to its authors; this fork simply brings the same beloved emulator to native " +
                        "Android with a modern interface.")
            }

            // ---------- thanks ----------
            AboutSection(
                icon = androidx.compose.material.icons.Icons.Filled.Favorite,
                title = "Thank you") {
                Text(
                    "Thank you to everyone who keeps classic Palm OS software alive - the emulator " +
                        "authors, ROM preservationists, homebrew developers, and every user still " +
                        "scribbling in Graffiti. If this app brought a smile to your old Palm-powered " +
                        "heart, the best thanks is to share it with a fellow Palm fan.")
            }

            Spacer(Modifier.height(20.dp))

            // ---------- legal ----------
            Text("Legal", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "CloudpilotEmu for Android is free software, released under the GNU General " +
                    "Public License version 3 (GPL-3.0). The emulator cores are licensed by " +
                    "their respective authors under the GPL. Palm OS is a trademark of Palm, Inc. " +
                    "This project is not affiliated with or endorsed by Palm, Inc. or ACCESS. " +
                    "You will need a Palm OS ROM image to use this emulator - please dump it " +
                    "from your own device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onOpenLicenses) {
                Text("Third-party open-source licenses")
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Made with care for classic handhelds. by Sawyer",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AboutSection(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        Modifier.fillMaxWidth().padding(bottom = 14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
