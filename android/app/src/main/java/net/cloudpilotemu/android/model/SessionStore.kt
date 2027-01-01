package net.cloudpilotemu.android.model

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persisted metadata of one emulated device ("session"). */
data class SessionMeta(
    val id: String,
    var name: String,
    var deviceId: String,
    /** Name the owner uses to identify the device to HotSync/irDA. */
    var hotsyncName: String = "Cloudpilot",
    var dontManageHotsyncName: Boolean = false,
    /** Emulation speed factor (0.5 .. 4). */
    var speed: Float = 1f,
    /** Device orientation stored as "portrait" / "landscapeLeft" / "landscapeRight". */
    var deviceOrientation: String = "portrait",
    var osVersion: Int = 0,
    /** RAM size in MiB (rePalm uses it, otherwise informational). */
    var ramSizeMb: Int = 32,
    /** Selected screen size for rePalm ("320x480" style), null otherwise. */
    var screenSize: String? = null,
    var disableAudio: Boolean = false,
    /** uARM-only host load cap in percent 0..100 (0 = unlimited). */
    var maxHostLoad: Float = 1f,
    /** uARM-only target CPU speed in MIPS. */
    var targetMips: Float = 555f,
    /** Warn when emulation cannot keep up with real time. */
    var warnSlowdown: Boolean = false,
    var createdAt: Long = System.currentTimeMillis(),
    var lastUsedAt: Long = System.currentTimeMillis()
) {
    /** Legacy web metadata field name kept for import compatibility. */
    val speedFactor: Float
        get() = speed
}

class SessionStore(private val context: Context) {

    private val sessionsDir: File = File(context.filesDir, "sessions").apply { mkdirs() }
    private val metaFile: File = File(context.filesDir, "sessions.json")

    private val _sessions = mutableListOf<SessionMeta>()
    val sessions: List<SessionMeta>
        get() = _sessions.toList()

    init {
        loadMeta()
    }

    @Synchronized
    fun get(id: String): SessionMeta? = _sessions.firstOrNull { it.id == id }

    @Synchronized
    fun add(meta: SessionMeta) {
        if (_sessions.none { it.id == meta.id }) _sessions.add(meta)
        saveMeta()
    }

    @Synchronized
    fun remove(id: String) {
        _sessions.removeAll { it.id == id }
        sessionDir(id).deleteRecursively()
        saveMeta()
    }

    @Synchronized
    fun touch(id: String) {
        val meta = get(id) ?: return
        meta.lastUsedAt = System.currentTimeMillis()
        saveMeta()
    }

    @Synchronized
    fun persistMeta() = saveMeta()

    fun sessionDir(id: String): File = File(sessionsDir, id).apply { mkdirs() }

    fun romFile(id: String): File = File(sessionDir(id), "rom.bin")

    /** Memory image of the previous session, used when no savestate exists. */
    fun memoryFile(id: String): File = File(sessionDir(id), "memory.bin")

    fun savestateFile(id: String): File = File(sessionDir(id), "savestate.bin")

    fun cloudpilotCardKey(id: String): String = "session-$id"

    fun uarmSdFilename(id: String): String = "sd-$id.bin"

    fun cardFile(id: String): File = File(sessionDir(id), "card.bin")

    fun nandFile(id: String): File = File(sessionDir(id), "nand.bin")

    fun hasRom(id: String): Boolean = romFile(id).exists() && romFile(id).length() > 0

    fun hasSavestate(id: String): Boolean =
        savestateFile(id).exists() && savestateFile(id).length() > 0

    fun hasMemory(id: String): Boolean = memoryFile(id).exists() && memoryFile(id).length() > 0

    fun hasCard(id: String): Boolean = cardFile(id).exists() && cardFile(id).length() > 0

    fun hasNand(id: String): Boolean = nandFile(id).exists() && nandFile(id).length() > 0

    fun readFile(file: File): ByteArray? =
        try {
            if (file.exists() && file.length() > 0) file.readBytes() else null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read ${file.name}", e)
            null
        }

    fun writeFile(file: File, data: ByteArray) {
        try {
            file.parentFile?.mkdirs()
            file.outputStream().use { it.write(data) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write ${file.name}", e)
        }
    }

    fun deleteFile(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to delete ${file.name}", e)
        }
    }

