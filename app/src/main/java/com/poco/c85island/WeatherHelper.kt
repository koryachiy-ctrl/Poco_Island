package com.poco.c85island

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

object WeatherHelper {

    data class WeatherInfo(
        val tempC: Int,
        val windMs: Int,
        val conditionText: String,
        val emoji: String,
        val city: String
    )

    private var cached: WeatherInfo? = null
    private var cachedCity: String = ""
    private var lastFetchMs: Long = 0L
    private const val CACHE_MS = 30 * 60 * 1000L

    fun fetchWeather(context: Context, force: Boolean = false, callback: (WeatherInfo?) -> Unit) {
        val city = Prefs.getCity(context)
        val now = System.currentTimeMillis()
        if (!force && cached != null && cachedCity == city && (now - lastFetchMs) < CACHE_MS) {
            callback(cached)
            return
        }

        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            try {
                val (lat, lon, resolvedCity) = resolveCityCoords(city)
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                        "&current=temperature_2m,weather_code,wind_speed_10m&wind_speed_unit=ms"
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val current = JSONObject(body).getJSONObject("current")
                val temp = current.getDouble("temperature_2m").roundToInt()
                val wind = current.getDouble("wind_speed_10m").roundToInt()
                val code = current.getInt("weather_code")
                val (emoji, text) = mapWeatherCode(code)

                val info = WeatherInfo(temp, wind, text, emoji, resolvedCity)
                cached = info
                cachedCity = city
                lastFetchMs = System.currentTimeMillis()
                AppLogger.log(context, "Weather", "Updated: $resolvedCity $temp°C $text")
                mainHandler.post { callback(info) }
            } catch (e: Exception) {
                AppLogger.error(context, "Weather", "Fetch failed", e)
                mainHandler.post { callback(cached) }
            }
        }.start()
    }

    private fun resolveCityCoords(city: String): Triple<Double, Double, String> {
        return try {
            val encoded = URLEncoder.encode(city, "UTF-8")
            val url = URL("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=ru")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val results = JSONObject(body).optJSONArray("results")
            if (results != null && results.length() > 0) {
                val item = results.getJSONObject(0)
                Triple(item.getDouble("latitude"), item.getDouble("longitude"), item.optString("name", city))
            } else {
                Triple(58.6035, 49.6680, city)
            }
        } catch (_: Exception) {
            Triple(58.6035, 49.6680, city)
        }
    }

    private fun mapWeatherCode(code: Int): Pair<String, String> {
        return when (code) {
            0 -> "☀️" to "Ясно"
            1, 2 -> "⛅" to "Малооблачно"
            3 -> "☁️" to "Пасмурно"
            45, 48 -> "🌫️" to "Туман"
            51, 53, 55, 61, 63, 65, 80, 81, 82 -> "🌧️" to "Дождь"
            71, 73, 75, 77, 85, 86 -> "❄️" to "Снег"
            95, 96, 99 -> "⛈️" to "Гроза"
            else -> "🌡️" to "Погода"
        }
    }

    fun openYandexWeather(context: Context) {
        try {
            val pm = context.packageManager
            val intent = pm.getLaunchIntentForPackage("ru.yandex.weatherplugin")
                ?: pm.getLaunchIntentForPackage("ru.yandex.searchplugin")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://yandex.ru/pogoda"))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            AppLogger.error(context, "Weather", "Open Yandex Weather failed", e)
        }
    }
}
