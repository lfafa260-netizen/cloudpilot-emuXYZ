package net.cloudpilotemu.android

/**
 * JNI bridge to the native emulator core.
 *
 * Two shared libraries are loaded:
 *  - `libcpemu.so`: Dragonball/PalmOS <= 4 engine (POSE core, `Cloudpilot`
 *    facade), the common code linked into it, and the FAT card-image tools
 *    (VFS + dosfstools).
 *  - `libuarm.so`: OS5 engine (uARM core, `Uarm` facade), again with its own
 *    copy of the common code.
 *
 * The libraries are separate because both engines carry colliding global
 * symbols (the UAE m68k core exists in both, as does a `DbBackup` class);
 * they were separate WebAssembly modules in the original web build for the
 * same reason. Internal symbols are hidden (`-fvisibility=hidden`), only
 * the JNI entry points declared here are exported.
 *
 * Every function takes an opaque native handle returned by the matching
 * `nativeCpCreate` / `nativeUaCreate` / `nativeVfsCreate` call. All calls
 * into an engine must be serialized by the caller (see
 * `EmulatorController`, which guards them with a lock); the core itself is
 * single-threaded.
 */
class NativeBridge {

    companion object {
        init {
            System.loadLibrary("cpemu")
            System.loadLibrary("uarm")
        }
    }

    // ------------------------------------------------------------------
    // Dragonball engine (PalmOS 1-4)
    // ------------------------------------------------------------------

    external fun nativeCpCreate(): Long
    external fun nativeCpDestroy(handle: Long)

    external fun nativeCpRomInfoValid(data: ByteArray): Boolean

    /** Returns [cardName, romVersionString, cardVersion, romVersion]. */
    external fun nativeCpRomInfo(data: ByteArray): Array<String>

    external fun nativeCpRomSupports(data: ByteArray, deviceId: String): Boolean

    external fun nativeCpInitializeSession(handle: Long, rom: ByteArray, deviceId: String): Boolean
    external fun nativeCpRunEmulation(handle: Long, cycles: Int): Int
    external fun nativeCpSetClockFactor(handle: Long, factor: Double)
    external fun nativeCpCyclesPerSecond(handle: Long): Int

    external fun nativeCpIsScreenDirty(handle: Long): Boolean
    external fun nativeCpMarkScreenClean(handle: Long)
    external fun nativeCpFrameWidth(handle: Long): Int
    external fun nativeCpFrameHeight(handle: Long): Int

    /** ARGB pixels of the current frame, or null if nothing changed. */
    external fun nativeCpCopyFrameArgb(handle: Long): IntArray?

    external fun nativeCpPenMove(handle: Long, x: Int, y: Int)
    external fun nativeCpPenUp(handle: Long)
    external fun nativeCpButtonDown(handle: Long, button: Int)
    external fun nativeCpButtonUp(handle: Long, button: Int)
    external fun nativeCpKeyboardEvent(handle: Long, code: Int)

    external fun nativeCpIsPowerOff(handle: Long): Boolean
    external fun nativeCpIsUiInitialized(handle: Long): Boolean
    external fun nativeCpIsSetupComplete(handle: Long): Boolean
    external fun nativeCpGetOsVersion(handle: Long): Int

    /** type: 0 = soft reset, 1 = no extensions, 2 = hard reset. */
    external fun nativeCpReset(handle: Long, type: Int)

    /** DbInstallResult codes: 1 success, 2 needs reboot, negative = error. */
    external fun nativeCpInstallDb(handle: Long, data: ByteArray): Int
    external fun nativeCpLaunchAppByName(handle: Long, name: String): Boolean
    external fun nativeCpLaunchAppByDbHeader(handle: Long, header: ByteArray): Boolean

    external fun nativeCpGetMemory(handle: Long): ByteArray?
    external fun nativeCpLoadMemory(handle: Long, data: ByteArray): Boolean
    external fun nativeCpGetRom(handle: Long): ByteArray?
    external fun nativeCpSaveState(handle: Long): Boolean
    external fun nativeCpGetSavestate(handle: Long): ByteArray?
    external fun nativeCpLoadState(handle: Long, data: ByteArray): Boolean
    external fun nativeCpGetHotsyncName(handle: Long): String

