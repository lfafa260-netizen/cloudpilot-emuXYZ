// JNI bridge for the OS5 (uARM) emulator.
//
// Exposes the same operations the former web frontend used through the
// emscripten binding of the Uarm class (src/uarm/web/uarm.{h,cpp}), minus
// the worker plumbing: the emulation loop that used to run in a Web Worker
// now runs on a dedicated native thread on Android (see
// EmulatorController.kt), calling Cycle() and draining PCM samples and
// frames exactly like web/common/engine/uarm/worker/Emulator.ts did.

#include <jni.h>

#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include "db_backup.h"
#include "device_configuration.h"
#include "jni_common.h"

#ifndef JNI_EXPORT_VIS
#define JNI_EXPORT_VIS __attribute__((visibility("default")))
#endif
#include "rom_info5.h"
#include "web/uarm.h"

namespace {

struct UaWrapper {
    Uarm* ua{nullptr};

    // Buffers whose ownership is retained by the SoC for the lifetime of a
    // launch (ROM, NAND, SD card image). Uarm::Launch() itself frees the
    // RAM snapshot and savestate copies after copying them into the SoC, so
    // those are not kept here.
    uint8_t* rom{nullptr};
    uint8_t* nand{nullptr};
    uint8_t* sd{nullptr};
    std::string sdId;

    int displayMode{6};  // mode_320x480
    std::string lastBackupFailed;

    void freeOwned() {
        free(rom);
        rom = nullptr;
        free(nand);
        nand = nullptr;
        free(sd);
        sd = nullptr;
        sdId.clear();
    }
};

UaWrapper* fromHandle(jlong handle) { return reinterpret_cast<UaWrapper*>(handle); }

}  // namespace

