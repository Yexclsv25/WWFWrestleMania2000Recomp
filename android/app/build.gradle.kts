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

    // Stage 2: hook the port's CMake here so libmain.so lands in jniLibs.
    // externalNativeBuild {
    //     cmake {
    //         path = file("src/main/cpp/CMakeLists.txt").absolutePath
    //         version = "3.22.1"
    //     }
    // }
}

// No dependencies on purpose: milestone 1 is the launcher only, so the APK builds
// in seconds and installs anywhere.
