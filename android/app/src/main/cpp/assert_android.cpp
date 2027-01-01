// Android replacements for the desktop/web assertion and termination
// hooks of the emulator core.
//
// The original code used assert_emscripten.cpp (throws a JS error, which
// the web frontend turns into a fatal-error dialog) and assert_native.cpp
// (prints a stack trace and exits). On Android neither works: we log via
// logcat and abort, which surfaces as a crash. Assertions in the core are
// supposed to be unreachable in normal operation.

#include <android/log.h>
#include <cstdio>
#include <cstdlib>
#include <sstream>
#include <string>

extern "C" void MyAssertFailed(const char* assertion, const char* file, unsigned int line) {
    std::stringstream ss;
    ss << "ASSERTION FAILED: " << assertion << " in " << file << ":" << line;
    std::string msg = ss.str();

    __android_log_write(ANDROID_LOG_ERROR, "cpemu", msg.c_str());
    std::fprintf(stderr, "%s\n", msg.c_str());
    std::abort();
}

// dosfstools (fstools) calls terminate() on fatal internal errors. The web
// build threw a JS exception which the frontend caught; on Android there is
// no way to recover from the inconsistent state this signals, so abort after
// logging (same visible behaviour as a fatal emulator error).
extern "C" void terminate() {
    __android_log_write(ANDROID_LOG_ERROR, "cpemu", "fstools terminated (fatal internal error)");
    std::abort();
}
