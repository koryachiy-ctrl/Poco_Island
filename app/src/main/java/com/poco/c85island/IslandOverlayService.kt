package com.poco.c85island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

class IslandOverlayService : Service() {

    companion object {
        const val ACTION_UPDATE_SETTINGS = "com.poco.c85island.UPDATE_SETTINGS"
        private const val CHANNEL_ID = "c85_island_channel"
        private const val NOTIF_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private var islandView: LinearLayout? = null
    private var memoryText: TextView? = null
    private var speedText: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private val speedMeter = SystemStatsHelper.NetworkSpeedMeter()
    private var isScreenOn = true
    private var lastMemStr = ""
    private var lastSpeedStr = ""

    private val updateRunnable = object : Runnable {
        override fun run() {
            if (isScreenOn || !Prefs.getPauseScreenOff(this@IslandOverlayService)) {
                updateStats()
            }
            val interval = Prefs.getUpdateIntervalMs(this@IslandOverlayService)
            handler.postDelayed(this, interval)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    if (Prefs.getPauseScreenOff(this@IslandOverlayService)) {
                        handler.removeCallbacks(updateRunnable)
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    speedMeter.reset()
                    handler.removeCallbacks(updateRunnable)
                    handler.post(updateRunnable)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(NOTIF_ID, createNotification())

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }

        createIslandView()
        Prefs.setEnabled(this, true)
        speedMeter.reset()
        handler.post(updateRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_UPDATE_SETTINGS) {
            applyLayoutSettings()
            handler.removeCallbacks(updateRunnable)
            handler.post(updateRunnable)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updateRunnable)
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {}
        islandView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        islandView = null
        Prefs.setEnabled(this, false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()

    private fun createIslandView() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(12), 0, dpToPx(12), 0)
        }

        val memView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }

        val spacer = android.view.View(this)
        val spacerParams = LinearLayout.LayoutParams(0, 1, 1f)

        val spdView = TextView(this).apply {
            setTextColor(Color.parseColor("#80CBC4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        container.addView(memView)
        container.addView(spacer, spacerParams)
        container.addView(spdView)

        val params = WindowManager.LayoutParams(
            dpToPx(Prefs.getWidthDp(this)),
            dpToPx(Prefs.getHeightDp(this)),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dpToPx(Prefs.getOffsetXDp(this@IslandOverlayService))
            y = dpToPx(Prefs.getOffsetYDp(this@IslandOverlayService))
        }

        islandView = container
        memoryText = memView
        speedText = spdView
        layoutParams = params

        updateBackgroundDrawable()
        windowManager.addView(container, params)
    }

    private fun updateBackgroundDrawable() {
        val alpha = Prefs.getAlpha(this).coerceIn(80, 255)
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(Color.argb(alpha, 16, 17, 22))
            setStroke(dpToPx(1), Color.argb(60, 255, 255, 255))
        }
        islandView?.background = bg
    }

    private fun applyLayoutSettings() {
        val view = islandView ?: return
        val params = layoutParams ?: return
        params.width = dpToPx(Prefs.getWidthDp(this))
        params.height = dpToPx(Prefs.getHeightDp(this))
        params.x = dpToPx(Prefs.getOffsetXDp(this))
        params.y = dpToPx(Prefs.getOffsetYDp(this))
        updateBackgroundDrawable()
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {}
    }

    private fun updateStats() {
        val memMode = Prefs.getMemoryMode(this)
        val memStr = SystemStatsHelper.getMemoryDisplay(this, memMode)
        val spdStr = "↓ ${speedMeter.sampleFormatted()}"

        if (memStr != lastMemStr) {
            memoryText?.text = memStr
            lastMemStr = memStr
        }
        if (spdStr != lastSpeedStr) {
            speedText?.text = spdStr
            lastSpeedStr = spdStr
        }
    }

    private fun createNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "C85 Dynamic Island",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Островок C85 активен")
            .setContentText("Отображение памяти и скорости сети")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .build()
    }
}
