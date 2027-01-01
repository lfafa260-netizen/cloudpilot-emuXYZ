package net.cloudpilotemu.android.model

/**
 * Catalog of emulated devices.
 *
 * This mirrors `deviceProperties.ts` of the original web frontend (device
 * names, logical screen dimensions, silkscreen geometry, color capability,
 * CPU clock, card slot type and quirks), which in turn reflects the device
 * definitions of the POSE/uARM cores. The [id] is the identifier the native
 * Dragonball core understands (`EmDevice`); for OS5 devices it is the
 * internal identifier used by the session store.
 */
enum class EngineType {
    CLOUDPILOT,
    UARM
}

enum class SlotType {
    NONE,
    SDCARD,
    MEMORYSTICK
}

data class Device(
    val id: String,
    val name: String,
    val engine: EngineType,
    /** Logical screen width/height in device pixels (pen coordinates). */
    val width: Int,
    val height: Int,
    /** Height of the Graffiti/silkscreen area below the screen, in logical units. */
    val silkscreenHeight: Int = 60,
    val silkscreenOvershoot: Int = 0,
    val silkscreenShift: Int = 0,
    val color: Boolean = true,
    val slot: SlotType = SlotType.NONE,
    val cpuMHz: Int = 16,
    /** Devices that cannot power off correctly (power button quirk). */
    val noPoweroff: Boolean = false,
    /** OS5 devices with NAND storage. */
    val hasNand: Boolean = false,
    /** Devices with a 5-way D-pad in the silkscreen button row. */
    val hasDPad: Boolean = false,
    /** Selectable screen sizes ("320x480" style), rePalm only. */
    val screenSizes: List<String>? = null,
    /** Selectable RAM sizes in MiB, rePalm only. */
    val ramSizesMb: List<Int>? = null
) {
    val screenSize: String
        get() = "${width}x${height}"

    /** Density factor of the logical resolution (1, 1.5, 2 or 3). */
    val density: Float
        get() =
            when (screenSize) {
                "160x160", "160x220" -> 1f
                "240x240", "240x320" -> 1.5f
                "320x320", "320x480" -> 2f
                "480x480", "480x720" -> 3f
                else -> 1f
            }

    /** Height of the host-side hard-button row in logical units. */
    val buttonHeight: Int
        get() = (30 * density).toInt()

    /** Total height of the digitizer area (screen + silkscreen + buttons). */
    val totalHeight: Int
        get() = height + silkscreenHeight + buttonHeight

    /** uARM display mode matching this (logical) screen size. */
    val displayMode: Int
        get() = displayModeForScreenSize(screenSize)
}

fun displayModeForScreenSize(screenSize: String): Int =
    when (screenSize) {
        "160x160" -> 1
        "160x220" -> 2
        "240x240" -> 3
        "240x320" -> 4
        "320x320" -> 5
        "320x480" -> 6
        "480x480" -> 7
        "480x720" -> 8
        else -> 6
    }

fun screenSizeForDisplayMode(displayMode: Int): String =
    when (displayMode) {
        1 -> "160x160"
        2 -> "160x220"
        3 -> "240x240"
        4 -> "240x320"
        5 -> "320x320"
        6 -> "320x480"
        7 -> "480x480"
        8 -> "480x720"
        else -> "320x480"
    }

fun densityForScreenSize(screenSize: String): Float =
    when (screenSize) {
        "160x160", "160x220" -> 1f
        "240x240", "240x320" -> 1.5f
        "320x320", "320x480" -> 2f
        "480x480", "480x720" -> 3f
        else -> 1f
    }

/** Builds the effective device for a rePalm session with a chosen screen size/RAM. */
fun rePalmDevice(screenSize: String, ramMb: Int): Device {
    val parts = screenSize.split("x")
    val w = parts.getOrNull(0)?.toIntOrNull() ?: 320
    val h = parts.getOrNull(1)?.toIntOrNull() ?: 480
    val square = w == h
    val silk = if (square) (60 * densityForScreenSize(screenSize)).toInt() else 0

    return Device(
        id = REPALM_ID,
        name = "rePalm paravirtualized",
        engine = EngineType.UARM,
        width = w,
        height = h,
        silkscreenHeight = silk,
        color = true,
        slot = SlotType.SDCARD,
        cpuMHz = 100,
        hasDPad = true,
        screenSizes = REPALM_SCREEN_SIZES,
        ramSizesMb = REPALM_RAM_MB)
}

const val REPALM_ID = "rePalm paravirtualized"

val REPALM_SCREEN_SIZES =
    listOf("160x160", "160x220", "240x240", "240x320", "320x320", "320x480", "480x480", "480x720")

val REPALM_RAM_MB = listOf(16, 32, 64, 128)

