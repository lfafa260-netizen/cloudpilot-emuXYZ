# CloudpilotEmu native Android library.
#
# Builds the complete emulator core (Dragonball/PalmOS <= 4 via POSE,
# OS5 via uARM, FAT filesystem via ChaN FatFs + dosfstools) as a shared
# library for arm64-v8a and armeabi-v7a. The source lists below are taken
# verbatim from the original per-module Makefiles (SOURCE_C / SOURCE_CXX),
# i.e. exactly the code that used to be compiled to WebAssembly for the
# former web build, plus the Android JNI bridge in this directory.

cmake_minimum_required(VERSION 3.22.1)
project(cpemu)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_C_STANDARD 11)

# src/cloudpilot (POSE core, PalmOS 1-4)
set(CP_C_SOURCES
    ../../../../../src/cloudpilot/emulator/uae/cpudefs.c
    ../../../../../src/cloudpilot/emulator/uae/cpuemu.c
    ../../../../../src/cloudpilot/emulator/uae/cpustbl.c
    ../../../../../src/cloudpilot/emulator/palm/Platform/Core/System/Src/Crc.c
    ../../../../../src/cloudpilot/nanopb/pb_common.c
    ../../../../../src/cloudpilot/nanopb/pb_encode.c
    ../../../../../src/cloudpilot/nanopb/pb_decode.c
    ../../../../../src/cloudpilot/proto/networking.pb.c
)
set(CP_CXX_SOURCES
    ../../../../../src/cloudpilot/emulator/uae/readcpu.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmMemory.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmHAL.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmCPU.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmCPU68K.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmBankSRAM.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmBankDRAM.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmBankDummy.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmBankMapped.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegs.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmBankRegs.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmSPISlave.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmUARTDragonball.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsEZ.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsVZ.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsSZ.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsESRAM.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmSPISlaveADS784x.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsUSBPhilipsPDIUSBD12.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsSED1376.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsSED1375.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsFrameBuffer.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsVZPalmM500.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsVZPalmM505.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsEZPalmV.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsEZPalmIIIc.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsMediaQ11xx.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsVZPalmM125.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsVZPalmM130.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsVZPalmI705.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsPLDPalmI705.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsEZPalmM100.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsPLDAtlantiC.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsVZAtlantiC.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsPLDPacifiC.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsMediaQ11xxPacifiC.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegs328.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegs328PalmPilot.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsEZPalmVIIx.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsEZPalmVII.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsPLDPalmVIIEZ.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsSZLP168.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmBankROM.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmUAEGlue.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmSPISlaveSD.cpp
    ../../../../../src/cloudpilot/emulator/hardware/EmRegsMB86189.cpp
    ../../../../../src/cloudpilot/emulator/hardware/MemoryStick.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsUsbCLIE.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsFMSound.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsEzPegS300.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsEzPegS500C.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsVZPegNasca.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsVZPegVenice.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsVZPegYellowStone.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsVZPegModena.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsSZNaples.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsSZRedwood.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsVZPegN700C.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsLCDCtrlT2.cpp
    ../../../../../src/cloudpilot/emulator/hardware/clie/EmRegsSonyDSP.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmRegs330CPLD.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmRegsVZHandEra330.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmRegsVZHandEra330c.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmSPISlave330Current.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmRegs330CPLDMirror.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmTRGATA.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmTRGCF.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmTRGCFIO.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmTRGCFMem.cpp
    ../../../../../src/cloudpilot/emulator/hardware/handera/EmTRGDiskIO.cpp
    ../../../../../src/cloudpilot/emulator/hardware/acer/EmRegsAcerUSBStub.cpp
    ../../../../../src/cloudpilot/emulator/hardware/acer/EmRegsAcerDSPStub.cpp
    ../../../../../src/cloudpilot/emulator/hardware/acer/EmRegsVZAcerS1x.cpp
    ../../../../../src/cloudpilot/emulator/patch/EmPatchModule.cpp
    ../../../../../src/cloudpilot/emulator/patch/EmPatchModuleSys.cpp
    ../../../../../src/cloudpilot/emulator/patch/EmPatchModuleHtal.cpp
    ../../../../../src/cloudpilot/emulator/patch/PatchModuleNetlib.cpp
    ../../../../../src/cloudpilot/emulator/patch/clie/PatchModuleClieStubAll.cpp
    ../../../../../src/cloudpilot/emulator/patch/EmPatchMgr.cpp
    ../../../../../src/cloudpilot/emulator/suspend/SuspendManager.cpp
    ../../../../../src/cloudpilot/emulator/suspend/SuspendContext.cpp
    ../../../../../src/cloudpilot/emulator/suspend/SuspendContextClipboardPaste.cpp
    ../../../../../src/cloudpilot/emulator/suspend/SuspendContextClipboardCopy.cpp
    ../../../../../src/cloudpilot/emulator/suspend/SuspendContextNetworkConnect.cpp
    ../../../../../src/cloudpilot/emulator/suspend/SuspendContextNetworkRpc.cpp
    ../../../../../src/cloudpilot/emulator/suspend/SuspendContextSerialSync.cpp
    ../../../../../src/cloudpilot/emulator/EmSystemState.cpp
    ../../../../../src/cloudpilot/emulator/Miscellaneous.cpp
    ../../../../../src/cloudpilot/emulator/Marshall.cpp
    ../../../../../src/cloudpilot/emulator/Platform.cpp
    ../../../../../src/cloudpilot/emulator/EmDevice.cpp
    ../../../../../src/cloudpilot/emulator/EmLowMem.cpp
    ../../../../../src/cloudpilot/emulator/EmPalmOS.cpp
    ../../../../../src/cloudpilot/emulator/EmSubroutine.cpp
    ../../../../../src/cloudpilot/emulator/Frame.cpp
    ../../../../../src/cloudpilot/emulator/EmPoint.cpp
    ../../../../../src/cloudpilot/emulator/EmThreadSafeQueue.cpp
    ../../../../../src/cloudpilot/emulator/EmTransportSerial.cpp
    ../../../../../src/cloudpilot/emulator/EmTransportSerialNull.cpp
    ../../../../../src/cloudpilot/emulator/EmTransportSerialBuffer.cpp
    ../../../../../src/cloudpilot/emulator/MetaMemory.cpp
    ../../../../../src/cloudpilot/emulator/Byteswapping.cpp
    ../../../../../src/cloudpilot/emulator/EmSession.cpp
    ../../../../../src/cloudpilot/emulator/EmPalmStructs.cpp
    ../../../../../src/cloudpilot/emulator/EmROMReader.cpp
    ../../../../../src/cloudpilot/emulator/EmCommon.cpp
    ../../../../../src/cloudpilot/emulator/StringData.cpp
    ../../../../../src/cloudpilot/emulator/EmFileImport.cpp
    ../../../../../src/cloudpilot/emulator/ROMStubs.cpp
    ../../../../../src/cloudpilot/emulator/SessionImage.cpp
    ../../../../../src/cloudpilot/emulator/DbBackup.cpp
    ../../../../../src/cloudpilot/emulator/DbExporter.cpp
    ../../../../../src/cloudpilot/emulator/CallbackManager.cpp
    ../../../../../src/cloudpilot/emulator/DbInstaller.cpp
    ../../../../../src/cloudpilot/emulator/Feature.cpp
    ../../../../../src/cloudpilot/emulator/ScreenDimensions.cpp
    ../../../../../src/cloudpilot/emulator/NetworkProxy.cpp
    ../../../../../src/cloudpilot/emulator/ExternalStorage.cpp
    ../../../../../src/cloudpilot/emulator/MemoryRegion.cpp
    ../../../../../src/cloudpilot/emulator/StackDump.cpp
    ../../../../../src/cloudpilot/emulator/Debugger.cpp
    ../../../../../src/cloudpilot/web/Cloudpilot.cpp
    ../../../../../src/cloudpilot/web/RomInfo.cpp
)