    external fun nativeCpSetClipboardIntegration(handle: Long, enabled: Boolean)
    external fun nativeCpSetNetworkRedirection(handle: Long, enabled: Boolean)

    external fun nativeCpIsSuspended(handle: Long): Boolean

    /** 1 clipboard copy, 2 clipboard paste, 3 network RPC, 4 network connect, 5 serial sync, -1 none. */
    external fun nativeCpSuspendKind(handle: Long): Int
    external fun nativeCpSuspendClipboardContent(handle: Long): String
    external fun nativeCpSuspendResumeClipboardCopy(handle: Long)
    external fun nativeCpSuspendResumeClipboardPaste(handle: Long, content: String)
    external fun nativeCpSuspendCancel(handle: Long)
    external fun nativeCpSuspendNetworkRequest(handle: Long): ByteArray?
    external fun nativeCpSuspendNetworkResponse(handle: Long, data: ByteArray)
    external fun nativeCpSuspendResumeNetworkConnect(handle: Long)

    /** Returns [frequency, dutyCycle] or null when no update is pending. */
    external fun nativeCpPollPwm(handle: Long): FloatArray?
    external fun nativeCpPollProxyDisconnect(handle: Long): Boolean

    /** Runs a full database backup; returns the ZIP archive or null. */
    external fun nativeCpBackup(handle: Long, includeRom: Boolean): ByteArray?
    external fun nativeCpLastBackupFailed(handle: Long): String

    external fun nativeCpClearExternalStorage(handle: Long)
    external fun nativeCpAllocateCard(handle: Long, key: String, blockCount: Int): Boolean
    external fun nativeCpAdoptCard(handle: Long, key: String, data: ByteArray): Boolean
    external fun nativeCpMountCard(handle: Long, key: String): Boolean
    external fun nativeCpRemoveCard(handle: Long, key: String): Boolean
    external fun nativeCpGetCardSize(handle: Long, key: String): Int
    external fun nativeCpGetCardData(handle: Long, key: String): ByteArray?
    external fun nativeCpRemountCards(handle: Long)
    external fun nativeCpRemountFailed(handle: Long): Boolean

    /** CardSupportLevel: 0 unsupported, 1 SD only, 2 SD and Memory Stick. */
    external fun nativeCpGetCardSupportLevel(handle: Long, size: Int): Int
    external fun nativeCpGetMountedKey(handle: Long): String

    // ------------------------------------------------------------------
    // OS5 engine (uARM)
    // ------------------------------------------------------------------

    external fun nativeUaCreate(): Long
    external fun nativeUaDestroy(handle: Long)

    /**
     * Returns [valid, deviceType, recommendedRamSize, cardName,
     * manufacturer, romName]. deviceType: 0 = Tungsten E2, 1 = Tungsten E3
     * (FrankenE2), 2 = rePalm paravirtualized.
     */
    external fun nativeUaRomInfo5(data: ByteArray): Array<String>

    external fun nativeUaLaunch(
        handle: Long,
        rom: ByteArray,
        ramSize: Int,
        displayMode: Int,
        nand: ByteArray?,
        memory: ByteArray?,
        savestate: ByteArray?,
        sd: ByteArray?,
        sdId: String?
    ): Boolean

    /** Runs emulation up to now; returns emulated seconds consumed. */
    external fun nativeUaCycleNow(handle: Long): Double
    external fun nativeUaFrameWidth(handle: Long): Int
    external fun nativeUaFrameHeight(handle: Long): Int

    /** ARGB pixels of the pending frame, or null when there is none. */
    external fun nativeUaGetFrameArgb(handle: Long): IntArray?

    external fun nativeUaIsLcdEnabled(handle: Long): Boolean
    external fun nativeUaIsUiInitialized(handle: Long): Boolean
    external fun nativeUaGetOsVersion(handle: Long): Int
    external fun nativeUaGetDeviceType(handle: Long): Int

