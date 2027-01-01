package net.cloudpilotemu.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cloudpilotemu.android.model.SessionMeta
import net.cloudpilotemu.android.model.deviceById
import net.cloudpilotemu.android.model.decodeOsVersion
import net.cloudpilotemu.android.model.effectiveDevice
import net.cloudpilotemu.android.ui.AppViewModel

/**
 * The sessions tab: every emulated device the user created, mirroring the
 * web app's sessions page (device, RAM, OS version, entry into emulation).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    viewModel: AppViewModel,
    onOpenEmulation: (SessionMeta) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val sessions by viewModel.sessions.collectAsState()
    val scope = rememberCoroutineScope()

    var createVisible by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SessionMeta?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionMeta?>(null) }
    var changeDeviceTarget by remember { mutableStateOf<SessionMeta?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("CloudpilotEmu") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface),
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { createVisible = true }) {
                Icon(Icons.Filled.Add, contentDescription = "New session")
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Icon(Icons.Filled.List, contentDescription = null) },
                    label = { Text("Sessions") })
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenSettings,
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Settings") })
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenAbout,
                    icon = { Icon(Icons.Filled.MoreVert, contentDescription = null) },
                    label = { Text("About") })
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (sessions.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(
                        "No sessions yet",
                        style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Create a session by picking a Palm OS ROM image. The ROM stays on this device and is only used by the emulation core.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "You need a ROM image for your device (e.g. from an old Palm handheld or a legally obtained dump).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(sessions, key = { it.id }) { meta ->
                        SessionCard(
                            meta = meta,
                            onOpen = {
                                viewModel.startSession(meta)
                                onOpenEmulation(meta)
                            },
                            onRename = { renameTarget = meta },
                            onChangeDevice = { changeDeviceTarget = meta },
                            onDelete = { deleteTarget = meta })
                    }
                }
            }
        }
    }

    if (createVisible) {
        CreateSessionDialog(
            viewModel = viewModel,
            onDismiss = { createVisible = false },
            onCreated = { meta ->
                createVisible = false
                scope.launch {
                    viewModel.startSession(meta)
                    onOpenEmulation(meta)
                }
            })
    }

    renameTarget?.let { meta ->
        var name by remember(meta.id) { mutableStateOf(meta.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename session") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameSession(meta, name.trim().ifBlank { meta.name })
                        renameTarget = null
                    }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            })
    }

    changeDeviceTarget?.let { meta ->
        ChangeDeviceDialog(
            viewModel = viewModel,
            meta = meta,
            onDismiss = { changeDeviceTarget = null },
            onDone = { changeDeviceTarget = null })
    }

    deleteTarget?.let { meta ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete session") },
            text = {
                Text(
                    "\"${meta.name}\" and its ROM, memory image and card will be deleted. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSession(meta)
                        deleteTarget = null
                    }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            })
    }
}

@Composable
private fun SessionCard(
    meta: SessionMeta,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onChangeDevice: () -> Unit,
    onDelete: () -> Unit
) {
    val device = effectiveDevice(meta)
    val osVersionText = decodeOsVersion(meta.osVersion)
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth().clickable { onOpen() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    meta.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                val details = buildString {
                    append(device.name)
                    append(", ").append(meta.ramSizeMb).append("MB RAM")
                    if (osVersionText.isNotBlank()) append(", OS ").append(osVersionText)
                }
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Session actions")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("Open") },
                    leadingIcon = { Icon(Icons.Filled.OpenInNew, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onOpen()
                    })
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    })
                DropdownMenuItem(
                    text = { Text("Change device") },
                    leadingIcon = { Icon(Icons.Filled.Smartphone, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onChangeDevice()
                    })
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error)
                    },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    })
            }
        }
    }
}

/**
 * Wizard that creates a session from a ROM file: pick the ROM, we inspect
 * it with the native core, then offer the matching devices.
 */