# src/common (sessions, savestate chunks, zip, card images, logging, encoding)
set(COMMON_C_SOURCES
    ../../../../../src/common/zip/miniz.c
    ../../../../../src/common/zip/zip.c
)
set(COMMON_CXX_SOURCES
    ../../../../../src/common/CardImage.cpp
    ../../../../../src/common/CardVolume.cpp
    ../../../../../src/common/CPCrc.cpp
    ../../../../../src/common/GunzipContext.cpp
    ../../../../../src/common/GzipContext.cpp
    ../../../../../src/common/CreateZipContext.cpp
    ../../../../../src/common/ZipfileWalker.cpp
    ../../../../../src/common/FileUtil.cpp
    ../../../../../src/common/Logging.cpp
    ../../../../../src/common/encoding.cpp
    ../../../../../src/common/md5.cpp
    ../../../../../src/common/rom_info5.cpp
    ../../../../../src/common/session/rle.cpp
    ../../../../../src/common/session/session_file5.cpp
    ../../../../../src/common/savestate/Chunk.cpp
    ../../../../../src/common/savestate/ChunkProbe.cpp
)

# src/uarm (OS5 emulation based on uARM)
set(UARM_C_SOURCES
    ../../../../../src/uarm/cputil.c
    ../../../../../src/uarm/uarm/uae/cpudefs.c
    ../../../../../src/uarm/uarm/uae/cpuemu.c
    ../../../../../src/uarm/uarm/uae/cpustbl.c
    ../../../../../src/uarm/uarm/uae/readcpu.c
    ../../../../../src/uarm/uarm/uae/newcpu.c
)
set(UARM_CXX_SOURCES
    ../../../../../src/uarm/uarm/SoC.cpp
    ../../../../../src/uarm/uarm/soc_PXA.cpp
    ../../../../../src/uarm/uarm/soc_pv.cpp
    ../../../../../src/uarm/uarm/pv_ic.cpp
    ../../../../../src/uarm/uarm/pv_timer.cpp
    ../../../../../src/uarm/uarm/pv_uart.cpp
    ../../../../../src/uarm/uarm/pv_hypercall_interface.cpp
    ../../../../../src/uarm/uarm/pv_display.cpp
    ../../../../../src/uarm/uarm/pv_keys.cpp
    ../../../../../src/uarm/uarm/pv_rtc.cpp
    ../../../../../src/uarm/uarm/pv_audio.cpp
    ../../../../../src/uarm/uarm/pv_touch.cpp
    ../../../../../src/uarm/uarm/pv_sysctl.cpp
    ../../../../../src/uarm/uarm/pv_storage.cpp
    ../../../../../src/uarm/uarm/device_configuration.cpp
    ../../../../../src/uarm/uarm/patch68k.cpp
    ../../../../../src/uarm/uarm/peephole.cpp
    ../../../../../src/uarm/uarm/pace_patch.cpp
    ../../../../../src/uarm/uarm/app_launcher.cpp
    ../../../../../src/uarm/uarm/timeutil.cpp
    ../../../../../src/uarm/uarm/keys.cpp
    ../../../../../src/uarm/uarm/gdbstub.cpp
    ../../../../../src/uarm/uarm/ROM.cpp
    ../../../../../src/uarm/uarm/RAM.cpp
    ../../../../../src/uarm/uarm/memory_buffer.cpp
    ../../../../../src/uarm/uarm/mem.cpp
    ../../../../../src/uarm/uarm/syscall.cpp
    ../../../../../src/uarm/uarm/sdcard.cpp
    ../../../../../src/uarm/uarm/patches.cpp
    ../../../../../src/uarm/MainLoop.cpp
    ../../../../../src/uarm/uarm/patch_dispatch.cpp
    ../../../../../src/uarm/uarm/icache.cpp
    ../../../../../src/uarm/uarm/CPU.cpp
    ../../../../../src/uarm/uarm/pace.cpp
    ../../../../../src/uarm/uarm/MMU.cpp
    ../../../../../src/uarm/uarm/MPU.cpp
    ../../../../../src/uarm/uarm/pxa270_WMMX.cpp
    ../../../../../src/uarm/uarm/pxa270_KPC.cpp
    ../../../../../src/uarm/uarm/pxa270_IMC.cpp
    ../../../../../src/uarm/uarm/pxa270_UDC.cpp
    ../../../../../src/uarm/uarm/pxa_TIMR.cpp
    ../../../../../src/uarm/uarm/pxa_IC.cpp
    ../../../../../src/uarm/uarm/pxa_LCD.cpp
    ../../../../../src/uarm/uarm/pxa_DMA.cpp
    ../../../../../src/uarm/uarm/pxa_UART.cpp
    ../../../../../src/uarm/uarm/pxa_SSP.cpp
    ../../../../../src/uarm/uarm/pxa_GPIO.cpp
    ../../../../../src/uarm/uarm/pxa_AC97.cpp
    ../../../../../src/uarm/uarm/pxa_I2S.cpp
    ../../../../../src/uarm/uarm/pxa_I2C.cpp
    ../../../../../src/uarm/uarm/pxa_MemCtrl.cpp
    ../../../../../src/uarm/uarm/pxa_PwrClk.cpp
    ../../../../../src/uarm/uarm/pxa_PWM.cpp
    ../../../../../src/uarm/uarm/pxa_MMC.cpp
    ../../../../../src/uarm/uarm/pxa_RTC.cpp
    ../../../../../src/uarm/uarm/pxa255_DSP.cpp
    ../../../../../src/uarm/uarm/pxa255_UDC.cpp
    ../../../../../src/uarm/uarm/ac97dev_WM9712L.cpp
    ../../../../../src/uarm/uarm/nand.cpp
    ../../../../../src/uarm/uarm/mmiodev_DirectNAND.cpp
    ../../../../../src/uarm/uarm/uartdev_bcm2035.cpp
    ../../../../../src/uarm/uarm/vSD.cpp
    ../../../../../src/uarm/uarm/devicePalmTungstenE2.cpp
    ../../../../../src/uarm/uarm/cp15mmu.cpp
    ../../../../../src/uarm/uarm/cp15mpu.cpp
    ../../../../../src/uarm/uarm/memcpy.cpp
    ../../../../../src/uarm/uarm/syscall_dispatch.cpp
    ../../../../../src/uarm/uarm/db_installer.cpp
    ../../../../../src/uarm/uarm/audio_queue.cpp
    ../../../../../src/uarm/uarm/db_list.cpp
    ../../../../../src/uarm/uarm/db_backup.cpp
    ../../../../../src/uarm/uarm/system_state.cpp
    ../../../../../src/uarm/web/uarm.cpp
)

