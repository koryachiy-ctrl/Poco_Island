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
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLogger.installCrashHandler(this)
        AppLogger.log(this, "App", "MainActivity opened")
        enableEdgeToEdge()
        setContent {
            PocoC85Theme {
                MainScreen()
            }
        }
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
                        Text("C85 Island", fontWeight = FontWeight.SemiBold)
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

                        Row(
                            modifier = Modifier
                                .width(156.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.Black)
                                .border(1.dp, Color(0xFF242428), RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp),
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
                            "Тап в пустое место закрывает меню • Прячется при музыке/звонке/фонарике",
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
                Text("Логи приложения", style = MaterialTheme.typography.titleLarge)
                Row {
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("C85Logs", logText))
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
    var widthDp by remember { mutableIntStateOf(Prefs.getWidthDp(context)) }
    var heightDp by remember { mutableIntStateOf(Prefs.getHeightDp(context)) }
    var offsetY by remember { mutableIntStateOf(Prefs.getOffsetYDp(context)) }
    var offsetX by remember { mutableIntStateOf(Prefs.getOffsetXDp(context)) }
    var intervalMs by remember { mutableLongStateOf(Prefs.getUpdateIntervalMs(context)) }
    var pauseScreenOff by remember { mutableStateOf(Prefs.getPauseScreenOff(context)) }
    var autoHideBusy by remember { mutableStateOf(Prefs.getAutoHideBusy(context)) }
    var showCharging by remember { mutableStateOf(Prefs.getShowCharging(context)) }
    var showWeatherCard by remember { mutableStateOf(Prefs.getShowWeatherCard(context)) }
    var showTorchBtn by remember { mutableStateOf(Prefs.getShowTorchBtn(context)) }
    var showVpnBtn by remember { mutableStateOf(Prefs.getShowVpnBtn(context)) }
    var showStopwatchBtn by remember { mutableStateOf(Prefs.getShowStopwatchBtn(context)) }
    var memoryMode by remember { mutableStateOf(Prefs.getMemoryMode(context)) }
    var city by remember { mutableStateOf(Prefs.getCity(context)) }
    var vpnPkg by remember { mutableStateOf(Prefs.getVpnPackage(context)) }
    var showVpnPicker by remember { mutableStateOf(false) }

    val installedVpns = remember { VpnHelper.findInstalledVpnApps(context) }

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
                    intervalMs = Prefs.getUpdateIntervalMs(context)
                    pauseScreenOff = Prefs.getPauseScreenOff(context)
                    autoHideBusy = Prefs.getAutoHideBusy(context)
                    showCharging = Prefs.getShowCharging(context)
                    showWeatherCard = Prefs.getShowWeatherCard(context)
                    showTorchBtn = Prefs.getShowTorchBtn(context)
                    showVpnBtn = Prefs.getShowVpnBtn(context)
                    showStopwatchBtn = Prefs.getShowStopwatchBtn(context)
                    memoryMode = Prefs.getMemoryMode(context)
                    onSettingsChanged()
                }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Сброс C85")
                }
            }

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

            // VPN App selector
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
            SettingSwitchRow("Кнопка фонарика", "Оранжевая кнопка в меню", showTorchBtn) {
                showTorchBtn = it
                Prefs.setShowTorchBtn(context, it)
                onSettingsChanged()
            }
            SettingSwitchRow("Кнопка VPN и таймер работы", "Показывает статус и время работы VPN", showVpnBtn) {
                showVpnBtn = it
                Prefs.setShowVpnBtn(context, it)
                onSettingsChanged()
            }
            SettingSwitchRow("Секундомер", "Мини-таймер прямо в островке", showStopwatchBtn) {
                showStopwatchBtn = it
                Prefs.setShowStopwatchBtn(context, it)
                onSettingsChanged()
            }

            HorizontalDivider()

            SettingSwitchRow(
                "Прятать при музыке, звонке и фонарике",
                "Исчезает с пружинкой при работе встроенного островка",
                autoHideBusy
            ) {
                autoHideBusy = it
                Prefs.setAutoHideBusy(context, it)
                onSettingsChanged()
            }
            SettingSwitchRow("Значок зарядки ⚡", "Показывать молнию при подключении кабеля", showCharging) {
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
