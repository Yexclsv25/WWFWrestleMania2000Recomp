package com.yexclsv.wm2k

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

/**
 * Placeholder for the engine surface.
 *
 * Stage 2 replaces this with the SDL2 activity that owns libmain.so (RT64 on the
 * device's Vulkan driver). It exists now so the launcher's Start path is real and
 * testable rather than a dead button.
 */
class GameActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rom = intent.getStringExtra("rom")
        val view = TextView(this).apply {
            gravity = Gravity.CENTER
            text = buildString {
                append("Engine surface pending.\n\n")
                append("ROM: ${rom ?: "(none)"}\n")
                append("Vulkan renderer + touch pad land in stage 2.")
            }
        }
        setContentView(view)
    }
}