# src/vfs (FAT filesystem access for SD/memory-stick card images)
set(VFS_C_SOURCES
    ../../../../../src/vfs/fatfs/ff.c
    ../../../../../src/vfs/fatfs/ffsystem.c
    ../../../../../src/vfs/fatfs/ffunicode.c
    ../../../../../src/vfs/fatfs/fattime.c
)
set(VFS_CXX_SOURCES
    ../../../../../src/vfs/fatfs/diskio.cpp
    ../../../../../src/vfs/VfsUtil.cpp
    ../../../../../src/vfs/ReaddirContext.cpp
    ../../../../../src/vfs/FileEntry.cpp
    ../../../../../src/vfs/ExportZipContext.cpp
    ../../../../../src/vfs/DeleteRecursiveContext.cpp
    ../../../../../src/vfs/UnzipContext.cpp
    ../../../../../src/vfs/FatfsDelegate.cpp
    ../../../../../src/vfs/ZipfileIterator.cpp
    ../../../../../src/vfs/GenericCopyContext.cpp
    ../../../../../src/vfs/RecursiveFsIterator.cpp
    ../../../../../src/vfs/PasteContext.cpp
    ../../../../../src/vfs/web/Vfs.cpp
)

# src/fstools (dosfstools: mkfs/fsck used when creating card images)
set(FSTOOLS_C_SOURCES
    ../../../../../src/fstools/dosfstools/charconv.c
    ../../../../../src/fstools/dosfstools/common.c
    ../../../../../src/fstools/dosfstools/io.c
    ../../../../../src/fstools/dosfstools/device_info.c
    ../../../../../src/fstools/dosfstools/boot.c
    ../../../../../src/fstools/dosfstools/check.c
    ../../../../../src/fstools/dosfstools/fat.c
    ../../../../../src/fstools/dosfstools/file.c
    ../../../../../src/fstools/dosfstools/fsck.fat.c
    ../../../../../src/fstools/dosfstools/lfn.c
    ../../../../../src/fstools/dosfstools/mkfs.fat.c
    ../../../../../src/fstools/dosfstools/mkfs.c
    ../../../../../src/fstools/dosfstools/fsck.c
)
set(FSTOOLS_CXX_SOURCES
    ../../../../../src/fstools/card_io.cpp
    ../../../../../src/fstools/fstools_util.cpp
    ../../../../../src/fstools/web/MkfsContext.cpp
    ../../../../../src/fstools/web/FsckContext.cpp
)

