package com.poco.c85island

import android.content.Context

object Prefs {
    private const val PREF_NAME = "c85_island_prefs"

    const val MODE_RAM = "RAM"
    const val MODE_STORAGE = "STORAGE"
    const val MODE_BOTH = "BOTH"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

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

    fun getEcoMode(context: Context): Boolean =
        prefs(context).getBoolean("eco_mode", false)

    fun setEcoMode(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("eco_mode", value).apply()
    }

    fun getPauseScreenOff(context: Context): Boolean =
        prefs(context).getBoolean("pause_screen_off", true)

    fun setPauseScreenOff(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("pause_screen_off", value).apply()
    }

    fun getAutoHideBusy(context: Context): Boolean =
        prefs(context).getBoolean("auto_hide_busy", true)

    fun setAutoHideBusy(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("auto_hide_busy", value).apply()
    }

    fun getShowCharging(context: Context): Boolean =
        prefs(context).getBoolean("show_charging", true)

    fun setShowCharging(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("show_charging", value).apply()
    }

    fun getMemoryMode(context: Context): String =
        prefs(context).getString("memory_mode", MODE_RAM) ?: MODE_RAM

    fun setMemoryMode(context: Context, value: String) {
        prefs(context).edit().putString("memory_mode", value).apply()
    }

    fun getCity(context: Context): String =
        prefs(context).getString("weather_city", "Киров") ?: "Киров"

    fun setCity(context: Context, city: String) {
        prefs(context).edit().putString("weather_city", city.ifBlank { "Киров" }).apply()
    }

    fun getWidthDp(context: Context): Int =
        prefs(context).getInt("width_dp", 156)

    fun setWidthDp(context: Context, value: Int) {
        prefs(context).edit().putInt("width_dp", value).apply()
    }

    fun getHeightDp(context: Context): Int =
        prefs(context).getInt("height_dp", 28)

    fun setHeightDp(context: Context, value: Int) {
        prefs(context).edit().putInt("height_dp", value).apply()
    }

    fun getOffsetYDp(context: Context): Int =
        prefs(context).getInt("offset_y_dp", 4)

    fun setOffsetYDp(context: Context, value: Int) {
        prefs(context).edit().putInt("offset_y_dp", value).apply()
    }

    fun getOffsetXDp(context: Context): Int =
        prefs(context).getInt("offset_x_dp", 0)

    fun setOffsetXDp(context: Context, value: Int) {
        prefs(context).edit().putInt("offset_x_dp", value).apply()
    }

    fun resetPocoC85Defaults(context: Context) {
        prefs(context).edit()
            .putInt("width_dp", 156)
            .putInt("height_dp", 28)
            .putInt("offset_y_dp", 4)
            .putInt("offset_x_dp", 0)
            .putLong("interval_ms", 2000L)
            .putBoolean("eco_mode", false)
            .putBoolean("pause_screen_off", true)
            .putBoolean("auto_hide_busy", true)
            .putBoolean("show_charging", true)
            .putString("memory_mode", MODE_RAM)
            .apply()
    }
}
