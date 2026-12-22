package ru.fcontrol.ui

import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import ru.fcontrol.data.DailyLimitEntity_T4
import ru.fcontrol.domain.DailyHistory_T4
import ru.fcontrol.domain.Dashboard_T4
import ru.fcontrol.domain.LaunchableApp_T4
import ru.fcontrol.domain.ManagedApp_T4
import ru.fcontrol.fcontrolApplication_T4
import ru.fcontrol.runtime.NotificationBadgeListener_T16
import ru.fcontrol.security.PinVerifier_T4
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity_T4 : ComponentActivity() {
    private val viewModel: FcontrolViewModel_T4 by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val policy = fcontrolApplication_T4.policyController
        if (policy.isDeviceOwner()) policy.makeFcontrolDefaultHome()
        if (savedInstanceState == null) viewModel.startChildSession()
        setContent {
            MaterialTheme(colorScheme = FCONTROL_DARK_COLORS_T7) {
                val state by viewModel.state.collectAsStateWithLifecycle()
                val allowedPackages = state.dashboard.apps
                    .filterNot(ManagedApp_T4::blocked)
                    .map(ManagedApp_T4::packageName)
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                ) {
                    FcontrolRoot_T4(
                        state = state,
                        viewModel = viewModel,
                        openUsageAccess = { fcontrolApplication_T4.policyController.openUsageAccess(this) },
                        launchApp = { packageName -> policy.launchAllowed(this, packageName) },
                        exitChildMode = {
                            viewModel.markParentMode {
                                fcontrolApplication_T4.policyController.exitChildMode(this@MainActivity_T4)
                            }
                        },
                    )
                }
                val lifecycleState by lifecycle.currentStateAsState()
                if (state.screen == Screen_T4.CHILD && state.deviceOwner && state.usageAccess &&
                    lifecycleState == Lifecycle.State.RESUMED && LocalWindowInfo.current.isWindowFocused
                ) {
                    LaunchedEffect(allowedPackages) {
                        policy.enterChildMode(this@MainActivity_T4, allowedPackages)
                    }
                }
                LaunchedEffect(state.screen) {
                    while (state.screen == Screen_T4.CHILD) {
                        delay(1_000L)
                        viewModel.refreshDashboard()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) return
        val policy = fcontrolApplication_T4.policyController
        if (policy.isDeviceOwner()) policy.makeFcontrolDefaultHome()
        viewModel.startChildSession()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }
}

@Composable
private fun FcontrolRoot_T4(
    state: UiState_T4,
    viewModel: FcontrolViewModel_T4,
    openUsageAccess: () -> Unit,
    launchApp: (String) -> Unit,
    exitChildMode: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        when (state.screen) {
            Screen_T4.SETUP -> SetupScreen_T4(state, openUsageAccess)
            Screen_T4.CREATE_PIN -> PinCreateScreen_T4(viewModel)
            Screen_T4.CHILD -> ChildScreen_T4(state.dashboard, state.deviceStatus, viewModel, launchApp)
            Screen_T4.PIN -> PinEntryScreen_T4(state.error, state.pinLockedUntilMillis, state.busy, viewModel)
            Screen_T4.ADMIN -> AdminScreen_T4(state.dashboard, state.notice, state.error, state.busy, viewModel, exitChildMode)
            Screen_T4.ADD_APP -> AddAppScreen_T4(state.launchableApps, state.error, state.busy, viewModel)
            Screen_T4.LIMITS -> LimitsScreen_T4(
                appName = state.dashboard.apps.firstOrNull { it.packageName == state.selectedPackage }?.label
                    ?: requireNotNull(state.selectedPackage),
                source = state.selectedLimits,
                error = state.error,
                busy = state.busy,
                viewModel = viewModel,
            )
            Screen_T4.HISTORY -> HistoryScreen_T4(
                history = state.history,
                selectedEpochDay = state.selectedHistoryDay,
                selectedPackage = state.selectedHistoryPackage,
                viewModel = viewModel,
            )
            Screen_T4.CHANGE_PIN -> ChangePinScreen_T5(state.error, viewModel)
        }
        if (state.busy) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}

@Composable
private fun SetupScreen_T4(state: UiState_T4, openUsageAccess: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Lock, null, Modifier.size(72.dp))
        Spacer(Modifier.height(16.dp))
        Text("Подготовка fcontrol", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(if (state.deviceOwner) "Device Owner подтверждён" else "Назначьте fcontrol Device Owner через ADB")
        Text(if (state.usageAccess) "Доступ к статистике включён" else "Включите доступ к статистике использования")
        if (!state.usageAccess) {
            Spacer(Modifier.height(16.dp))
            FcontrolOutlinedButton_T7(onClick = openUsageAccess) { Text("Открыть доступ к статистике") }
        }
    }
}

