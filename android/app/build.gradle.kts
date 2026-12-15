plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.yexclsv.wm2k"
    compileSdk = 35
    // SDL2 needs 26+ for the native activity; the launcher alone would run on 21.
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.yexclsv.wm2k"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-launcher"
        // The renderer stack is 64-bit only (RT64/plume Vulkan + sse2neon).
        ndk { abiFilters += listOf("arm64-v8a") }

        externalNativeBuild {
            cmake {
                // main is the SDLActivity entry point (libmain.so); the rest of the
                // tree is static libraries linked into it.
                targets += "main"
                arguments += listOf(
                    "-DCMAKE_BUILD_TYPE=Release",
                    "-DWM2K_HOST_FILE_TO_C=" + (System.getenv("WM2K_HOST_FILE_TO_C") ?: "file_to_c"),
                    "-DSDL2_DIR=" + (System.getenv("WM2K_ANDROID_PREFIX") ?: "") + "/lib/cmake/SDL2",
                    "-DFREETYPE_LIBRARY=" + (System.getenv("WM2K_ANDROID_PREFIX") ?: "") + "/lib/libfreetype.a",
                    "-DFREETYPE_INCLUDE_DIRS=" + (System.getenv("WM2K_ANDROID_PREFIX") ?: "") + "/include/freetype2",
                    "-DFREETYPE_INCLUDE_DIR_ft2build=" + (System.getenv("WM2K_ANDROID_PREFIX") ?: "") + "/include/freetype2",
                    "-DFREETYPE_INCLUDE_DIR_freetype2=" + (System.getenv("WM2K_ANDROID_PREFIX") ?: "") + "/include/freetype2",
                )
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }

    externalNativeBuild {
        cmake {
            // The port's own CMake project lives at the repository root.
            path = file("../../CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        jniLibs {
            // libmain.so is extracted at install time (SDL and the file system
            // access in the runtime both want a real path).
            useLegacyPackaging = true
        }
    }
}

// No dependencies on purpose: milestone 1 is the launcher only, so the APK builds
// in seconds and installs anywhere.
