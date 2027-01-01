// JNI bridge for the Dragonball (PalmOS 1-4) emulator.
//
// This exposes the exact same operations that the former web frontend used
// through the emscripten WebIDL binding of the Cloudpilot class
// (src/cloudpilot/web/Cloudpilot.{h,cpp}), plus the frame conversion the
// TypeScript engine performed in blitFrame(). All native calls are made
// under the Kotlin-side engine lock; the emulation thread and the UI thread
// therefore never enter the core concurrently.

#include <jni.h>

#include <atomic>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <deque>
#include <mutex>
#include <string>
#include <utility>
#include <vector>

#include "Cloudpilot.h"
#include "DbBackup.h"
#include "EmHAL.h"
#include "Frame.h"
#include "NetworkProxy.h"
#include "RomInfo.h"
#include "SuspendContext.h"
#include "SuspendContextClipboardCopy.h"
#include "SuspendContextClipboardPaste.h"
#include "SuspendContextNetworkConnect.h"
#include "SuspendContextNetworkRpc.h"
#include "SuspendContextSerialSync.h"
#include "jni_common.h"

#ifndef JNI_EXPORT_VIS
#define JNI_EXPORT_VIS __attribute__((visibility("default")))
#endif

namespace {

struct CpWrapper {
    Cloudpilot* cp{nullptr};
    std::string lastBackupFailed;
    int frameWidth{0};
    int frameHeight{0};
};

// PWM updates arrive from inside RunEmulation (i.e. on the emulation
// thread). They are queued here and polled by the Kotlin emulation loop,
// mirroring the Fifo(10) in the former TypeScript engine. This avoids any
// JNI upcalls from arbitrary native threads.
std::mutex pwmMutex;
std::deque<std::pair<double, double>> pwmQueue;
std::atomic<bool> proxyDisconnected{false};

void onPwmUpdate(double frequency, double dutyCycle) {
    std::lock_guard<std::mutex> lock(pwmMutex);

    if (!pwmQueue.empty() && pwmQueue.back().first < 0) {
        pwmQueue.back() = {frequency, dutyCycle};
    } else {
        pwmQueue.push_back({frequency, dutyCycle});
    }

    while (pwmQueue.size() > 10) pwmQueue.pop_front();
}

void onProxyDisconnect() { proxyDisconnected.store(true); }

// The grayscale palette used by the web frontend for 1/2/4 bpp framebuffers:
// foreground black (0,0,0), background (135,135,105), linear interpolation.
// Returned as Android ARGB_8888 pixel value.
int32_t grayscalePalette(int index) {
    int r = (15 - index) * 135 / 15;
    int g = (15 - index) * 135 / 15;
    int b = (15 - index) * 105 / 15;

    return static_cast<int32_t>(0xff000000u) | (r << 16) | (g << 8) | b;
}

CpWrapper* fromHandle(jlong handle) { return reinterpret_cast<CpWrapper*>(handle); }

}  // namespace

