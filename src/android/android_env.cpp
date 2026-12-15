// Android host glue: environment hand-off, stdio redirection and crash logging.
//
// The engine is a plain SDL program, so the Android activity only needs to:
//   * pass the app folder and program (asset) folder into the process environment,
//   * send stdout/stderr somewhere reachable without adb,
//   * leave a crash breadcrumb if RT64 dies on the device's Vulkan driver.
#include <jni.h>

#if defined(__ANDROID__)
#include <android/log.h>
#include <csignal>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <exception>
#include <initializer_list>
#include <unistd.h>

namespace {

constexpr const char* kTag = "WM2KNative";

char g_log_path[512] = {0};
char g_crash_path[512] = {0};
bool g_installed = false;

void copy_path(char* dst, size_t size, const char* src) {
    if (src == nullptr || src[0] == '\0' || size == 0) {
        return;
    }
    std::strncpy(dst, src, size - 1);
    dst[size - 1] = '\0';
}

void write_crash_file(const char* message) {
    if (g_crash_path[0] == '\0') {
        return;
    }
    FILE* f = std::fopen(g_crash_path, "w");
    if (f == nullptr) {
        return;
    }
    std::fprintf(f, "WM2000 Recompiled (Android) crash\n%s\n", message ? message : "(unknown)");
    std::fclose(f);
}

void on_signal(int sig) {
    char buf[64];
    std::snprintf(buf, sizeof(buf), "native signal %d", sig);
    __android_log_print(ANDROID_LOG_ERROR, kTag, "%s", buf);
    write_crash_file(buf);
    std::signal(sig, SIG_DFL);
    std::raise(sig);
}

void on_terminate() {
    const char* msg = "std::terminate";
    try {
        if (std::exception_ptr e = std::current_exception()) {
            std::rethrow_exception(e);
        }
    } catch (const std::exception& e) {
        msg = e.what();
    } catch (...) {
    }
    __android_log_print(ANDROID_LOG_ERROR, kTag, "terminate: %s", msg);
    write_crash_file(msg);
    _exit(EXIT_FAILURE);
}

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_yexclsv_wm2k_EngineActivity_nativeWm2kSetenv(JNIEnv* env, jclass, jstring key, jstring value) {
    const char* k = key != nullptr ? env->GetStringUTFChars(key, nullptr) : nullptr;
    const char* v = value != nullptr ? env->GetStringUTFChars(value, nullptr) : nullptr;
    if (k != nullptr && v != nullptr) {
        setenv(k, v, 1);
        __android_log_print(ANDROID_LOG_INFO, kTag, "env %s=%s", k, v);
    }
    if (k != nullptr) {
        env->ReleaseStringUTFChars(key, k);
    }
    if (v != nullptr) {
        env->ReleaseStringUTFChars(value, v);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_yexclsv_wm2k_EngineActivity_nativeWm2kRedirectStdio(JNIEnv* env, jclass, jstring log_path, jstring crash_path) {
    const char* lp = log_path != nullptr ? env->GetStringUTFChars(log_path, nullptr) : nullptr;
    const char* cp = crash_path != nullptr ? env->GetStringUTFChars(crash_path, nullptr) : nullptr;
    copy_path(g_log_path, sizeof(g_log_path), lp);
    copy_path(g_crash_path, sizeof(g_crash_path), cp);
    if (lp != nullptr) env->ReleaseStringUTFChars(log_path, lp);
    if (cp != nullptr) env->ReleaseStringUTFChars(crash_path, cp);

    std::fflush(nullptr);
    if (g_log_path[0] != '\0') {
        std::freopen(g_log_path, "a", stdout);
        std::freopen(g_log_path, "a", stderr);
        setvbuf(stdout, nullptr, _IOLBF, 0);
        setvbuf(stderr, nullptr, _IOLBF, 0);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_yexclsv_wm2k_EngineActivity_nativeWm2kInstallCrashHandlers(JNIEnv*, jclass) {
    if (g_installed) {
        return;
    }
    g_installed = true;
    std::set_terminate(on_terminate);
    for (int sig : {SIGABRT, SIGBUS, SIGFPE, SIGILL, SIGSEGV}) {
        std::signal(sig, on_signal);
    }
}

#endif
