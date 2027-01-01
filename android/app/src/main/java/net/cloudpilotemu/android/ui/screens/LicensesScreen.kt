package net.cloudpilotemu.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val LICENSES_TEXT = """CloudpilotEmu (this application)
Licensed under the GNU General Public License, version 2 (GPL-2.0).
The complete license text ships with the source code (LICENSE file).

Bundled native components
-------------------------
Palm OS Emulator (POSE) core ......... GPL-2.0 (Palm, Inc. based)
UAE m68k CPU core ................... GPL-2.0
ARM / uARM core ..................... GPL-2.0
ChaN FatFs .......................... zlib-style license
dosfstools (mkfs.fat / fsck.fat) .... GPL-2.0
miniz ............................... MIT License
nanopb .............................. zlib-style license

Android libraries
-----------------
Jetpack Compose / Material 3 ........ Apache-2.0
AndroidX Core / Activity ............ Apache-2.0
OkHttp / Okio ....................... Apache-2.0
Kotlin standard library ............. Apache-2.0

The Palm OS ROM images themselves are not distributed with this app
and remain copyrighted by their respective owners."""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Open-source licenses") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface))
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text(LICENSES_TEXT, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
