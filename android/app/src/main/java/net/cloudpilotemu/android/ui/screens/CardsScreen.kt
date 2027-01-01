package net.cloudpilotemu.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cloudpilotemu.android.NativeBridge
import net.cloudpilotemu.android.model.SessionMeta
import net.cloudpilotemu.android.model.formatBytes
import net.cloudpilotemu.android.ui.AppViewModel

/**
 * The "Cards" (storage) screen: browse the FAT filesystem of the mounted
 * SD card / Memory Stick, import & export files, create a new card image
 * and repair one with dosfstools — all through the native FAT code
 * (src/vfs + src/fstools, the same code the web app used).
 *
 * The card shown here is the image of the currently running session. When
 * no session is running, a stored card image of the session can still be
 * opened read/write and saved back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardsScreen(
    viewModel: AppViewModel,
    meta: SessionMeta,
    onBack: () -> Unit
) {
    val controller = viewModel.controller
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(true) }
    var cardBytes by remember { mutableStateOf<ByteArray?>(null) }
    var entries by remember { mutableStateOf<List<CardEntry>>(emptyList()) }
    var path by remember { mutableStateOf("/") }
    var bytesFree by remember { mutableStateOf(0L) }
    var bytesTotal by remember { mutableStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var showMkfs by remember { mutableStateOf(false) }
    var confirmEject by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CardEntry?>(null) }
    var pendingRename by remember { mutableStateOf<CardEntry?>(null) }

    val bridge = remember { NativeBridge() }
    val vfsHandle = remember { bridge.nativeVfsCreate() }

    androidx.compose.runtime.DisposableEffect(vfsHandle) {
        onDispose { runCatching { bridge.nativeVfsDestroy(vfsHandle) } }
    }

    suspend fun reload() {
        val bytes = cardBytes
        entries = emptyList()
        bytesFree = 0
        bytesTotal = 0
        if (bytes == null) {
            busy = false
            return
        }
        withContext(Dispatchers.Default) {
            val mounted = bridge.nativeVfsMount(vfsHandle, bytes)
            if (!mounted) {
                error = "Could not mount the card image."
                busy = false
                return@withContext
            }
            val list = bridge.nativeVfsList(vfsHandle, path)
            val parsed = parseEntries(list)
            val free = bridge.nativeVfsBytesFree(vfsHandle)
            val total = bridge.nativeVfsBytesTotal(vfsHandle)
            entries = parsed
            bytesFree = free
            bytesTotal = total
            busy = false
        }
    }

    LaunchedEffect(meta.id) {
        // Prefer the live card of the running session; fall back to the
        // stored image.
        val live = viewModel.sessionStore.readFile(viewModel.sessionStore.cardFile(meta.id))
        cardBytes = controller.currentSessionId()?.let { live }
        if (cardBytes == null) {
            cardBytes = viewModel.sessionStore.readFile(viewModel.sessionStore.cardFile(meta.id))
        }
        if (cardBytes == null) {
            busy = false
            return@LaunchedEffect
        }
        reload()
    }

    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    busy = true
                    val data = withContext(Dispatchers.IO) { viewModel.readUri(uri) }
                    if (data == null) {
                        error = "Could not read the selected file."
                        busy = false
                        return@launch
                    }
                    val name = queryDisplayName(viewModel, uri) ?: "file.bin"
                    val ok = withContext(Dispatchers.Default) {
                        importFile(bridge, vfsHandle, path, name, data)
                    }
                    if (ok != 0) {
                        error = "Import failed (error $ok)."
                        busy = false
                        return@launch
                    }
                    cardBytes = withContext(Dispatchers.Default) { bridge.nativeVfsGetImage(vfsHandle) }
                    reload()
                }
            }
        }

    var pendingExport by remember { mutableStateOf<Pair<CardEntry, ByteArray>?>(null) }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val pending = pendingExport
            if (uri != null && pending != null) {
                viewModel.saveAsFile(uri, pending.second)
                viewModel.showMessage("Exported ${pending.first.name}.")
            }
            pendingExport = null
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Memory card") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { scope.launch { busy = true; reload() } },
                        enabled = !busy) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Import file…") },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            onClick = {
                                menu = false
                                importLauncher.launch(arrayOf("*/*"))
                            })
                        DropdownMenuItem(
                            text = { Text("New folder") },
                            leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                            onClick = {
                                menu = false
                                pendingRename = CardEntry("__newfolder__", true, 0, 0, 0)
                                // handled specially below
                            })
                        DropdownMenuItem(
                            text = { Text("Create card image…") },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            onClick = {
                                menu = false
                                showMkfs = true
                            })
                        DropdownMenuItem(
                            text = { Text("Check & repair card…") },
                            leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null) },
                            onClick = {
                                menu = false
                                scope.launch {
                                    val bytes = cardBytes
                                    if (bytes != null) {
                                        busy = true
                                        val result = withContext(Dispatchers.Default) {
                                            bridge.nativeFsck(bytes)
                                        }
                                        busy = false
                                        if (result == null || result.size < 4) {
                                            error = "Card check failed."
                                        } else {
                                            val code = result[0].toInt() and 0xFF or
                                                ((result[1].toInt() and 0xFF) shl 8) or
                                                ((result[2].toInt() and 0xFF) shl 16) or
                                                ((result[3].toInt() and 0xFF) shl 24)
                                            val label = when (code) {
                                                1 -> "Card is healthy."
                                                2 -> "Card had errors and was repaired."
                                                3 -> "Card is invalid."
                                                else -> "Card could not be repaired."
                                            }
                                            if (result.size > 4) {
                                                cardBytes = result.copyOfRange(4, result.size)
                                            }
                                            viewModel.showMessage(label)
                                            reload()
                                        }
                                    }
                                }
                            })
                        DropdownMenuItem(
                            text = { Text("Eject card") },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = {
                                menu = false
                                confirmEject = true
                            })
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface))
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Text(
                if (path == "/") "Root" else path,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp))
            if (path != "/") {
                TextButton(onClick = {
                    path = parentPath(path)
                    scope.launch { busy = true; reload() }
                }) { Text("Up to parent folder") }
            }
            if (bytesTotal > 0) {
                Text(
                    "${formatBytes(bytesFree)} free of ${formatBytes(bytesTotal)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp))
            }

            when {
                cardBytes == null -> {
                    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(24.dp))
                        Text("No card image for this session.", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Import a card image or create a new one. Devices with an SD slot or Memory Stick will see it as their external storage.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { showMkfs = true }) { Text("Create card image") }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val ok = withContext(Dispatchers.Default) {
                                        val image = bridge.nativeMkfs(16, "card")
                                        image != null
                                    }
                                    if (ok) {
                                        // created with defaults; user flow is via dialog below
                                    }
                                }
                            }) { Text("Quick-create 16 MB card") }
                    }
                }
                entries.isEmpty() && !busy -> {
                    Text(
                        "This folder is empty.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp))
                }
                else -> {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(entries, key = { it.name }) { entry ->
                            CardEntryRow(
                                entry = entry,
                                onOpen = {
                                    if (entry.isDirectory) {
                                        path = joinPath(path, entry.name)
                                        scope.launch { busy = true; reload() }
                                    }
                                },
                                onExport = {
                                    scope.launch {
                                        busy = true
                                        val data = withContext(Dispatchers.Default) {
                                            bridge.nativeVfsReadFile(vfsHandle, joinPath(path, entry.name))
                                        }
                                        busy = false
                                        if (data != null) {
                                            pendingExport = entry to data
                                            exportLauncher.launch(entry.name)
                                        } else {
                                            error = "Could not read ${entry.name}."
                                        }
                                    }
                                },
                                onRename = { pendingRename = entry },
                                onDelete = { pendingDelete = entry })
                        }
                    }
                }
            }

            error?.let { err ->
                Text(
                    err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }

    if (showMkfs) {
        MkfsDialog(
            onDismiss = { showMkfs = false },
            onCreate = { sizeMb, label ->
                scope.launch {
                    busy = true
                    val image = withContext(Dispatchers.Default) { bridge.nativeMkfs(sizeMb, label) }
                    if (image == null) {
                        error = "Card creation failed."
                        busy = false
                    } else {
                        cardBytes = image
                        path = "/"
                        showMkfs = false
                        viewModel.showMessage("Card image created (${formatBytes(image.size.toLong())}).")
                        reload()
                    }
                }
            })
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${entry.name}?") },
            text = {
                Text(
                    if (entry.isDirectory) "The folder and its contents will be deleted."
                    else "The file will be deleted from the card.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = entry
                        pendingDelete = null
                        scope.launch {
                            busy = true
                            val failing = withContext(Dispatchers.Default) {
                                bridge.nativeVfsDeleteRecursive(vfsHandle, joinPath(path, target.name))
                            }
                            if (failing != null) {
                                error = "Could not delete $failing."
                            } else {
                                cardBytes = withContext(Dispatchers.Default) {
                                    bridge.nativeVfsGetImage(vfsHandle)
                                }
                                reload()
                            }
                            busy = false
                        }
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } })
    }

    pendingRename?.let { entry ->
        val isNewFolder = entry.name == "__newfolder__"
        var name by remember(entry.name) { mutableStateOf(if (isNewFolder) "" else entry.name) }
        AlertDialog(
            onDismissRequest = { pendingRename = null },
            title = { Text(if (isNewFolder) "New folder" else "Rename") },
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
                        val newName = name.trim()
                        pendingRename = null
                        if (newName.isNotBlank()) {
                            scope.launch {
                                busy = true
                                val ok = withContext(Dispatchers.Default) {
                                    if (isNewFolder) {
                                        bridge.nativeVfsMkdir(vfsHandle, joinPath(path, newName)) == 0
                                    } else {
                                        bridge.nativeVfsRename(
                                            vfsHandle,
                                            joinPath(path, entry.name),
                                            joinPath(path, newName)) == 0
                                    }
                                }
                                if (!ok) {
                                    error = "Operation failed."
                                    busy = false
                                } else {
                                    cardBytes = withContext(Dispatchers.Default) {
                                        bridge.nativeVfsGetImage(vfsHandle)
                                    }
                                    reload()
                                }
                            }
                        }
                    }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { pendingRename = null }) { Text("Cancel") } })
    }

    if (confirmEject) {
        AlertDialog(
            onDismissRequest = { confirmEject = false },
            title = { Text("Eject card?") },
            text = {
                Text(
                    "The card will be saved to this session and unmounted from the device. The stored image is kept.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEject = false
                        scope.launch {
                            val bytes = cardBytes
                            if (bytes != null) {
                                viewModel.sessionStore.writeFile(
                                    viewModel.sessionStore.cardFile(meta.id), bytes)
                                controller.setCardImage(null)
                                viewModel.showMessage("Card ejected and saved.")
                            }
                            cardBytes = null
                            entries = emptyList()
                        }
                    }) { Text("Eject") }
            },
            dismissButton = { TextButton(onClick = { confirmEject = false }) { Text("Cancel") } })
    }
}

