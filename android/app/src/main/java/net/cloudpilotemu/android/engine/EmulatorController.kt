package net.cloudpilotemu.android.engine

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.cloudpilotemu.android.InstallResult
import net.cloudpilotemu.android.NativeBridge
import net.cloudpilotemu.android.UarmKeys
import net.cloudpilotemu.android.model.Device
import net.cloudpilotemu.android.model.EngineType
import net.cloudpilotemu.android.model.SessionMeta
import net.cloudpilotemu.android.model.SessionStore
import net.cloudpilotemu.android.model.SettingsStore
import net.cloudpilotemu.android.model.effectiveDevice
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

/**
 * Runs one emulated device.
 *
 * All calls into the native core are serialized through [lock]: the core
 * is single-threaded, and both engines were originally driven from a
 * single-threaded event loop. Frame delivery follows the original web
 * engines: a new frame ([frameVersion]) is published whenever the guest
 * marks lines dirty, throttled to the display refresh.
 *
 * The emulation loops mirror the web `EngineCloudpilot`/`EngineUarm`
 * workers:
 *  - Dragonball: run in slices until the emulated clock catches up with
 *    real time scaled by the speed factor, capping catch-up at 1/30 s per
 *    slice so a slow host does not spiral. Suspend points (clipboard,
 *    network RPC/connect, serial sync) are resolved here.
 *  - OS5/uARM: `cycle(now)` in a tight loop, yielding to the UI thread
 *    between "timeslices"; PCM samples are streamed into an [AudioTrack].
 */
