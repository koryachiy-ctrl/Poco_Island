package com.poco.c85island

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLogger.installCrashHandler(this)
        AppLogger.log(this, "App", "i4log opened")
        enableEdgeToEdge()
        setContent {
            PocoC85Theme {
                MainScreen()
            }
        }
    }
}

private fun getRealScreenResolution(context: Context): String {
    return try {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            "${bounds.width()} × ${bounds.height()}"
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            "${dm.widthPixels} × ${dm.heightPixels}"
        }
    } catch (_: Exception) {
        val dm = context.resources.displayMetrics
        "${dm.widthPixels} × ${dm.heightPixels}"
    }
}

private fun parseHexColorSafe(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        Color.Black
    }
}

@Composable
fun PocoC85Theme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    var isRunning by remember { mutableStateOf(Prefs.getEnabled(context)) }
    var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var showSettings by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }

    var previewAlpha by remember { mutableIntStateOf(Prefs.getIslandAlphaPercent(context)) }
    var previewTintHex by remember { mutableStateOf(Prefs.getIslandTintHex(context)) }
    var previewTopFade by remember { mutableStateOf(Prefs.getTopFadeTransparent(context)) }

    var previewMem by remember { mutableStateOf(SystemStatsHelper.getMemoryDisplay(context, Prefs.getMemoryMode(context))) }
    var previewSpeed by remember { mutableStateOf("0 КБ/с") }
    val speedMeter = remember { SystemStatsHelper.NetworkSpeedMeter() }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        while (true) {
            hasOverlayPerm = Settings.canDrawOverlays(context)
            previewMem = SystemStatsHelper.getMemoryDisplay(context, Prefs.getMemoryMode(context))
            previewSpeed = speedMeter.sampleFormatted()
            delay(2000L)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("i4log", fontWeight = FontWeight.SemiBold)
                        Text(
                            "POCO C85 • 6.9″ 1600×720",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showLogs = true }) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = "Логи приложения"
                        )
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Настройки островка"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!hasOverlayPerm) {
                    ElevatedCard(
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "Нужно разрешение поверх других окон",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Разрешите приложению отображаться поверх других приложений, чтобы островок работал.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            FilledTonalButton(onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            }) {
                                Text("Выдать разрешение")
                            }
                        }
                    }
                }

                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Предпросмотр островка",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        val baseAlpha = previewAlpha / 100f
                        val tint = parseHexColorSafe(previewTintHex)
                        val topC = if (previewTopFade) Color.Black.copy(alpha = baseAlpha * 0.45f) else Color.Black.copy(alpha = baseAlpha)
                        val botC = tint.copy(alpha = baseAlpha)

                        Row(
                            modifier = Modifier
                                .width(156.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Brush.verticalGradient(listOf(topC, botC)))
                                .border(1.dp, Color(0xFF2A2D36).copy(alpha = baseAlpha.coerceAtLeast(0.35f)), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = previewMem,
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = previewSpeed,
                                color = Color(0xFF80CBC4),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            if (isRunning) "Островок активен • Нажмите на него для меню" else "Островок выключен",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Глубокий чёрный • Градиент • Быстрый доступ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = {
                        if (!Settings.canDrawOverlays(context)) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                            return@Button
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }

                        val serviceIntent = Intent(context, IslandOverlayService::class.java)
                        if (isRunning) {
                            context.stopService(serviceIntent)
                            isRunning = false
                        } else {
                            ContextCompat.startForegroundService(context, serviceIntent)
                            isRunning = true
                        }
                    },
                    modifier = Modifier
                        .width(210.dp)
                        .height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning)
                            MaterialTheme.colorScheme.errorContainer
                        else
                            MaterialTheme.colorScheme.primary,
                        contentColor = if (isRunning)
                            MaterialTheme.colorScheme.onErrorContainer
                        else
                            MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isRunning) "Выключить" else "Включить",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsBottomSheet(
            onDismiss = { showSettings = false },
            onSettingsChanged = {
                previewAlpha = Prefs.getIslandAlphaPercent(context)
                previewTintHex = Prefs.getIslandTintHex(context)
                previewTopFade = Prefs.getTopFadeTransparent(context)
                if (isRunning) {
                    val intent = Intent(context, IslandOverlayService::class.java).apply {
                        action = IslandOverlayService.ACTION_UPDATE_SETTINGS
                    }
                    context.startService(intent)
                }
            }
        )
    }

    if (showLogs) {
        LogsBottomSheet(onDismiss = { showLogs = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsBottomSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var logText by remember { mutableStateOf(AppLogger.readAll(context)) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Логи i4log", style = MaterialTheme.typography.titleLarge)
                Row {
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("i4logLogs", logText))
                        Toast.makeText(context, "Логи скопированы", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Копировать")
                    }
                    TextButton(onClick = {
                        AppLogger.clear(context)
                        logText = AppLogger.readAll(context)
                    }) {
                        Text("Очистить")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 380.dp)
            ) {
                Text(
                    text = logText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    onDismiss: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val screenResolution = remember { getRealScreenResolution(context) }

    var widthDp by remember { mutableIntStateOf(Prefs.getWidthDp(context)) }
    var heightDp by remember { mutableIntStateOf(Prefs.getHeightDp(context)) }
    var offsetY by remember { mutableIntStateOf(Prefs.getOffsetYDp(context)) }
    var offsetX by remember { mutableIntStateOf(Prefs.getOffsetXDp(context)) }
    var alphaPercent by remember { mutableIntStateOf(Prefs.getIslandAlphaPercent(context)) }
    var tintHex by remember { mutableStateOf(Prefs.getIslandTintHex(context)) }
    var topFade by remember { mutableStateOf(Prefs.getTopFadeTransparent(context)) }

    var intervalMs by remember { mutableLongStateOf(Prefs.getUpdateIntervalMs(context)) }
    var pauseScreenOff by remember { mutableStateOf(Prefs.getPauseScreenOff(context)) }
    var autoHideBusy by remember { mutableStateOf(Prefs.getAutoHideBusy(context)) }
    var showCharging by remember { mutableStateOf(Prefs.getShowCharging(context)) }
    var showWeatherCard by remember { mutableStateOf(Prefs.getShowWeatherCard(context)) }
    var showTorchBtn by remember { mutableStateOf(Prefs.getShowTorchBtn(context)) }
    var showVpnBtn by remember { mutableStateOf(Prefs.getShowVpnBtn(context)) }
    var showBankBtn by remember { mutableStateOf(Prefs.getShowBankBtn(context)) }
    var bankMultiMode by remember { mutableStateOf(Prefs.getBankMultiMode(context)) }
    var bankPkg by remember { mutableStateOf(Prefs.getBankPackage(context)) }
    var showQuickAccess by remember { mutableStateOf(Prefs.getShowQuickAccess(context)) }
    var quickApps by remember { mutableStateOf(Prefs.getQuickAccessApps(context)) }
    var memoryMode by remember { mutableStateOf(Prefs.getMemoryMode(context)) }
    var city by remember { mutableStateOf(Prefs.getCity(context)) }
    var vpnPkg by remember { mutableStateOf(Prefs.getVpnPackage(context)) }

    var showVpnPicker by remember { mutableStateOf(false) }
    var showBankPicker by remember { mutableStateOf(false) }
    var showQuickAppPicker by remember { mutableStateOf(false) }
    var colorEditIndex by remember { mutableIntStateOf(-1) }

    val scope = rememberCoroutineScope()
    var installedVpns by remember { mutableStateOf<List<VpnHelper.VpnAppItem>>(emptyList()) }
    var allApps by remember { mutableStateOf<List<BankHelper.BankAppItem>>(emptyList()) }
    var isAppsLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val vpns = VpnHelper.findInstalledVpnApps(context)
            val apps = BankHelper.findAllLaunchableApps(context, loadIcons = false)
            withContext(Dispatchers.Main) {
                installedVpns = vpns
                allApps = apps
                isAppsLoading = false
            }
        }
    }

    val darkTints = listOf(
        "#000000" to "Чёрный",
        "#0A0B0F" to "Уголь",
        "#050914" to "Ночь",
        "#0C0914" to "Индиго",
        "#040E0B" to "Изумруд",
        "#12060A" to "Бордо"
    )

    val quickColorPresets = listOf(
        "" to "Авто (из иконки)",
        "#1D4ED8" to "Синий",
        "#16A34A" to "Зелёный",
        "#D97706" to "Янтарь",
        "#DC2626" to "Красный",
        "#7C3AED" to "Фиолетовый",
        "#0891B2" to "Бирюза",
        "#DB2777" to "Розовый",
        "#334155" to "Графит"
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Настройки островка", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    Prefs.resetPocoC85Defaults(context)
                    widthDp = Prefs.getWidthDp(context)
                    heightDp = Prefs.getHeightDp(context)
                    offsetY = Prefs.getOffsetYDp(context)
                    offsetX = Prefs.getOffsetXDp(context)
                    alphaPercent = Prefs.getIslandAlphaPercent(context)
                    tintHex = Prefs.getIslandTintHex(context)
                    topFade = Prefs.getTopFadeTransparent(context)
                    intervalMs = Prefs.getUpdateIntervalMs(context)
                    pauseScreenOff = Prefs.getPauseScreenOff(context)
                    autoHideBusy = Prefs.getAutoHideBusy(context)
                    showCharging = Prefs.getShowCharging(context)
                    showWeatherCard = Prefs.getShowWeatherCard(context)
                    showTorchBtn = Prefs.getShowTorchBtn(context)
                    showVpnBtn = Prefs.getShowVpnBtn(context)
                    showBankBtn = Prefs.getShowBankBtn(context)
                    showQuickAccess = Prefs.getShowQuickAccess(context)
                    bankMultiMode = Prefs.getBankMultiMode(context)
                    memoryMode = Prefs.getMemoryMode(context)
                    onSettingsChanged()
                }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Сброс C85")
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Разрешение экрана", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        screenResolution,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text("Глубокий чёрный градиент и прозрачность", style = MaterialTheme.typography.labelLarge)

            Text("Непрозрачность фона: $alphaPercent%", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = alphaPercent.toFloat(),
                onValueChange = {
                    alphaPercent = it.toInt()
                    Prefs.setIslandAlphaPercent(context, alphaPercent)
                    onSettingsChanged()
                },
                valueRange = 15f..100f
            )

            SettingSwitchRow(
                "Плавный градиент сверху вниз",
                "От полупрозрачного чёрного верха к выбранному цвету",
                topFade
            ) {
                topFade = it
                Prefs.setTopFadeTransparent(context, it)
                onSettingsChanged()
            }

            Text("Оттенок (слегка чёрный)", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                darkTints.forEach { (hex, label) ->
                    val selected = tintHex.equals(hex, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = {
                            tintHex = hex
                            Prefs.setIslandTintHex(context, hex)
                            onSettingsChanged()
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColorSafe(hex))
                                    .border(1.dp, Color.Gray, CircleShape)
                            )
                        },
                        label = { Text(label) }
                    )
                }
            }

            HorizontalDivider()

            Text("Быстрый доступ (до 3 приложений)", style = MaterialTheme.typography.labelLarge)

            SettingSwitchRow(
                "Показывать «Быстрый доступ»",
                "Плашки своих приложений с оттенком от их иконки",
                showQuickAccess
            ) {
                showQuickAccess = it
                Prefs.setShowQuickAccess(context, it)
                onSettingsChanged()
            }

            quickApps.forEachIndexed { index, entry ->
                val (appLabel, appIcon) = remember(entry.packageName) {
                    BankHelper.getAppLabelAndIcon(context, entry.packageName)
                }
                val resolvedDarkColorInt = remember(entry.packageName, entry.customColorHex) {
                    val base = if (entry.customColorHex.isNotBlank()) {
                        try {
                            android.graphics.Color.parseColor(entry.customColorHex)
                        } catch (_: Exception) {
                            BankHelper.extractVibrantColorFromIcon(appIcon)
                        }
                    } else {
                        BankHelper.extractVibrantColorFromIcon(appIcon)
                    }
                    BankHelper.toDarkTileTint(base)
                }

                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(resolvedDarkColorInt))
                                .border(1.dp, Color.Gray, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                appLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (entry.customColorHex.isBlank()) "Цвет: авто из иконки" else "Цвет: свой оттенок",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { colorEditIndex = index }) {
                            Icon(Icons.Rounded.Palette, contentDescription = "Цвет плашки")
                        }
                        IconButton(onClick = {
                            val updated = quickApps.toMutableList().apply { removeAt(index) }
                            quickApps = updated
                            Prefs.setQuickAccessApps(context, updated)
                            onSettingsChanged()
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Удалить")
                        }
                    }
                }
            }

            if (quickApps.size < Prefs.MAX_QUICK_ACCESS) {
                FilledTonalButton(
                    onClick = {
                        showQuickAppPicker = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Добавить приложение (${quickApps.size}/${Prefs.MAX_QUICK_ACCESS})")
                }
            }

            HorizontalDivider()

            OutlinedTextField(
                value = city,
                onValueChange = {
                    city = it
                    Prefs.setCity(context, it)
                },
                label = { Text("Город для плашки погоды") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    TextButton(onClick = { onSettingsChanged() }) {
                        Text("ОК")
                    }
                }
            )

            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showVpnPicker = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Какой VPN открывать", style = MaterialTheme.typography.bodyLarge)
                        val vpnLabel = installedVpns.firstOrNull { it.packageName == vpnPkg }?.label
                            ?: if (vpnPkg.isBlank()) "Системные настройки VPN" else vpnPkg
                        Text(
                            vpnLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text("Выбрать", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }

            HorizontalDivider()

            Text("Настройка банка", style = MaterialTheme.typography.labelLarge)

            SettingSwitchRow("Кнопка банка в островке", "Кнопка быстрого запуска банка", showBankBtn) {
                showBankBtn = it
                Prefs.setShowBankBtn(context, it)
                onSettingsChanged()
            }

            SettingSwitchRow(
                "Многозадачный режим банков",
                "Вкл: меню всех найденных банков • Выкл: 1 нажатие открывает выбранное приложение",
                bankMultiMode
            ) {
                bankMultiMode = it
                Prefs.setBankMultiMode(context, it)
                onSettingsChanged()
            }

            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        showBankPicker = true
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Приложение для кнопки «Банк»", style = MaterialTheme.typography.bodyLarge)
                        val selectedBankName = allApps.firstOrNull { it.packageName == bankPkg }?.label
                            ?: if (bankPkg.isBlank()) "Не выбрано (можно выбрать любое)" else bankPkg
                        Text(
                            selectedBankName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text("Выбрать", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }

            HorizontalDivider()

            Text("Отображение памяти", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    Prefs.MODE_RAM to "ОЗУ",
                    Prefs.MODE_STORAGE to "ПЗУ",
                    Prefs.MODE_BOTH to "Оба"
                )
                modes.forEachIndexed { idx, (code, label) ->
                    SegmentedButton(
                        selected = memoryMode == code,
                        onClick = {
                            memoryMode = code
                            Prefs.setMemoryMode(context, code)
                            onSettingsChanged()
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                    ) {
                        Text(label)
                    }
                }
            }

            Text("Частота обновления (экономия батареи)", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val intervals = listOf(1000L to "1с", 2000L to "2с", 3000L to "3с", 5000L to "5с")
                intervals.forEachIndexed { idx, (ms, label) ->
                    SegmentedButton(
                        selected = intervalMs == ms,
                        onClick = {
                            intervalMs = ms
                            Prefs.setUpdateIntervalMs(context, ms)
                            onSettingsChanged()
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = intervals.size)
                    ) {
                        Text(label)
                    }
                }
            }

            Text("Функции в меню островка (можно отключать)", style = MaterialTheme.typography.labelLarge)

            SettingSwitchRow("Плашка погоды", "Показывать погоду в меню", showWeatherCard) {
                showWeatherCard = it
                Prefs.setShowWeatherCard(context, it)
                onSettingsChanged()
            }
            SettingSwitchRow("Кнопка фонарика", "Кнопка фонарика в меню", showTorchBtn) {
                showTorchBtn = it
                Prefs.setShowTorchBtn(context, it)
                onSettingsChanged()
            }
            SettingSwitchRow("Кнопка VPN и таймер работы", "Показывает статус и время работы VPN", showVpnBtn) {
                showVpnBtn = it
                Prefs.setShowVpnBtn(context, it)
                onSettingsChanged()
            }

            HorizontalDivider()

            SettingSwitchRow(
                "Прятать при музыке, звонке и фонарике",
                "Плавное скрытие при работе встроенного островка",
                autoHideBusy
            ) {
                autoHideBusy = it
                Prefs.setAutoHideBusy(context, it)
                onSettingsChanged()
            }
            SettingSwitchRow("Значок зарядки", "Показывать + при подключении кабеля", showCharging) {
                showCharging = it
                Prefs.setShowCharging(context, it)
                onSettingsChanged()
            }
            SettingSwitchRow("Пауза при выкл. экране", "Не тратит заряд, когда телефон в кармане", pauseScreenOff) {
                pauseScreenOff = it
                Prefs.setPauseScreenOff(context, it)
                onSettingsChanged()
            }

            Text("Ширина островка: $widthDp dp", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = widthDp.toFloat(),
                onValueChange = {
                    widthDp = it.toInt()
                    Prefs.setWidthDp(context, widthDp)
                    onSettingsChanged()
                },
                valueRange = 110f..240f
            )

            Text("Высота островка: $heightDp dp", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = heightDp.toFloat(),
                onValueChange = {
                    heightDp = it.toInt()
                    Prefs.setHeightDp(context, heightDp)
                    onSettingsChanged()
                },
                valueRange = 22f..44f
            )

            Text("Отступ сверху (Y): $offsetY dp", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = offsetY.toFloat(),
                onValueChange = {
                    offsetY = it.toInt()
                    Prefs.setOffsetYDp(context, offsetY)
                    onSettingsChanged()
                },
                valueRange = 0f..36f
            )

            Text("Сдвиг по горизонтали (X): $offsetX dp", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = offsetX.toFloat(),
                onValueChange = {
                    offsetX = it.toInt()
                    Prefs.setOffsetXDp(context, offsetX)
                    onSettingsChanged()
                },
                valueRange = -40f..40f
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showVpnPicker) {
        AlertDialog(
            onDismissRequest = { showVpnPicker = false },
            title = { Text("Выберите VPN-приложение") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TextButton(
                        onClick = {
                            vpnPkg = ""
                            Prefs.setVpnPackage(context, "")
                            showVpnPicker = false
                            onSettingsChanged()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Системные настройки VPN (по умолчанию)")
                    }
                    installedVpns.forEach { item ->
                        TextButton(
                            onClick = {
                                vpnPkg = item.packageName
                                Prefs.setVpnPackage(context, item.packageName)
                                showVpnPicker = false
                                onSettingsChanged()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${item.label} (${item.packageName})")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVpnPicker = false }) {
                    Text("Закрыть")
                }
            }
        )
    }

    if (showBankPicker) {
        var searchQuery by remember { mutableStateOf("") }
        var onlyBankFilter by remember { mutableStateOf(false) }

        val filteredApps = remember(allApps, searchQuery, onlyBankFilter) {
            allApps.filter { item ->
                val matchesBank = !onlyBankFilter ||
                    item.packageName.contains("bank", ignoreCase = true) ||
                    item.label.contains("bank", ignoreCase = true)
                val matchesSearch = searchQuery.isBlank() ||
                    item.label.contains(searchQuery, ignoreCase = true) ||
                    item.packageName.contains(searchQuery, ignoreCase = true)
                matchesBank && matchesSearch
            }
        }

        AlertDialog(
            onDismissRequest = { showBankPicker = false },
            title = { Text("Назначить приложение («Банк»)") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Поиск приложения или пакета") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !onlyBankFilter,
                            onClick = { onlyBankFilter = false },
                            label = { Text("Все (${allApps.size})") }
                        )
                        FilterChip(
                            selected = onlyBankFilter,
                            onClick = { onlyBankFilter = true },
                            label = { Text("Только «bank»") }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (filteredApps.isEmpty()) {
                            Text(
                                "Ничего не найдено.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(8.dp)
                            )
                        } else {
                            filteredApps.forEach { item ->
                                TextButton(
                                    onClick = {
                                        bankPkg = item.packageName
                                        Prefs.setBankPackage(context, item.packageName)
                                        showBankPicker = false
                                        onSettingsChanged()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(item.label, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            item.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBankPicker = false }) {
                    Text("Закрыть")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) { val apps = BankHelper.findAllLaunchableApps(context, loadIcons = false); withContext(Dispatchers.Main) { allApps = apps } }
                }) {
                    Text("Обновить")
                }
            }
        )
    }

    if (showQuickAppPicker) {
        var searchQuery by remember { mutableStateOf("") }
        val existingPkgs = quickApps.map { it.packageName }.toSet()
        val filteredApps = remember(allApps, searchQuery, existingPkgs) {
            allApps.filter { item ->
                item.packageName !in existingPkgs && (
                    searchQuery.isBlank() ||
                        item.label.contains(searchQuery, ignoreCase = true) ||
                        item.packageName.contains(searchQuery, ignoreCase = true)
                    )
            }
        }

        AlertDialog(
            onDismissRequest = { showQuickAppPicker = false },
            title = { Text("Добавить в «Быстрый доступ»") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Поиск приложения") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (filteredApps.isEmpty()) {
                            Text(
                                "Ничего не найдено.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(8.dp)
                            )
                        } else {
                            filteredApps.forEach { item ->
                                TextButton(
                                    onClick = {
                                        if (quickApps.size < Prefs.MAX_QUICK_ACCESS) {
                                            val updated = quickApps + Prefs.QuickAppEntry(
                                                packageName = item.packageName,
                                                customColorHex = ""
                                            )
                                            quickApps = updated
                                            Prefs.setQuickAccessApps(context, updated)
                                            onSettingsChanged()
                                        }
                                        showQuickAppPicker = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(item.label, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            item.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQuickAppPicker = false }) {
                    Text("Закрыть")
                }
            }
        )
    }

    if (colorEditIndex in quickApps.indices) {
        val targetEntry = quickApps[colorEditIndex]
        AlertDialog(
            onDismissRequest = { colorEditIndex = -1 },
            title = { Text("Цвет плашки (слегка чёрный)") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    quickColorPresets.forEach { (hex, label) ->
                        val previewColor = if (hex.isBlank()) {
                            val (_, ic) = BankHelper.getAppLabelAndIcon(context, targetEntry.packageName)
                            Color(BankHelper.toDarkTileTint(BankHelper.extractVibrantColorFromIcon(ic)))
                        } else {
                            Color(BankHelper.toDarkTileTint(android.graphics.Color.parseColor(hex)))
                        }
                        TextButton(
                            onClick = {
                                val updated = quickApps.toMutableList()
                                updated[colorEditIndex] = targetEntry.copy(customColorHex = hex)
                                quickApps = updated
                                Prefs.setQuickAccessApps(context, updated)
                                colorEditIndex = -1
                                onSettingsChanged()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(previewColor)
                                        .border(1.dp, Color.Gray, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(label)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { colorEditIndex = -1 }) {
                    Text("Закрыть")
                }
            }
        )
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