    external fun nativeUaPenDown(handle: Long, x: Int, y: Int)
    external fun nativeUaPenUp(handle: Long)

    /** key is a uARM KeyId (see [UarmKeys]). */
    external fun nativeUaKeyDown(handle: Long, key: Int)
    external fun nativeUaKeyUp(handle: Long, key: Int)
    external fun nativeUaJamKey(handle: Long, key: Int, durationMsec: Int)
    external fun nativeUaReset(handle: Long)

    external fun nativeUaSave(handle: Long)
    external fun nativeUaGetSavestate(handle: Long): ByteArray?
    external fun nativeUaGetMemory(handle: Long): ByteArray?
    external fun nativeUaGetMemorySize(handle: Long): Int
    external fun nativeUaGetRom(handle: Long): ByteArray?
    external fun nativeUaGetNand(handle: Long): ByteArray?

    external fun nativeUaSdInserted(handle: Long): Boolean
    external fun nativeUaSdInsert(handle: Long, data: ByteArray, id: String): Boolean
    external fun nativeUaSdEject(handle: Long)
    external fun nativeUaSdId(handle: Long): String
    external fun nativeUaGetSdData(handle: Long): ByteArray?

    /**
     * Raw uARM install result: 0 ok, 1 needs reset, -2 corrupt, -3 OOM,
     * -4 database open, -5 could not overwrite, -6 not supported,
     * -7 not currently possible, -8 unknown.
     */
    external fun nativeUaInstallDb(handle: Long, data: ByteArray): Int
    external fun nativeUaBackup(handle: Long, includeRom: Boolean): ByteArray?
    external fun nativeUaLastBackupFailed(handle: Long): String
    external fun nativeUaLaunchAppByName(handle: Long, name: String): Boolean

    external fun nativeUaSetPcmOutputEnabled(handle: Long, enabled: Boolean)
    external fun nativeUaSetPcmSuspended(handle: Long, suspended: Boolean)

    /**
     * Pops all queued PCM samples (44100 Hz stereo, signed 16-bit left in
     * the low word, right in the high word), or null when none are queued.
     */
    external fun nativeUaPopSamples(handle: Long): IntArray?

    external fun nativeUaSetMaxLoad(handle: Long, percent: Int)
    external fun nativeUaSetCyclesPerSecondLimit(handle: Long, limit: Long)
    external fun nativeUaCurrentIps(handle: Long): Int
    external fun nativeUaCurrentIpsMax(handle: Long): Long

    // ------------------------------------------------------------------
    // Card image FAT access (VFS + dosfstools)
    // ------------------------------------------------------------------

    external fun nativeVfsCreate(): Long
    external fun nativeVfsDestroy(handle: Long)
    external fun nativeVfsMount(handle: Long, image: ByteArray): Boolean
    external fun nativeVfsUnmount(handle: Long)
    external fun nativeVfsGetImage(handle: Long): ByteArray?

    /**
     * Lists a directory. Each entry is encoded as
     * `name \t isDirectory \t size \t attributes \t modifiedTimestamp`.
     */
    external fun nativeVfsList(handle: Long, path: String): Array<String>

    /** Same encoding as [nativeVfsList] entries, or null when not found. */
    external fun nativeVfsStat(handle: Long, path: String): String?
    external fun nativeVfsReadFile(handle: Long, path: String): ByteArray?

    /** WriteFileResult: 0 success, 1 invalid name, 2 is directory, 3 card full, 4 IO error. */
    external fun nativeVfsWriteFile(handle: Long, path: String, data: ByteArray): Int

    /** Returns a FatFs FRESULT (0 == FR_OK). */
    external fun nativeVfsUnlink(handle: Long, path: String): Int
    external fun nativeVfsMkdir(handle: Long, path: String): Int
    external fun nativeVfsRename(handle: Long, from: String, to: String): Int

    /** Deletes a file or directory tree; returns the failing path or null on success. */
    external fun nativeVfsDeleteRecursive(handle: Long, path: String): String?

    external fun nativeVfsBytesFree(handle: Long): Long
    external fun nativeVfsBytesTotal(handle: Long): Long

