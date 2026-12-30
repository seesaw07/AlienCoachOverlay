package com.oruc.aliencoach

import android.content.Context

class OverlayPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("alien_coach_prefs", Context.MODE_PRIVATE)

    var bubbleX: Int
        get() = prefs.getInt("bubble_x", 24)
        set(value) = prefs.edit().putInt("bubble_x", value).apply()

    var bubbleY: Int
        get() = prefs.getInt("bubble_y", 260)
        set(value) = prefs.edit().putInt("bubble_y", value).apply()

    var lastModuleIndex: Int
        get() = prefs.getInt("last_module", 0)
        set(value) = prefs.edit().putInt("last_module", value).apply()
}
