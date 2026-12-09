package com.poco.c85island

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Prefs {
    private const val PREF_NAME = "c85_island_prefs"

    const val MODE_RAM = "RAM"
    const val MODE_STORAGE = "STORAGE"
    const val MODE_BOTH = "BOTH"
    const val MAX_QUICK_ACCESS = 3

    data class QuickAppEntry(
        val packageName: String,
        val customColorHex: String = ""
    )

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

    fun getShowWeatherCard(context: Context): Boolean =
        prefs(context).getBoolean("show_weather_card", true)

    fun setShowWeatherCard(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("show_weather_card", value).apply()
    }

    fun getShowTorchBtn(context: Context): Boolean =
        prefs(context).getBoolean("show_torch_btn", true)

    fun setShowTorchBtn(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("show_torch_btn", value).apply()
    }

    fun getShowVpnBtn(context: Context): Boolean =
        prefs(context).getBoolean("show_vpn_btn", true)

    fun setShowVpnBtn(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("show_vpn_btn", value).apply()
    }

    fun getVpnPackage(context: Context): String =
        prefs(context).getString("vpn_package", "") ?: ""

    fun setVpnPackage(context: Context, pkg: String) {
        prefs(context).edit().putString("vpn_package", pkg).apply()
    }

    fun getShowBankBtn(context: Context): Boolean =
        prefs(context).getBoolean("show_bank_btn", true)

    fun setShowBankBtn(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("show_bank_btn", value).apply()
    }

    fun getBankMultiMode(context: Context): Boolean =
        prefs(context).getBoolean("bank_multi_mode", false)

    fun setBankMultiMode(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("bank_multi_mode", value).apply()
    }

    fun getBankPackage(context: Context): String =
        prefs(context).getString("bank_package", "") ?: ""

    fun setBankPackage(context: Context, pkg: String) {
        prefs(context).edit().putString("bank_package", pkg).apply()
    }

    fun getShowQuickAccess(context: Context): Boolean =
        prefs(context).getBoolean("show_quick_access", true)

    fun setShowQuickAccess(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("show_quick_access", value).apply()
    }

    fun getQuickAccessApps(context: Context): List<QuickAppEntry> {
        val raw = prefs(context).getString("quick_access_apps", "[]") ?: "[]"
        val out = mutableListOf<QuickAppEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until minOf(arr.length(), MAX_QUICK_ACCESS)) {
                val obj = arr.optJSONObject(i) ?: continue
                val pkg = obj.optString("pkg", "").trim()
                if (pkg.isNotEmpty()) {
                    out.add(
                        QuickAppEntry(
                            packageName = pkg,
                            customColorHex = obj.optString("color", "").trim()
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return out
    }

    fun setQuickAccessApps(context: Context, items: List<QuickAppEntry>) {
        val arr = JSONArray()
        items.take(MAX_QUICK_ACCESS).forEach { item ->
            val obj = JSONObject().apply {
                put("pkg", item.packageName)
                put("color", item.customColorHex)
            }
            arr.put(obj)
        }
        prefs(context).edit().putString("quick_access_apps", arr.toString()).apply()
    }

    fun getIslandAlphaPercent(context: Context): Int =
        prefs(context).getInt("island_alpha_percent", 100)

    fun setIslandAlphaPercent(context: Context, value: Int) {
        prefs(context).edit().putInt("island_alpha_percent", value.coerceIn(15, 100)).apply()
    }

    fun getIslandTintHex(context: Context): String =
        prefs(context).getString("island_tint_hex", "#000000") ?: "#000000"

    fun setIslandTintHex(context: Context, hex: String) {
        prefs(context).edit().putString("island_tint_hex", hex).apply()
    }

    fun getTopFadeTransparent(context: Context): Boolean =
        prefs(context).getBoolean("top_fade_transparent", false)

    fun setTopFadeTransparent(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("top_fade_transparent", value).apply()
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
            .putBoolean("pause_screen_off", true)
            .putBoolean("auto_hide_busy", true)
            .putBoolean("show_charging", true)
            .putBoolean("show_weather_card", true)
            .putBoolean("show_torch_btn", true)
            .putBoolean("show_vpn_btn", true)
            .putBoolean("show_bank_btn", true)
            .putBoolean("show_quick_access", true)
            .putBoolean("bank_multi_mode", false)
            .putInt("island_alpha_percent", 100)
            .putString("island_tint_hex", "#000000")
            .putBoolean("top_fade_transparent", false)
            .putString("memory_mode", MODE_RAM)
            .apply()
    }
}