extern "C" {

JNI_EXPORT_VIS jlong JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaCreate(JNIEnv* env, jobject thiz) {
    auto* wrapper = new UaWrapper();
    wrapper->ua = new Uarm();
    return reinterpret_cast<jlong>(wrapper);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaDestroy(JNIEnv* env, jobject thiz,
                                                                                  jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return;

    // Note: the upstream Uarm class has no destructor that tears down the
    // SoC; abandoning the object (as the web worker did when terminating)
    // leaks the SoC state of that session. This is acceptable here because
    // a wrapper instance is normally used for a single session launch.
    delete wrapper->ua;
    wrapper->freeOwned();
    delete wrapper;
}

// Returns [valid, deviceType, recommendedRamSize, cardName, manufacturer,
// romName] as strings; numeric fields are decimal encoded.
JNI_EXPORT_VIS jobjectArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaRomInfo5(JNIEnv* env, jobject thiz,
                                                                                           jbyteArray data) {
    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(6, stringClass, nullptr);

    std::string valid = "0";
    std::string deviceType = "0";
    std::string ramSize = "0";
    std::string cardName;
    std::string manufacturer;
    std::string romName;

    if (buffer) {
        RomInfo5 info(buffer, size);
        if (info.IsValid()) {
            valid = "1";
            deviceType = std::to_string(static_cast<uint32_t>(info.GetDeviceType()));
            ramSize = std::to_string(info.GetRecommendedRamSize());
            cardName = info.GetCardName();
            manufacturer = info.GetManufacturer();
            romName = info.GetRomName();
        }
        free(buffer);
    }

    env->SetObjectArrayElement(result, 0, stdToJstring(env, valid));
    env->SetObjectArrayElement(result, 1, stdToJstring(env, deviceType));
    env->SetObjectArrayElement(result, 2, stdToJstring(env, ramSize));
    env->SetObjectArrayElement(result, 3, stdToJstring(env, cardName));
    env->SetObjectArrayElement(result, 4, stdToJstring(env, manufacturer));
    env->SetObjectArrayElement(result, 5, stdToJstring(env, romName));

    return result;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaLaunch(
    JNIEnv* env, jobject thiz, jlong handle, jbyteArray rom, jint ramSize, jint displayMode, jbyteArray nand,
    jbyteArray memory, jbyteArray savestate, jbyteArray sd, jstring sdId) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    wrapper->freeOwned();
    wrapper->displayMode = displayMode;

    size_t romSize = 0;
    wrapper->rom = copyByteArray(env, rom, &romSize);
    if (!wrapper->rom) return JNI_FALSE;

    if (ramSize > 0) wrapper->ua->SetRamSize(static_cast<unsigned int>(ramSize));
    wrapper->ua->SetDisplayMode(static_cast<unsigned int>(displayMode));

    if (nand != nullptr) {
        size_t nandSize = 0;
        wrapper->nand = copyByteArray(env, nand, &nandSize);
        if (wrapper->nand) wrapper->ua->SetNand(static_cast<unsigned int>(nandSize), wrapper->nand);
    }

    if (memory != nullptr) {
        size_t memorySize = 0;
        uint8_t* memoryCopy = copyByteArray(env, memory, &memorySize);
        if (memoryCopy) wrapper->ua->SetMemory(static_cast<unsigned int>(memorySize), memoryCopy);
    }

    if (savestate != nullptr) {
        size_t savestateSize = 0;
        uint8_t* savestateCopy = copyByteArray(env, savestate, &savestateSize);
        if (savestateCopy) wrapper->ua->SetSavestate(static_cast<unsigned int>(savestateSize), savestateCopy);
    }

    if (sd != nullptr) {
        size_t sdSize = 0;
        wrapper->sd = copyByteArray(env, sd, &sdSize);
        wrapper->sdId = jstringToStd(env, sdId);
        if (wrapper->sd) wrapper->ua->SetSd(static_cast<unsigned int>(sdSize), wrapper->sd, wrapper->sdId.c_str());
    }

    bool launched = wrapper->ua->Launch(static_cast<unsigned int>(romSize), wrapper->rom);

    return launched ? JNI_TRUE : JNI_FALSE;
}

// Runs one emulation slice up to "now" (microseconds, host timestamp) and
// returns the emulated time consumed in seconds, like Uarm::Cycle().
JNI_EXPORT_VIS jdouble JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaCycleNow(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return 0.0;

    uint64_t now = wrapper->ua->GetTimestampUsec();
    return wrapper->ua->Cycle(now);
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaFrameWidth(JNIEnv* env, jobject thiz,
                                                                                     jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return 0;

    return deviceConfigurationDisplayConfigForMode(static_cast<DisplayMode>(wrapper->displayMode)).width;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaFrameHeight(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return 0;

    return deviceConfigurationDisplayConfigForMode(static_cast<DisplayMode>(wrapper->displayMode)).height;
}

// framebuffer holds one uint32 per pixel (ARGB_8888 on little endian, which
// is exactly Android's Bitmap pixel format). Returns null when there is no
// pending frame.
JNI_EXPORT_VIS jintArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetFrameArgb(JNIEnv* env, jobject thiz,
                                                                                            jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    void* frame = wrapper->ua->GetFrame();
    if (!frame) return nullptr;

    uint32_t frameSize = wrapper->ua->GetFrameSize();
    jintArray result = toIntArray(env, static_cast<const int32_t*>(frame), frameSize / sizeof(uint32_t));

    wrapper->ua->ResetFrame();
    return result;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaIsLcdEnabled(JNIEnv* env, jobject thiz,
                                                                                           jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->ua->IsLcdEnabled()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaIsUiInitialized(JNIEnv* env, jobject thiz,
                                                                                              jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->ua->IsUiInitialized()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetOsVersion(JNIEnv* env, jobject thiz,
                                                                                       jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? static_cast<jint>(wrapper->ua->GetOsVersion()) : 0;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetDeviceType(JNIEnv* env, jobject thiz,
                                                                                        jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? static_cast<jint>(wrapper->ua->GetDeviceType()) : 0;
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaPenDown(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jint x, jint y) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->PenDown(x, y);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaPenUp(JNIEnv* env, jobject thiz,
                                                                                jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->PenUp();
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaKeyDown(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jint key) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->KeyDown(static_cast<uint32_t>(key));
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaKeyUp(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jint key) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->KeyUp(static_cast<uint32_t>(key));
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaJamKey(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jint key, jint durationMsec) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->JamKey(static_cast<uint32_t>(key), static_cast<uint32_t>(durationMsec));
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaReset(JNIEnv* env, jobject thiz,
                                                                                jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->Reset();
}

// --- Persistence ----------------------------------------------------------

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSave(JNIEnv* env, jobject thiz,
                                                                                jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->Save();
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetSavestate(JNIEnv* env, jobject thiz,
                                                                                            jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->ua->GetSavestateData()),
                       wrapper->ua->GetSavestateSize());
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetMemory(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->ua->GetMemoryData()),
                       wrapper->ua->GetMemoryDataSize());
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetMemorySize(JNIEnv* env, jobject thiz,
                                                                                        jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? static_cast<jint>(wrapper->ua->GetMemoryDataSize()) : 0;
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetRom(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->ua->GetRomData()),
                       wrapper->ua->GetRomDataSize());
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetNand(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    uint32_t size = wrapper->ua->GetNandDataSize();
    if (size == 0) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->ua->GetNandData()), size);
}

// --- SD card --------------------------------------------------------------

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSdInserted(JNIEnv* env, jobject thiz,
                                                                                        jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->ua->IsSdInserted()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSdInsert(JNIEnv* env, jobject thiz,
                                                                                       jlong handle, jbyteArray data,
                                                                                       jstring id) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    // Replace a previously inserted image owned by this wrapper, if any.
    free(wrapper->sd);
    wrapper->sd = nullptr;

    size_t size = 0;
    wrapper->sd = copyByteArray(env, data, &size);
    if (!wrapper->sd) return JNI_FALSE;

    wrapper->sdId = jstringToStd(env, id);
    bool inserted = wrapper->ua->SdCardInsert(wrapper->sd, static_cast<int>(size), wrapper->sdId.c_str());

    if (!inserted) {
        free(wrapper->sd);
        wrapper->sd = nullptr;
        wrapper->sdId.clear();
    }

    return inserted ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSdEject(JNIEnv* env, jobject thiz,
                                                                                  jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->SdCardEject();
}

JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSdId(JNIEnv* env, jobject thiz,
                                                                                  jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper || !wrapper->ua->SdCardInitialized()) return stdToJstring(env, "");

    const char* id = wrapper->ua->GetSdCardId();
    return stdToJstring(env, id ? id : "");
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaGetSdData(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    uint32_t size = wrapper->ua->GetSdCardDataSize();
    if (size == 0) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->ua->GetSdCardData()), size);
}

// --- Install / backup -----------------------------------------------------

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaInstallDb(JNIEnv* env, jobject thiz,
                                                                                   jlong handle, jbyteArray data) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return -8;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return -8;

    uint32_t result = wrapper->ua->InstallDatabase(static_cast<uint32_t>(size), buffer);
    free(buffer);
    return static_cast<jint>(result);
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaBackup(JNIEnv* env, jobject thiz,
                                                                                      jlong handle,
                                                                                      jboolean includeRom) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    wrapper->lastBackupFailed.clear();

    DbBackup* backup = wrapper->ua->NewDbBackup(includeRom == JNI_TRUE ? DbBackup::BACKUP_TYPE_RAM_ROM
                                                                        : DbBackup::BACKUP_TYPE_RAM);
    if (!backup) return nullptr;

    jbyteArray result = nullptr;

    if (backup->Init()) {
        int guard = 0;
        while (backup->GetState() == DbBackup::STATE_IN_PROGRESS && guard++ < 100000) {
            if (!backup->Continue()) {
                std::string failed = backup->HasLastProcessedDb() ? backup->GetLastProcessedDb() : "";
                if (!failed.empty()) {
                    if (!wrapper->lastBackupFailed.empty()) wrapper->lastBackupFailed += ",";
                    wrapper->lastBackupFailed += failed;
                }
            }
        }

        const void* archive = backup->GetArchiveData();
        size_t archiveSize = backup->GetArchiveSize();
        if (archive && archiveSize > 0)
            result = toByteArray(env, static_cast<const uint8_t*>(archive), archiveSize);
    }

    delete backup;
    return result;
}

JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaLastBackupFailed(JNIEnv* env, jobject thiz,
                                                                                             jlong handle) {
    auto* wrapper = fromHandle(handle);
    return stdToJstring(env, wrapper ? wrapper->lastBackupFailed : "");
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaLaunchAppByName(JNIEnv* env, jobject thiz,
                                                                                             jlong handle, jstring name) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    return wrapper->ua->LaunchAppByName(jstringToStd(env, name).c_str()) ? JNI_TRUE : JNI_FALSE;
}

// --- Audio (PCM) / performance -------------------------------------------

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSetPcmOutputEnabled(JNIEnv* env, jobject thiz,
                                                                                             jlong handle,
                                                                                             jboolean enabled) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->SetPcmOutputEnabled(enabled == JNI_TRUE);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSetPcmSuspended(JNIEnv* env, jobject thiz,
                                                                                         jlong handle,
                                                                                         jboolean suspended) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->SetPcmSuspended(suspended == JNI_TRUE);
}

// Pops all queued samples. Each sample packs signed 16-bit left (low word)
// and right (high word) channels, at 44100 Hz — the same format the web
// audio worklet consumed.
JNI_EXPORT_VIS jintArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaPopSamples(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    uint32_t pending = wrapper->ua->PendingSamples();
    if (pending == 0) return nullptr;

    uint32_t* samples = wrapper->ua->PopQueuedSamples();
    if (!samples) return nullptr;

    return toIntArray(env, reinterpret_cast<const int32_t*>(samples), pending);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSetMaxLoad(JNIEnv* env, jobject thiz,
                                                                                    jlong handle, jint percent) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->SetMaxLoad(static_cast<unsigned int>(percent));
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaSetCyclesPerSecondLimit(JNIEnv* env,
                                                                                                 jobject thiz,
                                                                                                 jlong handle,
                                                                                                 jlong limit) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->ua->SetCyclesPerSecondLimit(static_cast<uint64_t>(limit));
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaCurrentIps(JNIEnv* env, jobject thiz,
                                                                                    jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? static_cast<jint>(wrapper->ua->CurrentIps()) : 0;
}

JNI_EXPORT_VIS jlong JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeUaCurrentIpsMax(JNIEnv* env, jobject thiz,
                                                                                        jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? static_cast<jlong>(wrapper->ua->CurrentIpsMax()) : 0;
}

}  // extern "C"
