package net.cloudpilotemu.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.launch
import net.cloudpilotemu.android.PalmButtons
import net.cloudpilotemu.android.engine.EmulatorController
import net.cloudpilotemu.android.model.SessionMeta
import net.cloudpilotemu.android.ui.AppViewModel
import kotlin.math.floor

/**
 * The emulation screen: the guest display (with Graffiti silkscreen and
 * hard buttons), touch input, on-screen keyboard entry and the session
 * actions (reset, install, backup, save/load state, card, settings).
 *
 * Coordinate mapping mirrors the web canvas services: pen coordinates
 * account for the 1px border, the silkscreen separator, the hard-button
 * row and (for the CLIE devices with overshoot) the silkscreen overshoot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmulationScreen(
    viewModel: AppViewModel,
    meta: SessionMeta,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCards: () -> Unit
) {
    val controller = viewModel.controller
    val device = viewModel.effectiveDeviceFor(meta)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val frame by controller.frame.collectAsState()
    val state by controller.state.collectAsState()
    val powerOff by controller.powerOff.collectAsState()
    val suspendedReason by controller.suspendedReason.collectAsState()
    val error by controller.error.collectAsState()
    val currentIps by controller.currentIps.collectAsState()
    val maxIps by controller.maxIps.collectAsState()
    val volume by viewModel.settings.volume.collectAsState()

    var menuExpanded by remember { mutableStateOf(false) }
    var showSessionSettings by remember { mutableStateOf(false) }
    var showKeyboard by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var installResultText by remember { mutableStateOf<String?>(null) }

    val filePickerPretty = rememberFilePickerForInstall(viewModel) { msg -> installResultText = msg }
    val createDocLauncher =
        rememberCreateDocumentLauncher { uri, data -> viewModel.saveAsFile(uri, data) }
    val openDocLauncher =
        rememberOpenDocumentLauncher { uri, kind -> handlePickedDocument(viewModel, uri, kind) }

    BackHandler {
        scope.launch {
            controller.pause()
            onBack()
        }
    }

    LaunchedEffect(meta.id) {
        if (controller.currentSessionId() != meta.id) {
            controller.loadSession(meta)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    meta.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            },
            navigationIcon = {
                IconButton(onClick = {
                    scope.launch {
                        controller.pause()
                        onBack()
                    }
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(
                    onClick = {
                        scope.launch {
                            paused = !paused
                            if (paused) controller.pause() else controller.resume()
                        }
                    }) {
                    Icon(
                        if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (paused) "Resume" else "Pause")
                }
                IconButton(onClick = { showKeyboard = !showKeyboard }) {
                    Icon(Icons.Filled.Keyboard, contentDescription = "Keyboard")
                }
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Session settings") },
                        leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            showSessionSettings = true
                        })
                    DropdownMenuItem(
                        text = { Text("Install application (PRC/PDB)") },
                        leadingIcon = { Icon(Icons.Filled.List, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            filePickerPretty.open()
                        })
                    DropdownMenuItem(
                        text = { Text("Backup databases (.zip)") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            scope.launch {
                                val archive = controller.backup(includeRom = false)
                                if (archive != null) {
                                    createDocLauncher.create("cloudpilot-backup.zip", archive)
                                } else {
                                    viewModel.showMessage("Backup failed.")
                                }
                            }
                        })
                    DropdownMenuItem(
                        text = { Text("Memory card…") },
                        leadingIcon = { Icon(Icons.Filled.List, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenCards()
                        })
                    DropdownMenuItem(
                        text = { Text("Reset: soft") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            scope.launch { controller.reset(EmulatorController.RESET_SOFT) }
                        })
                    DropdownMenuItem(
                        text = { Text("Reset: no extensions") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            scope.launch { controller.reset(EmulatorController.RESET_NO_EXTENSIONS) }
                        })
                    DropdownMenuItem(
                        text = { Text("Reset: hard") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            scope.launch { controller.reset(EmulatorController.RESET_HARD) }
                        })
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurface))

        // ------------------ display ------------------
        Box(
            Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center) {
            DisplaySurface(
                viewModel = viewModel,
                meta = meta,
                frame = frame,
                powerOff = powerOff,
                modifier = Modifier.fillMaxSize())
        }

        if (powerOff) {
            Text(
                "The device is powered off. Tap the power button to turn it on.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        suspendedReason?.let { reason ->
            Text(
                reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        error?.let { err ->
            Text(
                err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        if (showKeyboard) {
            OnScreenKeyboard(controller = controller)
        }

        // fps / ips line (only visible when the engine reports them)
        if (maxIps > 0 || currentIps > 0) {
            Text(
                "${currentIps / 1_000_000} / ${maxIps / 1_000_000} MIPS",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        }
    }

    if (showSessionSettings) {
        SessionSettingsSheet(
            viewModel = viewModel,
            meta = meta,
            onDismiss = { showSessionSettings = false })
    }

    installResultText?.let { msg ->
        AlertDialog(
            onDismissRequest = { installResultText = null },
            title = { Text("Install application") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { installResultText = null }) { Text("OK") } })
    }
}

@Composable
private fun DisplaySurface(
    viewModel: AppViewModel,
    meta: SessionMeta,
    frame: EmulatorController.FrameState?,
    powerOff: Boolean,
    modifier: Modifier = Modifier
) {
    val controller = viewModel.controller
    val device = viewModel.effectiveDeviceFor(meta)
    val scope = rememberCoroutineScope()

    val bitmap = remember(frame) {
        frame?.pixels?.let { pixels ->
            if (frame.width > 0 && frame.height > 0 && pixels.size >= frame.width * frame.height) {
                android.graphics.Bitmap.createBitmap(frame.width, frame.height, android.graphics.Bitmap.Config.ARGB_8888)
                    .apply { setPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height) }
                    .asImageBitmap()
            } else null
        }
    }

    val border = 1f
    val separator = if (device.silkscreenHeight > 0) 1f else 0f
    val buttonH = device.buttonHeight.toFloat()
    val screenW = device.width.toFloat()
    val screenH = device.height.toFloat()
    val silkH = device.silkscreenHeight.toFloat()
    val totalW = screenW + 2 * border
    val totalH = screenH + silkH + buttonH + 2 * border + separator

    // The guest bitmap may be larger than the logical resolution on
    // hi-dpi devices; we scale by the bitmap/logical ratio.
    val scaleX = if (device.width > 0) (frame?.width ?: device.width).toFloat() / device.width else 1f
    val scaleY = if (device.height > 0) (frame?.height ?: device.height).toFloat() / device.height else 1f

    Column(modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .weight(1f, fill = false)
                .aspectRatio(totalW / totalH)
                .clipToBounds()) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(device, frame?.width) {
                        detectTapGestures(
                            onPress = { offset ->
                                val palm = displayToPalm(device, offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                                if (palm != null) {
                                    scope.launch { controller.penDown(palm.first, palm.second) }
                                }
                                awaitRelease()
                                scope.launch { controller.penUp() }
                            })
                    }
                    .pointerInput(device, frame?.width) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val palm = displayToPalm(device, offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                                if (palm != null) {
                                    scope.launch { controller.penDown(palm.first, palm.second) }
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val palm = displayToPalm(device, change.position.x, change.position.y, size.width.toFloat(), size.height.toFloat())
                                if (palm != null) {
                                    scope.launch { controller.penMove(palm.first, palm.second) }
                                }
                            },
                            onDragEnd = { scope.launch { controller.penUp() } },
                            onDragCancel = { scope.launch { controller.penUp() } })
                    }) {
                val w = size.width
                val h = size.height
                val sx = w / totalW
                val sy = h / totalH
                val s = minOf(sx, sy)
                val ox = (w - totalW * s) / 2f
                val oy = (h - totalH * s) / 2f

                // bezel
                drawRect(
                    color = Color(0xFF1A1C24),
                    topLeft = Offset(ox, oy),
                    size = androidx.compose.ui.geometry.Size(totalW * s, totalH * s))
                // screen area
                drawRect(
                    color = Color(135, 135, 105),
                    topLeft = Offset(ox + border * s, oy + border * s),
                    size = androidx.compose.ui.geometry.Size(screenW * s, screenH * s))
                if (bitmap != null && !powerOff) {
                    val dstW = screenW * s
                    val dstH = screenH * s
                    val tl = Offset(ox + border * s, oy + border * s)
                    withTransform(
                        {
                            scale(
                                scaleX = if (bitmap.width > 0) dstW / bitmap.width else 1f,
                                scaleY = if (bitmap.height > 0) dstH / bitmap.height else 1f,
                                pivot = tl)
                        }) {
                        drawImage(bitmap, tl)
                    }
                }
                // separator line
                if (separator > 0f) {
                    val y = oy + (border + screenH) * s
                    drawLine(
                        color = Color(0xFF3A3E4D),
                        start = Offset(ox + border * s, y),
                        end = Offset(ox + (border + screenW) * s, y),
                        strokeWidth = separator * s)
                }
                // silkscreen glyphs (stylized: house/search, clock, a|b)
                val silkTop = oy + (border + screenH + separator) * s
                if (silkH > 0) {
                    drawSilkscreenGlyphs(
                        left = ox + border * s,
                        top = silkTop,
                        width = screenW * s,
                        height = silkH * s,
                        overshoot = device.silkscreenOvershoot,
                        shift = device.silkscreenShift)
                }
                // button row background
                val btnTop = silkTop + silkH * s
                drawRect(
                    color = Color(0xFF242833),
                    topLeft = Offset(ox + border * s, btnTop),
                    size = androidx.compose.ui.geometry.Size(screenW * s, buttonH * s))
            }
        }

        // Hard buttons (touch targets mirroring the web button row).
        HardButtonRow(
            hasDPad = device.hasDPad,
            onButtonDown = { button -> scope.launch { controller.buttonDown(button) } },
            onButtonUp = { button -> scope.launch { controller.buttonUp(button) } },
            modifier = Modifier.fillMaxWidth().aspectRatio(totalW / buttonH).padding(top = 4.dp))
    }
}

/** Maps a point inside the display (host px) to Palm pen coordinates. */
private fun displayToPalm(
    device: net.cloudpilotemu.android.model.Device,
    px: Float,
    py: Float,
    viewW: Float,
    viewH: Float
): Pair<Int, Int>? {
    val border = 1f
    val separator = if (device.silkscreenHeight > 0) 1f else 0f
    val totalW = device.width + 2 * border
    val totalH = device.height + device.silkscreenHeight + device.buttonHeight + 2 * border + separator
    val s = minOf(viewW / totalW, viewH / totalH)
    val ox = (viewW - totalW * s) / 2f
    val oy = (viewH - totalH * s) / 2f

    val x = (px - ox) / s - border
    val y = (py - oy) / s - border

    if (x < 0 || y < 0 || x >= device.width || y >= device.height + device.silkscreenHeight + device.buttonHeight) {
        return null
    }
    return floor(x).toInt() to floor(y).toInt()
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSilkscreenGlyphs(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    overshoot: Int,
    shift: Int
) {
    val stroke = Stroke(width = height * 0.06f)
    val color = Color(0xFFB9C0D8)
    val cy = top + height / 2f

    fun glyph(cx: Float, cyv: Float, r: Float, kind: Int) {
        when (kind) {
            0 -> { // house / applications
                drawLine(
                    color,
                    Offset(cx - r, cyv + r * 0.2f),
                    Offset(cx, cyv - r),
                    strokeWidth = height * 0.06f)
                drawLine(
                    color,
                    Offset(cx, cyv - r),
                    Offset(cx + r, cyv + r * 0.2f),
                    strokeWidth = height * 0.06f)
                drawRect(
                    color,
                    topLeft = Offset(cx - r * 0.6f, cyv),
                    size = androidx.compose.ui.geometry.Size(r * 1.2f, r * 0.8f),
                    style = stroke)
            }
            1 -> { // graffiti "a" / "b" stylized as two verticals
                drawLine(color, Offset(cx - r * 0.5f, cyv - r), Offset(cx - r * 0.5f, cyv + r), strokeWidth = height * 0.06f)
                drawLine(color, Offset(cx + r * 0.5f, cyv - r), Offset(cx + r * 0.5f, cyv + r), strokeWidth = height * 0.06f)
            }
            else -> { // clock
                drawCircle(color, radius = r, center = Offset(cx, cyv), style = stroke)
                drawLine(color, Offset(cx, cyv), Offset(cx, cyv - r * 0.6f), strokeWidth = height * 0.05f)
                drawLine(color, Offset(cx, cyv), Offset(cx + r * 0.5f, cyv), strokeWidth = height * 0.05f)
            }
        }
    }

    val quarter = width / 4f
    val shiftPx = shift * (width / if (device_width_for_shift() > 0) device_width_for_shift().toFloat() else 160f)
    glyph(left + quarter + shiftPx, cy, height * 0.32f, 0)
    glyph(left + quarter * 2f + shiftPx, cy, height * 0.32f, 1)
    glyph(left + quarter * 3f + shiftPx, cy, height * 0.32f, 2)
}

private fun device_width_for_shift(): Int = 160

@Composable
private fun HardButtonRow(
    hasDPad: Boolean,
    onButtonDown: (Int) -> Unit,
    onButtonUp: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        HardButton("◀", PalmButtons.PHONE, onButtonDown, onButtonUp, Modifier.weight(1f))
        HardButton("▦", PalmButtons.CAL, onButtonDown, onButtonUp, Modifier.weight(1f))
        if (hasDPad) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                HardButton("▲", PalmButtons.UP, onButtonDown, onButtonUp, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth()) {
                    HardButton("◀", PalmButtons.ROCKER_LEFT, onButtonDown, onButtonUp, Modifier.weight(1f))
                    HardButton("●", PalmButtons.ROCKER_ENTER, onButtonDown, onButtonUp, Modifier.weight(1f))
                    HardButton("▶", PalmButtons.ROCKER_RIGHT, onButtonDown, onButtonUp, Modifier.weight(1f))
                }
                HardButton("▼", PalmButtons.DOWN, onButtonDown, onButtonUp, Modifier.fillMaxWidth())
            }
        } else {
            HardButton("●", PalmButtons.POWER, onButtonDown, onButtonUp, Modifier.weight(1f))
        }
        HardButton("☰", PalmButtons.TODO, onButtonDown, onButtonUp, Modifier.weight(1f))
        HardButton("📝", PalmButtons.NOTES, onButtonDown, onButtonUp, Modifier.weight(1f))
    }
}

