// JNI bridge for browsing and modifying SD/Memory Stick card images
// (src/vfs, ChaN FatFs) and for creating/checking card images with
// dosfstools (src/fstools). This is the native equivalent of the former
// web Storage ("Cards") page, which used the same classes through
// emscripten bindings (bridge/Vfs.ts, bridge/FSTools.ts).
//
// A card image is mounted into slot 0 of the Vfs object; all operations
// act on the currently mounted image. Entry lists are returned as
// tab-separated strings: name \t isDirectory \t size \t attributes \t mtime.

#include <jni.h>

#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include "DeleteRecursiveContext.h"
#include "FileEntry.h"
#include "ReaddirContext.h"
#include "fatfs/ff.h"
#include "jni_common.h"

#ifndef JNI_EXPORT_VIS
#define JNI_EXPORT_VIS __attribute__((visibility("default")))
#endif
#include "web/FsckContext.h"
#include "web/MkfsContext.h"
#include "web/Vfs.h"

namespace {

std::string encodeEntry(const FileEntry& entry) {
    std::string result = entry.GetName() ? entry.GetName() : "";
    result += '\t';
    result += entry.IsDirectory() ? '1' : '0';
    result += '\t';
    result += std::to_string(entry.GetSize());
    result += '\t';
    result += std::to_string(entry.GetAttributes());
    result += '\t';
    result += std::to_string(entry.GetModifiedTS());
    return result;
}

jobjectArray toStringArray(JNIEnv* env, const std::vector<std::string>& items) {
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(items.size()), stringClass, nullptr);

    for (size_t i = 0; i < items.size(); i++)
        env->SetObjectArrayElement(result, static_cast<jsize>(i), stdToJstring(env, items[i]));

    return result;
}

Vfs* fromHandle(jlong handle) { return reinterpret_cast<Vfs*>(handle); }

}  // namespace

extern "C" {

JNI_EXPORT_VIS jlong JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsCreate(JNIEnv* env, jobject thiz) {
    return reinterpret_cast<jlong>(new Vfs());
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsDestroy(JNIEnv* env, jobject thiz,
                                                                                  jlong handle) {
    delete fromHandle(handle);
}

JNI_EXPORT_VIS jboolean JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsMount(JNIEnv* env, jobject thiz,
                                                                                     jlong handle, jbyteArray image) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return JNI_FALSE;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, image, &size);
    if (!buffer) return JNI_FALSE;

    unsigned int blockCount = static_cast<unsigned int>((size + CardImage::BLOCK_SIZE - 1) / CardImage::BLOCK_SIZE);
    vfs->AllocateImage(blockCount);

    uint8_t* pending = static_cast<uint8_t*>(vfs->GetPendingImage());
    if (!pending) {
        free(buffer);
        return JNI_FALSE;
    }

    memset(pending, 0, blockCount * CardImage::BLOCK_SIZE);
    memcpy(pending, buffer, size);
    free(buffer);

    return vfs->MountImage(0) ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT_VIS void JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsUnmount(JNIEnv* env, jobject thiz,
                                                                                   jlong handle) {
    Vfs* vfs = fromHandle(handle);
    if (vfs) vfs->UnmountImage(0);
}

// Returns the (possibly modified) raw card image, or null if nothing is
// mounted.
JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsGetImage(JNIEnv* env, jobject thiz,
                                                                                         jlong handle) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return nullptr;

    int size = vfs->GetSize(0);
    void* image = vfs->GetImage(0);
    if (!image || size <= 0) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(image), static_cast<size_t>(size));
}

JNI_EXPORT_VIS jobjectArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsList(JNIEnv* env, jobject thiz,
                                                                                       jlong handle, jstring path) {
    Vfs* vfs = fromHandle(handle);
    std::vector<std::string> entries;
    if (!vfs) return toStringArray(env, entries);

    std::string pathStd = jstringToStd(env, path);
    ReaddirContext context(pathStd.c_str());

    while (context.GetStatus() == static_cast<int>(ReaddirContext::Status::more)) {
        const FileEntry& entry = context.GetEntry();
        const char* name = entry.GetName();

        if (name && name[0] != '\0') entries.push_back(encodeEntry(entry));

        context.Next();
    }

    return toStringArray(env, entries);
}

JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsStat(JNIEnv* env, jobject thiz,
                                                                                   jlong handle, jstring path) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return nullptr;

    std::string pathStd = jstringToStd(env, path);
    if (vfs->StatFile(pathStd.c_str()) != FR_OK) return nullptr;

    return stdToJstring(env, encodeEntry(vfs->GetEntry()));
}

JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsReadFile(JNIEnv* env, jobject thiz,
                                                                                         jlong handle, jstring path) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return nullptr;

    std::string pathStd = jstringToStd(env, path);
    if (!vfs->ReadFile(pathStd.c_str())) return nullptr;

    jbyteArray result = toByteArray(env, static_cast<const uint8_t*>(vfs->GetCurrentFileContent()),
                                    vfs->GetCurrentFileSize());
    vfs->ReleaseCurrentFile();
    return result;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsWriteFile(JNIEnv* env, jobject thiz,
                                                                                     jlong handle, jstring path,
                                                                                     jbyteArray data) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return 4;

    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, data, &size);

    std::string pathStd = jstringToStd(env, path);
    int result = vfs->WriteFile(pathStd.c_str(), static_cast<unsigned int>(size), buffer);

    free(buffer);
    return result;
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsUnlink(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jstring path) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return FR_NOT_READY;

    std::string pathStd = jstringToStd(env, path);
    return vfs->UnlinkFile(pathStd.c_str());
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsMkdir(JNIEnv* env, jobject thiz,
                                                                                 jlong handle, jstring path) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return FR_NOT_READY;

    std::string pathStd = jstringToStd(env, path);
    return vfs->Mkdir(pathStd.c_str());
}

JNI_EXPORT_VIS jint JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsRename(JNIEnv* env, jobject thiz,
                                                                                  jlong handle, jstring from,
                                                                                  jstring to) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return FR_NOT_READY;

    return vfs->RenameFile(jstringToStd(env, from).c_str(), jstringToStd(env, to).c_str());
}

// Deletes a file or a whole directory tree. Returns null on success or the
// path that could not be deleted.
JNI_EXPORT_VIS jstring JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsDeleteRecursive(JNIEnv* env,
                                                                                              jobject thiz,
                                                                                              jlong handle,
                                                                                              jstring path) {
    Vfs* vfs = fromHandle(handle);
    if (!vfs) return stdToJstring(env, jstringToStd(env, path));

    DeleteRecursiveContext context(1000);
    context.AddFile(jstringToStd(env, path));

    int guard = 0;
    while (context.Continue() == static_cast<int>(DeleteRecursiveContext::State::more) && guard++ < 100000) {
    }

    if (context.GetState() == static_cast<int>(DeleteRecursiveContext::State::done)) return nullptr;

    const char* failing = context.GetFailingPath();
    return stdToJstring(env, failing ? failing : "");
}

JNI_EXPORT_VIS jlong JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsBytesFree(JNIEnv* env, jobject thiz,
                                                                                     jlong handle) {
    Vfs* vfs = fromHandle(handle);
    return vfs ? static_cast<jlong>(vfs->BytesFree(0)) : 0;
}

JNI_EXPORT_VIS jlong JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeVfsBytesTotal(JNIEnv* env, jobject thiz,
                                                                                      jlong handle) {
    Vfs* vfs = fromHandle(handle);
    return vfs ? static_cast<jlong>(vfs->BytesTotal(0)) : 0;
}

// --- Card image creation / checking (dosfstools) --------------------------

// Creates a freshly formatted card image. sizeMb must be one of the sizes
// supported by FSToolsUtil::determineImageSize (4, 8, 16, 32, 64, 128).
JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeMkfs(JNIEnv* env, jobject thiz,
                                                                                   jint sizeMb, jstring label) {
    MkfsContext context;
    if (!context.Mkfs(static_cast<unsigned int>(sizeMb), jstringToStd(env, label).c_str())) return nullptr;

    return toByteArray(env, static_cast<const uint8_t*>(context.GetImage()), context.GetImageSize());
}

// Checks (and repairs) a card image. Returns a byte array whose first four
// bytes are the little-endian FsckResult, followed by the resulting image.
JNI_EXPORT_VIS jbyteArray JNICALL Java_net_cloudpilotemu_android_NativeBridge_nativeFsck(JNIEnv* env, jobject thiz,
                                                                                  jbyteArray image) {
    size_t size = 0;
    uint8_t* buffer = copyByteArray(env, image, &size);
    if (!buffer) return nullptr;

    unsigned int blockCount = static_cast<unsigned int>(size / CardImage::BLOCK_SIZE);
    FsckContext context(blockCount);
    memcpy(context.GetImage(), buffer, blockCount * CardImage::BLOCK_SIZE);
    free(buffer);

    unsigned int result = context.Fsck();
    unsigned int imageSize = context.GetImageSize();

    std::vector<uint8_t> output(4 + imageSize);
    memcpy(output.data(), &result, 4);
    memcpy(output.data() + 4, context.GetImage(), imageSize);

    return toByteArray(env, output);
}

}  // extern "C"
