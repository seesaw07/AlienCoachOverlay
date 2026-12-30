package com.oruc.aliencoach

import android.content.Context

object OverlayPrefs {

    private const val PREFS_NAME = "alien_overlay_prefs"
    private const val KEY_X = "bubble_x"
    private const val KEY_Y = "bubble_y"
    private const val KEY_MODULE = "module_index"

    fun loadPos(context: Context): Pair<Int, Int> {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return sp.getInt(KEY_X, 24) to sp.getInt(KEY_Y, 240)
    }

    fun savePos(context: Context, x: Int, y: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_X, x)
            .putInt(KEY_Y, y)
            .apply()
    }

    fun loadModule(context: Context): Int {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return sp.getInt(KEY_MODULE, 0).coerceIn(0, 4)
    }

    fun saveModule(context: Context, moduleIndex: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MODULE, moduleIndex.coerceIn(0, 4))
            .apply()
    }
}
