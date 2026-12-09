package com.poco.c85island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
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
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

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
    private var cardBgDrawable: GradientDrawable? = null

    private var compactRow: LinearLayout? = null
    private var expandedCol: LinearLayout? = null
    private var bankMenuCol: LinearLayout? = null
    private var bankListContainer: LinearLayout? = null

    private var memoryText: TextView? = null
    private var speedText: TextView? = null

    private var weatherCardView: LinearLayout? = null
    private var weatherTempTv: TextView? = null
    private var weatherDescTv: TextView? = null

    private var torchRowView: LinearLayout? = null
    private var torchLabel: TextView? = null

    private var vpnRowView: LinearLayout? = null
    private var vpnLabel: TextView? = null

    private var bankRowView: LinearLayout? = null
    private var bankLabel: TextView? = null

    private var quickAccessSection: LinearLayout? = null
    private var quickAccessList: LinearLayout? = null

    private var statsFooterText: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private val speedMeter = SystemStatsHelper.NetworkSpeedMeter()
    private var isScreenOn = true
    private var isExpanded = false
    private var isBankMenuOpen = false
    private var isHiddenByBusy = false
    private var isSystemTorchOn = false
    private var isSelfTogglingTorch = false
    private var lastMemStr = ""
    private var lastSpeedStr = ""
    private var lastWeatherCity = ""

    private var vpnConnectedSinceMs: Long = 0L
    private var wasVpnActive = false

    private var morphAnimator: ValueAnimator? = null
    private val fluidExpandInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    private val fluidCollapseInterpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)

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

        lastWeatherCity = Prefs.getCity(this)
        createIslandView()
        Prefs.setEnabled(this, true)
        speedMeter.reset()
        handler.post(updateRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_UPDATE_SETTINGS) {
            applyLayoutSettings()
            applyModuleVisibility()
            updateBankUi()
            populateQuickAccessTiles()
            val curCity = Prefs.getCity(this)
            if (curCity != lastWeatherCity) {
                lastWeatherCity = curCity
                refreshWeatherCard(force = true)
            }
            handler.removeCallbacks(updateRunnable)
            handler.post(updateRunnable)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        AppLogger.log(this, "Service", "IslandOverlayService onDestroy")
        morphAnimator?.cancel()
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

    private fun withAlpha(baseColor: Int, alpha01: Float): Int {
        val a = (255 * alpha01.coerceIn(0f, 1f)).toInt()
        return Color.argb(a, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
    }

    private fun parseHexSafe(hex: String, fallback: Int = Color.parseColor("#1A2233")): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            fallback
        }
    }

    private fun createIslandBackground(radiusPx: Float, glassMenu: Boolean = false): GradientDrawable {
        val baseAlpha = Prefs.getIslandAlphaPercent(this) / 100f
        val tintColor = parseHexSafe(Prefs.getIslandTintHex(this), Color.BLACK)
        val topFade = Prefs.getTopFadeTransparent(this)

        return if (glassMenu) {
            val menuAlpha = (baseAlpha * 0.86f).coerceIn(0.28f, 0.88f)
            val topColor = if (topFade) withAlpha(tintColor, menuAlpha * 0.42f) else withAlpha(tintColor, menuAlpha * 0.78f)
            val midColor = if (topFade) withAlpha(tintColor, menuAlpha * 0.78f) else withAlpha(tintColor, menuAlpha * 0.88f)
            val bottomColor = withAlpha(Color.BLACK, menuAlpha)
            val glassBorder = Color.argb((76 * baseAlpha.coerceAtLeast(0.45f)).toInt(), 255, 255, 255)

            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(topColor, midColor, bottomColor)
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setStroke(dpToPx(1), glassBorder)
            }
        } else {
            val topColor = if (topFade) withAlpha(tintColor, baseAlpha * 0.40f) else withAlpha(tintColor, baseAlpha)
            val midColor = if (topFade) withAlpha(tintColor, baseAlpha * 0.88f) else withAlpha(tintColor, baseAlpha)
            val bottomColor = withAlpha(Color.BLACK, baseAlpha)
            val strokeColor = withAlpha(Color.parseColor("#2A2D36"), baseAlpha.coerceAtLeast(0.35f))

            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(topColor, midColor, bottomColor)
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setStroke(dpToPx(1), strokeColor)
            }
        }
    }

    private fun createWeatherCardBackground(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(145, 18, 22, 34),
                Color.argb(180, 9, 11, 18)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(18).toFloat()
            setStroke(dpToPx(1), Color.argb(52, 255, 255, 255))
        }
    }

    private fun createMenuTileBackground(fillColor: Int, borderColor: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                withAlpha(fillColor, 0.74f),
                withAlpha(fillColor, 0.90f)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(16).toFloat()
            setStroke(dpToPx(1), borderColor)
        }
    }

    private fun createBankItemBackground(): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(16).toFloat()
            setColor(Color.argb(195, 13, 15, 20))
            setStroke(dpToPx(1), Color.argb(52, 255, 255, 255))
        }
    }

    private fun createBackChipBackground(): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(Color.argb(180, 22, 26, 36))
            setStroke(dpToPx(1), Color.argb(50, 255, 255, 255))
        }
    }

    private fun createActionTile(
        drawableRes: Int,
        initialTitle: String,
        fillHex: String,
        borderColor: Int,
        onClick: () -> Unit
    ): Pair<LinearLayout, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = createMenuTileBackground(Color.parseColor(fillHex), borderColor)
            setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dpToPx(8)
            }
            setOnClickListener { onClick() }
        }
        val icon = ImageView(this).apply {
            setImageResource(drawableRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dpToPx(22), dpToPx(22)).apply {
                marginEnd = dpToPx(12)
            }
        }
        val label = TextView(this).apply {
            text = initialTitle
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(icon)
        row.addView(label)
        return row to label
    }

    private fun createIslandView() {
        val compactRadius = dpToPx(Prefs.getHeightDp(this)) / 2f
        val bg = createIslandBackground(compactRadius, glassMenu = false)
        cardBgDrawable = bg

        val root = FrameLayout(this).apply {
            background = bg
            elevation = dpToPx(12).toFloat()
            clipToOutline = true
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
            setPadding(dpToPx(10), 0, dpToPx(10), 0)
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

        // 2. Expanded Glass Menu
        val expanded = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(12))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Weather Card
        val weatherCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = createWeatherCardBackground()
            setPadding(dpToPx(14), dpToPx(11), dpToPx(14), dpToPx(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dpToPx(10)
            }
            setOnClickListener {
                collapseMenuImmediate()
                WeatherHelper.openYandexWeather(this@IslandOverlayService)
            }
        }
        val wIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_island_weather)
            layoutParams = LinearLayout.LayoutParams(dpToPx(26), dpToPx(26)).apply {
                marginEnd = dpToPx(8)
            }
        }
        val wTemp = TextView(this).apply {
            text = "--°"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 0, dpToPx(12), 0)
        }
        val wDesc = TextView(this).apply {
            text = "${Prefs.getCity(this@IslandOverlayService)} • Загрузка...\nОткрыть Яндекс Погоду"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        weatherCard.addView(wIcon)
        weatherCard.addView(wTemp)
        weatherCard.addView(wDesc)

        // Tiles (плашки) without bright pills
        val (rowTorch, tLabel) = createActionTile(
            drawableRes = R.drawable.emoji_flashlight,
            initialTitle = "Фонарик: Выкл",
            fillHex = "#16120B",
            borderColor = Color.argb(85, 245, 158, 11),
            onClick = { toggleTorch() }
        )

        val (rowVpn, vLabel) = createActionTile(
            drawableRes = R.drawable.emoji_vpn,
            initialTitle = "VPN: Выкл",
            fillHex = "#0C111B",
            borderColor = Color.argb(80, 100, 116, 139),
            onClick = {
                collapseMenuImmediate()
                VpnHelper.openConfiguredVpn(this@IslandOverlayService)
            }
        )

        val (rowBank, bLabel) = createActionTile(
            drawableRes = R.drawable.emoji_bank,
            initialTitle = "Банк",
            fillHex = "#0A1224",
            borderColor = Color.argb(95, 59, 130, 246),
            onClick = { handleBankButtonClick() }
        )

        // Quick Access ("Быстрый доступ", max 3 apps)
        val qaSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dpToPx(2)
            }
        }
        val qaHeader = TextView(this).apply {
            text = "БЫСТРЫЙ ДОСТУП"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(dpToPx(4), dpToPx(2), 0, dpToPx(6))
        }
        val qaList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        qaSection.addView(qaHeader)
        qaSection.addView(qaList)

        // Bottom row: stats + gear
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(4), dpToPx(4), 0, 0)
        }
        val footerStats = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val gearBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_island_gear)
            setPadding(dpToPx(8), dpToPx(4), dpToPx(2), dpToPx(4))
            layoutParams = LinearLayout.LayoutParams(dpToPx(34), dpToPx(32))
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
        expanded.addView(rowBank)
        expanded.addView(qaSection)
        expanded.addView(bottomRow)

        // 3. Multi-Bank Chooser Panel
        val bankMenu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(16), dpToPx(14), dpToPx(16), dpToPx(14))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val bankHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(10))
        }
        val bankTitle = TextView(this).apply {
            text = "Выберите банк"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val backBtn = TextView(this).apply {
            text = "← Назад"
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = createBackChipBackground()
            setPadding(dpToPx(12), dpToPx(6), dpToPx(12), dpToPx(6))
            setOnClickListener { switchFromBankMenuToMain() }
        }
        bankHeader.addView(bankTitle)
        bankHeader.addView(backBtn)

        val bankScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            isVerticalScrollBarEnabled = false
        }
        val bankList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        bankScroll.addView(bankList)

        bankMenu.addView(bankHeader)
        bankMenu.addView(bankScroll)

        root.addView(compact)
        root.addView(expanded)
        root.addView(bankMenu)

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
        bankMenuCol = bankMenu
        bankListContainer = bankList

        memoryText = memView
        speedText = spdView

        weatherCardView = weatherCard
        weatherTempTv = wTemp
        weatherDescTv = wDesc

        torchRowView = rowTorch
        torchLabel = tLabel

        vpnRowView = rowVpn
        vpnLabel = vLabel

        bankRowView = rowBank
        bankLabel = bLabel

        quickAccessSection = qaSection
        quickAccessList = qaList

        statsFooterText = footerStats
        layoutParams = params

        updateTorchUi()
        updateBankUi()
        populateQuickAccessTiles()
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
        bankRowView?.visibility = if (Prefs.getShowBankBtn(this)) View.VISIBLE else View.GONE
        val hasQuickApps = Prefs.getQuickAccessApps(this).isNotEmpty()
        quickAccessSection?.visibility = if (Prefs.getShowQuickAccess(this) && hasQuickApps) View.VISIBLE else View.GONE
    }

    private fun populateQuickAccessTiles() {
        val list = quickAccessList ?: return
        list.removeAllViews()

        val enabled = Prefs.getShowQuickAccess(this)
        val entries = Prefs.getQuickAccessApps(this)
        if (!enabled || entries.isEmpty()) {
            quickAccessSection?.visibility = View.GONE
            return
        }
        quickAccessSection?.visibility = View.VISIBLE

        entries.take(Prefs.MAX_QUICK_ACCESS).forEach { entry ->
            val (label, icon) = BankHelper.getAppLabelAndIcon(this, entry.packageName)
            val baseColor = if (entry.customColorHex.isNotBlank()) {
                parseHexSafe(entry.customColorHex, BankHelper.extractVibrantColorFromIcon(icon))
            } else {
                BankHelper.extractVibrantColorFromIcon(icon)
            }
            val darkFill = BankHelper.toDarkTileTint(baseColor)
            val border = BankHelper.toTileBorderColor(baseColor)

            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = createMenuTileBackground(darkFill, border)
                setPadding(dpToPx(12), dpToPx(9), dpToPx(12), dpToPx(9))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dpToPx(8)
                }
                setOnClickListener {
                    collapseMenuImmediate()
                    if (!BankHelper.openBankApp(this@IslandOverlayService, entry.packageName)) {
                        Toast.makeText(this@IslandOverlayService, "Не удалось открыть $label", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            val iconView = ImageView(this).apply {
                if (icon != null) {
                    setImageDrawable(icon)
                } else {
                    setImageResource(R.drawable.ic_island_gear)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dpToPx(24), dpToPx(24)).apply {
                    marginEnd = dpToPx(12)
                }
            }

            val nameTv = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#F1F5F9"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            tile.addView(iconView)
            tile.addView(nameTv)
            list.addView(tile)
        }
    }

    private fun refreshWeatherCard(force: Boolean = false) {
        if (!Prefs.getShowWeatherCard(this)) return
        WeatherHelper.fetchWeather(this, force) { info ->
            if (info != null) {
                weatherTempTv?.text = "${info.tempC}°"
                weatherDescTv?.text = "${info.city} • ${info.conditionText}, ${info.windMs} м/с\nОткрыть Яндекс Погоду"
            }
        }
    }

    private fun handleBankButtonClick() {
        if (Prefs.getBankMultiMode(this)) {
            openBankChooserMenu()
            return
        }

        val configuredPkg = Prefs.getBankPackage(this)
        if (configuredPkg.isNotBlank()) {
            collapseMenuImmediate()
            if (!BankHelper.openBankApp(this, configuredPkg)) {
                Toast.makeText(this, "Не удалось открыть выбранное приложение", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val banks = BankHelper.findInstalledBankApps(this)
        if (banks.size == 1) {
            Prefs.setBankPackage(this, banks[0].packageName)
            collapseMenuImmediate()
            BankHelper.openBankApp(this, banks[0].packageName)
        } else if (banks.size > 1) {
            openBankChooserMenu()
        } else {
            collapseMenuImmediate()
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            Toast.makeText(this, "Выберите приложение для кнопки «Банк» в настройках", Toast.LENGTH_SHORT).show()
        }
    }

    private fun populateBankChooserList() {
        val list = bankListContainer ?: return
        list.removeAllViews()

        val banks = BankHelper.findInstalledBankApps(this).toMutableList()
        val configuredPkg = Prefs.getBankPackage(this)
        if (configuredPkg.isNotBlank() && banks.none { it.packageName == configuredPkg }) {
            val allApps = BankHelper.findAllLaunchableApps(this)
            allApps.firstOrNull { it.packageName == configuredPkg }?.let { banks.add(0, it) }
        }

        if (banks.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Приложения с «bank» в пакете не найдены. Назначьте любое приложение в настройках."
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dpToPx(8), dpToPx(12), dpToPx(8), dpToPx(12))
            }
            list.addView(emptyTv)
            return
        }

        banks.forEach { bank ->
            val itemRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = createBankItemBackground()
                setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dpToPx(8)
                }
                setOnClickListener {
                    collapseMenuImmediate()
                    BankHelper.openBankApp(this@IslandOverlayService, bank.packageName)
                }
            }

            val iconView = ImageView(this).apply {
                if (bank.icon != null) {
                    setImageDrawable(bank.icon)
                } else {
                    setImageResource(R.drawable.emoji_bank)
                }
                layoutParams = LinearLayout.LayoutParams(dpToPx(28), dpToPx(28)).apply {
                    marginEnd = dpToPx(12)
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val nameTv = TextView(this).apply {
                text = bank.label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                maxLines = 1
            }
            val pkgTv = TextView(this).apply {
                text = bank.packageName
                setTextColor(Color.parseColor("#7C8DB0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                maxLines = 1
            }
            textCol.addView(nameTv)
            textCol.addView(pkgTv)

            itemRow.addView(iconView)
            itemRow.addView(textCol)
            list.addView(itemRow)
        }
    }

    private fun openBankChooserMenu() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        val mainCol = expandedCol ?: return
        val bankCol = bankMenuCol ?: return

        isBankMenuOpen = true
        populateBankChooserList()

        val targetW = dpToPx(312)
        bankCol.measure(
            View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dpToPx(320), View.MeasureSpec.AT_MOST)
        )
        val targetH = bankCol.measuredHeight.coerceIn(dpToPx(120), dpToPx(320))
        val startH = root.height.coerceAtLeast(dpToPx(80))

        mainCol.animate().cancel()
        bankCol.animate().cancel()
        morphAnimator?.cancel()

        mainCol.visibility = View.GONE
        bankCol.visibility = View.VISIBLE
        bankCol.alpha = 0f
        bankCol.translationY = -dpToPx(8).toFloat()

        morphAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280L
            interpolator = fluidExpandInterpolator
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                params.height = (startH + (targetH - startH) * t).toInt()
                bankCol.alpha = t
                bankCol.translationY = -dpToPx(8) * (1f - t)
                try {
                    if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
                } catch (_: Exception) {}
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    params.height = targetH
                    bankCol.alpha = 1f
                    bankCol.translationY = 0f
                    try {
                        if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
                    } catch (_: Exception) {}
                }
            })
            start()
        }
    }

    private fun switchFromBankMenuToMain() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        val mainCol = expandedCol ?: return
        val bankCol = bankMenuCol ?: return

        isBankMenuOpen = false
        val targetW = dpToPx(312)
        mainCol.measure(
            View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val targetH = mainCol.measuredHeight.coerceAtLeast(dpToPx(140))
        val startH = root.height.coerceAtLeast(dpToPx(120))

        morphAnimator?.cancel()
        bankCol.visibility = View.GONE
        mainCol.visibility = View.VISIBLE
        mainCol.alpha = 0f
        mainCol.translationY = -dpToPx(6).toFloat()

        morphAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260L
            interpolator = fluidExpandInterpolator
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                params.height = (startH + (targetH - startH) * t).toInt()
                mainCol.alpha = t
                mainCol.translationY = -dpToPx(6) * (1f - t)
                try {
                    if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
                } catch (_: Exception) {}
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    params.height = WindowManager.LayoutParams.WRAP_CONTENT
                    mainCol.alpha = 1f
                    mainCol.translationY = 0f
                    try {
                        if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
                    } catch (_: Exception) {}
                }
            })
            start()
        }
    }

    private fun expandMenu() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        val mainCol = expandedCol ?: return
        val compact = compactRow ?: return

        morphAnimator?.cancel()
        isExpanded = true
        isBankMenuOpen = false
        bankMenuCol?.visibility = View.GONE

        populateQuickAccessTiles()
        applyModuleVisibility()
        updateBankUi()
        updateTorchUi()
        updateStats()
        refreshWeatherCard(force = false)

        val startW = dpToPx(Prefs.getWidthDp(this))
        val startH = dpToPx(Prefs.getHeightDp(this))
        val startY = dpToPx(Prefs.getOffsetYDp(this))
        val startRadius = startH / 2f

        val targetW = dpToPx(312)
        mainCol.measure(
            View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val targetH = mainCol.measuredHeight.coerceAtLeast(dpToPx(140))
        val targetY = dpToPx(Prefs.getOffsetYDp(this) + 48)
        val targetRadius = dpToPx(26).toFloat()

        val bg = createIslandBackground(startRadius, glassMenu = true)
        cardBgDrawable = bg
        root.background = bg
        root.alpha = 0.25f

        mainCol.visibility = View.VISIBLE
        mainCol.alpha = 0f
        mainCol.translationY = -dpToPx(10).toFloat()

        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (windowManager.isCrossWindowBlurEnabled) {
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    params.blurBehindRadius = dpToPx(22)
                }
            } catch (_: Exception) {}
        }

        handler.removeCallbacks(updateRunnable)
        handler.post(updateRunnable)

        morphAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 340L
            interpolator = fluidExpandInterpolator
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                params.width = (startW + (targetW - startW) * t).toInt()
                params.height = (startH + (targetH - startH) * t).toInt()
                params.y = (startY + (targetY - startY) * t).toInt()

                val curRadius = startRadius + (targetRadius - startRadius) * t
                bg.cornerRadius = curRadius
                root.alpha = 0.25f + 0.75f * t

                compact.alpha = (1f - t * 3.5f).coerceIn(0f, 1f)
                val contentAlpha = ((t - 0.16f) / 0.84f).coerceIn(0f, 1f)
                mainCol.alpha = contentAlpha
                mainCol.translationY = -dpToPx(10) * (1f - contentAlpha)

                try {
                    if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
                } catch (_: Exception) {}
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    compact.visibility = View.GONE
                    compact.alpha = 1f
                    root.alpha = 1f
                    mainCol.alpha = 1f
                    mainCol.translationY = 0f
                    params.width = targetW
                    params.height = WindowManager.LayoutParams.WRAP_CONTENT
                    params.y = targetY
                    bg.cornerRadius = targetRadius
                    try {
                        if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
                    } catch (_: Exception) {}
                }
            })
            start()
        }
    }

    private fun collapseMenu() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        val compact = compactRow ?: return
        val activePanel = if (isBankMenuOpen) bankMenuCol else expandedCol

        morphAnimator?.cancel()

        val startW = root.width.coerceAtLeast(dpToPx(312))
        val startH = root.height.coerceAtLeast(dpToPx(120))
        val startY = params.y
        val startRadius = dpToPx(26).toFloat()

        val targetW = dpToPx(Prefs.getWidthDp(this))
        val targetH = dpToPx(Prefs.getHeightDp(this))
        val targetY = dpToPx(Prefs.getOffsetYDp(this))
        val targetRadius = targetH / 2f

        val bg = cardBgDrawable ?: createIslandBackground(startRadius, glassMenu = true)
        cardBgDrawable = bg

        compact.visibility = View.VISIBLE
        compact.alpha = 0f

        morphAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 250L
            interpolator = fluidCollapseInterpolator
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                params.width = (startW + (targetW - startW) * t).toInt()
                params.height = (startH + (targetH - startH) * t).toInt()
                params.y = (startY + (targetY - startY) * t).toInt()

                val curRadius = startRadius + (targetRadius - startRadius) * t
                bg.cornerRadius = curRadius

                activePanel?.alpha = (1f - t * 2.4f).coerceIn(0f, 1f)
                compact.alpha = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)

                try {
                    if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
                } catch (_: Exception) {}
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    collapseMenuImmediate()
                }
            })
            start()
        }
    }

    private fun collapseMenuImmediate() {
        morphAnimator?.cancel()
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        isExpanded = false
        isBankMenuOpen = false

        expandedCol?.visibility = View.GONE
        expandedCol?.alpha = 1f
        expandedCol?.translationY = 0f

        bankMenuCol?.visibility = View.GONE
        bankMenuCol?.alpha = 1f
        bankMenuCol?.translationY = 0f

        compactRow?.visibility = View.VISIBLE
        compactRow?.alpha = 1f
        root.alpha = 1f

        val compactW = dpToPx(Prefs.getWidthDp(this))
        val compactH = dpToPx(Prefs.getHeightDp(this))
        val compactRadius = compactH / 2f
        val bg = createIslandBackground(compactRadius, glassMenu = false)
        cardBgDrawable = bg
        root.background = bg

        params.width = compactW
        params.height = compactH
        params.y = dpToPx(Prefs.getOffsetYDp(this))
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                params.blurBehindRadius = 0
            } catch (_: Exception) {}
        }

        try {
            if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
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
                showIslandSmooth()
            }
            return
        }
        val busy = isBuiltInBusy()
        if (busy && !isHiddenByBusy) {
            isHiddenByBusy = true
            if (isExpanded) collapseMenuImmediate()
            hideIslandSmooth()
        } else if (!busy && isHiddenByBusy) {
            isHiddenByBusy = false
            showIslandSmooth()
        }
    }

    private fun showIslandSmooth() {
        val root = rootContainer ?: return
        root.animate().cancel()
        root.visibility = View.VISIBLE
        root.scaleX = 0.88f
        root.scaleY = 0.88f
        root.translationY = -dpToPx(14).toFloat()
        root.alpha = 0f
        root.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(280L)
            .setInterpolator(fluidExpandInterpolator)
            .start()
    }

    private fun hideIslandSmooth() {
        val root = rootContainer ?: return
        root.animate().cancel()
        root.animate()
            .scaleX(0.88f)
            .scaleY(0.88f)
            .translationY(-dpToPx(14).toFloat())
            .alpha(0f)
            .setDuration(200L)
            .setInterpolator(fluidCollapseInterpolator)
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

    private fun updateTorchUi() {
        val fill = if (isSystemTorchOn) Color.parseColor("#2B1B07") else Color.parseColor("#16120B")
        val border = if (isSystemTorchOn) Color.argb(145, 245, 158, 11) else Color.argb(85, 245, 158, 11)
        torchRowView?.background = createMenuTileBackground(fill, border)
        torchLabel?.text = if (isSystemTorchOn) "Фонарик: Вкл" else "Фонарик: Выкл"
    }

    private fun updateBankUi() {
        bankRowView?.background = createMenuTileBackground(
            Color.parseColor("#0A1224"),
            Color.argb(95, 59, 130, 246)
        )
        if (Prefs.getBankMultiMode(this)) {
            bankLabel?.text = "Банки: Открыть меню"
        } else {
            val label = BankHelper.getSelectedBankLabel(this)
            bankLabel?.text = if (label.isNotBlank()) "Банк: $label" else "Банк: Выбрать"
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
                vpnRowView?.background = createMenuTileBackground(
                    Color.parseColor("#081E14"),
                    Color.argb(135, 34, 197, 94)
                )
                vpnLabel?.text = "VPN: Вкл • ${SystemStatsHelper.formatDuration(uptime)}"
            } else {
                vpnRowView?.background = createMenuTileBackground(
                    Color.parseColor("#0C111B"),
                    Color.argb(80, 100, 116, 139)
                )
                vpnLabel?.text = "VPN: Выкл (открыть)"
            }
        }
    }

    private fun applyLayoutSettings() {
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        val radius = if (!isExpanded) {
            params.width = dpToPx(Prefs.getWidthDp(this))
            params.height = dpToPx(Prefs.getHeightDp(this))
            params.y = dpToPx(Prefs.getOffsetYDp(this))
            params.height / 2f
        } else {
            params.y = dpToPx(Prefs.getOffsetYDp(this) + 48)
            dpToPx(26).toFloat()
        }
        val bg = createIslandBackground(radius, glassMenu = isExpanded)
        cardBgDrawable = bg
        root.background = bg
        params.x = dpToPx(Prefs.getOffsetXDp(this))
        try {
            if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}
    }

    private fun updateStats() {
        val memMode = Prefs.getMemoryMode(this)
        val memStr = SystemStatsHelper.getMemoryDisplay(this, memMode)
        val speedSample = speedMeter.sampleFormatted()
        val bat = SystemStatsHelper.getBatteryState(this)
        val chargeTag = if (Prefs.getShowCharging(this) && bat.isCharging) " +" else ""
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
            statsFooterText?.text = "ОЗУ ${SystemStatsHelper.getRamDetailedString(this)} • ${bat.percent}%"
        }
    }

    private fun createNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "i4log",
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
            .setContentTitle("i4log активен")
            .setContentText("Отображение памяти и скорости сети")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .build()
    }
}
