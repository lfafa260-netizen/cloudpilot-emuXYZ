#pragma once

#include <jni.h>

#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

// Copies a Java byte array into malloc'ed memory (owned by the caller).
// Returns nullptr for null/empty arrays; *outSize is set to 0 in that case.
static inline uint8_t* copyByteArray(JNIEnv* env, jbyteArray arr, size_t* outSize) {
    *outSize = 0;
    if (arr == nullptr) return nullptr;

    jsize len = env->GetArrayLength(arr);
    if (len <= 0) return nullptr;

    auto* buffer = static_cast<uint8_t*>(malloc(len));
    if (!buffer) return nullptr;

    env->GetByteArrayRegion(arr, 0, len, reinterpret_cast<jbyte*>(buffer));
    *outSize = static_cast<size_t>(len);
    return buffer;
}

static inline jbyteArray toByteArray(JNIEnv* env, const uint8_t* data, size_t size) {
    if (data == nullptr || size == 0) return nullptr;

    jbyteArray result = env->NewByteArray(static_cast<jsize>(size));
    if (result == nullptr) return nullptr;

    env->SetByteArrayRegion(result, 0, static_cast<jsize>(size), reinterpret_cast<const jbyte*>(data));
    return result;
}

static inline jbyteArray toByteArray(JNIEnv* env, const std::vector<uint8_t>& data) {
    return toByteArray(env, data.data(), data.size());
}

static inline jintArray toIntArray(JNIEnv* env, const int32_t* data, size_t count) {
    if (data == nullptr || count == 0) return nullptr;

    jintArray result = env->NewIntArray(static_cast<jsize>(count));
    if (result == nullptr) return nullptr;

    env->SetIntArrayRegion(result, 0, static_cast<jsize>(count), reinterpret_cast<const jint*>(data));
    return result;
}

static inline std::string jstringToStd(JNIEnv* env, jstring str) {
    if (str == nullptr) return std::string();

    const char* chars = env->GetStringUTFChars(str, nullptr);
    if (chars == nullptr) return std::string();

    std::string result(chars);
    env->ReleaseStringUTFChars(str, chars);
    return result;
}

static inline jstring stdToJstring(JNIEnv* env, const std::string& str) {
    return env->NewStringUTF(str.c_str());
}
