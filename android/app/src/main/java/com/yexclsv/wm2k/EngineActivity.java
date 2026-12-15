package com.yexclsv.wm2k;

import android.os.Bundle;
import android.util.Log;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The engine surface.
 *
 * SDLActivity owns the thread that calls main()/SDL_main in libmain.so, so every
 * hand-off the native side needs (app folder, asset folder, ROM path, log files)
 * is placed in the process environment before that thread starts.
 */
public class EngineActivity extends SDLActivity {

    private static final String TAG = "WM2K";

    private static native void nativeWm2kSetenv(String key, String value);
    private static native void nativeWm2kRedirectStdio(String logPath, String crashPath);
    private static native void nativeWm2kInstallCrashHandlers();

    /** Called by {@link TouchOverlayView} on every touch event. */
    static native void nativeTouchState(int buttons, float x, float y, boolean stickActive);

    private TouchOverlayView touchOverlay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Assets must exist before the native thread looks for fonts and shaders.
        File programDir = new File(getFilesDir(), "program");
        File dataDir = new File(getFilesDir(), "data");
        ensureDir(programDir);
        ensureDir(dataDir);
        try {
            copyAssetTree("program", programDir);
        } catch (IOException e) {
            Log.e(TAG, "asset extraction failed", e);
        }

        // super.onCreate() loads libmain.so and prepares the surface.
        super.onCreate(savedInstanceState);

        String rom = getIntent().getStringExtra("rom");
        if (rom == null) {
            rom = new File(getFilesDir(), "rom/wm2k.z64").getAbsolutePath();
        }

        nativeWm2kSetenv("APP_PROGRAM_PATH", programDir.getAbsolutePath());
        nativeWm2kSetenv("APP_FOLDER_PATH", dataDir.getAbsolutePath());
        // main.cpp boots straight into the game when this is set, skipping the
        // desktop launcher UI (which the Android launcher replaces).
        nativeWm2kSetenv("WCW_AUTOBOOT", rom);
        nativeWm2kSetenv("SDL_ANDROID_BLOCK_ON_PAUSE", "0");

        nativeWm2kRedirectStdio(
                new File(dataDir, "engine.log").getAbsolutePath(),
                new File(dataDir, "crash.txt").getAbsolutePath());
        nativeWm2kInstallCrashHandlers();

        // The pad floats above the SDL surface; the surface itself never sees touch.
        touchOverlay = new TouchOverlayView(this);
        mLayout.addView(touchOverlay, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));

        Log.i(TAG, "handoff done, rom=" + rom);
    }

    @Override
    protected String[] getLibraries() {
        // SDL is linked into libmain.so statically (one native library in the APK).
        return new String[] { "main" };
    }

    @Override
    protected String getMainFunction() {
        return "SDL_main";
    }

    @Override
    protected void onDestroy() {
        if (touchOverlay != null) {
            nativeTouchState(0, 0f, 0f, false);
        }
        super.onDestroy();
    }

    private static void ensureDir(File dir) {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            Log.w(TAG, "could not create " + dir);
        }
    }

    /** Copies APK assets: {@code assets/program/...} to {@code <dest>/...}. */
    private void copyAssetTree(String assetRoot, File dest) throws IOException {
        String[] children = getAssets().list(assetRoot);
        if (children == null || children.length == 0) {
            // A leaf file (or an empty folder).
            copyAssetFile(assetRoot, dest);
            return;
        }
        ensureDir(dest);
        for (String child : children) {
            copyAssetTree(assetRoot + "/" + child, new File(dest, child));
        }
    }

    private void copyAssetFile(String assetPath, File dest) throws IOException {
        File parent = dest.getParentFile();
        if (parent != null) {
            ensureDir(parent);
        }
        try (InputStream in = getAssets().open(assetPath);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[1 << 16];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } catch (IOException e) {
            // Folders reported as files by the asset manager are not fatal.
            ensureDir(dest);
        }
    }
}