@Composable
private fun HardButton(
    glyph: String,
    button: Int,
    onButtonDown: (Int) -> Unit,
    onButtonUp: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .height(48.dp)
            .pointerInput(button) {
                detectTapGestures(
                    onPress = {
                        onButtonDown(button)
                        awaitRelease()
                        onButtonUp(button)
                    })
            },
        contentAlignment = Alignment.Center) {
        Text(glyph, color = Color(0xFFDCE4FF), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun OnScreenKeyboard(controller: EmulatorController) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { new ->
                // Forward printable characters as keyboard events.
                if (new.length > text.length) {
                    val added = new.substring(text.length)
                    added.forEach { ch ->
                        if (!ch.isISOControl()) {
                            scope.launch { controller.greedyKeyboardChar(ch) }
                        }
                    }
                }
                text = new
            },
            label = { Text("Type to send keystrokes to the device") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Text(
            "Characters are delivered as hardware keyboard events (Dragonball devices).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionSettingsSheet(
    viewModel: AppViewModel,
    meta: SessionMeta,
    onDismiss: () -> Unit
) {
    val controller = viewModel.controller
    val device = viewModel.effectiveDeviceFor(meta)
    val scope = rememberCoroutineScope()

    var speed by remember { mutableFloatStateOf(meta.speed) }
    var disableAudio by remember { mutableStateOf(meta.disableAudio) }
    var hotsyncName by remember { mutableStateOf(meta.hotsyncName) }
    var dontManage by remember { mutableStateOf(meta.dontManageHotsyncName) }
    var orientation by remember { mutableStateOf(meta.deviceOrientation) }
    var maxHostLoad by remember { mutableFloatStateOf(meta.maxHostLoad) }
    var targetMips by remember { mutableFloatStateOf(meta.targetMips) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("Session settings", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))

            Text("Emulation speed: ${"%.2f".format(speed)}×", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = speed,
                onValueChange = { speed = it },
                valueRange = 0.25f..3f,
                steps = 10)
            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Disable audio", Modifier.weight(1f))
                Switch(
                    checked = disableAudio,
                    onCheckedChange = { disableAudio = it })
            }
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = hotsyncName,
                onValueChange = { hotsyncName = it },
                label = { Text("HotSync name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Don't manage HotSync name", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = dontManage, onCheckedChange = { dontManage = it })
            }
            Spacer(Modifier.height(8.dp))

            Text("Device orientation", style = MaterialTheme.typography.labelLarge)
            Row {
                listOf("portrait" to "Portrait", "landscapeLeft" to "Landscape ◀", "landscapeRight" to "Landscape ▶")
                    .forEach { (value, label) ->
                        TextButton(onClick = { orientation = value }) {
                            Text(if (orientation == value) "● $label" else label)
                        }
                    }
            }
            Spacer(Modifier.height(8.dp))

            if (device.engine == net.cloudpilotemu.android.model.EngineType.UARM) {
                Text(
                    "Max host load: ${if (maxHostLoad <= 0f) "unlimited" else "${(maxHostLoad * 100).toInt()}%"}",
                    style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = maxHostLoad,
                    onValueChange = { maxHostLoad = it },
                    valueRange = 0f..1f,
                    steps = 10)
                Text("Target CPU speed: ${targetMips.toInt()} MIPS", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = targetMips,
                    onValueChange = { targetMips = it },
                    valueRange = 100f..1000f,
                    steps = 17)
                Spacer(Modifier.height(8.dp))
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(
                    onClick = {
                        meta.speed = speed
                        meta.disableAudio = disableAudio
                        meta.hotsyncName = hotsyncName
                        meta.dontManageHotsyncName = dontManage
                        meta.deviceOrientation = orientation
                        meta.maxHostLoad = maxHostLoad
                        meta.targetMips = targetMips
                        viewModel.updateSession(meta)
                        scope.launch {
                            controller.setSpeed(speed)
                            controller.setDisableAudio(disableAudio)
                            controller.setHotsyncName(hotsyncName, dontManage)
                        }
                        onDismiss()
                    }) { Text("Save") }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---------------------------------------------------------------------
// Small launcher helpers (kept in this file to avoid extra files)
// ---------------------------------------------------------------------

private class FilePickerForInstall(
    private val viewModel: AppViewModel,
    private val onResult: (String) -> Unit
) {
    // Implemented via rememberLauncherForActivityResult in the composable
    // below; this holder exists so call sites read naturally.
    var launcher: (() -> Unit)? = null

    fun open() {
        launcher?.invoke()
    }
}

@Composable
private fun rememberFilePickerForInstall(
    viewModel: AppViewModel,
    onResult: (String) -> Unit
): FilePickerForInstall {
    val scope = rememberCoroutineScope()
    val holder = remember { FilePickerForInstall(viewModel, onResult) }
    val launcher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    scope.launch {
                        val data = viewModel.readUriBytes(uri)
                        if (data == null) {
                            onResult("Could not read the selected file.")
                        } else {
                            val result = viewModel.controller.installDatabase(data)
                            onResult(result.message)
                        }
                    }
                }
            }
    holder.launcher = { launcher.launch(arrayOf("*/*")) }
    return holder
}

private class CreateDocumentLauncherHolder {
    var launch: ((String, ByteArray) -> Unit)? = null

    fun create(name: String, data: ByteArray) {
        launch?.invoke(name, data)
    }
}

@Composable
private fun rememberCreateDocumentLauncher(
    onCreate: (android.net.Uri, ByteArray) -> Unit
): CreateDocumentLauncherHolder {
    val holder = remember { CreateDocumentLauncherHolder() }
    var pendingData by remember { mutableStateOf<ByteArray?>(null) }
    val launcher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
                val data = pendingData
                if (uri != null && data != null) onCreate(uri, data)
                pendingData = null
            }
    holder.launch = { name, data ->
        pendingData = data
        launcher.launch(name)
    }
    return holder
}

private class OpenDocumentLauncherHolder {
    var launch: ((String) -> Unit)? = null
}

@Composable
private fun rememberOpenDocumentLauncher(
    onPicked: (android.net.Uri, String) -> Unit
): OpenDocumentLauncherHolder {
    val holder = remember { OpenDocumentLauncherHolder() }
    var pendingKind by remember { mutableStateOf("") }
    val launcher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) onPicked(uri, pendingKind)
            }
    holder.launch = { kind ->
        pendingKind = kind
        launcher.launch(arrayOf("*/*"))
    }
    return holder
}

private fun handlePickedDocument(viewModel: AppViewModel, uri: android.net.Uri, kind: String) {
    when (kind) {
        "savestate" -> viewModel.loadStateFromUri(uri)
        "memory" -> viewModel.loadMemoryFromUri(uri)
        "card" -> viewModel.mountCardUri(uri)
        else -> viewModel.installDbFromUri(uri)
    }
}
