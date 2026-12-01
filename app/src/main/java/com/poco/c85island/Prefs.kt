package com.poco.c85island

import android.content.Context

object Prefs {
    private const val PREF_NAME = "c85_island_prefs"

    const val MODE_RAM = "RAM"
    const val MODE_STORAGE = "STORAGE"
    const val MODE_BOTH = "BOTH"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var isEnabled: Boolean
        get() = prefs_cache?.getBoolean("enabled", false) ?: false
        set(value) {}

    fun getEnabled(context: Context): Boolean =
        prefs(context).getBoolean("enabled", false)

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("enabled", value).apply()
    }

    fun getUpdateIntervalMs(context: Context): Long =
        prefs(context).getLong("interval_ms", 2000L)

    fun setUpdateIntervalMs(context: Context, value: Long) {
        prefs(context).edit().putLong("interval_ms", value).apply()
    }

    fun getPauseScreenOff(context: Context): Boolean =
        prefs(context).getBoolean("pause_screen_off", true)

    fun setPauseScreenOff(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("pause_screen_off", value).apply()
    }

    fun getMemoryMode(context: Context): String =
        prefs(context).getString("memory_mode", MODE_RAM) ?: MODE_RAM

    fun setMemoryMode(context: Context, value: String) {
        prefs(context).edit().putString("memory_mode", value).apply()
    }

    // Calibrated defaults for Poco C85 (6.9", 1600x720, Dot Drop notch at top center)
    fun getWidthDp(context: Context): Int =
        prefs(context).getInt("width_dp", 196)

    fun setWidthDp(context: Context, value: Int) {
        prefs(context).edit().putInt("width_dp", value).apply()
    }

    fun getHeightDp(context: Context): Int =
        prefs(context).getInt("height_dp", 32)

    fun setHeightDp(context: Context, value: Int) {
        prefs(context).edit().putInt("height_dp", value).apply()
    }

    fun getOffsetYDp(context: Context): Int =
        prefs(context).getInt("offset_y_dp", 6)

    fun setOffsetYDp(context: Context, value: Int) {
        prefs(context).edit().putInt("offset_y_dp", value).apply()
    }

    fun getOffsetXDp(context: Context): Int =
        prefs(context).getInt("offset_x_dp", 0)

    fun setOffsetXDp(context: Context, value: Int) {
        prefs(context).edit().putInt("offset_x_dp", value).apply()
    }

    fun getAlpha(context: Context): Int =
        prefs(context).getInt("alpha", 238)

    fun setAlpha(context: Context, value: Int) {
        prefs(context).edit().putInt("alpha", value).apply()
    }

    fun resetPocoC85Defaults(context: Context) {
        prefs(context).edit()
            .putInt("width_dp", 196)
            .putInt("height_dp", 32)
            .putInt("offset_y_dp", 6)
            .putInt("offset_x_dp", 0)
            .putInt("alpha", 238)
            .putLong("interval_ms", 2000L)
            .putBoolean("pause_screen_off", true)
            .putString("memory_mode", MODE_RAM)
            .apply()
    }

    private var prefs_cache: android.content.SharedPreferences? = null
}
