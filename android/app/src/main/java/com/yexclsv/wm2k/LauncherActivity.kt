package com.yexclsv.wm2k

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import java.io.File
import android.view.View
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Mirrors the PC launcher's first screen: the only way in is "Put your own game".
 *
 * The ROM path never comes from a hardcoded location — it is imported through the
 * system file picker, verified, and copied into app-private storage.
 */
class LauncherActivity : Activity() {

    private companion object {
        const val REQ_PICK_ROM = 1001
        const val PREFS = "wm2k"
        const val KEY_RES = "resolution"
        const val KEY_FPS = "framerate"
        const val KEY_PAD = "touchpad"

        val RESOLUTIONS = listOf("1x (240p)", "2x (480p)", "3x (720p)", "4x (960p)")
        val FRAMERATES = listOf("30 (Original)", "60 (Smooth)", "120 (Experimental)")
    }

    private lateinit var cardPutGame: View
    private lateinit var tvRomTitle: TextView
    private lateinit var tvRomStatus: TextView
    private lateinit var btnStart: View
    private lateinit var tvResolution: TextView
    private lateinit var tvFramerate: TextView
    private lateinit var tvTouchpad: TextView

    private var importing = false

    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_launcher)

        cardPutGame = findViewById(R.id.cardPutGame)
        tvRomTitle = findViewById(R.id.tvRomTitle)
        tvRomStatus = findViewById(R.id.tvRomStatus)
        btnStart = findViewById(R.id.btnStart)
        tvResolution = findViewById(R.id.tvResolution)
        tvFramerate = findViewById(R.id.tvFramerate)
        tvTouchpad = findViewById(R.id.tvTouchpad)

        cardPutGame.setOnClickListener { pickRom() }
        btnStart.setOnClickListener { startGame() }
        findViewById<View>(R.id.rowResolution).setOnClickListener { cycleResolution() }
        findViewById<View>(R.id.rowFramerate).setOnClickListener { cycleFramerate() }
        findViewById<View>(R.id.rowTouchpad).setOnClickListener { toggleTouchpad() }

        renderSettings()
        refreshRomState(verify = true)
    }

    override fun onResume() {
        super.onResume()
        if (!importing) refreshRomState(verify = false)
    }

    // ---- ROM -------------------------------------------------------------

    private fun pickRom() {
        if (importing) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "*/*"))
        }
        startActivityForResult(intent, REQ_PICK_ROM)
    }

    @Deprecated("Superseded by ActivityResultContracts, which would pull in AndroidX.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_ROM || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        importRom(uri)
    }

    private fun importRom(uri: Uri) {
        importing = true
        cardPutGame.isEnabled = false
        tvRomTitle.text = "Reading…"
        tvRomStatus.text = "Copying and verifying your cartridge image."
        tvRomStatus.setTextColor(getColor(R.color.muted))

        thread(name = "rom-import") {
            val result = try {
                RomStore.import(this, uri)
            } catch (e: Exception) {
                RomStore.Result(false, "", 0, e.message ?: "Import failed.")
            }
            runOnUiThread {
                importing = false
                cardPutGame.isEnabled = true
                if (result.ok) {
                    Toast.makeText(this, "Cartridge verified", Toast.LENGTH_SHORT).show()
                    refreshRomState(verify = false)
                } else {
                    tvRomTitle.text = "Cartridge rejected"
                    tvRomStatus.text = buildString {
                        append(result.error ?: "This file cannot be used.")
                        if (result.sha1.isNotEmpty()) append("\n\nSHA1: ${result.sha1}")
                    }
                    tvRomStatus.setTextColor(getColor(R.color.err))
                    btnStart.isEnabled = false
                    btnStart.alpha = 0.5f
                }
            }
        }
    }

    private fun refreshRomState(verify: Boolean) {
        if (!RomStore.hasRom(this)) {
            tvRomTitle.text = getString(R.string.rom_none_title)
            tvRomStatus.text = getString(R.string.rom_none_hint)
            tvRomStatus.setTextColor(getColor(R.color.muted))
            setStartEnabled(false)
            return
        }

        val file = RomStore.romFile(this)
        val mb = file.length() / (1024.0 * 1024.0)
        tvRomTitle.text = "WWF WrestleMania 2000 (USA).z64"
        tvRomStatus.text = String.format("Stored · %.0f MB · verified", mb)
        tvRomStatus.setTextColor(getColor(R.color.ok))
        setStartEnabled(true)

        if (!verify) return
        thread(name = "rom-verify") {
            val sha1 = RomStore.storedSha1(this)
            val ok = sha1 == RomStore.EXPECTED_SHA1
            runOnUiThread {
                if (!ok) {
                    tvRomTitle.text = "Stored cartridge is damaged"
                    tvRomStatus.text = "Tap above to import your ROM again."
                    tvRomStatus.setTextColor(getColor(R.color.err))
                    setStartEnabled(false)
                }
            }
        }
    }

    private fun setStartEnabled(enabled: Boolean) {
        btnStart.isEnabled = enabled
        btnStart.alpha = if (enabled) 1f else 0.5f
    }

    // ---- Start -----------------------------------------------------------

    private fun startGame() {
        if (!RomStore.hasRom(this)) {
            Toast.makeText(this, "Put your own game first.", Toast.LENGTH_SHORT).show()
            return
        }
        // Checking the packaged library avoids loading the engine in the launcher
        // process (SDL must be initialised by the activity that owns the surface).
        val enginePresent = try {
            File(applicationInfo.nativeLibraryDir, "libmain.so").isFile
        } catch (e: Exception) {
            false
        }
        if (!enginePresent) {
            Toast.makeText(
                this,
                "Launcher preview: the game engine is not built into this APK yet.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val intent = Intent(this, EngineActivity::class.java)
        intent.putExtra("rom", RomStore.romFile(this).absolutePath)
        intent.putExtra("resolution", prefs.getInt(KEY_RES, 1))
        intent.putExtra("framerate", prefs.getInt(KEY_FPS, 1))
        intent.putExtra("touchpad", prefs.getBoolean(KEY_PAD, true))
        startActivity(intent)
    }

    // ---- Settings --------------------------------------------------------

    private fun renderSettings() {
        tvResolution.text = RESOLUTIONS[prefs.getInt(KEY_RES, 1)]
        tvFramerate.text = FRAMERATES[prefs.getInt(KEY_FPS, 1)]
        tvTouchpad.text = if (prefs.getBoolean(KEY_PAD, true)) "On" else "Off"
    }

    private fun cycleResolution() {
        val next = (prefs.getInt(KEY_RES, 1) + 1) % RESOLUTIONS.size
        prefs.edit().putInt(KEY_RES, next).apply()
        renderSettings()
    }

    private fun cycleFramerate() {
        val next = (prefs.getInt(KEY_FPS, 1) + 1) % FRAMERATES.size
        prefs.edit().putInt(KEY_FPS, next).apply()
        renderSettings()
    }

    private fun toggleTouchpad() {
        prefs.edit().putBoolean(KEY_PAD, !prefs.getBoolean(KEY_PAD, true)).apply()
        renderSettings()
    }
}