private data class CardEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val attributes: Int,
    val modified: Long
)

private fun parseEntries(raw: Array<String>): List<CardEntry> =
    raw.mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size < 5) return@mapNotNull null
        CardEntry(
            name = parts[0],
            isDirectory = parts[1] == "1",
            size = parts[2].toLongOrNull() ?: 0,
            attributes = parts[3].toIntOrNull() ?: 0,
            modified = parts[4].toLongOrNull() ?: 0)
    }.filter { it.name.isNotBlank() }

private fun joinPath(dir: String, name: String): String =
    if (dir == "/") "/$name" else "$dir/$name"

private fun parentPath(path: String): String {
    val trimmed = path.trimEnd('/')
    val idx = trimmed.lastIndexOf('/')
    return if (idx <= 0) "/" else trimmed.substring(0, idx)
}

private fun importFile(bridge: NativeBridge, handle: Long, dir: String, name: String, data: ByteArray): Int {
    val target = joinPath(dir, name)
    return bridge.nativeVfsWriteFile(handle, target, data)
}

private fun queryDisplayName(viewModel: AppViewModel, uri: android.net.Uri): String? {
    val resolver = viewModel.getApplication<android.app.Application>().contentResolver
    return try {
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    }
}

@Composable
private fun CardEntryRow(
    entry: CardEntry,
    onOpen: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember(entry.name) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = entry.isDirectory) { onOpen() }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            if (!entry.isDirectory) {
                Text(
                    formatBytes(entry.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Entry actions")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (!entry.isDirectory) {
                    DropdownMenuItem(text = { Text("Export…") }, onClick = {
                        menu = false
                        onExport()
                    })
                }
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = {
                        menu = false
                        onRename()
                    })
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    },
                    onClick = {
                        menu = false
                        onDelete()
                    })
            }
        }
    }
    // Keep referenced icons warm for tree-shaking friendliness.
    @Suppress("UNUSED_EXPRESSION")
    val unused: List<ImageVector> = listOf(Icons.AutoMirrored.Filled.List)
}

@Composable
private fun MkfsDialog(onDismiss: () -> Unit, onCreate: (Int, String) -> Unit) {
    var sizeMb by remember { mutableStateOf(16) }
    var label by remember { mutableStateOf("card") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create card image") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Creates a freshly formatted FAT card image. Palm OS devices accept cards from 4 MB to 128 MB.",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Text("Size", style = MaterialTheme.typography.labelLarge)
                listOf(4, 8, 16, 32, 64, 128).forEach { size ->
                    Row(
                        Modifier.fillMaxWidth().clickable { sizeMb = size }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(
                            selected = sizeMb == size,
                            onClick = { sizeMb = size })
                        Text("$size MB")
                    }
                }
                Spacer(Modifier.height(8.dp))
               _outlinedLabel(label) { label = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(sizeMb, label.ifBlank { "card" }) }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun _outlinedLabel(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text("Volume label") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth())
}
