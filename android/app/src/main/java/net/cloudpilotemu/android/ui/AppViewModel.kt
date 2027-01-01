package net.cloudpilotemu.android.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cloudpilotemu.android.InstallResult
import net.cloudpilotemu.android.NativeBridge
import net.cloudpilotemu.android.engine.EmulatorController
import net.cloudpilotemu.android.model.DEVICES
import net.cloudpilotemu.android.model.Device
import net.cloudpilotemu.android.model.EngineType
import net.cloudpilotemu.android.model.REPALM_ID
import net.cloudpilotemu.android.model.SessionMeta
import net.cloudpilotemu.android.model.SessionStore
import net.cloudpilotemu.android.model.SettingsStore
import net.cloudpilotemu.android.model.effectiveDevice
import java.io.File
import java.util.UUID

data class SessionUiState(
    val sessions: List<SessionMeta> = emptyList(),
    val loading: Boolean = true
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    val settings: SettingsStore = SettingsStore(application)
    val sessionStore: SessionStore = SessionStore(application)
    val controller: EmulatorController =
        EmulatorController(application, sessionStore, settings)

    // Shared bridge for ROM inspection / card tooling (stateless calls).
    private val bridge = NativeBridge()

    private val _sessions = MutableStateFlow<List<SessionMeta>>(emptyList())
    val sessions: StateFlow<List<SessionMeta>> = _sessions

    private val _snackbar = MutableStateFlow<String?>(null)
    val snackbar: StateFlow<String?> = _snackbar

    private val _clipboardText = MutableStateFlow<String?>(null)
    val clipboardText: StateFlow<String?> = _clipboardText

    init {
        refreshSessions()
        controller.onMessage = { message ->
            viewModelScope.launch { _snackbar.value = message }
        }
    }

    fun showMessage(message: String) {
        _snackbar.value = message
    }

    fun consumeMessage() {
        _snackbar.value = null
    }

    private fun refreshSessions() {
        _sessions.value = sessionStore.sessions.sortedByDescending { it.lastUsedAt }
    }

    fun createSession(meta: SessionMeta, rom: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            sessionStore.writeFile(sessionStore.romFile(meta.id), rom)
            sessionStore.add(meta)
            withContext(Dispatchers.Main) { refreshSessions() }
        }
    }

    fun deleteSession(meta: SessionMeta) {
        viewModelScope.launch(Dispatchers.IO) {
            if (controller.currentSessionId() == meta.id) {
                controller.saveAndStop()
            }
            sessionStore.remove(meta.id)
            withContext(Dispatchers.Main) { refreshSessions() }
        }
    }

    fun updateSession(meta: SessionMeta) {
        viewModelScope.launch(Dispatchers.IO) {
            sessionStore.persistMeta()
            withContext(Dispatchers.Main) { refreshSessions() }
        }
    }

    fun startSession(meta: SessionMeta) {
        viewModelScope.launch {
            controller.loadSession(meta)
            refreshSessions()
        }
    }

    fun stopSession() {
        viewModelScope.launch {
            controller.saveAndStop()
            refreshSessions()
        }
    }

    fun resetSession(type: Int) {
        viewModelScope.launch { controller.reset(type) }
    }

    fun installDbFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val data = readUri(uri)
            if (data == null) {
                showMessage("Could not read the selected file.")
                return@launch
            }
            val result = controller.installDatabase(data)
            showMessage(result.message)
        }
    }

    fun installDbFromBytes(data: ByteArray, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = controller.installDatabase(data)
            showMessage(result.message)
        }
    }

    fun saveAsFile(uri: Uri, data: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok =
                try {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use {
                        it.write(data)
                    }
                    true
                } catch (e: Exception) {
                    false
                }
            showMessage(if (ok) "File saved." else "Could not save the file.")
        }
    }

    fun backupToUri(uri: Uri, includeRom: Boolean) {
        viewModelScope.launch {
            val archive = controller.backup(includeRom)
            if (archive == null) {
                showMessage("Backup failed.")
                return@launch
            }
            saveAsFile(uri, archive)
        }
    }

    fun saveStateToUri(uri: Uri) {
        viewModelScope.launch {
            val data =
                sessionStore.readFile(sessionStore.savestateFile(controller.currentSessionId() ?: ""))
            if (data == null) {
                showMessage("No savestate available. Pause or stop the session first.")
                return@launch
            }
            saveAsFile(uri, data)
        }
    }

    fun exportMemoryToUri(uri: Uri) {
        viewModelScope.launch {
            val data =
                sessionStore.readFile(sessionStore.memoryFile(controller.currentSessionId() ?: ""))
            if (data == null) {
                showMessage("No memory image available. Pause or stop the session first.")
                return@launch
            }
            saveAsFile(uri, data)
        }
    }

    fun loadStateFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val data = readUri(uri)
            if (data == null) {
                showMessage("Could not read the selected file.")
                return@launch
            }
            val id = controller.currentSessionId()
            if (id == null) {
                showMessage("No session is running.")
                return@launch
            }
            sessionStore.writeFile(sessionStore.savestateFile(id), data)
            val meta = sessionStore.get(id)
            if (meta != null) {
                withContext(Dispatchers.Main) {
                    viewModelScope.launch { controller.loadSession(meta) }
                }
            }
        }
    }

    fun loadMemoryFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val data = readUri(uri)
            if (data == null) {
                showMessage("Could not read the selected file.")
                return@launch
            }
            val id = controller.currentSessionId()
            if (id == null) {
                showMessage("No session is running.")
                return@launch
            }
            sessionStore.writeFile(sessionStore.memoryFile(id), data)
            sessionStore.deleteFile(sessionStore.savestateFile(id))
            val meta = sessionStore.get(id)
            if (meta != null) {
                withContext(Dispatchers.Main) {
                    viewModelScope.launch { controller.loadSession(meta) }
                }
            }
        }
    }

    fun exportRomToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = controller.currentSessionId()
            if (id == null) {
                showMessage("No session is running.")
                return@launch
            }
            val data = sessionStore.readFile(sessionStore.romFile(id))
            if (data == null) {
                showMessage("ROM image is not available.")
                return@launch
            }
            saveAsFile(uri, data)
        }
    }

    fun mountCardUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val data = readUri(uri)
            if (data == null) {
                showMessage("Could not read the selected file.")
                return@launch
            }
            val ok = controller.setCardImage(data)
            showMessage(if (ok) "Card mounted." else "Could not mount the card image.")
        }
    }

    fun ejectCard() {
        viewModelScope.launch {
            controller.ejectCard()
            showMessage("Card ejected.")
        }
    }

    fun flashDevice(screenSize: String?, ramMb: Int?) {
        viewModelScope.launch {
            val id = controller.currentSessionId() ?: return@launch
            val meta = sessionStore.get(id) ?: return@launch
            val oldDevice = effectiveDevice(meta)
            if (screenSize != null) meta.screenSize = screenSize
            if (ramMb != null) meta.ramSizeMb = ramMb
            sessionStore.persistMeta()
            // Flashing re-creates the virtual hardware: snapshot first,
            // then restart with the new display configuration.
            controller.saveAndStop()
            showMessage("Device flashed.")
            controller.loadSession(meta)
            // oldDevice is intentionally unused beyond the touch above.
            oldDevice.hashCode()
        }
    }

    fun renameSession(meta: SessionMeta, newName: String) {
        meta.name = newName
        updateSession(meta)
    }

    fun copyToClipboard(text: String) {
        val manager =
            getApplication<Application>()
                .getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText("CloudpilotEmu", text))
        _clipboardText.value = text
    }

    fun pasteFromClipboard(): String {
        val manager =
            getApplication<Application>()
                .getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = manager?.primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        return clip.getItemAt(0).coerceToText(getApplication()).toString()
    }

    suspend fun readUriBytes(uri: Uri): ByteArray? = withContext(Dispatchers.IO) { readUri(uri) }

    fun readUri(uri: Uri): ByteArray? {
        return try {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // ROM inspection used by the create-session wizard
    // ------------------------------------------------------------------

    data class RomInspection(
        val valid: Boolean,
        val engine: net.cloudpilotemu.android.model.EngineType?,
        val cloudpilotInfo: Array<String>?,
        val uarmInfo: Array<String>?,
        val supportsDefaultDevice: Boolean,
        /** Dragonball device ids whose native SupportsROM check passes. */
        val supportedDeviceIds: List<String> = emptyList()
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is RomInspection) return false
            return valid == other.valid && engine == other.engine &&
                cloudpilotInfo.contentEquals(other.cloudpilotInfo) &&
                uarmInfo.contentEquals(other.uarmInfo) &&
                supportsDefaultDevice == other.supportsDefaultDevice &&
                supportedDeviceIds == other.supportedDeviceIds
        }

        override fun hashCode(): Int {
            var result = valid.hashCode()
            result = 31 * result + (engine?.hashCode() ?: 0)
            result = 31 * result + (cloudpilotInfo?.contentHashCode() ?: 0)
            result = 31 * result + (uarmInfo?.contentHashCode() ?: 0)
            result = 31 * result + (supportsDefaultDevice.hashCode())
            result = 31 * result + supportedDeviceIds.hashCode()
            return result
        }
    }

    fun inspectRom(data: ByteArray): RomInspection {
        val cpValid = runCatching { bridge.nativeCpRomInfoValid(data) }.getOrDefault(false)
        val cpInfo = if (cpValid) runCatching { bridge.nativeCpRomInfo(data) }.getOrNull() else null
        val supports =
            if (cpValid) {
                runCatching { bridge.nativeCpRomSupports(data, "PalmM515") }.getOrDefault(false)
            } else false

        // Ask the native core which Dragonball devices can actually run
        // this ROM (EmDevice::SupportsROM). Offering incompatible
        // devices leads to sessions that fail to boot, which is exactly
        // what the upstream web wizard avoids by filtering the same way.
        val supportedDeviceIds =
            if (cpValid) {
                DEVICES.filter { it.engine == net.cloudpilotemu.android.model.EngineType.CLOUDPILOT }
                    .filter { device ->
                        runCatching { bridge.nativeCpRomSupports(data, device.id) }.getOrDefault(false)
                    }
                    .map { it.id }
            } else {
                emptyList()
            }

        val uaInfo = runCatching { bridge.nativeUaRomInfo5(data) }.getOrNull()
        val uaValid = uaInfo != null && uaInfo.size >= 6 && uaInfo[0] == "1"
        val uaDeviceType = if (uaValid) uaInfo?.getOrNull(1)?.toIntOrNull() ?: -1 else -1

        return RomInspection(
            valid = cpValid || uaValid,
            engine =
                when {
                    uaValid && uaDeviceType >= 0 -> net.cloudpilotemu.android.model.EngineType.UARM
                    cpValid -> net.cloudpilotemu.android.model.EngineType.CLOUDPILOT
                    else -> null
                },
            cloudpilotInfo = cpInfo,
            uarmInfo = uaInfo,
            supportsDefaultDevice = supports,
            supportedDeviceIds = supportedDeviceIds)
    }

    fun devicesForRom(inspection: RomInspection): List<Device> {
        val engine = inspection.engine ?: return emptyList()
        return when (engine) {
            EngineType.CLOUDPILOT -> {
                val compatible =
                    DEVICES.filter {
                        it.engine == EngineType.CLOUDPILOT && it.id in inspection.supportedDeviceIds
                    }
                // A valid Dragonball ROM always supports at least one
                // device upstream; fall back to the full list only if
                // the native check unexpectedly produced nothing.
                compatible.ifEmpty { DEVICES.filter { it.engine == EngineType.CLOUDPILOT } }
            }
            EngineType.UARM -> DEVICES.filter { it.engine == EngineType.UARM }
        }
    }

    /** Switches a session to a different device profile (same ROM). */
    fun changeSessionDevice(meta: SessionMeta, deviceId: String) {
        meta.deviceId = deviceId
        updateSession(meta)
    }

    fun newSessionId(): String = UUID.randomUUID().toString()

    fun effectiveDeviceFor(meta: SessionMeta): Device = effectiveDevice(meta)
}

fun SessionUiState.toSessions(): List<SessionMeta> = sessions