# Skins (src/skins) + the platform-independent SkinLoader from the web
# layer: Cloudpilot.cpp resolves skins::GetSkin through them.
set(SKINS_CXX_SOURCES
    ../../../../../src/skins/Skins.cpp
    ../../../../../src/cloudpilot/web/SkinLoader.cpp
)

# The two engines evolved as separate WebAssembly modules and carry
# colliding global symbols (the UAE m68k core exists in both, as does a
# class named DbBackup), so they are built as two separate shared
# libraries. -fvisibility=hidden keeps every internal symbol local to its
# library (only the JNI entry points, marked JNIEXPORT, are exported),
# which also prevents any symbol interposition between the two libraries.
# The "common" sources are compiled into both libraries; this mirrors the
# former web build where common was linked into each WASM module.

add_library(cpemu SHARED
    ${CP_C_SOURCES}
    ${CP_CXX_SOURCES}
    ${COMMON_C_SOURCES}
    ${COMMON_CXX_SOURCES}
    ${VFS_C_SOURCES}
    ${VFS_CXX_SOURCES}
    ${FSTOOLS_C_SOURCES}
    ${FSTOOLS_CXX_SOURCES}
    ${SKINS_CXX_SOURCES}
    assert_android.cpp
    cp_jni.cpp
    vfs_jni.cpp
)