    /**
     * The persisted image for a session, mirroring the web snapshot policy:
     * prefer the PhotoFinish-based savestate, fall back to the raw memory
     * image, and prefer a NAND image for OS5 devices when present.
     */
    fun loadPersistedState(id: String): PersistedState {
        val savestate = readFile(savestateFile(id))
        val memory = readFile(memoryFile(id))
        val nand = readFile(nandFile(id))
        val card = readFile(cardFile(id))
        return PersistedState(savestate, memory, nand, card)
    }

    private fun loadMeta() {
        try {
            if (!metaFile.exists()) return
            val text = metaFile.readText()
            if (text.isBlank()) return
            val array = JSONArray(text)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                _sessions.add(fromJson(obj))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load sessions.json", e)
        }
    }

    private fun saveMeta() {
        try {
            val array = JSONArray()
            _sessions.forEach { array.put(toJson(it)) }
            metaFile.writeText(array.toString())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to save sessions.json", e)
        }
    }

    private companion object {
        const val TAG = "SessionStore"

        fun toJson(meta: SessionMeta): JSONObject {
            val obj = JSONObject()
            obj.put("id", meta.id)
            obj.put("name", meta.name)
            obj.put("deviceId", meta.deviceId)
            obj.put("hotsyncName", meta.hotsyncName)
            obj.put("dontManageHotsyncName", meta.dontManageHotsyncName)
            obj.put("speed", meta.speed.toDouble())
            obj.put("deviceOrientation", meta.deviceOrientation)
            obj.put("osVersion", meta.osVersion)
            obj.put("ramSizeMb", meta.ramSizeMb)
            meta.screenSize?.let { obj.put("screenSize", it) }
            obj.put("disableAudio", meta.disableAudio)
            obj.put("maxHostLoad", meta.maxHostLoad.toDouble())
            obj.put("targetMips", meta.targetMips.toDouble())
            obj.put("warnSlowdown", meta.warnSlowdown)
            obj.put("createdAt", meta.createdAt)
            obj.put("lastUsedAt", meta.lastUsedAt)
            return obj
        }

        fun fromJson(obj: JSONObject): SessionMeta {
            return SessionMeta(
                id = obj.optString("id"),
                name = obj.optString("name"),
                deviceId = obj.optString("deviceId", "PalmM515"),
                hotsyncName = obj.optString("hotsyncName", "Cloudpilot"),
                dontManageHotsyncName = obj.optBoolean("dontManageHotsyncName", false),
                speed = obj.optDouble("speed", 1.0).toFloat(),
                deviceOrientation = obj.optString("deviceOrientation", "portrait"),
                osVersion = obj.optInt("osVersion", 0),
                ramSizeMb = obj.optInt("ramSizeMb", 32),
                screenSize = if (obj.has("screenSize") && !obj.isNull("screenSize"))
                    obj.optString("screenSize") else null,
                disableAudio = obj.optBoolean("disableAudio", false),
                maxHostLoad = obj.optDouble("maxHostLoad", 1.0).toFloat(),
                targetMips = obj.optDouble("targetMips", 555.0).toFloat(),
                warnSlowdown = obj.optBoolean("warnSlowdown", false),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                lastUsedAt = obj.optLong("lastUsedAt", System.currentTimeMillis()))
        }
    }

    data class PersistedState(
        val savestate: ByteArray?,
        val memory: ByteArray?,
        val nand: ByteArray?,
        val card: ByteArray?
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is PersistedState) return false
            return savestate.contentEqualsSafe(other.savestate) &&
                memory.contentEqualsSafe(other.memory) &&
                nand.contentEqualsSafe(other.nand) &&
                card.contentEqualsSafe(other.card)
        }

        override fun hashCode(): Int {
            var result = savestate?.contentHashCode() ?: 0
            result = 31 * result + (memory?.contentHashCode() ?: 0)
            result = 31 * result + (nand?.contentHashCode() ?: 0)
            result = 31 * result + (card?.contentHashCode() ?: 0)
            return result
        }

        private fun ByteArray?.contentEqualsSafe(other: ByteArray?): Boolean = when {
            this == null && other == null -> true
            this == null || other == null -> false
            else -> contentEquals(other)
        }
    }
}