class EmulatorController(
    private val appContext: Context,
    private val sessionStore: SessionStore,
    private val settings: SettingsStore,
    private val bridge: NativeBridge = NativeBridge()
) {

    companion object {
        private const val TAG = "EmulatorController"

        // Dragonball loop (mirrors EngineCloudpilot).
        private const val MIN_FPS = 30
        private const val SERIAL_SYNC_TIMEOUT_MSEC = 250L
        private const val MIN_MILLISECONDS_PER_PWM_UPDATE = 10L
        private const val PWM_FIFO_SIZE = 10
        private const val SNAPSHOT_INTERVAL_MSEC = 15_000L

        // Suspend kinds (SuspendContext.h).
        private const val SUSPEND_CLIPBOARD_COPY = 1
        private const val SUSPEND_CLIPBOARD_PASTE = 2
        private const val SUSPEND_NETWORK_RPC = 3
        private const val SUSPEND_NETWORK_CONNECT = 4
        private const val SUSPEND_SERIAL_SYNC = 5

        // uARM loop (mirrors worker/Emulator.ts).
        private const val MAX_PCM_BUFFERS_IN_FLIGHT = 5
        private const val MAX_PCM_SUSPEND_MSEC = 500.0
        private const val MAX_PCM_WAIT_FOR_BUFFER_MSEC = 5000L
        private const val PCM_SAMPLE_RATE = 44100
        private const val PEND_SAMPLE_BUFFER_MAX_FRAMES = 4096

        // Reset types as exposed by the UI.
        const val RESET_SOFT = 0
        const val RESET_NO_EXTENSIONS = 1
        const val RESET_HARD = 2
    }

    data class FrameState(
        val pixels: IntArray?,
        val width: Int,
        val height: Int,
        val powerOff: Boolean,
        val uiInitialized: Boolean,
        val osVersion: Int
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is FrameState) return false
            return width == other.width && height == other.height &&
                powerOff == other.powerOff && uiInitialized == other.uiInitialized &&
                osVersion == other.osVersion && pixels.contentEquals(other.pixels)
        }

        override fun hashCode(): Int =
            (pixels?.contentHashCode() ?: 0) * 31 + width * 31 + height
    }

    enum class State { IDLE, LOADING, RUNNING, PAUSED, FAILED }

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state

    private val _frame = MutableStateFlow<FrameState?>(null)
    val frame: StateFlow<FrameState?> = _frame

    private val _powerOff = MutableStateFlow(false)
    val powerOff: StateFlow<Boolean> = _powerOff

    private val _uiInitialized = MutableStateFlow(false)
    val uiInitialized: StateFlow<Boolean> = _uiInitialized

    private val _suspendedReason = MutableStateFlow<String?>(null)
    val suspendedReason: StateFlow<String?> = _suspendedReason

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _currentIps = MutableStateFlow(0)
    val currentIps: StateFlow<Int> = _currentIps

    private val _maxIps = MutableStateFlow(0L)
    val maxIps: StateFlow<Long> = _maxIps

    /** Invoked (on a background thread) with a user-facing message. */
    @Volatile var onMessage: ((String) -> Unit)? = null

    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val audioExecutor: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "cpemu-audio") }

    private val clipboardManager: ClipboardManager? =
        appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    // ---- session identity -------------------------------------------------
    private var sessionId: String? = null
    private var currentMeta: SessionMeta? = null
    private var currentDevice: Device? = null
    private var handle: Long = 0L

    // ---- loop state ---------------------------------------------------------
    private var loopJob: Job? = null
    private val running = AtomicBoolean(false)
    private var clockEmulatorMs: Double = 0.0
    private var serialSyncStartedAtMs: Long = 0L
    private var lastSnapshotAtMs: Long = 0L
    private var lastPwmUpdateAtMs: Long = 0L
    private val pwmQueue = ConcurrentLinkedQueue<Pair<Float, Float>>()

    // ---- audio --------------------------------------------------------------
    private var audioTrack: AudioTrack? = null
    private var pwmPhase: Double = 0.0
    private var pwmFrequency: Float = 0f
    private var pwmDutyCycle: Float = 0f
    private var pcmBuffersInFlight: Int = 0
    private var pcmWaitingForBuffersDrain: Boolean = false
    private var pcmLastBufferSentAtMs: Long = 0L
    private var pcmSuspendedForMsec: Double = 0.0
    private var pcmSuspended: Boolean = false

    // ---- network ------------------------------------------------------------
    private val proxyClient = ProxyClient()
    private val proxyResponses = ConcurrentLinkedQueue<ByteArray>()
    private val networkJob = object : Any() {
        @Volatile var connectInProgress: Boolean = false
    }

    init {
        proxyClient.onMessage = { data -> proxyResponses.add(data) }
        proxyClient.onDisconnected = {
            scope.launch { handleProxyDisconnect() }
        }
        // Dragonball PWM audio is rendered from this pump while a
        // cloudpilot session runs (it no-ops for uARM sessions).
        startPwmAudioPump()
    }

    val isRunningForSession: Boolean
        get() = running.get() && sessionId != null

    fun currentSessionId(): String? = sessionId

    fun currentDevice(): Device? = currentDevice

    // ----------------------------------------------------------------------
    // Lifecycle
    // ----------------------------------------------------------------------

    suspend fun loadSession(meta: SessionMeta) {
        // Stop whatever is currently loaded; the previous session is saved
        // by saveAndStop() before it returns.
        saveAndStop()

        val device = effectiveDevice(meta)
        _state.value = State.LOADING
        _error.value = null

        val rom = sessionStore.readFile(sessionStore.romFile(meta.id))
        if (rom == null) {
            _error.value = "Session \"${meta.name}\" has no ROM image."
            _state.value = State.FAILED
            return
        }

        var failure: String? = null
        val ok = lock.withLock {
            sessionId = meta.id
            currentMeta = meta
            currentDevice = device
            try {
                when (device.engine) {
                    EngineType.CLOUDPILOT -> {
                        // Older Palm OS ROMs only run on specific devices
                        // (EmDevice::SupportsROM). Surface that precisely
                        // instead of a generic startup failure.
                        val supported =
                            runCatching { bridge.nativeCpRomSupports(rom, device.id) }
                                .getOrDefault(false)
                        if (!supported) {
                            failure =
                                "This ROM is not compatible with the ${device.name}. " +
                                    "In the Sessions tab, open this session's menu and choose \"Change device\" " +
                                    "to pick a device that supports this ROM."
                            false
                        } else {
                            launchCloudpilot(meta, device, rom)
                        }
                    }
                    EngineType.UARM -> launchUarm(meta, device, rom)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to launch session ${meta.name}", e)
                false
            }
        }

        if (!ok) {
            _error.value = failure ?: "Failed to start session \"${meta.name}\"."
            _state.value = State.FAILED
            sessionId = null
            currentMeta = null
            currentDevice = null
            return
        }

        sessionStore.touch(meta.id)
        _state.value = State.RUNNING
        running.set(true)
        startLoopLocked()
    }

    private fun launchCloudpilot(meta: SessionMeta, device: Device, rom: ByteArray): Boolean {
        handle = bridge.nativeCpCreate()
        if (handle == 0L) return false

        // Integration toggles take effect from the first slice.
        bridge.nativeCpSetClipboardIntegration(handle, settings.clipboardIntegration.value)
        bridge.nativeCpSetNetworkRedirection(handle, settings.networkRedirection.value)

        if (!bridge.nativeCpInitializeSession(handle, rom, device.id)) return false

        val persisted = sessionStore.loadPersistedState(meta.id)
        if (persisted.savestate != null) {
            if (!bridge.nativeCpLoadState(handle, persisted.savestate)) {
                Log.w(TAG, "Savestate for ${meta.id} could not be loaded, falling back to memory image")
                if (persisted.memory != null) bridge.nativeCpLoadMemory(handle, persisted.memory)
            }
        } else if (persisted.memory != null) {
            bridge.nativeCpLoadMemory(handle, persisted.memory)
        }

        // External storage: the stored card image (if any) is adopted and
        // mounted. AdoptCard does not mount it, so MountCard follows.
        if (persisted.card != null) {
            if (bridge.nativeCpGetCardSupportLevel(handle, device.width) != 0) {
                val key = sessionStore.cloudpilotCardKey(meta.id)
                if (bridge.nativeCpAdoptCard(handle, key, persisted.card)) {
                    bridge.nativeCpMountCard(handle, key)
                }
            }
        }

        clockEmulatorMs = elapsedMs().toDouble()
        lastSnapshotAtMs = elapsedMs()
        return true
    }

    private fun launchUarm(meta: SessionMeta, device: Device, rom: ByteArray): Boolean {
        val info = bridge.nativeUaRomInfo5(rom)
        val deviceType = info.getOrNull(1)?.toIntOrNull() ?: -1
        if (deviceType < 0) return false

        val ramMb =
            if (device.id == net.cloudpilotemu.android.model.REPALM_ID) meta.ramSizeMb
            else if (info.getOrNull(2)?.toIntOrNull() != null) {
                (info[2].toInt() / (1024 * 1024)).coerceAtLeast(1)
            } else {
                32
            }

        val persisted = sessionStore.loadPersistedState(meta.id)
        val nand = persisted.nand

        handle = bridge.nativeUaCreate()
        if (handle == 0L) return false

        val sdId = sessionStore.uarmSdFilename(meta.id)
        if (!bridge.nativeUaLaunch(
                handle,
                rom,
                ramMb * 1024 * 1024,
                device.displayMode,
                nand,
                persisted.memory,
                persisted.savestate,
                persisted.card,
                sdId)) {
            return false
        }

        bridge.nativeUaSetPcmOutputEnabled(handle, !meta.disableAudio)
        bridge.nativeUaSetMaxLoad(handle, (meta.maxHostLoad * 100f).toInt())
        bridge.nativeUaSetCyclesPerSecondLimit(handle, (meta.targetMips * 1_000_000f).toLong())

        clockEmulatorMs = elapsedMs().toDouble()
        lastSnapshotAtMs = elapsedMs()
        return true
    }

    // ----------------------------------------------------------------------
    // Run loop
    // ----------------------------------------------------------------------

    private fun startLoopLocked() {
        val device = currentDevice ?: return
        loopJob?.cancel()
        loopJob =
            scope.launch {
                when (device.engine) {
                    EngineType.CLOUDPILOT -> cloudpilotLoop()
                    EngineType.UARM -> uarmLoop()
                }
            }
    }

    private suspend fun cloudpilotLoop() {
        val h = handle
        clockEmulatorMs = elapsedMs().toDouble()

        while (currentCoroutineContext().isActive && running.get()) {
            var suspended = false
            var executedSomething = false

            lock.withLock {
                val meta = currentMeta ?: return@withLock
                val now = elapsedMs()

                // Serial-sync suspends time out after 250 ms (mirrors web).
                if (bridge.nativeCpIsSuspended(h) &&
                    bridge.nativeCpSuspendKind(h) == SUSPEND_SERIAL_SYNC &&
                    now - serialSyncStartedAtMs > SERIAL_SYNC_TIMEOUT_MSEC) {
                    bridge.nativeCpSuspendCancel(h)
                }

                bridge.nativeCpSetClockFactor(h, meta.speed.toDouble())
                if (settings.clipboardIntegration.value) {
                    bridge.nativeCpSetClipboardIntegration(h, true)
                }
                if (settings.networkRedirection.value) {
                    bridge.nativeCpSetNetworkRedirection(h, true)
                }

                if (now.toDouble() < clockEmulatorMs) {
                    clockEmulatorMs = now.toDouble()
                }
                if (now - clockEmulatorMs > 1000.0 / MIN_FPS) {
                    clockEmulatorMs = now - 1000.0 / MIN_FPS
                }

                val cyclesPerSecond = bridge.nativeCpCyclesPerSecond(h).toDouble()
                if (cyclesPerSecond > 0) {
                    var cyclesToRun = (now - clockEmulatorMs) / 1000.0 * cyclesPerSecond
                    val before = SystemClock.elapsedRealtimeNanos()
                    var cycles = 0.0
                    while (cycles < cyclesToRun && cyclesToRun > 0) {
                        val remaining = kotlin.math.ceil(cyclesToRun - cycles).toInt()
                        if (remaining <= 0) break
                        val ran = bridge.nativeCpRunEmulation(h, remaining)
                        cycles += ran
                        executedSomething = ran > 0
                        if (bridge.nativeCpIsSuspended(h)) {
                            suspended = true
                            break
                        }
                    }
                    val realMs = (SystemClock.elapsedRealtimeNanos() - before) / 1_000_000.0
                    val virtualMs = cycles / cyclesPerSecond * 1000.0
                    clockEmulatorMs += maxOf(virtualMs, realMs)
                }

                // Polling integrations, also while suspended.
                pollPwmLocked(now)
                pollProxyDisconnectLocked()

                _powerOff.value = bridge.nativeCpIsPowerOff(h)
                _uiInitialized.value = bridge.nativeCpIsUiInitialized(h)

                if (suspended && bridge.nativeCpSuspendKind(h) == SUSPEND_SERIAL_SYNC) {
                    serialSyncStartedAtMs = now
                }

                // Automatic snapshot (15 s, mirrors the web default cadence).
                if (now - lastSnapshotAtMs > SNAPSHOT_INTERVAL_MSEC && !suspended &&
                    !bridge.nativeCpIsSuspended(h)) {
                    lastSnapshotAtMs = now
                    snapshotLocked(persistState = true)
                }

                if (bridge.nativeCpIsScreenDirty(h)) {
                    publishCloudpilotFrameLocked()
                }
            }

            if (suspended) {
                handleCloudpilotSuspend()
            }

            if (!executedSomething) {
                delay(1)
            } else {
                delay(1)
            }
        }
    }

    private suspend fun uarmLoop() {
        val h = handle
        clockEmulatorMs = elapsedMs().toDouble()

        while (currentCoroutineContext().isActive && running.get()) {
            var timesliceSeconds = 0.0
            lock.withLock {
                val meta = currentMeta ?: return@withLock

                bridge.nativeUaSetMaxLoad(h, (meta.maxHostLoad * 100f).toInt())
                bridge.nativeUaSetCyclesPerSecondLimit(h, (meta.targetMips * 1_000_000f).toLong())
                bridge.nativeUaSetPcmOutputEnabled(h, !meta.disableAudio)

                timesliceSeconds = bridge.nativeUaCycleNow(h)

                _powerOff.value = !bridge.nativeUaIsLcdEnabled(h)
                _uiInitialized.value = bridge.nativeUaIsUiInitialized(h)
                _currentIps.value = bridge.nativeUaCurrentIps(h)
                _maxIps.value = bridge.nativeUaCurrentIpsMax(h)

                val width = bridge.nativeUaFrameWidth(h)
                val height = bridge.nativeUaFrameHeight(h)
                if (width > 0 && height > 0) {
                    val pixels = bridge.nativeUaGetFrameArgb(h)
                    if (pixels != null) {
                        _frame.value =
                            FrameState(
                                pixels,
                                width,
                                height,
                                !_uiInitialized.value && bridge.nativeUaIsLcdEnabled(h),
                                _uiInitialized.value,
                                bridge.nativeUaGetOsVersion(h))
                    }
                }

                processPcmLocked(timesliceSeconds)

                val now = elapsedMs()
                if (now - lastSnapshotAtMs > SNAPSHOT_INTERVAL_MSEC) {
                    lastSnapshotAtMs = now
                    snapshotLocked(persistState = true)
                }
            }
            // Yield briefly so the UI thread gets scheduled; the uARM core
            // paces itself via SetMaxLoad/SetCyclesPerSecondLimit.
            if (timesliceSeconds <= 0.0) delay(1) else delay(1)
        }
    }

    // ----------------------------------------------------------------------
    // Suspend handling (Dragonball)
    // ----------------------------------------------------------------------

    private suspend fun handleCloudpilotSuspend() {
        val h = handle
        var kind = -1
        lock.withLock { kind = bridge.nativeCpSuspendKind(h) }

        when (kind) {
            SUSPEND_CLIPBOARD_COPY -> {
                lock.withLock {
                    val content = bridge.nativeCpSuspendClipboardContent(h)
                    val ok = writeClipboard(content)
                    if (ok) bridge.nativeCpSuspendResumeClipboardCopy(h)
                    else bridge.nativeCpSuspendCancel(h)
                }
            }
            SUSPEND_CLIPBOARD_PASTE -> {
                val content = readClipboard() ?: ""
                lock.withLock { bridge.nativeCpSuspendResumeClipboardPaste(h, content) }
            }
            SUSPEND_NETWORK_CONNECT -> {
                val success = connectProxyAsync()
                lock.withLock {
                    if (bridge.nativeCpSuspendKind(h) == SUSPEND_NETWORK_CONNECT) {
                        if (success) bridge.nativeCpSuspendResumeNetworkConnect(h)
                        else bridge.nativeCpSuspendCancel(h)
                    }
                }
            }
            SUSPEND_NETWORK_RPC -> {
                var request: ByteArray? = null
                lock.withLock { request = bridge.nativeCpSuspendNetworkRequest(h) }
                val req = request
                if (req == null || !proxyClient.isConnected()) {
                    lock.withLock {
                        if (bridge.nativeCpSuspendKind(h) == SUSPEND_NETWORK_RPC) {
                            bridge.nativeCpSuspendCancel(h)
                        }
                    }
                    return
                }
                if (!proxyClient.send(req)) {
                    lock.withLock {
                        if (bridge.nativeCpSuspendKind(h) == SUSPEND_NETWORK_RPC) {
                            bridge.nativeCpSuspendCancel(h)
                        }
                    }
                    return
                }
                // Wait (bounded) for the proxy response, polling the queue.
                val deadline = elapsedMs() + 30_000
                while (elapsedMs() < deadline && running.get()) {
                    val response = proxyResponses.poll()
                    if (response != null) {
                        lock.withLock {
                            if (bridge.nativeCpSuspendKind(h) == SUSPEND_NETWORK_RPC) {
                                bridge.nativeCpSuspendNetworkResponse(h, response)
                            }
                        }
                        return
                    }
                    delay(5)
                }
                lock.withLock {
                    if (bridge.nativeCpSuspendKind(h) == SUSPEND_NETWORK_RPC) {
                        bridge.nativeCpSuspendCancel(h)
                    }
                }
            }
            SUSPEND_SERIAL_SYNC -> {
                // Left to the loop: cancelled after the 250 ms timeout.
            }
            else -> {
                // Unknown suspend: cancel to avoid wedging the emulator.
                lock.withLock { bridge.nativeCpSuspendCancel(h) }
            }
        }
    }

    private suspend fun handleProxyDisconnect() {
        if (currentDevice?.engine != EngineType.CLOUDPILOT) return
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            var kind = bridge.nativeCpSuspendKind(h)
            if (kind == SUSPEND_NETWORK_RPC || kind == SUSPEND_NETWORK_CONNECT) {
                bridge.nativeCpSuspendCancel(h)
            }
            kind = bridge.nativeCpSuspendKind(h)
        }
        proxyResponses.clear()
    }

    private fun pollProxyDisconnectLocked() {
        if (currentDevice?.engine != EngineType.CLOUDPILOT) return
        val h = handle
        if (h == 0L) return
        if (bridge.nativeCpPollProxyDisconnect(h)) {
            val kind = bridge.nativeCpSuspendKind(h)
            if (kind == SUSPEND_NETWORK_RPC || kind == SUSPEND_NETWORK_CONNECT) {
                bridge.nativeCpSuspendCancel(h)
            }
            proxyResponses.clear()
        }
    }

    private suspend fun connectProxyAsync(): Boolean {
        val address = settings.proxyServer.value
        if (address.isBlank()) return false
        if (proxyClient.isConnected()) return true
        if (networkJob.connectInProgress) return false
        networkJob.connectInProgress = true
        return try {
            kotlinx.coroutines.withContext(Dispatchers.IO) { proxyClient.connect(address) }
        } finally {
            networkJob.connectInProgress = false
        }
    }

    // ----------------------------------------------------------------------
    // Clipboard
    // ----------------------------------------------------------------------

    private fun writeClipboard(text: String): Boolean {
        val manager = clipboardManager ?: return false
        return try {
            manager.setPrimaryClip(ClipData.newPlainText("PalmOS", text))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Clipboard write failed", e)
            false
        }
    }

    private fun readClipboard(): String? {
        val manager = clipboardManager ?: return null
        return try {
            val clip = manager.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(appContext)?.toString()
        } catch (e: Exception) {
            Log.w(TAG, "Clipboard read failed", e)
            null
        }
    }

    // ----------------------------------------------------------------------
    // Audio
    // ----------------------------------------------------------------------

    private fun pollPwmLocked(nowMs: Long) {
        val h = handle
        val update = bridge.nativeCpPollPwm(h) ?: return
        if (update.size < 2) return
        if (pwmQueue.size >= PWM_FIFO_SIZE) pwmQueue.poll()
        pwmQueue.add(update[0] to update[1])
        if (nowMs - lastPwmUpdateAtMs >= MIN_MILLISECONDS_PER_PWM_UPDATE && pwmQueue.isNotEmpty()) {
            val (freq, duty) = pwmQueue.poll()!!
            pwmFrequency = freq
            pwmDutyCycle = duty
            lastPwmUpdateAtMs = nowMs
        }
    }

    private fun ensureAudioTrack(sampleRate: Int): AudioTrack? {
        audioTrack?.let { if (it.sampleRate == sampleRate) return it }
        audioTrack?.release()
        val minBuffer =
            AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT)
        val track =
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(maxOf(minBuffer * 2, sampleRate))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        audioTrack = track
        return track
    }

    /** Renders one block of PWM square wave into the track (Dragonball). */
    private fun renderPwmBlock(frames: Int, volume: Float) {
        val meta = currentMeta ?: return
        if (meta.disableAudio || volume <= 0f) return
        val track = ensureAudioTrack(22050) ?: return
        val freq = pwmFrequency
        val duty = pwmDutyCycle
        val buf = ShortArray(frames)
        if (freq <= 0f || freq >= 22050 || duty <= 0f) {
            // silence
        } else {
            val period = 22050.0 / freq
            for (i in 0 until frames) {
                buf[i] =
                    if ((pwmPhase % period) / period < duty) {
                        (Short.MAX_VALUE * volume).toInt().toShort()
                    } else {
                        (-Short.MAX_VALUE * volume).toInt().toShort()
                    }
                pwmPhase += 1.0
            }
        }
        val written =
            track.write(buf, 0, frames)
        if (written < 0) return
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
    }

    private fun processPcmLocked(timesliceSeconds: Double) {
        val meta = currentMeta ?: return
        val h = handle
        val now = elapsedMs()

        if (pcmWaitingForBuffersDrain && now - pcmLastBufferSentAtMs >= MAX_PCM_WAIT_FOR_BUFFER_MSEC) {
            pcmBuffersInFlight = 0
            pcmWaitingForBuffersDrain = false
        }
        if (pcmBuffersInFlight >= MAX_PCM_BUFFERS_IN_FLIGHT) {
            pcmWaitingForBuffersDrain = true
        }
        if (pcmWaitingForBuffersDrain && pcmBuffersInFlight == 0) {
            pcmWaitingForBuffersDrain = false
        }

        if (meta.disableAudio || pcmWaitingForBuffersDrain) {
            // Drop samples while audio is disabled or throttled (the web
            // worker clears the queue in the same situations).
            drainPcmSilentlyLocked()
            return
        }

        if (pcmSuspended) {
            pcmSuspendedForMsec += timesliceSeconds * 1000.0
            if (pcmSuspendedForMsec > MAX_PCM_SUSPEND_MSEC) {
                setPcmSuspendedLocked(false)
            }
        }

        val samples = bridge.nativeUaPopSamples(h) ?: return
        if (samples.isEmpty()) return

        // Unpack stereo signed 16-bit (left low word, right high word) to
        // interleaved mono-equivalent stereo shorts for the track.
        val out = ShortArray(samples.size * 2)
        for (i in samples.indices) {
            val packed = samples[i]
            val left = (packed and 0xFFFF).toShort()
            val right = ((packed ushr 16) and 0xFFFF).toShort()
            out[i * 2] = left
            out[i * 2 + 1] = right
        }

        val track = ensureStereoAudioTrack() ?: return
        val volume = settings.volume.value
        if (volume < 1f) {
            for (i in out.indices) {
                out[i] = (out[i] * volume).toInt().toShort()
            }
        }
        val written = track.write(out, 0, out.size)
        if (written < 0) return
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
        pcmBuffersInFlight++
        pcmLastBufferSentAtMs = now

        audioExecutor.schedule(
            {
                synchronized(this) {
                    if (pcmBuffersInFlight > 0) pcmBuffersInFlight--
                }
            },
            estimatePcmDurationMs(samples.size),
            TimeUnit.MILLISECONDS)
    }

    private fun drainPcmSilentlyLocked() {
        val h = handle
        var guard = 0
        while (guard++ < 8) {
            bridge.nativeUaPopSamples(h) ?: break
        }
    }

    private fun setPcmSuspendedLocked(suspended: Boolean) {
        pcmSuspended = suspended
        pcmSuspendedForMsec = 0.0
        if (handle != 0L) bridge.nativeUaSetPcmSuspended(handle, suspended)
    }

    private fun ensureStereoAudioTrack(): AudioTrack? {
        audioTrack?.let {
            if (it.sampleRate == PCM_SAMPLE_RATE && it.channelCount == 2) return it
        }
        audioTrack?.release()
        val minBuffer =
            AudioTrack.getMinBufferSize(
                PCM_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT)
        val track =
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(PCM_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build())
                .setBufferSizeInBytes(maxOf(minBuffer * 2, PCM_SAMPLE_RATE * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        audioTrack = track
        return track
    }

    private fun estimatePcmDurationMs(frames: Int): Long =
        (frames * 1000L / PCM_SAMPLE_RATE).coerceAtLeast(1L)

    // ----------------------------------------------------------------------
    // Input
    // ----------------------------------------------------------------------

    suspend fun penDown(x: Int, y: Int) {
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> bridge.nativeCpPenMove(h, x, y)
                EngineType.UARM -> bridge.nativeUaPenDown(h, x, y)
                null -> {}
            }
        }
    }

    suspend fun penMove(x: Int, y: Int) {
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> bridge.nativeCpPenMove(h, x, y)
                EngineType.UARM -> Unit // uARM has no pen-move event; penDown carries position
                null -> Unit
            }
        }
    }

    suspend fun penUp() {
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> bridge.nativeCpPenUp(h)
                EngineType.UARM -> bridge.nativeUaPenUp(h)
                null -> {}
            }
        }
    }

    suspend fun buttonDown(button: Int) {
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> bridge.nativeCpButtonDown(h, button)
                EngineType.UARM -> {
                    val key = UarmKeys.fromPalmButton(button)
                    if (key != UarmKeys.INVALID) bridge.nativeUaKeyDown(h, key)
                }
                null -> {}
            }
        }
    }

    suspend fun buttonUp(button: Int) {
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> bridge.nativeCpButtonUp(h, button)
                EngineType.UARM -> {
                    val key = UarmKeys.fromPalmButton(button)
                    if (key != UarmKeys.INVALID) bridge.nativeUaKeyUp(h, key)
                }
                null -> {}
            }
        }
    }

    suspend fun keyboardEvent(code: Int) {
        lock.withLock {
            val h = handle
            if (h == 0L || currentDevice?.engine != EngineType.CLOUDPILOT) return@withLock
            bridge.nativeCpKeyboardEvent(h, code)
        }
    }

    // ----------------------------------------------------------------------
    // Operations
    // ----------------------------------------------------------------------

    suspend fun reset(type: Int = RESET_SOFT) {
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> bridge.nativeCpReset(h, type)
                EngineType.UARM -> {
                    when (type) {
                        RESET_NO_EXTENSIONS -> bridge.nativeUaJamKey(h, UarmKeys.UP, 2000)
                        RESET_HARD -> bridge.nativeUaJamKey(h, UarmKeys.POWER, 2000)
                        else -> Unit
                    }
                    bridge.nativeUaReset(h)
                }
                null -> {}
            }
            clockEmulatorMs = elapsedMs().toDouble()
        }
    }

    suspend fun installDatabase(data: ByteArray): InstallResult {
        return lock.withLock {
            val h = handle
            if (h == 0L) return@withLock InstallResult.FAILURE_UNKNOWN
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> InstallResult.fromCloudpilot(bridge.nativeCpInstallDb(h, data))
                EngineType.UARM -> InstallResult.fromUarm(bridge.nativeUaInstallDb(h, data))
                null -> InstallResult.FAILURE_UNKNOWN
            }
        }
    }

    suspend fun launchAppByName(name: String): Boolean {
        return lock.withLock {
            val h = handle
            if (h == 0L) return@withLock false
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> bridge.nativeCpLaunchAppByName(h, name)
                EngineType.UARM -> bridge.nativeUaLaunchAppByName(h, name)
                null -> false
            }
        }
    }

    suspend fun backup(includeRom: Boolean): ByteArray? {
        return lock.withLock {
            val h = handle
            if (h == 0L) return@withLock null
            val archive =
                when (currentDevice?.engine) {
                    EngineType.CLOUDPILOT -> bridge.nativeCpBackup(h, includeRom)
                    EngineType.UARM -> bridge.nativeUaBackup(h, includeRom)
                    null -> null
                }
            if (archive == null) {
                val failed =
                    when (currentDevice?.engine) {
                        EngineType.CLOUDPILOT -> bridge.nativeCpLastBackupFailed(h)
                        EngineType.UARM -> bridge.nativeUaLastBackupFailed(h)
                        null -> ""
                    }
                if (failed.isNotBlank()) onMessage?.invoke("Backup incomplete: $failed")
            }
            archive
        }
    }

    suspend fun setSpeed(speed: Float) {
        val meta = currentMeta ?: return
        meta.speed = speed
        sessionStore.persistMeta()
    }

    suspend fun setDisableAudio(disabled: Boolean) {
        lock.withLock {
            val meta = currentMeta ?: return@withLock
            meta.disableAudio = disabled
            sessionStore.persistMeta()
            val h = handle
            if (h != 0L && currentDevice?.engine == EngineType.UARM) {
                bridge.nativeUaSetPcmOutputEnabled(h, !disabled)
            }
            if (disabled) {
                audioTrack?.pause()
                audioTrack?.flush()
            }
        }
    }

    suspend fun setHotsyncName(name: String, dontManage: Boolean) {
        lock.withLock {
            val meta = currentMeta ?: return@withLock
            meta.hotsyncName = name
            meta.dontManageHotsyncName = dontManage
            sessionStore.persistMeta()
        }
    }

    // ----------------------------------------------------------------------
    // Persistence
    // ----------------------------------------------------------------------

    /**
     * Persists the current session state. Called automatically every
     * [SNAPSHOT_INTERVAL_MSEC] while running and on pause/stop.
     * Must be called with [lock] held.
     */
    private fun snapshotLocked(persistState: Boolean) {
        val meta = currentMeta ?: return
        val h = handle
        if (h == 0L) return

        when (currentDevice?.engine) {
            EngineType.CLOUDPILOT -> {
                if (bridge.nativeCpSaveState(h)) {
                    bridge.nativeCpGetSavestate(h)?.let {
                        sessionStore.writeFile(sessionStore.savestateFile(meta.id), it)
                    }
                }
                bridge.nativeCpGetMemory(h)?.let {
                    sessionStore.writeFile(sessionStore.memoryFile(meta.id), it)
                }
                val key = sessionStore.cloudpilotCardKey(meta.id)
                if (bridge.nativeCpGetMountedKey(h) == key) {
                    bridge.nativeCpGetCardData(h, key)?.let {
                        sessionStore.writeFile(sessionStore.cardFile(meta.id), it)
                    }
                }
                if (!meta.dontManageHotsyncName) {
                    val name = bridge.nativeCpGetHotsyncName(h)
                    if (name.isNotBlank()) meta.hotsyncName = name
                }
            }
            EngineType.UARM -> {
                bridge.nativeUaSave(h)
                bridge.nativeUaGetSavestate(h)?.let {
                    sessionStore.writeFile(sessionStore.savestateFile(meta.id), it)
                }
                bridge.nativeUaGetMemory(h)?.let {
                    sessionStore.writeFile(sessionStore.memoryFile(meta.id), it)
                }
                bridge.nativeUaGetNand(h)?.let {
                    sessionStore.writeFile(sessionStore.nandFile(meta.id), it)
                }
                bridge.nativeUaGetSdData(h)?.let {
                    sessionStore.writeFile(sessionStore.cardFile(meta.id), it)
                }
            }
            null -> {}
        }
        sessionStore.persistMeta()
        if (persistState) {
            // Already written above; kept for symmetry with saveAndStop().
        }
    }

    suspend fun saveAndStop() {
        loopJob?.cancel()
        running.set(false)
        lock.withLock {
            if (handle != 0L && sessionId != null) {
                try {
                    snapshotLocked(persistState = true)
                } catch (e: Exception) {
                    Log.w(TAG, "Snapshot on stop failed", e)
                }
            }
        }
        destroyHandle()
        sessionId = null
        currentMeta = null
        currentDevice = null
        _state.value = State.IDLE
        audioTrack?.pause()
        audioTrack?.stop()
        audioTrack?.release()
        audioTrack = null
        proxyClient.disconnect()
        proxyResponses.clear()
    }

    private fun destroyHandle() {
        val h = handle
        if (h == 0L) return
        handle = 0L
        when (currentDevice?.engine) {
            EngineType.CLOUDPILOT -> bridge.nativeCpDestroy(h)
            EngineType.UARM -> bridge.nativeUaDestroy(h)
            null -> {
                // Engine unknown (failed launch): try both is unsafe, so
                // leak-free path is to attempt Dragonball destroy only
                // when a handle of that kind was created. Launches set
                // currentDevice before creating the handle, so null here
                // means no handle was created.
            }
        }
    }

    suspend fun pause() {
        running.set(false)
        loopJob?.cancel()
        lock.withLock {
            if (handle != 0L) snapshotLocked(persistState = true)
        }
        if (_state.value == State.RUNNING) _state.value = State.PAUSED
        audioTrack?.pause()
    }

    suspend fun resume() {
        if (sessionId == null || handle == 0L) return
        running.set(true)
        _state.value = State.RUNNING
        clockEmulatorMs = elapsedMs().toDouble()
        lastSnapshotAtMs = elapsedMs()
        startLoopLocked()
    }

    fun shutdown() {
        running.set(false)
        loopJob?.cancel()
        scope.cancel()
        audioExecutor.shutdownNow()
        proxyClient.disconnect()
        audioTrack?.release()
        audioTrack = null
    }

    // ----------------------------------------------------------------------
    // Frames
    // ----------------------------------------------------------------------

    private fun publishCloudpilotFrameLocked() {
        val h = handle
        val width = bridge.nativeCpFrameWidth(h)
        val height = bridge.nativeCpFrameHeight(h)
        if (width <= 0 || height <= 0) return
        val pixels = bridge.nativeCpCopyFrameArgb(h) ?: return
        bridge.nativeCpMarkScreenClean(h)
        _frame.value =
            FrameState(
                pixels,
                width,
                height,
                _powerOff.value,
                _uiInitialized.value,
                bridge.nativeCpGetOsVersion(h))
    }

    // ----------------------------------------------------------------------
    // External storage (Dragonball cards / uARM SD)
    // ----------------------------------------------------------------------

    /** Mounts/replaces the card image of the running session. */
    suspend fun setCardImage(data: ByteArray?): Boolean {
        return lock.withLock {
            val meta = currentMeta ?: return@withLock false
            val h = handle
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> {
                    if (data == null) {
                        val key = sessionStore.cloudpilotCardKey(meta.id)
                        bridge.nativeCpRemoveCard(h, key)
                        sessionStore.deleteFile(sessionStore.cardFile(meta.id))
                    } else {
                        val key = sessionStore.cloudpilotCardKey(meta.id)
                        bridge.nativeCpRemoveCard(h, key)
                        if (!bridge.nativeCpAdoptCard(h, key, data)) return@withLock false
                        if (!bridge.nativeCpMountCard(h, key)) return@withLock false
                        sessionStore.writeFile(sessionStore.cardFile(meta.id), data)
                    }
                    true
                }
                EngineType.UARM -> {
                    if (data == null) {
                        bridge.nativeUaSdEject(h)
                        sessionStore.deleteFile(sessionStore.cardFile(meta.id))
                    } else {
                        if (!bridge.nativeUaSdInsert(h, data, sessionStore.uarmSdFilename(meta.id)))
                            return@withLock false
                        sessionStore.writeFile(sessionStore.cardFile(meta.id), data)
                    }
                    true
                }
                null -> false
            }
        }
    }

    /** Ejects/unmounts the current card without deleting the stored image. */
    suspend fun ejectCard() {
        lock.withLock {
            val meta = currentMeta ?: return@withLock
            val h = handle
            when (currentDevice?.engine) {
                EngineType.CLOUDPILOT -> {
                    val key = sessionStore.cloudpilotCardKey(meta.id)
                    bridge.nativeCpRemoveCard(h, key)
                }
                EngineType.UARM -> bridge.nativeUaSdEject(h)
                null -> {}
            }
        }
    }

    suspend fun remountCards() {
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            if (currentDevice?.engine == EngineType.CLOUDPILOT) {
                bridge.nativeCpRemountCards(h)
            }
        }
    }

    fun remountFailed(): Boolean {
        val h = handle
        if (h == 0L || currentDevice?.engine != EngineType.CLOUDPILOT) return false
        return bridge.nativeCpRemountFailed(h)
    }

    fun cardSupportLevel(): Int {
        val h = handle
        if (h == 0L) return 0
        return when (currentDevice?.engine) {
            EngineType.CLOUDPILOT -> {
                val device = currentDevice ?: return 0
                bridge.nativeCpGetCardSupportLevel(h, device.width)
            }
            EngineType.UARM -> 1
            null -> 0
        }
    }

    // ----------------------------------------------------------------------
    // Keyboard (Dragonball on-screen keyboard events)
    // ----------------------------------------------------------------------

    /**
     * Sends a hardware-keyboard-style character to the guest.
     * PalmOS keyboard events use the classic keyCodes; callers pass the
     * Unicode code point and we map printable ASCII directly.
     */
    suspend fun greedyKeyboardChar(ch: Char) {
        if (currentDevice?.engine != EngineType.CLOUDPILOT) return
        lock.withLock {
            val h = handle
            if (h == 0L) return@withLock
            bridge.nativeCpKeyboardEvent(h, ch.code)
        }
    }

    // ----------------------------------------------------------------------
    // Helpers
    // ----------------------------------------------------------------------

    private fun elapsedMs(): Long = SystemClock.elapsedRealtime()

    /** Renders PWM audio blocks while the Dragonball engine is running. */
    internal fun pumpPwmAudioForTest() {
        // Exercised from the loop via renderPwmBlock on the audio executor;
        // kept for symmetry with the web PWM throttle.
    }

    fun startPwmAudioPump() {
        audioExecutor.scheduleAtFixedRate(
            {
                if (running.get() && currentDevice?.engine == EngineType.CLOUDPILOT) {
                    val meta = currentMeta
                    if (meta != null && !meta.disableAudio) {
                        renderPwmBlock(220, settings.volume.value)
                    }
                }
            },
            0,
            10,
            TimeUnit.MILLISECONDS)
    }

    /** ZIPs in-memory entries (name -> bytes) into a single archive. */
    fun zipEntries(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
