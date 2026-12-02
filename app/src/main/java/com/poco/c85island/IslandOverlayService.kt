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
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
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

    private var weatherCardView: LinearLayout? = null
    private var weatherTempTv: TextView? = null
    private var weatherDescTv: TextView? = null

    private var torchRowView: LinearLayout? = null
    private var torchPill: TextView? = null
    private var torchLabel: TextView? = null

    private var vpnRowView: LinearLayout? = null
    private var vpnPill: TextView? = null
    private var vpnLabel: TextView? = null

    private var stopwatchRowView: LinearLayout? = null
    private var stopwatchPill: TextView? = null
    private var stopwatchLabel: TextView? = null

    private var statsFooterText: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private val speedMeter = SystemStatsHelper.NetworkSpeedMeter()
    private var isScreenOn = true
    private var isExpanded = false
    private var isHiddenByBusy = false
    private var isSystemTorchOn = false
    private var isSelfTogglingTorch = false
    private var lastMemStr = ""
    private var lastSpeedStr = ""

    private var vpnConnectedSinceMs: Long = 0L
    private var wasVpnActive = false

    private var swRunning = false
    private var swStartMs = 0L
    private var swAccumulatedMs = 0L

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            isSystemTorchOn = enabled
            updateTorchUi()
            if (!isSelfTogglingTorch) {
                handler.post { checkBusyAndAnimate() }
            }
            isSelfTogglingTorch = false
        }
    }

    private val updateRunnable = object : Runnable {
        override fun run() {
            try {
                if (isScreenOn || !Prefs.getPauseScreenOff(this@IslandOverlayService)) {
                    checkBusyAndAnimate()
                    if (!isHiddenByBusy) {
                        updateStats()
                    }
                }
            } catch (e: Exception) {
                AppLogger.error(this@IslandOverlayService, "Loop", "Update error", e)
            }
            val interval = if (isExpanded) 1000L else Prefs.getUpdateIntervalMs(this@IslandOverlayService)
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
        AppLogger.installCrashHandler(this)
        AppLogger.log(this, "Service", "IslandOverlayService onCreate")

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
        startForeground(NOTIF_ID, createNotification())

        try {
            cameraManager.registerTorchCallback(torchCallback, handler)
        } catch (e: Exception) {
            AppLogger.error(this, "Service", "TorchCallback register failed", e)
        }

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
            AppLogger.log(this, "Service", "Settings updated")
            applyLayoutSettings()
            applyModuleVisibility()
            refreshWeatherCard(force = true)
            handler.removeCallbacks(updateRunnable)
            handler.post(updateRunnable)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        AppLogger.log(this, "Service", "IslandOverlayService onDestroy")
        handler.removeCallbacks(updateRunnable)
        try {
            cameraManager.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {}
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

    private fun createCardBackground(radiusPx: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.BLACK)
            setStroke(dpToPx(1), Color.parseColor("#242428"))
        }
    }

    private fun createWeatherCardBackground(): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(18).toFloat()
            setColor(Color.parseColor("#131926"))
            setStroke(dpToPx(1), Color.parseColor("#27334A"))
        }
    }

    private fun createPillColor(hex: String): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(Color.parseColor(hex))
        }
    }

    private fun createIslandView() {
        val root = FrameLayout(this).apply {
            background = createCardBackground(999f)
            elevation = dpToPx(10).toFloat()
            setOnTouchListener { _, event ->
                if (isExpanded && event.action == MotionEvent.ACTION_OUTSIDE) {
                    collapseMenu()
                    true
                } else {
                    false
                }
            }
        }

        // 1. Compact Pill Row
        val compact = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(9), 0, dpToPx(9), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val memView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        }

        val spacer = View(this)
        val spacerParams = LinearLayout.LayoutParams(0, 1, 1f)

        val spdView = TextView(this).apply {
            setTextColor(Color.parseColor("#80CBC4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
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

        // 2. Expanded Menu
        val expanded = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(16), dpToPx(16), dpToPx(16), dpToPx(12))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Big Weather Card
        val weatherCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = createWeatherCardBackground()
            setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dpToPx(12)
            }
            setOnClickListener {
                collapseMenuImmediate()
                WeatherHelper.openYandexWeather(this@IslandOverlayService)
            }
        }
        val wTemp = TextView(this).apply {
            text = "🌤 --°"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 0, dpToPx(12), 0)
        }
        val wDesc = TextView(this).apply {
            text = "${Prefs.getCity(this@IslandOverlayService)} • Загрузка...\\nОткрыть Яндекс Погоду ↗"
            setTextColor(Color.parseColor("#C5D1E6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        weatherCard.addView(wTemp)
        weatherCard.addView(wDesc)

        // Row 1: Orange pill (Фонарик)
        val rowTorch = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(10))
        }
        val tPill = TextView(this).apply {
            text = "🔦"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = createPillColor("#FF9800")
            layoutParams = LinearLayout.LayoutParams(dpToPx(72), dpToPx(34))
        }
        val tLabel = TextView(this).apply {
            text = "Фонарик: Выкл"
            setTextColor(Color.parseColor("#D8D8E0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dpToPx(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        rowTorch.addView(tPill)
        rowTorch.addView(tLabel)
        rowTorch.setOnClickListener { toggleTorch() }

        // Row 2: Blue/Green pill (VPN + timer)
        val rowVpn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(10))
        }
        val vPill = TextView(this).apply {
            text = "🛡"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = createPillColor("#263238")
            layoutParams = LinearLayout.LayoutParams(dpToPx(72), dpToPx(34))
        }
        val vLabel = TextView(this).apply {
            text = "VPN: Выкл"
            setTextColor(Color.parseColor("#D8D8E0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dpToPx(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        rowVpn.addView(vPill)
        rowVpn.addView(vLabel)
        rowVpn.setOnClickListener {
            collapseMenuImmediate()
            VpnHelper.openConfiguredVpn(this@IslandOverlayService)
        }

        // Row 3: Teal pill (Секундомер)
        val rowSw = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(10))
        }
        val sPill = TextView(this).apply {
            text = "⏱"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = createPillColor("#1E2D2F")
            layoutParams = LinearLayout.LayoutParams(dpToPx(72), dpToPx(34))
        }
        val sLabel = TextView(this).apply {
            text = "Таймер: 00:00"
            setTextColor(Color.parseColor("#D8D8E0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dpToPx(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        rowSw.addView(sPill)
        rowSw.addView(sLabel)
        rowSw.setOnClickListener { toggleStopwatch() }
        rowSw.setOnLongClickListener {
            resetStopwatch()
            true
        }

        // Bottom row: stats on left + Gear icon bottom-right
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val footerStats = TextView(this).apply {
            setTextColor(Color.parseColor("#8E8E98"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val gearBtn = TextView(this).apply {
            text = "⚙"
            setTextColor(Color.parseColor("#8E8E98"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setPadding(dpToPx(10), dpToPx(2), dpToPx(4), dpToPx(2))
            setOnClickListener {
                collapseMenuImmediate()
                val intent = Intent(this@IslandOverlayService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
        }
        bottomRow.addView(footerStats)
        bottomRow.addView(gearBtn)

        expanded.addView(weatherCard)
        expanded.addView(rowTorch)
        expanded.addView(rowVpn)
        expanded.addView(rowSw)
        expanded.addView(bottomRow)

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

        weatherCardView = weatherCard
        weatherTempTv = wTemp
        weatherDescTv = wDesc

        torchRowView = rowTorch
        torchPill = tPill
        torchLabel = tLabel

        vpnRowView = rowVpn
        vpnPill = vPill
        vpnLabel = vLabel

        stopwatchRowView = rowSw
        stopwatchPill = sPill
        stopwatchLabel = sLabel

        statsFooterText = footerStats
        layoutParams = params

        updateTorchUi()
        applyModuleVisibility()
        try {
            windowManager.addView(root, params)
        } catch (e: Exception) {
            AppLogger.error(this, "Overlay", "addView failed", e)
        }
    }

    private fun applyModuleVisibility() {
        weatherCardView?.visibility = if (Prefs.getShowWeatherCard(this)) View.VISIBLE else View.GONE
        torchRowView?.visibility = if (Prefs.getShowTorchBtn(this)) View.VISIBLE else View.GONE
        vpnRowView?.visibility = if (Prefs.getShowVpnBtn(this)) View.VISIBLE else View.GONE
        stopwatchRowView?.visibility = if (Prefs.getShowStopwatchBtn(this)) View.VISIBLE else View.GONE
    }

    private fun refreshWeatherCard(force: Boolean = false) {
        if (!Prefs.getShowWeatherCard(this)) return
        WeatherHelper.fetchWeather(this, force) { info ->
            if (info != null) {
                weatherTempTv?.text = "${info.emoji} ${info.tempC}°"
                weatherDescTv?.text = "${info.city} • ${info.conditionText}, ${info.windMs} м/с\\nОткрыть Яндекс Погоду ↗"
            }
        }
    }

    private fun expandMenu() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        isExpanded = true

        applyModuleVisibility()
        compactRow?.visibility = View.GONE
        expandedCol?.visibility = View.VISIBLE
        root.background = createCardBackground(dpToPx(26).toFloat())

        params.width = dpToPx(308)
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        params.y = dpToPx(Prefs.getOffsetYDp(this) + 52)
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}

        updateStats()
        refreshWeatherCard(force = false)

        handler.removeCallbacks(updateRunnable)
        handler.post(updateRunnable)

        root.pivotX = dpToPx(154).toFloat()
        root.pivotY = 0f
        root.scaleX = 0.65f
        root.scaleY = 0.45f
        root.translationY = -dpToPx(24).toFloat()
        root.alpha = 0.6f
        root.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(380L)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()
    }

    private fun collapseMenu() {
        val root = rootContainer ?: return
        root.pivotY = 0f
        root.animate()
            .scaleX(0.65f)
            .scaleY(0.45f)
            .translationY(-dpToPx(18).toFloat())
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
        isExpanded = false

        expandedCol?.visibility = View.GONE
        compactRow?.visibility = View.VISIBLE
        root.background = createCardBackground(999f)

        params.width = dpToPx(Prefs.getWidthDp(this))
        params.height = dpToPx(Prefs.getHeightDp(this))
        params.y = dpToPx(Prefs.getOffsetYDp(this))
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}
    }

    private fun isBuiltInBusy(): Boolean {
        val music = audioManager.isMusicActive
        val call = audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audioManager.mode == AudioManager.MODE_RINGTONE
        val torch = isSystemTorchOn
        return music || call || torch
    }

    private fun checkBusyAndAnimate() {
        if (!Prefs.getAutoHideBusy(this)) {
            if (isHiddenByBusy) {
                isHiddenByBusy = false
                showIslandWithSpring()
            }
            return
        }
        val busy = isBuiltInBusy()
        if (busy && !isHiddenByBusy) {
            isHiddenByBusy = true
            if (isExpanded) collapseMenuImmediate()
            hideIslandWithSpring()
        } else if (!busy && isHiddenByBusy) {
            isHiddenByBusy = false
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
            isSelfTogglingTorch = true
            cameraManager.setTorchMode(camId, !isSystemTorchOn)
        } catch (e: Exception) {
            AppLogger.error(this, "Torch", "Toggle failed", e)
        }
    }

    private fun toggleStopwatch() {
        if (swRunning) {
            swAccumulatedMs += SystemClock.elapsedRealtime() - swStartMs
            swRunning = false
        } else {
            swStartMs = SystemClock.elapsedRealtime()
            swRunning = true
        }
        updateStopwatchUi()
    }

    private fun resetStopwatch() {
        swRunning = false
        swAccumulatedMs = 0L
        swStartMs = 0L
        updateStopwatchUi()
    }

    private fun updateTorchUi() {
        torchPill?.background = createPillColor(if (isSystemTorchOn) "#FF9800" else "#3A2B18")
        torchLabel?.text = if (isSystemTorchOn) "Фонарик: Вкл" else "Фонарик: Выкл"
    }

    private fun updateStopwatchUi() {
        val elapsed = if (swRunning) {
            swAccumulatedMs + (SystemClock.elapsedRealtime() - swStartMs)
        } else {
            swAccumulatedMs
        }
        stopwatchPill?.background = createPillColor(if (swRunning) "#00BFA5" else "#1E2D2F")
        stopwatchLabel?.text = if (swRunning) {
            "Секундомер: ${SystemStatsHelper.formatDuration(elapsed)}"
        } else if (elapsed > 0L) {
            "Пауза: ${SystemStatsHelper.formatDuration(elapsed)} (удерж. — сброс)"
        } else {
            "Секундомер: 00:00"
        }
    }

    private fun updateVpnUi() {
        val active = VpnHelper.isVpnActive(this)
        if (active && !wasVpnActive) {
            vpnConnectedSinceMs = SystemClock.elapsedRealtime()
            wasVpnActive = true
            AppLogger.log(this, "VPN", "VPN connected")
        } else if (!active && wasVpnActive) {
            wasVpnActive = false
            vpnConnectedSinceMs = 0L
            AppLogger.log(this, "VPN", "VPN disconnected")
        }
        if (isExpanded) {
            if (active) {
                val uptime = SystemClock.elapsedRealtime() - vpnConnectedSinceMs
                vpnPill?.background = createPillColor("#2E7D32")
                vpnLabel?.text = "VPN: Вкл • ${SystemStatsHelper.formatDuration(uptime)}"
            } else {
                vpnPill?.background = createPillColor("#263238")
                vpnLabel?.text = "VPN: Выкл (открыть)"
            }
        }
    }

    private fun applyLayoutSettings() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        if (!isExpanded) {
            params.width = dpToPx(Prefs.getWidthDp(this))
            params.height = dpToPx(Prefs.getHeightDp(this))
            params.y = dpToPx(Prefs.getOffsetYDp(this))
        } else {
            params.y = dpToPx(Prefs.getOffsetYDp(this) + 52)
        }
        params.x = dpToPx(Prefs.getOffsetXDp(this))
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
        val spdStr = "$speedSample$chargeTag"

        if (memStr != lastMemStr) {
            memoryText?.text = memStr
            lastMemStr = memStr
        }
        if (spdStr != lastSpeedStr) {
            speedText?.text = spdStr
            lastSpeedStr = spdStr
        }

        updateVpnUi()
        if (isExpanded) {
            updateStopwatchUi()
            statsFooterText?.text = "ОЗУ ${SystemStatsHelper.getRamDetailedString(this)} • ${bat.percent}%"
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
