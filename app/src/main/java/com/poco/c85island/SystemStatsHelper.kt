package com.poco.c85island

import android.app.ActivityManager
import android.content.Context
import android.net.TrafficStats
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import java.util.Locale

object SystemStatsHelper {

    fun getFreeRamString(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val availGb = mi.availMem / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f ГБ", availGb)
    }

    fun getFreeStorageString(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val availGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f ГБ", availGb)
    }

    fun getMemoryDisplay(context: Context, mode: String): String {
        return when (mode) {
            Prefs.MODE_STORAGE -> "ПЗУ ${getFreeStorageString()}"
            Prefs.MODE_BOTH -> "${getFreeRamString(context)} / ${getFreeStorageString()}"
            else -> "ОЗУ ${getFreeRamString(context)}"
        }
    }

    class NetworkSpeedMeter {
        private var lastRxBytes: Long = TrafficStats.getTotalRxBytes()
        private var lastTxBytes: Long = TrafficStats.getTotalTxBytes()
        private var lastTimeMs: Long = SystemClock.elapsedRealtime()

        fun reset() {
            lastRxBytes = TrafficStats.getTotalRxBytes()
            lastTxBytes = TrafficStats.getTotalTxBytes()
            lastTimeMs = SystemClock.elapsedRealtime()
        }

        fun sampleFormatted(): String {
            val now = SystemClock.elapsedRealtime()
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()

            if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
                return "0 КБ/с"
            }

            val dtMs = (now - lastTimeMs).coerceAtLeast(1L)
            val totalDeltaBytes = ((rx - lastRxBytes).coerceAtLeast(0L) +
                (tx - lastTxBytes).coerceAtLeast(0L))

            lastRxBytes = rx
            lastTxBytes = tx
            lastTimeMs = now

            val bytesPerSec = (totalDeltaBytes * 1000.0) / dtMs
            return formatSpeed(bytesPerSec)
        }

        private fun formatSpeed(bps: Double): String {
            return when {
                bps >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.1f МБ/с", bps / (1024.0 * 1024.0))
                bps >= 1024.0 -> String.format(Locale.US, "%.0f КБ/с", bps / 1024.0)
                else -> String.format(Locale.US, "%.0f Б/с", bps)
            }
        }
    }
}
