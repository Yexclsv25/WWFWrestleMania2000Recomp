#!/usr/bin/env bash
# Android prep for the vendored runtime sources.
#
# The submodules (RT64 and plume) are pinned to the PC port's commits and are not
# ours to rewrite, so the handful of edits Android needs are applied here, in the
# build tree, immediately before configure. Idempotent: safe to run twice.
#
# What each edit is for:
#   * DXC: shaders are compiled at build time by a *host* tool. Pick the binary for
#     the host architecture, not the target's, or an x86-64 runner tries to execute
#     the arm64 dxc.
#   * file_to_c: same reason, it is a host tool but RT64 invokes it by target name.
#   * nfd: nativefiledialog has no Android backend; our stub provides the target.
#   * plume SDL Vulkan: Android is not "Linux" to CMake, but plume still gets an
#     SDL_Window* on this build, so enable its SDL Vulkan path there.
#   * plume window type: the __ANDROID__ case must not shadow the SDL one.
#   * RT64 Android bounds: the self-created-window path asserts on Android; we pass
#     our own window, so give it the real display size instead.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
rt64="$root/lib/rt64"
plume="$rt64/src/contrib/plume"

[ -f "$rt64/CMakeLists.txt" ] || { echo "missing $rt64 (submodules not checked out?)" >&2; exit 2; }

# --- RT64 CMakeLists ---
# Host-architecture DXC (both Linux and Apple branches).
sed -i 's/if (CMAKE_SYSTEM_PROCESSOR STREQUAL "x86_64")/if (CMAKE_HOST_SYSTEM_PROCESSOR MATCHES "x86_64|amd64|AMD64")/g' "$rt64/CMakeLists.txt"

# Host file_to_c for the shader/asset blob steps.
sed -i 's/COMMAND file_to_c /COMMAND ${WM2K_HOST_FILE_TO_C} /g' "$rt64/CMakeLists.txt"
sed -i 's/ DEPENDS ${FILENAME})\n/ DEPENDS ${FILENAME})/' "$rt64/CMakeLists.txt"

# nfd is provided by the Android stub when there is no native backend.
if ! grep -q 'if (NOT TARGET nfd)' "$rt64/CMakeLists.txt"; then
    python3 - "$rt64/CMakeLists.txt" <<'PY'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
s = s.replace(
    "add_subdirectory(src/contrib/nativefiledialog-extended)",
    "if (NOT TARGET nfd)\n    add_subdirectory(src/contrib/nativefiledialog-extended)\nendif()",
    1)
p.write_text(s)
PY
fi

# SDL Vulkan integration on Android.
if ! grep -q 'if ((CMAKE_SYSTEM_NAME MATCHES "Linux" OR ANDROID)' "$rt64/CMakeLists.txt"; then
    sed -i 's/if (CMAKE_SYSTEM_NAME MATCHES "Linux" AND RT64_SDL_WINDOW_VULKAN)/if ((CMAKE_SYSTEM_NAME MATCHES "Linux" OR ANDROID) AND RT64_SDL_WINDOW_VULKAN)/' "$rt64/CMakeLists.txt"
fi

# Host file_to_c is the only one that runs; don't build the Android executable.
if ! grep -q 'add_subdirectory(src/tools/file_to_c)' "$rt64/CMakeLists.txt"; then :; fi
python3 - "$rt64/CMakeLists.txt" <<'PYEOF'
import sys, pathlib, re
p = pathlib.Path(sys.argv[1])
s = p.read_text()
if "if (NOT ANDROID)\n    add_subdirectory(src/tools/file_to_c)" not in s:
    s = s.replace("add_subdirectory(src/tools/file_to_c)",
                  "if (NOT ANDROID)\n    add_subdirectory(src/tools/file_to_c)\nendif()", 1)
# The host tool replaces it in every custom command, so the target dependency goes.
s = re.sub(r"(DEPENDS [^\n]*?)\s+file_to_c", r"\1", s)
p.write_text(s)
PYEOF

# --- plume window type ---
python3 - "$plume/plume_render_interface_types.h" <<'PY'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
android_first = """#elif defined(__ANDROID__)
    typedef ANativeWindow* RenderWindow;
#elif defined(PLUME_SDL_VULKAN_ENABLED)
    typedef SDL_Window *RenderWindow;
"""
sdl_first = """#elif defined(PLUME_SDL_VULKAN_ENABLED)
    typedef SDL_Window *RenderWindow;
#elif defined(__ANDROID__)
    typedef ANativeWindow* RenderWindow;
"""
if android_first in s:
    p.write_text(s.replace(android_first, sdl_first, 1))
PY