    /**
     * Formats a new card image with dosfstools. [sizeMb] must be one of
     * 4, 8, 16, 32, 64, 128 (the sizes FSToolsUtil supports).
     */
    external fun nativeMkfs(sizeMb: Int, label: String): ByteArray?

    /**
     * Checks/repairs a card image. Returns a byte array whose first four
     * bytes are the little-endian FsckResult (1 ok, 2 fixed, 3 invalid,
     * 4 unfixable), followed by the resulting image.
     */
    external fun nativeFsck(image: ByteArray): ByteArray?
}

/** PalmOS hard-button ids as used by the Dragonball engine. */
object PalmButtons {
    const val CAL = 0
    const val PHONE = 1
    const val TODO = 2
    const val NOTES = 3
    const val UP = 4
    const val DOWN = 5
    const val POWER = 6
    const val CRADLE = 7
    const val ROCKER_LEFT = 14
    const val ROCKER_RIGHT = 15
    const val ROCKER_ENTER = 16
}

/** uARM KeyId values, with the PalmButton -> KeyId mapping of the web build. */
object UarmKeys {
    const val INVALID = 0
    const val HARD1 = 1
    const val HARD2 = 2
    const val HARD3 = 3
    const val HARD4 = 4
    const val UP = 5
    const val DOWN = 6
    const val LEFT = 7
    const val RIGHT = 8
    const val SELECT = 9
    const val POWER = 10

    fun fromPalmButton(button: Int): Int =
        when (button) {
            PalmButtons.CAL -> HARD1
            PalmButtons.PHONE -> HARD2
            PalmButtons.TODO -> HARD3
            PalmButtons.NOTES -> HARD4
            PalmButtons.UP -> UP
            PalmButtons.DOWN -> DOWN
            PalmButtons.POWER -> POWER
            PalmButtons.ROCKER_LEFT -> LEFT
            PalmButtons.ROCKER_RIGHT -> RIGHT
            PalmButtons.ROCKER_ENTER -> SELECT
            else -> INVALID
        }
}

/** Normalized result of installing a database, independent of the engine. */
enum class InstallResult(val message: String) {
    SUCCESS("Application installed."),
    NEEDS_REBOOT("Application installed. A reset is required before it can be used."),
    FAILURE_NOT_POSSIBLE("Installation is not possible right now."),
    FAILURE_COULD_NOT_OVERWRITE("The database could not be overwritten."),
    FAILURE_INTERNAL("Internal error during installation."),
    FAILURE_DB_IS_CORRUPT("The database file is corrupt."),
    FAILURE_DB_IS_OPEN("The database is currently open."),
    FAILURE_NOT_ENOUGH_MEMORY("Not enough memory on the device."),
    FAILURE_UNKNOWN("Installation failed for an unknown reason.");

    companion object {
        /** Cloudpilot (POSE DbInstaller) result codes. */
        fun fromCloudpilot(code: Int): InstallResult =
            when (code) {
                1 -> SUCCESS
                2 -> NEEDS_REBOOT
                -7 -> FAILURE_NOT_POSSIBLE
                -6 -> FAILURE_COULD_NOT_OVERWRITE
                -5 -> FAILURE_INTERNAL
                -4 -> FAILURE_DB_IS_CORRUPT
                -3 -> FAILURE_DB_IS_OPEN
                -2 -> FAILURE_NOT_ENOUGH_MEMORY
                else -> FAILURE_UNKNOWN
            }

        /** Raw uARM (db_installer) result codes. */
        fun fromUarm(code: Int): InstallResult =
            when (code) {
                0 -> SUCCESS
                1 -> NEEDS_REBOOT
                -2 -> FAILURE_DB_IS_CORRUPT
                -3 -> FAILURE_NOT_ENOUGH_MEMORY
                -4 -> FAILURE_DB_IS_OPEN
                -5 -> FAILURE_COULD_NOT_OVERWRITE
                -6, -7 -> FAILURE_NOT_POSSIBLE
                else -> FAILURE_UNKNOWN
            }
    }
}