@Composable
private fun PinCreateScreen_T4(viewModel: FcontrolViewModel_T4) {
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Создайте PIN", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            pin,
            { pin = it.filter(Char::isDigit).take(PinVerifier_T4.LENGTH) },
            label = { Text("PIN из ${PinVerifier_T4.LENGTH} цифр") },
            keyboardOptions = PIN_KEYBOARD_OPTIONS_T11,
            visualTransformation = PasswordVisualTransformation(),
        )
        OutlinedTextField(
            confirmation,
            { confirmation = it.filter(Char::isDigit).take(PinVerifier_T4.LENGTH) },
            label = { Text("Повторите PIN") },
            keyboardOptions = PIN_KEYBOARD_OPTIONS_T11,
            visualTransformation = PasswordVisualTransformation(),
        )
        Spacer(Modifier.height(16.dp))
        FcontrolOutlinedButton_T7(onClick = { viewModel.createPin(pin, confirmation) }, enabled = pin.length == PinVerifier_T4.LENGTH) { Text("Сохранить") }
    }
}

@Composable
private fun PinEntryScreen_T4(
    error: String?,
    pinLockedUntilMillis: Long?,
    busy: Boolean,
    viewModel: FcontrolViewModel_T4,
) {
    var pin by remember { mutableStateOf("") }
    val locked = pinLockedUntilMillis?.let { it > System.currentTimeMillis() } == true
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Родительский доступ", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            pin,
            { value ->
                val digits = value.filter(Char::isDigit).take(PinVerifier_T4.LENGTH)
                if (!locked && !busy && digits != pin) {
                    pin = digits
                    if (digits.length == PinVerifier_T4.LENGTH) viewModel.verifyPin(digits)
                }
            },
            enabled = !locked && !busy,
            label = { Text("PIN") },
            keyboardOptions = PIN_KEYBOARD_OPTIONS_T11,
            visualTransformation = PasswordVisualTransformation(),
        )
        (if (locked) PIN_LOCK_MESSAGE_T10 else error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(16.dp))
        FcontrolOutlinedButton_T7(onClick = viewModel::showChild) { Text("Назад") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChildScreen_T4(dashboard: Dashboard_T4, status: DeviceStatus_T17, viewModel: FcontrolViewModel_T4, launchApp: (String) -> Unit) {
    val notificationCounts by NotificationBadgeListener_T16.counts.collectAsStateWithLifecycle()
    val blockedPaint = remember {
        Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    }
    Scaffold(
        topBar = { DashboardHeader_T4(status) },
        bottomBar = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ActionButton_T27("Настройки", Icons.Default.AdminPanelSettings, Modifier.weight(1f), viewModel::requestAdmin)
                ActionButton_T27("История", Icons.Default.History, Modifier.weight(1f), viewModel::showHistory)
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(120.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier.padding(padding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(dashboard.apps, key = ManagedApp_T4::packageName) { app ->
                Card(
                    colors = fcontrolCardColors_T7(),
                    modifier = Modifier
                        .semantics { contentDescription = "Приложение ${app.packageName}" }
                        .drawWithContent {
                            if (app.blocked) {
                                drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), blockedPaint) { drawContent() }
                            } else {
                                drawContent()
                            }
                        }
                        .combinedClickable(
                            onClick = { if (!app.blocked) launchApp(app.packageName) },
                            onLongClick = { viewModel.requestRemoval(app.packageName) },
                        ),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BadgedBox(badge = {
                            val count = notificationCounts[app.packageName] ?: 0
                            if (count > 0) {
                                Badge(Modifier.semantics {
                                    contentDescription = "Уведомления ${app.packageName}: $count"
                                }) { Text(count.toString()) }
                            }
                        }) {
                            AppIcon_T4(app.packageName, "Иконка ${app.packageName}")
                        }
                        Text(app.label)
                        Text(
                            if (app.unlimited) {
                                "∞"
                            } else {
                                "${app.limitMinutes}/${app.remainingMillis / 60_000L} мин."
                            },
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardHeader_T4(status: DeviceStatus_T17) {
    val textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 20.sp)
    val active = MaterialTheme.colorScheme.onSurface
    val inactive = active.copy(alpha = 0.25f)
    TopAppBar(
        expandedHeight = 64.dp,
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(status.date, style = textStyle, maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = "Дата ${status.date}" })
                Text(status.time, style = textStyle, maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = "Время ${status.time}" })
            }
        },
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (status.wifiConnected) {
                    val level = status.wifiLevel
                    val strength = if (status.wifiMaxLevel > 0) (level ?: 0).toFloat() / status.wifiMaxLevel else 0f
                    Canvas(Modifier.size(24.dp, 18.dp).semantics {
                        contentDescription = level?.let { "Wi-Fi: $it из ${status.wifiMaxLevel}" } ?: "Wi-Fi: нет данных"
                    }) {
                        val center = Offset(size.width / 2, size.height - 1.5.dp.toPx())
                        drawCircle(if (strength > 0f) active else inactive, 1.5.dp.toPx(), center)
                        for (arc in 0 until 3) {
                            val radius = (6 + arc * 4).dp.toPx()
                            drawArc(
                                color = if (strength >= (arc + 2) / 4f) active else inactive,
                                startAngle = 225f, sweepAngle = 90f, useCenter = false,
                                topLeft = center - Offset(radius, radius), size = Size(radius * 2, radius * 2),
                                style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
                            )
                        }
                    }
                }
                val signal = status.cellularLevel
                Canvas(Modifier.size(24.dp, 18.dp).semantics {
                    contentDescription = signal?.let { "Сотовая сеть: $it из 4" } ?: "Сотовая сеть: нет данных"
                }) {
                    for (bar in 0 until 4) {
                        val height = size.height * (bar + 1) / 4
                        drawRect(if (bar < (signal ?: 0)) active else inactive,
                            topLeft = Offset(size.width * bar / 4, size.height - height),
                            size = Size(size.width / 6, height))
                    }
                }
                val battery = status.batteryPercent?.let { "$it%" } ?: "—"
                Box(Modifier.size(44.dp, 20.dp).semantics(mergeDescendants = true) {
                    contentDescription = "Батарея $battery"
                }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 1.5.dp.toPx()
                        val bodyWidth = size.width - 3.dp.toPx()
                        drawRoundRect(active, topLeft = Offset(stroke / 2, stroke / 2),
                            size = Size(bodyWidth - stroke, size.height - stroke),
                            cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(stroke))
                        drawRect(active, topLeft = Offset(bodyWidth, size.height * 0.35f),
                            size = Size(size.width - bodyWidth, size.height * 0.3f))
                    }
                    Text(battery, Modifier.padding(end = 3.dp), color = active,
                        style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminScreen_T4(
    dashboard: Dashboard_T4,
    notice: String?,
    error: String?,
    busy: Boolean,
    viewModel: FcontrolViewModel_T4,
    exitChildMode: () -> Unit,
) {
    var renaming by remember { mutableStateOf<ManagedApp_T4?>(null) }
    renaming?.let { app ->
        RenameAppDialog_T17(app.packageName, app.label, error, busy,
            onDismiss = { renaming = null },
            onSave = { name -> viewModel.renameApp(app.packageName, name, "") { renaming = null } })
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = { FcontrolIconButton_T25(onClick = viewModel::showChild) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(dashboard.apps, key = ManagedApp_T4::packageName) { app ->
                    Card(
                        onClick = { viewModel.editLimits(app.packageName) },
                        modifier = Modifier.semantics { contentDescription = "Лимиты ${app.packageName}" },
                        colors = fcontrolCardColors_T7(),
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon_T4(app.packageName)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (app.unlimited) "Без лимита" else "${app.limitMinutes} минут")
                            }
                            Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                FcontrolIconButton_T25(enabled = !busy, onClick = { renaming = app }) {
                                    Icon(Icons.Default.Edit, "Переименовать ${app.packageName}")
                                }
                                FcontrolIconButton_T25(enabled = !busy, onClick = { viewModel.removeApp(app.packageName) }) {
                                    Icon(Icons.Default.Delete, "Удалить ${app.packageName}")
                                }
                            }
                        }
                    }
                }
            }
            Card(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .semantics { contentDescription = "Родительские действия" },
                colors = fcontrolCardColors_T7(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Управление", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                    notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ActionButton_T27(
                            "Добавить", Icons.Default.Add,
                            Modifier.weight(6f).semantics { contentDescription = "Добавить приложение" },
                        ) { viewModel.showAddApp() }
                        ActionButton_T27(
                            "PIN", Icons.Default.Key,
                            Modifier.weight(4f).semantics { contentDescription = "Сменить PIN" },
                            viewModel::showChangePin,
                        )
                        ActionButton_T27("Выйти", Icons.AutoMirrored.Filled.ExitToApp, Modifier.weight(5f), exitChildMode)
                    }
                }
            }
        }
    }
}