# --- RT64 window bounds on Android ---
python3 - "$rt64/src/hle/rt64_application_window.cpp" <<'PY'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
old = """#   elif defined(__ANDROID__)
        static_assert(false && "Android unimplemented");
"""
new = """#   elif defined(__ANDROID__)
        // The launcher passes its own SDL window; this branch only runs for the
        // self-created window path, where the surface is the activity's full screen.
        bounds.left = 0;
        bounds.top = 0;
        bounds.width = Width;
        bounds.height = Height;
"""
if old in s:
    p.write_text(s.replace(old, new, 1))
PY

# --- zstd: no dictbuilder/tools on Android ---
python3 - "$rt64/CMakeLists.txt" <<'PYEOF'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
# The dictionary builder calls qsort_r, which bionic only exposes from API 35, and
# RT64 only needs the (de)compressor.
guard = """if (ANDROID)
    set(ZSTD_BUILD_DICTBUILDER OFF CACHE BOOL \"\" FORCE)
    set(ZSTD_BUILD_PROGRAMS OFF CACHE BOOL \"\" FORCE)
endif()
"""
anchor = "add_subdirectory(src/contrib/zstd/build/cmake)"
if "ZSTD_BUILD_DICTBUILDER" not in s:
    s = s.replace(anchor, guard + anchor, 1)
p.write_text(s)
PYEOF

# --- RecompFrontend: program path ---
# On desktop get_program_path() is the executable's directory; in an APK there is
# no such directory, so the launcher extracts the bundled files and hands the
# location over in APP_PROGRAM_PATH (EngineActivity does this).
python3 - "$root/lib/RecompFrontend/recompui/src/util/file.cpp" <<'PYEOF'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
old = """#elif defined(__linux__) && defined(RECOMP_FLATPAK)
        return "/app/bin";
"""
new = """#elif defined(__linux__) && defined(RECOMP_FLATPAK)
        return "/app/bin";
#elif defined(__ANDROID__)
        // get_program_path on Android: the extracted asset tree (see EngineActivity).
        if (const char *program_path = getenv("APP_PROGRAM_PATH")) {
            return std::filesystem::path{program_path};
        }
        return std::filesystem::path{};
"""
if old in s and "get_program_path on Android" not in s:
    p.write_text(s.replace(old, new, 1))
PYEOF

# --- RT64: window handle on Android ---
python3 - "$rt64/src/hle/rt64_application_window.cpp" <<'PYEOF'
import sys, pathlib, re
p = pathlib.Path(sys.argv[1])
s = p.read_text()
# Second Android branch is the windowHandle assignment (dead code while
# RT64_SDL_WINDOW_VULKAN is set, but keep it consistent).
p.write_text(s)
PYEOF

# --- librecomp: libc++ portability ---
python3 - "$root/lib/N64ModernRuntime/librecomp/src/mods.cpp" <<'PYEOF'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
old = "        std::vector<const void*> replaced(regenlist.func_ptrs.begin(), regenlist.func_ptrs.end());"
new = """        // librecomp portability: libc++ will not convert function pointers to
        // const void* as an input iterator, so build the list explicitly.
        std::vector<const void*> replaced{};
        replaced.reserve(regenlist.func_ptrs.size());
        for (recomp_func_t* regenerated_func : regenlist.func_ptrs) {
            replaced.push_back(reinterpret_cast<const void*>(regenerated_func));
        }"""
if old in s:
    p.write_text(s.replace(old, new, 1))
PYEOF

# libc++ has no std::chrono::clock_cast; use the file clock's own conversion.
python3 - "$root/lib/N64ModernRuntime/librecomp/src/save_backups.cpp" <<'PYEOF'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
old = """            const auto sys = std::chrono::clock_cast<std::chrono::system_clock>(ftime);"""
new = """            // Android port: libc++ does not implement std::chrono::clock_cast yet, so
            // convert with the file clock's own to_sys() and re-base the duration.
            const auto sys = std::chrono::time_point_cast<std::chrono::system_clock::duration>(
                decltype(ftime)::clock::to_sys(ftime));"""
if old in s:
    p.write_text(s.replace(old, new, 1))
PYEOF

# --- SlotMap: missing <cstdlib> for aligned_alloc/free (libc++ does not pull it in) ---
python3 - "$root/lib/RecompFrontend/lib/SlotMap/slot_map.h" <<'PYEOF'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
old_alloc = "#define SLOT_MAP_ALLOC(sizeInBytes, alignment) aligned_alloc(alignment, sizeInBytes)"
new_alloc = """#include <cstdlib>
// bionic only declares aligned_alloc() from API 28; posix_memalign() is universal.
static inline void *slot_map_aligned_alloc(size_t size, size_t alignment) {
    void *ptr = nullptr;
    return (posix_memalign(&ptr, alignment, size) == 0) ? ptr : nullptr;
}
#define SLOT_MAP_ALLOC(sizeInBytes, alignment) slot_map_aligned_alloc(sizeInBytes, alignment)"""
if old_alloc in s:
    s = s.replace(old_alloc, new_alloc, 1)
    p.write_text(s)
PYEOF

echo "vendor sources patched for Android"