@Composable
private fun CreateSessionDialog(
    viewModel: AppViewModel,
    onDismiss: () -> Unit,
    onCreated: (SessionMeta) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    var romBytes by remember { mutableStateOf<ByteArray?>(null) }
    var romName by remember { mutableStateOf<String?>(null) }
    var inspection by remember { mutableStateOf<AppViewModel.RomInspection?>(null) }
    var selectedDeviceId by remember { mutableStateOf<String?>(null) }
    var sessionName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            busy = true
            error = null
            scope.launch {
                val data = withContext(Dispatchers.IO) { viewModel.readUri(uri) }
                val displayName =
                    withContext(Dispatchers.IO) {
                        context.contentResolver
                            .query(uri, null, null, null, null)
                            ?.use { cursor ->
                                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
                            }
                    }

                if (data == null) {
                    error = "Could not read the selected file."
                    busy = false
                    return@launch
                }

                val result = withContext(Dispatchers.Default) { viewModel.inspectRom(data) }
                romBytes = data
                romName = displayName ?: "ROM"
                inspection = result
                val defaultDevice =
                    viewModel.devicesForRom(result).firstOrNull { it.id == "PalmM515" }
                        ?: viewModel.devicesForRom(result).firstOrNull()
                selectedDeviceId = defaultDevice?.id
                sessionName =
                    when {
                        result.uarmInfo != null && result.uarmInfo!!.size >= 4 -> result.uarmInfo!![3]
                        result.cloudpilotInfo != null && result.cloudpilotInfo!!.isNotEmpty() ->
                            result.cloudpilotInfo!![0]
                        else -> romName ?: "My Palm"
                    }
                busy = false
            }
        }

    val devices = if (inspection != null) viewModel.devicesForRom(inspection!!) else emptyList()
    val selectedDevice = devices.firstOrNull { it.id == selectedDeviceId }

    // Scroll the device list to the preselected device once, when the
    // ROM inspection first produces the list.
    val deviceListState = rememberLazyListState()
    var scrolledToSelected by remember { mutableStateOf(false) }
    LaunchedEffect(devices.isNotEmpty()) {
        if (!scrolledToSelected && devices.isNotEmpty()) {
            val idx = devices.indexOfFirst { it.id == selectedDeviceId }
            if (idx > 0) deviceListState.scrollToItem(idx)
            scrolledToSelected = true
        }
    }
    val canCreate = romBytes != null && inspection?.valid == true && selectedDevice != null && !busy

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New session") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (romBytes == null) {
                    Text(
                        "Pick a Palm OS ROM image (PRC container or raw image). CloudpilotEmu supports PalmOS 1.0–4.2 (Dragonball) and PalmOS 5 devices (Tungsten E2/E3, rePalm).",
                        style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Choose ROM file")
                    }
                } else {
                    Text("ROM: ${romName ?: ""}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))

                    if (inspection?.valid != true) {
                        Text(
                            "This file does not look like a supported Palm OS ROM.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error)
                    } else {
                        OutlinedTextField(
                            value = sessionName,
                            onValueChange = { sessionName = it },
                            label = { Text("Session name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        Text("Device", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Only devices that can run this ROM are shown.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        LazyColumn(
                            state = deviceListState,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                            items(devices, key = { it.id }) { device ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { selectedDeviceId = device.id }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.RadioButton(
                                        selected = selectedDeviceId == device.id,
                                        onClick = { selectedDeviceId = device.id })
                                    Column {
                                        Text(device.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "${device.width}x${device.height}" +
                                                if (device.engine ==
                                                    net.cloudpilotemu.android.model.EngineType.UARM)
                                                    " · Palm OS 5" else " · Palm OS 1-4",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (inspection?.engine == net.cloudpilotemu.android.model.EngineType.UARM) {
                            val info = inspection?.uarmInfo
                            Text(
                                "Detected: ${info?.getOrNull(4) ?: ""} ${info?.getOrNull(3) ?: ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    Text("Inspecting ROM…", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canCreate,
                onClick = {
                    val device = selectedDevice ?: return@TextButton
                    val rom = romBytes ?: return@TextButton
                    val meta =
                        SessionMeta(
                            id = viewModel.newSessionId(),
                            name = sessionName.trim().ifBlank { device.name },
                            deviceId = device.id,
                            hotsyncName = "Cloudpilot",
                            screenSize = if (device.id == net.cloudpilotemu.android.model.REPALM_ID) "320x480" else null,
                            ramSizeMb = if (device.id == net.cloudpilotemu.android.model.REPALM_ID) 32 else 16)
                    viewModel.createSession(meta, rom)
                    onCreated(meta)
                }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}


 /**
 * Lets the user move an existing session to a different device profile
 * that supports its ROM (older ROMs only boot on specific hardware).
 */
@Composable
private fun ChangeDeviceDialog(
    viewModel: AppViewModel,
    meta: SessionMeta,
    onDismiss: () -> Unit,
    onDone: () -> Unit
) {
    var devices by remember(meta.id) { mutableStateOf<List<net.cloudpilotemu.android.model.Device>?>(null) }
    var selectedDeviceId by remember(meta.id) { mutableStateOf<String?>(null) }
    var errorText by remember(meta.id) { mutableStateOf<String?>(null) }
    val deviceListState = rememberLazyListState()

    LaunchedEffect(meta.id) {
        val rom =
            withContext(Dispatchers.IO) {
                viewModel.sessionStore.readFile(viewModel.sessionStore.romFile(meta.id))
            }
        if (rom == null) {
            errorText = "The ROM image of this session is missing."
            devices = emptyList()
            return@LaunchedEffect
        }
        val inspection = withContext(Dispatchers.Default) { viewModel.inspectRom(rom) }
        if (!inspection.valid) {
            errorText = "The ROM image of this session could not be read."
            devices = emptyList()
            return@LaunchedEffect
        }
        val compatible = viewModel.devicesForRom(inspection)
        devices = compatible
        selectedDeviceId =
            compatible.firstOrNull { it.id == meta.deviceId }?.id ?: compatible.firstOrNull()?.id
        val idx = compatible.indexOfFirst { it.id == selectedDeviceId }
        if (idx > 0) deviceListState.scrollToItem(idx)
    }

    val deviceList = devices
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change device") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "\"${meta.name}\" currently runs as ${effectiveDevice(meta).name}. " +
                        "Pick a device that supports this session's ROM:",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                when {
                    errorText != null ->
                        Text(
                            errorText!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error)
                    deviceList == null ->
                        Text(
                            "Checking which devices support this ROM\u2026",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    deviceList.isEmpty() ->
                        Text(
                            "No device supports this ROM.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error)
                    else -> {
                        LazyColumn(
                            state = deviceListState,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                            items(deviceList, key = { it.id }) { device ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { selectedDeviceId = device.id }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.RadioButton(
                                        selected = selectedDeviceId == device.id,
                                        onClick = { selectedDeviceId = device.id })
                                    Column {
                                        Text(device.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "${device.width}x${device.height}" +
                                                if (device.engine ==
                                                    net.cloudpilotemu.android.model.EngineType.UARM)
                                                    " · Palm OS 5" else " · Palm OS 1-4",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "The session memory is kept. If Palm OS misbehaves after switching device " +
                                "families, use \"Reset: hard\" from the emulation menu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedDeviceId != null,
                onClick = {
                    val target = selectedDeviceId ?: return@TextButton
                    viewModel.changeSessionDevice(meta, target)
                    onDone()
                }) { Text("Change device") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
