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
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AnticipateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class IslandOverlayService : Service() {

    companion object {
        const val ACTION_UPDATE_SETTINGS = "com.poco.c85island.UPDATE_SETTINGS"
        private const val CHANNEL_ID = "c85_island_channel"
        private const val NOTIF_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private lateinit var audioManager: AudioManager
    private lateinit var cameraManager: CameraManager

    private var rootContainer: FrameLayout? = null
    private var compactRow: LinearLayout? = null
    private var expandedCol: LinearLayout? = null
    private var memoryText: TextView? = null
    private var speedText: TextView? = null
    private var detailRamText: TextView? = null
    private var detailNetText: TextView? = null
    private var detailBatText: TextView? = null
    private var torchButton: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private val speedMeter = SystemStatsHelper.NetworkSpeedMeter()
    private var isScreenOn = true
    private var isExpanded = false
    private var isHiddenByMusic = false
    private var isTorchOn = false
    private var lastMemStr = ""
    private var lastSpeedStr = ""

    private val autoCollapseRunnable = Runnable {
        if (isExpanded) collapseMenu()
    }

    private val updateRunnable = object : Runnable {
        override fun run() {
            if (isScreenOn || !Prefs.getPauseScreenOff(this@IslandOverlayService)) {
                checkMusicAndAnimate()
                if (!isHiddenByMusic) {
                    updateStats()
                }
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
                    if (isExpanded) collapseMenuImmediate()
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
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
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
        handler.removeCallbacks(autoCollapseRunnable)
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {}
        rootContainer?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        rootContainer = null
        Prefs.setEnabled(this, false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()

    private fun createPillBackground(radiusPx: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.BLACK)
            setStroke(dpToPx(1), Color.parseColor("#2A2A2E"))
        }
    }

    private fun createButtonBackground(colorHex: String): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(14).toFloat()
            setColor(Color.parseColor(colorHex))
        }
    }

    private fun createIslandView() {
        val root = FrameLayout(this).apply {
            background = createPillBackground(999f)
            elevation = dpToPx(8).toFloat()
        }

        // 1. Compact Pill Row
        val compact = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(10), 0, dpToPx(10), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val memView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
        }

        val spacer = View(this)
        val spacerParams = LinearLayout.LayoutParams(0, 1, 1f)

        val spdView = TextView(this).apply {
            setTextColor(Color.parseColor("#80CBC4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
        }

        compact.addView(memView)
        compact.addView(spacer, spacerParams)
        compact.addView(spdView)

        compact.setOnClickListener {
            if (!isExpanded) expandMenu() else collapseMenu()
        }
        compact.setOnLongClickListener {
            cycleMemoryMode()
            true
        }

        // 2. Expanded Top Spring Menu
        val expanded = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(16), dpToPx(12), dpToPx(16), dpToPx(14))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(this).apply {
            text = "POCO C85 Island"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeTv = TextView(this).apply {
            text = "Свернуть ↑"
            setTextColor(Color.parseColor("#9E9EA6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dpToPx(8), dpToPx(4), dpToPx(4), dpToPx(4))
            setOnClickListener { collapseMenu() }
        }
        headerRow.addView(titleTv)
        headerRow.addView(closeTv)

        val dRam = TextView(this).apply {
            setTextColor(Color.parseColor("#E0E0E5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dpToPx(8), 0, dpToPx(2))
        }
        val dNet = TextView(this).apply {
            setTextColor(Color.parseColor("#80CBC4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dpToPx(2), 0, dpToPx(2))
        }
        val dBat = TextView(this).apply {
            setTextColor(Color.parseColor("#A5D6A7"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dpToPx(2), 0, dpToPx(10))
        }

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val torchBtn = TextView(this).apply {
            text = "🔦 Фонарик"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            background = createButtonBackground("#1E1F26")
            setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dpToPx(8)
            }
            setOnClickListener {
                toggleTorch()
                resetAutoCollapse()
            }
        }

        val settingsBtn = TextView(this).apply {
            text = "⚙ Настройки"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            background = createButtonBackground("#1E1F26")
            setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                collapseMenuImmediate()
                val intent = Intent(this@IslandOverlayService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
        }

        actionsRow.addView(torchBtn)
        actionsRow.addView(settingsBtn)

        expanded.addView(headerRow)
        expanded.addView(dRam)
        expanded.addView(dNet)
        expanded.addView(dBat)
        expanded.addView(actionsRow)

        root.addView(compact)
        root.addView(expanded)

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

        rootContainer = root
        compactRow = compact
        expandedCol = expanded
        memoryText = memView
        speedText = spdView
        detailRamText = dRam
        detailNetText = dNet
        detailBatText = dBat
        torchButton = torchBtn
        layoutParams = params

        windowManager.addView(root, params)
    }

    private fun expandMenu() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        isExpanded = true

        compactRow?.visibility = View.GONE
        expandedCol?.visibility = View.VISIBLE
        root.background = createPillBackground(dpToPx(24).toFloat())

        params.width = dpToPx(308)
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}

        updateStats()

        root.pivotX = dpToPx(154).toFloat()
        root.pivotY = 0f
        root.scaleX = 0.65f
        root.scaleY = 0.45f
        root.translationY = -dpToPx(20).toFloat()
        root.alpha = 0.6f
        root.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(380L)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()

        resetAutoCollapse()
    }

    private fun collapseMenu() {
        val root = rootContainer ?: return
        handler.removeCallbacks(autoCollapseRunnable)
        root.pivotY = 0f
        root.animate()
            .scaleX(0.65f)
            .scaleY(0.45f)
            .translationY(-dpToPx(14).toFloat())
            .alpha(0.5f)
            .setDuration(220L)
            .setInterpolator(AnticipateInterpolator(1.1f))
            .withEndAction {
                collapseMenuImmediate()
                root.scaleX = 1f
                root.scaleY = 1f
                root.translationY = 0f
                root.alpha = 1f
            }
            .start()
    }

    private fun collapseMenuImmediate() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        handler.removeCallbacks(autoCollapseRunnable)
        isExpanded = false

        expandedCol?.visibility = View.GONE
        compactRow?.visibility = View.VISIBLE
        root.background = createPillBackground(999f)

        params.width = dpToPx(Prefs.getWidthDp(this))
        params.height = dpToPx(Prefs.getHeightDp(this))
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}
    }

    private fun resetAutoCollapse() {
        handler.removeCallbacks(autoCollapseRunnable)
        handler.postDelayed(autoCollapseRunnable, 7000L)
    }

    private fun checkMusicAndAnimate() {
        if (!Prefs.getHideOnMusic(this)) {
            if (isHiddenByMusic) {
                isHiddenByMusic = false
                showIslandWithSpring()
            }
            return
        }
        val musicActive = audioManager.isMusicActive
        if (musicActive && !isHiddenByMusic) {
            isHiddenByMusic = true
            if (isExpanded) collapseMenuImmediate()
            hideIslandWithSpring()
        } else if (!musicActive && isHiddenByMusic) {
            isHiddenByMusic = false
            showIslandWithSpring()
        }
    }

    private fun showIslandWithSpring() {
        val root = rootContainer ?: return
        root.animate().cancel()
        root.visibility = View.VISIBLE
        root.scaleX = 0.3f
        root.scaleY = 0.3f
        root.translationY = -dpToPx(36).toFloat()
        root.alpha = 0f
        root.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(420L)
            .setInterpolator(OvershootInterpolator(1.4f))
            .start()
    }

    private fun hideIslandWithSpring() {
        val root = rootContainer ?: return
        root.animate().cancel()
        root.animate()
            .scaleX(0.3f)
            .scaleY(0.3f)
            .translationY(-dpToPx(36).toFloat())
            .alpha(0f)
            .setDuration(300L)
            .setInterpolator(AnticipateInterpolator(1.4f))
            .withEndAction {
                root.visibility = View.GONE
            }
            .start()
    }

    private fun cycleMemoryMode() {
        val next = when (Prefs.getMemoryMode(this)) {
            Prefs.MODE_RAM -> Prefs.MODE_STORAGE
            Prefs.MODE_STORAGE -> Prefs.MODE_BOTH
            else -> Prefs.MODE_RAM
        }
        Prefs.setMemoryMode(this, next)
        lastMemStr = ""
        updateStats()
    }

    private fun toggleTorch() {
        try {
            val camId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            isTorchOn = !isTorchOn
            cameraManager.setTorchMode(camId, isTorchOn)
            torchButton?.text = if (isTorchOn) "🔦 Выкл. фонарик" else "🔦 Фонарик"
            torchButton?.background = createButtonBackground(if (isTorchOn) "#334D45" else "#1E1F26")
        } catch (_: Exception) {}
    }

    private fun applyLayoutSettings() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        if (!isExpanded) {
            params.width = dpToPx(Prefs.getWidthDp(this))
            params.height = dpToPx(Prefs.getHeightDp(this))
        }
        params.x = dpToPx(Prefs.getOffsetXDp(this))
        params.y = dpToPx(Prefs.getOffsetYDp(this))
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}
    }

    private fun updateStats() {
        val memMode = Prefs.getMemoryMode(this)
        val memStr = SystemStatsHelper.getMemoryDisplay(this, memMode)
        val speedSample = speedMeter.sampleFormatted()
        val bat = SystemStatsHelper.getBatteryState(this)
        val chargeTag = if (Prefs.getShowCharging(this) && bat.isCharging) " ⚡" else ""
        val spdStr = "↓ $speedSample$chargeTag"

        if (memStr != lastMemStr) {
            memoryText?.text = memStr
            lastMemStr = memStr
        }
        if (spdStr != lastSpeedStr) {
            speedText?.text = spdStr
            lastSpeedStr = spdStr
        }

        if (isExpanded) {
            detailRamText?.text = "ОЗУ: ${SystemStatsHelper.getRamDetailedString(this)}  •  ПЗУ: ${SystemStatsHelper.getFreeStorageString()}"
            detailNetText?.text = "Сеть: ↓ $speedSample"
            val batStatus = if (bat.isCharging) "Зарядка ⚡" else "От батареи"
            detailBatText?.text = "Батарея: ${bat.percent}% ($batStatus, ${bat.tempC}°C)"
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
