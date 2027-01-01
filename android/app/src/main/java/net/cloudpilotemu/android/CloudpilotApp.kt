package net.cloudpilotemu.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import net.cloudpilotemu.android.model.SessionMeta
import net.cloudpilotemu.android.ui.AppViewModel
import net.cloudpilotemu.android.ui.screens.AboutScreen
import net.cloudpilotemu.android.ui.screens.CardsScreen
import net.cloudpilotemu.android.ui.screens.EmulationScreen
import net.cloudpilotemu.android.ui.screens.LicensesScreen
import net.cloudpilotemu.android.ui.screens.SessionsScreen
import net.cloudpilotemu.android.ui.screens.SettingsScreen
import net.cloudpilotemu.android.ui.theme.CloudpilotTheme

class CloudpilotApplication : android.app.Application()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: AppViewModel = viewModel()
            val theme by viewModel.settings.theme.collectAsState()
            val themePreset by viewModel.settings.themePreset.collectAsState()
            CloudpilotTheme(theme, themePreset) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background) {
                    CloudpilotApp(viewModel)
                }
            }
        }
    }
}

/**
 * App navigation. This is a deliberately small hand-rolled back stack:
 * the app has four top-level destinations (sessions / emulation / cards /
 * settings / about / licenses) and the emulation screen needs imperative
 * control over pause-on-back, which the navigation library would only
 * complicate.
 */
sealed class Destination {
    data object Sessions : Destination()
    data class Emulation(val sessionId: String) : Destination()
    data class Cards(val sessionId: String) : Destination()
    data object Settings : Destination()
    data object About : Destination()
    data object Licenses : Destination()
}

@Composable
internal fun CloudpilotApp(viewModel: AppViewModel) {
    var backStack by remember { mutableStateOf(listOf<Destination>(Destination.Sessions)) }

    fun push(destination: Destination) {
        backStack = backStack + destination
    }

    fun pop() {
        if (backStack.size > 1) backStack = backStack.dropLast(1)
    }

    fun resetToSessions() {
        backStack = listOf(Destination.Sessions)
    }

    val current = backStack.last()
    when (current) {
        Destination.Sessions ->
            SessionsScreen(
                viewModel = viewModel,
                onOpenEmulation = { meta: SessionMeta -> push(Destination.Emulation(meta.id)) },
                onOpenSettings = { push(Destination.Settings) },
                onOpenAbout = { push(Destination.About) })

        is Destination.Emulation -> {
            val meta = viewModel.sessionStore.get(current.sessionId)
            if (meta == null) {
                // Session was deleted while navigating; fall back to list.
                LaunchedEffectFallback { resetToSessions() }
            } else {
                EmulationScreen(
                    viewModel = viewModel,
                    meta = meta,
                    onBack = { pop() },
                    onOpenSettings = { push(Destination.Settings) },
                    onOpenCards = { push(Destination.Cards(meta.id)) })
            }
        }

        is Destination.Cards -> {
            val meta = viewModel.sessionStore.get(current.sessionId)
            if (meta == null) {
                LaunchedEffectFallback { resetToSessions() }
            } else {
                CardsScreen(viewModel = viewModel, meta = meta, onBack = { pop() })
            }
        }

        Destination.Settings ->
            SettingsScreen(
                viewModel = viewModel,
                onBack = { pop() },
                onOpenAbout = { push(Destination.About) })

        Destination.About ->
            AboutScreen(
                onBack = { pop() },
                onOpenSettings = { push(Destination.Settings) },
                onOpenLicenses = { push(Destination.Licenses) })

        Destination.Licenses -> LicensesScreen(onBack = { pop() })
    }

    // Snackbar host: surface one-shot messages from the controller.
    val snackbarMessage by viewModel.snackbar.collectAsState()
    if (snackbarMessage != null) {
        androidx.compose.material3.SnackbarHost(
            hostState = rememberSnackbarHostState(snackbarMessage!!)) { data ->
                androidx.compose.material3.Snackbar(
                    snackbarData = data,
                    actionOnNewLine = false,
                    modifier = Modifier.padding(bottom = 72.dp))
            }
        androidx.compose.runtime.LaunchedEffect(snackbarMessage) {
            kotlinx.coroutines.delay(3500)
            viewModel.consumeMessage()
        }
    }
}

@Composable
private fun rememberSnackbarHostState(message: String): androidx.compose.material3.SnackbarHostState {
    val state = remember { androidx.compose.material3.SnackbarHostState() }
    androidx.compose.runtime.LaunchedEffect(message) {
        state.showSnackbar(message)
    }
    return state
}

@Composable
private fun LaunchedEffectFallback(action: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(Unit) { action() }
}