add_library(uarm SHARED
    ${UARM_C_SOURCES}
    ${UARM_CXX_SOURCES}
    ${COMMON_C_SOURCES}
    ${COMMON_CXX_SOURCES}
    assert_android.cpp
    ua_jni.cpp
)

set(CP_ROOT ../../../../../src/cloudpilot)
set(COMMON_ROOT ../../../../../src/common)
set(UARM_ROOT ../../../../../src/uarm)
set(VFS_ROOT ../../../../../src/vfs)
set(FSTOOLS_ROOT ../../../../../src/fstools)
set(SKINS_ROOT ../../../../../src/skins)

foreach(target cpemu uarm)
    target_include_directories(${target} PRIVATE
        ${COMMON_ROOT}
        ${COMMON_ROOT}/zip
        ${UARM_ROOT}/uarm
        ${UARM_ROOT}
        ${VFS_ROOT}
        ${FSTOOLS_ROOT}
        ${SKINS_ROOT}
        ${CP_ROOT}/emulator/hardware
        ${CP_ROOT}/emulator/hardware/clie
        ${CP_ROOT}/emulator/hardware/handera
        ${CP_ROOT}/emulator/hardware/acer
        ${CP_ROOT}/emulator/uae
        ${CP_ROOT}/emulator/patch
        ${CP_ROOT}/emulator/patch/clie
        ${CP_ROOT}/emulator/palm/Device
        ${CP_ROOT}/emulator/palm/Platform
        ${CP_ROOT}/emulator/palm/Platform/Core/Hardware/IncsPrv
        ${CP_ROOT}/emulator/palm/Platform/Core/System/IncsPrv
        ${CP_ROOT}/emulator/palm/Platform/Incs
        ${CP_ROOT}/emulator/palm/Platform/Incs/Core
        ${CP_ROOT}/emulator/palm/Platform/Incs/Core/Hardware
        ${CP_ROOT}/emulator/palm/Platform/Incs/Core/System
        ${CP_ROOT}/emulator/palm/Platform/Incs/Core/UI
        ${CP_ROOT}/emulator/palm/Platform/Incs/Libraries
        ${CP_ROOT}/emulator/suspend
        ${CP_ROOT}/emulator
        ${CP_ROOT}/nanopb
        ${CP_ROOT}/proto
        ${CP_ROOT}/web
    )

    # Definitions mirroring the original Makefiles. EMULATION_UNIX selects
    # the Unix flavour of the POSE portability layer, which is also what
    # runs on Android (POSIX-like libc, little endian).
    target_compile_definitions(${target} PRIVATE
        EMULATION_LEVEL=EMULATION_UNIX
        _FILE_OFFSET_BITS=64
    )

    target_compile_options(${target} PRIVATE
        -fvisibility=hidden
        -Wno-unknown-pragmas
        -Wno-multichar
        -Wno-pragma-pack
        -Wno-unused-parameter
        -Wno-constant-conversion
        -Wno-constant-logical-operand
        -Wno-sign-compare
        -Wno-missing-field-initializers
        -Wno-deprecated-declarations
    )
endforeach()

set_source_files_properties(${CP_C_SOURCES} ${CP_CXX_SOURCES} PROPERTIES
    COMPILE_DEFINITIONS "_POSIX_SOURCE")

find_library(log-lib log)
target_link_libraries(cpemu ${log-lib})
target_link_libraries(uarm ${log-lib})

