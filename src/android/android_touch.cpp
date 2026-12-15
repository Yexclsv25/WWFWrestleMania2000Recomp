// Touch controls -> N64 pad state.
//
// The overlay lives in Java (it is drawn over the SDL surface), but the game reads
// input through ultramodern's callbacks, so the state is handed over here and mixed
// into the pad state that recompinput produces. A connected gamepad or the keyboard
// still works: touch bits are OR-ed on top, and the touch stick only overrides the
// analog axes while a finger is on it.
#include <jni.h>

#include <atomic>
#include <cstdint>

namespace {
std::atomic<uint16_t> g_touch_buttons{0};
std::atomic<float> g_touch_x{0.0f};
std::atomic<float> g_touch_y{0.0f};
std::atomic<bool> g_touch_stick_active{false};
} // namespace

// N64 pad bits, mirrored from libultra's PAD_* defines.
namespace wm2k_touch {
enum : uint16_t {
    A = 0x8000, B = 0x4000, Z = 0x2000, START = 0x1000,
    UP = 0x0800, DOWN = 0x0400, LEFT = 0x0200, RIGHT = 0x0100,
    L = 0x0020, R = 0x0010,
    C_UP = 0x0008, C_DOWN = 0x0004, C_LEFT = 0x0002, C_RIGHT = 0x0001,
};
}

void wm2k_android_set_touch_state(uint16_t buttons, float x, float y, bool stick_active) {
    g_touch_buttons.store(buttons, std::memory_order_relaxed);
    g_touch_x.store(x, std::memory_order_relaxed);
    g_touch_y.store(y, std::memory_order_relaxed);
    g_touch_stick_active.store(stick_active, std::memory_order_relaxed);
}

void wm2k_android_apply_touch(uint16_t* buttons, float* x, float* y) {
    if (buttons != nullptr) {
        *buttons = static_cast<uint16_t>(*buttons | g_touch_buttons.load(std::memory_order_relaxed));
    }
    if (g_touch_stick_active.load(std::memory_order_relaxed)) {
        if (x != nullptr) {
            *x = g_touch_x.load(std::memory_order_relaxed);
        }
        if (y != nullptr) {
            *y = g_touch_y.load(std::memory_order_relaxed);
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_yexclsv_wm2k_EngineActivity_nativeTouchState(JNIEnv*, jclass, jint buttons, jfloat x, jfloat y, jboolean stickActive) {
    wm2k_android_set_touch_state(static_cast<uint16_t>(buttons), x, y, stickActive == JNI_TRUE);
}
