#!/usr/bin/env bash
# Builds the two native dependencies the engine needs on Android (SDL2 and
# FreeType) with the NDK toolchain, into a prefix directory Gradle passes to CMake.
#
# Both are built static: libmain.so is the only native library in the APK, so the
# SDL2 Java side (org.libsdl.app.*) talks to code linked into these same objects.
set -euo pipefail

SDL2_VERSION="${SDL2_VERSION:-2.32.10}"
FREETYPE_VERSION="${FREETYPE_VERSION:-2.13.3}"
ANDROID_ABI="${ANDROID_ABI:-arm64-v8a}"
ANDROID_PLATFORM="${ANDROID_PLATFORM:-26}"
PREFIX_ROOT="${ANDROID_PREFIX_ROOT:-$PWD/.android-prefixes}"
WORK_DIR="${WORK_DIR:-${RUNNER_TEMP:-/tmp}/wm2k-android-deps}"
JOBS="${JOBS:-$(nproc)}"

: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to the NDK directory}"

TOOLCHAIN="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake"
mkdir -p "$PREFIX_ROOT" "$WORK_DIR"

fetch() {
    local url="$1" out="$2"
    if [ ! -f "$out" ]; then
        curl -fsSL -o "$out" "$url"
    fi
}

if [ ! -f "$PREFIX_ROOT/libSDL2.a" ]; then
    echo "== SDL2 $SDL2_VERSION =="
    fetch "https://github.com/libsdl-org/SDL/releases/download/release-$SDL2_VERSION/SDL2-$SDL2_VERSION.tar.gz" \
        "$WORK_DIR/SDL2-$SDL2_VERSION.tar.gz"
    tar -xzf "$WORK_DIR/SDL2-$SDL2_VERSION.tar.gz" -C "$WORK_DIR"
    cmake -S "$WORK_DIR/SDL2-$SDL2_VERSION" -B "$WORK_DIR/sdl-build" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" \
        -DANDROID_ABI="$ANDROID_ABI" -DANDROID_PLATFORM="android-$ANDROID_PLATFORM" \
        -DCMAKE_BUILD_TYPE=Release \
        -DSDL_SHARED=OFF -DSDL_STATIC=ON -DSDL_TEST=OFF \
        -DSDL_HAPTIC=ON -DCMAKE_INSTALL_PREFIX="$PREFIX_ROOT"
    cmake --build "$WORK_DIR/sdl-build" -j "$JOBS"
    cmake --install "$WORK_DIR/sdl-build"
fi

if [ ! -f "$PREFIX_ROOT/lib/libfreetype.a" ]; then
    echo "== FreeType $FREETYPE_VERSION =="
    fetch "https://download.savannah.gnu.org/releases/freetype/freetype-$FREETYPE_VERSION.tar.gz" \
        "$WORK_DIR/freetype-$FREETYPE_VERSION.tar.gz"
    tar -xzf "$WORK_DIR/freetype-$FREETYPE_VERSION.tar.gz" -C "$WORK_DIR"
    cmake -S "$WORK_DIR/freetype-$FREETYPE_VERSION" -B "$WORK_DIR/ft-build" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" \
        -DANDROID_ABI="$ANDROID_ABI" -DANDROID_PLATFORM="android-$ANDROID_PLATFORM" \
        -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
        -DFT_DISABLE_HARFBUZZ=ON -DFT_DISABLE_BROTLI=ON -DFT_DISABLE_PNG=ON -DFT_DISABLE_ZLIB=ON \
        -DCMAKE_INSTALL_PREFIX="$PREFIX_ROOT"
    cmake --build "$WORK_DIR/ft-build" -j "$JOBS"
    cmake --install "$WORK_DIR/ft-build"
fi

echo "dependencies ready in $PREFIX_ROOT"