@Composable
private fun RenameAppDialog_T17(
    packageName: String,
    label: String,
    error: String?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember(packageName) { mutableStateOf(label) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Название приложения") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true,
                    enabled = !busy, modifier = Modifier.semantics { contentDescription = "Название $packageName" })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            FcontrolOutlinedButton_T7(enabled = !busy && name.isNotBlank(), onClick = { onSave(name) }) { Text("Сохранить") }
        },
        dismissButton = {
            FcontrolOutlinedButton_T7(enabled = !busy, onClick = onDismiss) { Text("Отмена") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAppScreen_T4(apps: List<LaunchableApp_T4>, error: String?, busy: Boolean, viewModel: FcontrolViewModel_T4) {
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<LaunchableApp_T4?>(null) }
    renaming?.let { app ->
        RenameAppDialog_T17(app.packageName, app.label, error, busy,
            onDismiss = { renaming = null },
            onSave = { name -> viewModel.renameApp(app.packageName, name, query) { renaming = null } })
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Добавить приложение") },
            navigationIcon = { FcontrolIconButton_T25(onClick = viewModel::showAdmin) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp)) {
            OutlinedTextField(
                query,
                { query = it; viewModel.showAddApp(it) },
                label = { Text("Поиск") },
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(apps, key = LaunchableApp_T4::packageName) { app ->
                    Card(
                        onClick = { if (!app.added && !busy) viewModel.addApp(app.packageName) },
                        modifier = Modifier.semantics {
                            contentDescription = if (app.added) "Приложение ${app.packageName}" else "Добавить ${app.packageName}"
                        },
                        colors = fcontrolCardColors_T7(),
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon_T4(app.packageName)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(app.label)
                                if (app.added) Text("Добавлено", style = MaterialTheme.typography.bodySmall)
                            }
                            FcontrolIconButton_T25(enabled = !busy, onClick = { renaming = app }) {
                                Icon(Icons.Default.Edit, "Переименовать ${app.packageName}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LimitsScreen_T4(
    appName: String,
    source: List<DailyLimitEntity_T4>,
    error: String?,
    busy: Boolean,
    viewModel: FcontrolViewModel_T4,
) {
    val values = remember(source) {
        mutableStateListOf<Pair<Int, Boolean>>().apply {
            addAll((1..7).map { day -> source.firstOrNull { it.dayOfWeek == day }?.let { it.minutes to it.unlimited } ?: (60 to false) })
        }
    }
    val periods = remember(source) {
        mutableStateListOf<Pair<String, String>>().apply {
            addAll((1..7).map { day ->
                val limit = source.firstOrNull { it.dayOfWeek == day }
                formatAccessMinute_T17(limit?.startMinute ?: 0) to formatAccessMinute_T17(limit?.endMinute ?: 1440)
            })
        }
    }
    var timeError by remember(source) { mutableStateOf<String?>(null) }
    Scaffold(modifier = Modifier.imePadding(), topBar = {
        TopAppBar(
            title = {
                Column {
                    Text("Недельные лимиты", style = MaterialTheme.typography.titleMedium)
                    Text(
                        appName,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            navigationIcon = { FcontrolIconButton_T25(onClick = viewModel::showAdmin) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text("Период действует и при «Без лимита». 00:00–24:00 — весь день.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("День", Modifier.weight(1f))
                    Text("Лимит", Modifier.width(80.dp), textAlign = TextAlign.Center)
                    Text("Без лимита", Modifier.width(128.dp), textAlign = TextAlign.Center)
                }
                DAY_NAMES_T4.forEachIndexed { index, name ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        BasicTextField(
                            value = values[index].first.toString(),
                            onValueChange = { text -> values[index] = (text.filter(Char::isDigit).toIntOrNull() ?: 0) to values[index].second },
                            enabled = !values[index].second,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.bodyLarge.merge(
                                TextStyle(
                                    color = if (values[index].second) {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    textAlign = TextAlign.Center,
                                ),
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.width(80.dp).height(48.dp)
                                .semantics { contentDescription = "Лимит минут день ${index + 1}" },
                            decorationBox = { innerTextField ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { innerTextField() }
                            },
                        )
                        Box(Modifier.width(128.dp), contentAlignment = Alignment.Center) {
                            Switch(
                                checked = values[index].second,
                                onCheckedChange = { values[index] = values[index].first to it },
                                modifier = Modifier.semantics { contentDescription = "Без лимита день ${index + 1}" },
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("С")
                        PeriodTimeField_T17(periods[index].first, { periods[index] = it to periods[index].second },
                            "Начало периода день ${index + 1}", Modifier.weight(1f))
                        Text("до")
                        PeriodTimeField_T17(periods[index].second, { periods[index] = periods[index].first to it },
                            "Конец периода день ${index + 1}", Modifier.weight(1f))
                    }
                }
            }
            (timeError ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FcontrolOutlinedButton_T7(onClick = {
                    val monday = values.first()
                    for (index in 1..6) {
                        values[index] = monday
                        periods[index] = periods.first()
                    }
                }) { Text("Копировать понедельник") }
                FcontrolOutlinedButton_T7(enabled = !busy, onClick = {
                    val parsed = periods.map { parseAccessMinute_T17(it.first) to parseAccessMinute_T17(it.second) }
                    if (parsed.any { it.first == null || it.second == null }) {
                        timeError = "Укажите время в формате HH:MM от 00:00 до 24:00"
                    } else {
                        timeError = null
                        viewModel.saveLimits(values.toList(), parsed.map { requireNotNull(it.first) to requireNotNull(it.second) })
                    }
                }) { Text("Сохранить") }
            }
        }
    }
}

@Composable
private fun PeriodTimeField_T17(value: String, onChange: (String) -> Unit, description: String, modifier: Modifier) {
    BasicTextField(value, onChange, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.height(40.dp).semantics { contentDescription = description },
        decorationBox = { inner -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() } })
}

private fun formatAccessMinute_T17(minute: Int): String = "%02d:%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)

private fun parseAccessMinute_T17(value: String): Int? {
    val match = Regex("^([0-9]{1,2}):([0-9]{2})$").matchEntire(value.trim()) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    return if (hour in 0..24 && minute in 0..59 && (hour < 24 || minute == 0)) hour * 60 + minute else null
}

@Composable
private fun ChangePinScreen_T5(error: String?, viewModel: FcontrolViewModel_T4) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Смена PIN", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            currentPin,
            { currentPin = it.filter(Char::isDigit).take(PinVerifier_T4.LENGTH) },
            label = { Text("Действующий PIN") },
            keyboardOptions = PIN_KEYBOARD_OPTIONS_T11,
            visualTransformation = PasswordVisualTransformation(),
        )
        OutlinedTextField(
            newPin,
            { newPin = it.filter(Char::isDigit).take(PinVerifier_T4.LENGTH) },
            label = { Text("Новый PIN") },
            keyboardOptions = PIN_KEYBOARD_OPTIONS_T11,
            visualTransformation = PasswordVisualTransformation(),
        )
        OutlinedTextField(
            confirmation,
            { confirmation = it.filter(Char::isDigit).take(PinVerifier_T4.LENGTH) },
            label = { Text("Повторите новый PIN") },
            keyboardOptions = PIN_KEYBOARD_OPTIONS_T11,
            visualTransformation = PasswordVisualTransformation(),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FcontrolOutlinedButton_T7(onClick = viewModel::showAdmin) { Text("Назад") }
            FcontrolOutlinedButton_T7(
                onClick = { viewModel.changePin(currentPin, newPin, confirmation) },
                enabled = currentPin.length == PinVerifier_T4.LENGTH && newPin.length == PinVerifier_T4.LENGTH && confirmation.length == PinVerifier_T4.LENGTH,
            ) {
                Text("Сохранить")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryScreen_T4(
    history: List<DailyHistory_T4>,
    selectedEpochDay: Long?,
    selectedPackage: String?,
    viewModel: FcontrolViewModel_T4,
) {
    val selectedDay = history.firstOrNull { it.epochDay == selectedEpochDay }
    val selectedApp = selectedDay?.apps?.firstOrNull { it.packageName == selectedPackage }
    Scaffold(topBar = {
        TopAppBar(
            title = {
                Text(
                    selectedApp?.label
                        ?: selectedDay?.let { historyDayTitle_T6(it.epochDay) }
                        ?: "История",
                )
            },
            navigationIcon = {
                FcontrolIconButton_T25(onClick = viewModel::backHistory) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                }
            },
        )
    }) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                selectedDay == null -> {
                    if (history.isEmpty()) item { Text("История пока пуста") }
                    items(history, key = DailyHistory_T4::epochDay) { day ->
                        Card(
                            onClick = { viewModel.showHistoryDay(day.epochDay) },
                            modifier = Modifier.semantics { contentDescription = "История дня ${day.epochDay}" },
                            colors = fcontrolCardColors_T7(),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(historyDayTitle_T6(day.epochDay))
                                Text(
                                    formatDuration_T4(day.usedMillis),
                                    Modifier.semantics {
                                        contentDescription =
                                            "Фактическое время дня ${day.epochDay}: ${formatDuration_T4(day.usedMillis)}"
                                    },
                                )
                            }
                        }
                    }
                }

                selectedApp == null -> {
                    items(selectedDay.apps, key = { it.packageName }) { app ->
                        Card(
                            onClick = { viewModel.showHistoryApp(app.packageName) },
                            modifier = Modifier.semantics {
                                contentDescription = "История приложения ${app.packageName}"
                            },
                            colors = fcontrolCardColors_T7(),
                        ) {
                            Text(
                                "${app.label}: ${formatDuration_T4(app.usedMillis)}",
                                Modifier.fillMaxWidth().padding(12.dp),
                            )
                        }
                    }
                }

                else -> {
                    if (selectedApp.sessions.isEmpty()) item { Text("Журнал активности отсутствует") }
                    items(selectedApp.sessions) { session ->
                        Card(colors = fcontrolCardColors_T7()) {
                            Text(
                                historySessionTitle_T6(
                                    session.startedAtMillis,
                                    session.endedAtMillis,
                                    session.usedMillis,
                                ),
                                Modifier.fillMaxWidth().padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIcon_T4(packageName: String, contentDescription: String? = null) {
    val context = LocalContext.current
    val painter = remember(packageName) {
        runCatching { BitmapPainter(context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()) }.getOrNull()
    }
    if (painter != null) {
        androidx.compose.foundation.Image(painter, contentDescription, Modifier.size(48.dp))
    } else {
        Icon(Icons.Default.Lock, contentDescription, Modifier.size(48.dp))
    }
}

private fun formatDuration_T4(milliseconds: Long): String = "${milliseconds / 60_000L} мин"

private fun historyDayTitle_T6(epochDay: Long): String {
    val date = LocalDate.ofEpochDay(epochDay)
    return "${DAY_NAMES_T4[date.dayOfWeek.value - 1]}, ${date.format(HISTORY_DATE_FORMAT_T6)}"
}

private fun historySessionTitle_T6(startedAtMillis: Long, endedAtMillis: Long, durationMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val started = Instant.ofEpochMilli(startedAtMillis).atZone(zone).format(HISTORY_TIME_FORMAT_T6)
    val ended = Instant.ofEpochMilli(endedAtMillis).atZone(zone).format(HISTORY_TIME_FORMAT_T6)
    return "$started–$ended ${formatDuration_T4(durationMillis)}"
}

@Composable
private fun buttonBorder_T25(enabled: Boolean = true) = BorderStroke(
    1.dp,
    if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
)

@Composable
private fun FcontrolIconButton_T25(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        border = buttonBorder_T25(enabled),
        colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        content = content,
    )
}

@Composable
private fun ActionButton_T27(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    FcontrolOutlinedButton_T7(onClick, modifier, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FcontrolOutlinedButton_T7(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.primary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        ),
        border = buttonBorder_T25(enabled),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
private fun fcontrolCardColors_T7() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceVariant,
    contentColor = MaterialTheme.colorScheme.onSurface,
)

private val PIN_KEYBOARD_OPTIONS_T11 = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
private val HISTORY_DATE_FORMAT_T6 = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val HISTORY_TIME_FORMAT_T6 = DateTimeFormatter.ofPattern("HH:mm")

private val FCONTROL_DARK_COLORS_T7 = darkColorScheme(
    primary = Color(0xFF78BEFF),
    onPrimary = Color(0xFF08233A),
    primaryContainer = Color(0xFF252A31),
    onPrimaryContainer = Color(0xFFE5E7EB),
    secondary = Color(0xFFA9C7E8),
    onSecondary = Color(0xFF132A3D),
    secondaryContainer = Color(0xFF252A31),
    onSecondaryContainer = Color(0xFFD7E9FC),
    tertiary = Color(0xFFB8C8DB),
    onTertiary = Color(0xFF223142),
    tertiaryContainer = Color(0xFF252A31),
    onTertiaryContainer = Color(0xFFDCE7F5),
    background = Color(0xFF17191C),
    onBackground = Color(0xFFE5E7EB),
    surface = Color(0xFF17191C),
    onSurface = Color(0xFFE5E7EB),
    surfaceVariant = Color(0xFF252A31),
    onSurfaceVariant = Color(0xFFC7CCD4),
    outline = Color(0xFF737A84),
    outlineVariant = Color(0xFF454B54),
    surfaceTint = Color(0xFF78BEFF),
    inverseSurface = Color(0xFFE5E7EB),
    inverseOnSurface = Color(0xFF252A31),
    inversePrimary = Color(0xFF00639B),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF353A42),
    surfaceDim = Color(0xFF111316),
    surfaceContainerLowest = Color(0xFF111316),
    surfaceContainerLow = Color(0xFF1C1F23),
    surfaceContainer = Color(0xFF20242A),
    surfaceContainerHigh = Color(0xFF252A31),
    surfaceContainerHighest = Color(0xFF2B3037),
)