val DEVICES: List<Device> =
    listOf(
        Device(
            id = "Pilot",
            name = "Pilot",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmPilot",
            name = "Palm Pilot",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmIII",
            name = "Palm III",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmIIIx",
            name = "Palm IIIx",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmIIIxe",
            name = "Palm IIIxe",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmIIIe",
            name = "Palm IIIe",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmIIIc",
            name = "Palm IIIc",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160),
        Device(
            id = "PalmV",
            name = "Palm V",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmVx",
            name = "Palm Vx",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmVII",
            name = "Palm VII",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmVIIEZ",
            name = "Palm VII EZ",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmVIIx",
            name = "Palm VIIx",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmM500",
            name = "Palm m500",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false,
            slot = SlotType.SDCARD,
            cpuMHz = 33),
        Device(
            id = "PalmM505",
            name = "Palm m505",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            slot = SlotType.SDCARD,
            cpuMHz = 33),
        Device(
            id = "PalmM515",
            name = "Palm m515",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            slot = SlotType.SDCARD,
            cpuMHz = 33),
        Device(
            id = "PalmM520",
            name = "Palm m520 (prototype)",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 320,
            silkscreenHeight = 120,
            cpuMHz = 33),
        Device(
            id = "PalmM100",
            name = "Palm m100",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmM105",
            name = "Palm m105",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false),
        Device(
            id = "PalmM125",
            name = "Palm m125",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            slot = SlotType.SDCARD,
            cpuMHz = 33),
        Device(
            id = "PalmM130",
            name = "Palm m130",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            slot = SlotType.SDCARD,
            cpuMHz = 33),
        Device(
            id = "Palmi705",
            name = "Palm i705",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            color = false,
            cpuMHz = 33,
            noPoweroff = true),
        Device(
            id = "PalmI710",
            name = "Tungsten W",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 320,
            silkscreenHeight = 120,
            color = false,
            cpuMHz = 33,
            noPoweroff = true),
        Device(
            id = "HandEra330",
            name = "Handera 330",
            engine = EngineType.CLOUDPILOT,
            width = 240,
            height = 320,
            silkscreenHeight = 0,
            color = false,
            cpuMHz = 33),
        Device(
            id = "HandEra330c",
            name = "Handera 330c",
            engine = EngineType.CLOUDPILOT,
            width = 240,
            height = 320,
            silkscreenHeight = 0,
            cpuMHz = 33),
        Device(
            id = "PEG-S300",
            name = "Sony PEG-S300",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            silkscreenHeight = 76,
            color = false,
            slot = SlotType.MEMORYSTICK),
        Device(
            id = "PEG-S320",
            name = "Sony PEG-S320",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            silkscreenHeight = 76,
            color = false,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 33),
        Device(
            id = "PEG-S500C",
            name = "Sony PEG-S500C series",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            silkscreenHeight = 76,
            slot = SlotType.MEMORYSTICK),
        Device(
            id = "PEG-T400",
            name = "Sony PEG-T400 series",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 320,
            silkscreenHeight = 140,
            silkscreenOvershoot = 10,
            color = false,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 33),
        Device(
            id = "PEG-N600C/N610C",
            name = "Sony PEG-N600C series",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 320,
            silkscreenHeight = 120,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 33),
        Device(
            id = "PEG-T600",
            name = "Sony PEG-T600C series",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 320,
            silkscreenHeight = 140,
            silkscreenOvershoot = 10,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 33),
        Device(
            id = "PEG-N700C/N710C",
            name = "Sony PEG-N700C series",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 320,
            silkscreenHeight = 120,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 33),
        Device(
            id = "YSX1230",
            name = "Sony PEG-T650C series",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 320,
            silkscreenHeight = 140,
            silkscreenOvershoot = 10,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 66,
            noPoweroff = true),
        Device(
            id = "NR70",
            name = "Sony PEG-NR70 series",
            engine = EngineType.CLOUDPILOT,
            width = 320,
            height = 480,
            silkscreenHeight = 0,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 66,
            noPoweroff = true),
        Device(
            id = "Acer-S11",
            name = "Acer S1x series",
            engine = EngineType.CLOUDPILOT,
            width = 160,
            height = 160,
            silkscreenHeight = 60,
            silkscreenShift = 8,
            color = false,
            slot = SlotType.MEMORYSTICK,
            cpuMHz = 33),
        Device(
            id = "Legend-P168",
            name = "Legend P168",
            engine = EngineType.CLOUDPILOT,
            width = 240,
            height = 320,
            silkscreenHeight = 0,
            cpuMHz = 66,
            noPoweroff = true),
        Device(
            id = "Tungsten-E2",
            name = "Tungsten E2",
            engine = EngineType.UARM,
            width = 320,
            height = 320,
            silkscreenHeight = 120,
            slot = SlotType.SDCARD,
            cpuMHz = 100,
            noPoweroff = true,
            hasNand = true,
            hasDPad = true),
        Device(
            id = "Franken-E2",
            name = "Tungsten E3",
            engine = EngineType.UARM,
            width = 320,
            height = 480,
            silkscreenHeight = 0,
            slot = SlotType.SDCARD,
            cpuMHz = 100,
            noPoweroff = true,
            hasNand = true,
            hasDPad = true),
        Device(
            id = REPALM_ID,
            name = "rePalm paravirtualized",
            engine = EngineType.UARM,
            width = 320,
            height = 480,
            silkscreenHeight = 0,
            slot = SlotType.SDCARD,
            cpuMHz = 100,
            hasDPad = true,
            screenSizes = REPALM_SCREEN_SIZES,
            ramSizesMb = REPALM_RAM_MB))

fun deviceById(id: String): Device? = DEVICES.firstOrNull { it.id == id }

/** Effective device for a session, resolving rePalm screen size / RAM choices. */
fun effectiveDevice(meta: SessionMeta): Device {
    val base = deviceById(meta.deviceId) ?: DEVICES.first { it.id == "PalmM515" }
    return if (base.id == REPALM_ID) {
        rePalmDevice(meta.screenSize ?: "320x480", meta.ramSizeMb)
    } else {
        base
    }
}

/** OS version encoding used by both cores: major<<24 | minor<<20 | fix<<16 ... */
fun decodeOsVersion(version: Int): String {
    if (version == 0) return ""
    val major = (version ushr 24) and 0xff
    val minor = (version ushr 20) and 0x0f
    val fix = (version ushr 16) and 0x0f
    return if (fix != 0) "$major.$minor.$fix" else "$major.$minor"
}