extern "C" {

JNI_EXPORT_VIS jlong JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpCreate(JNIEnv* env, jobject thiz) {
    auto* wrapper = new CpWrapper();
    wrapper->cp = new Cloudpilot();
    wrapper->cp->EnableLogging(false);

    // Register handlers directly instead of going through the uint32
    // function-pointer based registration of the web binding, which cannot
    // represent 64-bit pointers.
    EmHAL::onPwmChange.AddHandler(&onPwmUpdate);
    gNetworkProxy.onDisconnect.AddHandler(&onProxyDisconnect);

    {
        std::lock_guard<std::mutex> lock(pwmMutex);
        pwmQueue.clear();
    }
    proxyDisconnected.store(false);

    return reinterpret_cast<jlong>(wrapper);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpDestroy(JNIEnv* env, jobject thiz,
                                                                                    jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return;

    delete wrapper->cp;
    delete wrapper;
}

// --- ROM inspection -------------------------------------------------------

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpRomInfoValid(JNIEnv* env,
                                                                                           jobject thiz,
                                                                                           jbyteArray data) {
    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return JNI_FALSE;

    RomInfo info(buffer, size);
    bool valid = info.IsValid();

    free(buffer);
    return valid ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jobjectArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpRomInfo(JNIEnv* env, jobject thiz,
                                                                                          jbyteArray data) {
    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(4, stringClass, nullptr);
    if (!buffer) return result;

    RomInfo info(buffer, size);

    std::string cardName = info.IsValid() ? info.CardName() : "";
    std::string versionString = info.IsValid() ? info.RomVersionString() : "";
    std::string cardVersion = std::to_string(info.CardVersion());
    std::string romVersion = std::to_string(info.RomVersion());

    env->SetObjectArrayElement(result, 0, stdToJstring(env, cardName));
    env->SetObjectArrayElement(result, 1, stdToJstring(env, versionString));
    env->SetObjectArrayElement(result, 2, stdToJstring(env, cardVersion));
    env->SetObjectArrayElement(result, 3, stdToJstring(env, romVersion));

    free(buffer);
    return result;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpRomSupports(JNIEnv* env, jobject thiz,
                                                                                           jbyteArray data,
                                                                                           jstring deviceId) {
    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return JNI_FALSE;

    RomInfo info(buffer, size);
    bool supported = info.IsValid() && info.Supports(jstringToStd(env, deviceId));

    free(buffer);
    return supported ? JNI_TRUE : JNI_FALSE;
}

// --- Session lifecycle ----------------------------------------------------

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpInitializeSession(JNIEnv* env,
                                                                                                jobject thiz,
                                                                                                jlong handle,
                                                                                                jbyteArray rom,
                                                                                                jstring deviceId) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, rom, &size);
    if (!buffer) return JNI_FALSE;

    // InitializeSession takes ownership of the buffer on success (and frees
    // it on failure), exactly as with the web binding where the caller
    // malloc'ed the copy.
    bool result = wrapper->cp->InitializeSession(buffer, static_cast<int>(size), jstringToStd(env, deviceId).c_str());

    return result ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpRunEmulation(JNIEnv* env, jobject thiz,
                                                                                       jlong handle, jint cycles) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? wrapper->cp->RunEmulation(cycles) : 0;
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSetClockFactor(JNIEnv* env, jobject thiz,
                                                                                         jlong handle,
                                                                                         jdouble factor) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->SetClockFactor(factor);
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpCyclesPerSecond(JNIEnv* env, jobject thiz,
                                                                                          jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? wrapper->cp->GetCyclesPerSecond() : 0;
}

// --- Framebuffer ----------------------------------------------------------

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpIsScreenDirty(JNIEnv* env, jobject thiz,
                                                                                            jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->cp->IsScreenDirty()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpMarkScreenClean(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->MarkScreenClean();
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpFrameWidth(JNIEnv* env, jobject thiz,
                                                                                     jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? wrapper->frameWidth : 0;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpFrameHeight(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? wrapper->frameHeight : 0;
}

// Converts the native framebuffer (1/2/4/24 bpp, optionally scaled) to
// ARGB_8888 pixels, using the same conversion the web engine performed in
// EngineCloudpilot.blitFrame(). Returns null when the frame has no changes.
JNI_EXPORT_VIS jintArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpCopyFrameArgb(JNIEnv* env, jobject thiz,
                                                                                            jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    Frame& frame = wrapper->cp->CopyFrame();
    if (!frame.GetHasChanges()) return nullptr;

    uint32_t lineWidth = frame.GetLineWidth();
    uint32_t lines = frame.GetLines();
    uint32_t margin = frame.GetMargin();
    uint32_t bytesPerLine = frame.GetBytesPerLine();
    uint32_t scaleX = frame.GetScaleX() ? frame.GetScaleX() : 1;
    uint32_t scaleY = frame.GetScaleY() ? frame.GetScaleY() : 1;
    uint8_t bpp = frame.GetBpp();
    const uint8_t* buffer = frame.GetBuffer();

    int outWidth = static_cast<int>(lineWidth * scaleX);
    int outHeight = static_cast<int>(lines * scaleY);
    wrapper->frameWidth = outWidth;
    wrapper->frameHeight = outHeight;

    std::vector<int32_t> pixels(static_cast<size_t>(outWidth) * outHeight);
    int32_t palette2bit[4] = {0, 0, 0, 0};
    if (bpp == 2) {
        uint32_t mapping = static_cast<uint32_t>(wrapper->cp->GetPalette2bitMapping());
        for (int i = 0; i < 4; i++) palette2bit[i] = grayscalePalette((mapping >> (4 * i)) & 0x0f);
    }

    for (uint32_t y = 0; y < lines; y++) {
        const uint8_t* srcLine = buffer + y * bytesPerLine;

        for (uint32_t x = 0; x < lineWidth; x++) {
            uint32_t i = x + margin;
            int32_t argb = 0;

            switch (bpp) {
                case 1:
                    argb = (srcLine[i >> 3] & (0x80 >> (i & 0x07))) ? grayscalePalette(15) : grayscalePalette(0);
                    break;

                case 2:
                    argb = palette2bit[(srcLine[i >> 2] >> (6 - 2 * (i & 0x03))) & 0x03];
                    break;

                case 4:
                    argb = grayscalePalette((srcLine[i >> 1] >> (4 - 4 * (i & 0x01))) & 0x0f);
                    break;

                default: {  // 24 bpp, framebuffer holds one uint32 per pixel
                    uint32_t offset = (y * (bytesPerLine >> 2) + i) * sizeof(uint32_t);
                    uint32_t value = 0;
                    memcpy(&value, buffer + offset, sizeof(value));
                    argb = static_cast<int32_t>(value);
                    break;
                }
            }

            for (uint32_t dy = 0; dy < scaleY; dy++) {
                int32_t* dest = &pixels[static_cast<size_t>((y * scaleY + dy)) * outWidth + x * scaleX];
                for (uint32_t dx = 0; dx < scaleX; dx++) dest[dx] = argb;
            }
        }
    }

    wrapper->cp->MarkScreenClean();
    return toIntArray(env, pixels.data(), pixels.size());
}

// --- Input ----------------------------------------------------------------

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpPenMove(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jint x, jint y) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->QueuePenMove(x, y);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpPenUp(JNIEnv* env, jobject thiz,
                                                                                jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->QueuePenUp();
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpButtonDown(JNIEnv* env, jobject thiz,
                                                                                    jlong handle, jint button) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->QueueButtonDown(button);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpButtonUp(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jint button) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->QueueButtonUp(button);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpKeyboardEvent(JNIEnv* env, jobject thiz,
                                                                                       jlong handle, jint code) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->QueueKeyboardEvent(static_cast<uint16>(code));
}

// --- State queries / reset ------------------------------------------------

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpIsPowerOff(JNIEnv* env, jobject thiz,
                                                                                        jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->cp->IsPowerOff()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpIsUiInitialized(JNIEnv* env, jobject thiz,
                                                                                             jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->cp->IsUIInitialized()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpIsSetupComplete(JNIEnv* env, jobject thiz,
                                                                                             jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->cp->IsSetupComplete()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetOsVersion(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? wrapper->cp->GetOSVersion() : 0;
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpReset(JNIEnv* env, jobject thiz, jlong handle,
                                                                                jint type) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return;

    switch (type) {
        case 1:
            wrapper->cp->ResetNoExtensions();
            break;
        case 2:
            wrapper->cp->ResetHard();
            break;
        default:
            wrapper->cp->Reset();
            break;
    }
}

// --- Install / launch -----------------------------------------------------

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpInstallDb(JNIEnv* env, jobject thiz,
                                                                                   jlong handle, jbyteArray data) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return -1;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return -1;

    int result = wrapper->cp->InstallDb(buffer, size);
    free(buffer);
    return result;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpLaunchAppByName(JNIEnv* env, jobject thiz,
                                                                                             jlong handle,
                                                                                             jstring name) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    return wrapper->cp->LaunchAppByName(jstringToStd(env, name).c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpLaunchAppByDbHeader(JNIEnv* env,
                                                                                                 jobject thiz,
                                                                                                 jlong handle,
                                                                                                 jbyteArray header) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, header, &size);
    if (!buffer) return JNI_FALSE;

    bool result = wrapper->cp->LaunchAppByDbHeader(buffer, static_cast<int>(size));
    free(buffer);
    return result ? JNI_TRUE : JNI_FALSE;
}

// --- Memory / ROM / savestate --------------------------------------------

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetMemory(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->cp->GetMemoryPtr()),
                       static_cast<size_t>(wrapper->cp->GetMemorySize()));
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpLoadMemory(JNIEnv* env, jobject thiz,
                                                                                        jlong handle,
                                                                                        jbyteArray data) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return JNI_FALSE;

    // ImportMemoryImage copies the image (LoadMemoryV1/V2/V4 all memcpy).
    bool result = wrapper->cp->ImportMemoryImage(buffer, size);
    free(buffer);
    return result ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetRom(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->cp->GetRomPtr()),
                       static_cast<size_t>(wrapper->cp->GetRomSize()));
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSaveState(JNIEnv* env, jobject thiz,
                                                                                       jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->cp->SaveState()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetSavestate(JNIEnv* env, jobject thiz,
                                                                                            jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(wrapper->cp->GetSavestatePtr()),
                       static_cast<size_t>(wrapper->cp->GetSavestateSize()));
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpLoadState(JNIEnv* env, jobject thiz,
                                                                                       jlong handle, jbyteArray data) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return JNI_FALSE;

    bool result = wrapper->cp->LoadState(buffer, static_cast<int>(size));
    free(buffer);
    return result ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetHotsyncName(JNIEnv* env, jobject thiz,
                                                                                          jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return stdToJstring(env, "");

    return stdToJstring(env, wrapper->cp->GetHotsyncName());
}

// --- Features / suspend handling -----------------------------------------

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSetClipboardIntegration(JNIEnv* env,
                                                                                                 jobject thiz,
                                                                                                 jlong handle,
                                                                                                 jboolean enabled) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->SetClipboardIntegration(enabled == JNI_TRUE);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSetNetworkRedirection(JNIEnv* env,
                                                                                               jobject thiz,
                                                                                               jlong handle,
                                                                                               jboolean enabled) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->SetNetworkRedirection(enabled == JNI_TRUE);
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpIsSuspended(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->cp->IsSuspended()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendKind(JNIEnv* env, jobject thiz,
                                                                                     jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper || !wrapper->cp->IsSuspended()) return -1;

    return static_cast<jint>(wrapper->cp->GetSuspendContext().GetKind());
}

JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendClipboardContent(JNIEnv* env,
                                                                                                    jobject thiz,
                                                                                                    jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper || !wrapper->cp->IsSuspended()) return stdToJstring(env, "");

    const char* content = wrapper->cp->GetSuspendContext().AsContextClipboardCopy().GetClipboardContent();
    return stdToJstring(env, content ? content : "");
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendResumeClipboardCopy(JNIEnv* env,
                                                                                                    jobject thiz,
                                                                                                    jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper && wrapper->cp->IsSuspended())
        wrapper->cp->GetSuspendContext().AsContextClipboardCopy().Resume();
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendResumeClipboardPaste(JNIEnv* env,
                                                                                                     jobject thiz,
                                                                                                     jlong handle,
                                                                                                     jstring content) {
    auto* wrapper = fromHandle(handle);
    if (wrapper && wrapper->cp->IsSuspended())
        wrapper->cp->GetSuspendContext().AsContextClipboardPaste().Resume(jstringToStd(env, content));
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendCancel(JNIEnv* env, jobject thiz,
                                                                                       jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper && wrapper->cp->IsSuspended()) wrapper->cp->GetSuspendContext().Cancel();
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendNetworkRequest(JNIEnv* env,
                                                                                                     jobject thiz,
                                                                                                     jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper || !wrapper->cp->IsSuspended()) return nullptr;

    auto& ctx = wrapper->cp->GetSuspendContext().AsContextNetworkRpc();
    return toByteArray(env, ctx.GetRequestData(), ctx.GetRequestSize());
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendNetworkResponse(JNIEnv* env,
                                                                                                jobject thiz,
                                                                                                jlong handle,
                                                                                                jbyteArray data) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper || !wrapper->cp->IsSuspended()) return;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return;

    wrapper->cp->GetSuspendContext().AsContextNetworkRpc().ReceiveResponse(buffer, size);
    free(buffer);
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpSuspendResumeNetworkConnect(JNIEnv* env,
                                                                                                     jobject thiz,
                                                                                                     jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper && wrapper->cp->IsSuspended())
        wrapper->cp->GetSuspendContext().AsContextNetworkConnect().Resume();
}

// --- PWM / proxy disconnect polling --------------------------------------

JNI_EXPORT_VIS jfloatArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpPollPwm(JNIEnv* env, jobject thiz,
                                                                                        jlong handle) {
    std::pair<double, double> update;
    {
        std::lock_guard<std::mutex> lock(pwmMutex);
        if (pwmQueue.empty()) return nullptr;

        update = pwmQueue.front();
        pwmQueue.pop_front();
    }

    float values[2] = {static_cast<float>(update.first), static_cast<float>(update.second)};
    jfloatArray result = env->NewFloatArray(2);
    if (result) env->SetFloatArrayRegion(result, 0, 2, values);
    return result;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpPollProxyDisconnect(JNIEnv* env,
                                                                                                 jobject thiz,
                                                                                                 jlong handle) {
    return proxyDisconnected.exchange(false) ? JNI_TRUE : JNI_FALSE;
}

// --- Backup ---------------------------------------------------------------

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpBackup(JNIEnv* env, jobject thiz,
                                                                                      jlong handle,
                                                                                      jboolean includeRom) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    wrapper->lastBackupFailed.clear();

    DbBackup* backup = wrapper->cp->StartBackup();
    if (!backup) return nullptr;

    jbyteArray result = nullptr;

    if (backup->Init(includeRom == JNI_TRUE)) {
        int guard = 0;
        while (backup->IsInProgress() && guard++ < 100000) {
            std::string current = backup->GetCurrentDatabase() ? backup->GetCurrentDatabase() : "";

            if (!backup->Save()) {
                if (!wrapper->lastBackupFailed.empty()) wrapper->lastBackupFailed += ",";
                wrapper->lastBackupFailed += current;
            }
        }

        auto archive = backup->GetArchive();
        if (archive.second && archive.first > 0)
            result = toByteArray(env, archive.second, static_cast<size_t>(archive.first));
    }

    delete backup;
    return result;
}

JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpLastBackupFailed(JNIEnv* env, jobject thiz,
                                                                                             jlong handle) {
    auto* wrapper = fromHandle(handle);
    return stdToJstring(env, wrapper ? wrapper->lastBackupFailed : "");
}

// --- External storage (SD / Memory Stick cards) --------------------------

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpClearExternalStorage(JNIEnv* env, jobject thiz,
                                                                                             jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->ClearExternalStorage();
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpAllocateCard(JNIEnv* env, jobject thiz,
                                                                                         jlong handle, jstring key,
                                                                                         jint blockCount) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    std::string keyStd = jstringToStd(env, key);
    return wrapper->cp->AllocateCard(keyStd.c_str(), static_cast<uint32>(blockCount)) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpAdoptCard(JNIEnv* env, jobject thiz,
                                                                                      jlong handle, jstring key,
                                                                                      jbyteArray data) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);
    if (!buffer) return JNI_FALSE;

    std::string keyStd = jstringToStd(env, key);
    uint32 blockCount = static_cast<uint32>(size / 512);

    // AdoptCard takes ownership of the buffer (it frees it on failure).
    return wrapper->cp->AdoptCard(keyStd.c_str(), buffer, blockCount) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpMountCard(JNIEnv* env, jobject thiz,
                                                                                       jlong handle, jstring key) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    std::string keyStd = jstringToStd(env, key);
    return wrapper->cp->MountCard(keyStd.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpRemoveCard(JNIEnv* env, jobject thiz,
                                                                                        jlong handle, jstring key) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return JNI_FALSE;

    std::string keyStd = jstringToStd(env, key);
    return wrapper->cp->RemoveCard(keyStd.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetCardSize(JNIEnv* env, jobject thiz,
                                                                                     jlong handle, jstring key) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return 0;

    std::string keyStd = jstringToStd(env, key);
    return wrapper->cp->GetCardSize(keyStd.c_str());
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetCardData(JNIEnv* env, jobject thiz,
                                                                                           jlong handle, jstring key) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return nullptr;

    std::string keyStd = jstringToStd(env, key);
    int size = wrapper->cp->GetCardSize(keyStd.c_str());
    void* data = wrapper->cp->GetCardData(keyStd.c_str());
    if (!data || size <= 0) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(data), static_cast<size_t>(size));
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpRemountCards(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (wrapper) wrapper->cp->RemountCards();
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpRemountFailed(JNIEnv* env, jobject thiz,
                                                                                           jlong handle) {
    auto* wrapper = fromHandle(handle);
    return (wrapper && wrapper->cp->RemountFailed()) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetCardSupportLevel(JNIEnv* env, jobject thiz,
                                                                                            jlong handle, jint size) {
    auto* wrapper = fromHandle(handle);
    return wrapper ? wrapper->cp->GetSupportLevel(static_cast<uint32>(size)) : 0;
}

JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeCpGetMountedKey(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    auto* wrapper = fromHandle(handle);
    if (!wrapper) return stdToJstring(env, "");

    const char* key = wrapper->cp->GetMountedKey();
    return stdToJstring(env, key ? key : "");
}

}  // extern "C"
