package ru.fcontrol.ui

import android.app.Application
import android.content.pm.PackageManager
import android.net.wifi.SupplicantState
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.telephony.TelephonyManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.fcontrol.data.DailyLimitEntity_T4
import ru.fcontrol.domain.DailyHistory_T4
import ru.fcontrol.domain.Dashboard_T4
import ru.fcontrol.domain.LaunchableApp_T4
import ru.fcontrol.fcontrolApplication_T4
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class Screen_T4 { SETUP, CREATE_PIN, CHILD, PIN, ADMIN, ADD_APP, LIMITS, HISTORY, CHANGE_PIN }

internal val DAY_NAMES_T4 = listOf("ПНД", "ВТР", "СРД", "ЧТВ", "ПТН", "СБТ", "ВСК")
private val HEADER_MONTHS_T22 = listOf(
    "ЯНВ", "ФЕВ", "МАР", "АПР", "МАЙ", "ИЮН", "ИЮЛ", "АВГ", "СЕН", "ОКТ", "НОЯ", "ДЕК",
)

data class DeviceStatus_T17(
    val date: String = "",
    val time: String = "--:--",
    val batteryPercent: Int? = null,
    val cellularLevel: Int? = null,
    val wifiConnected: Boolean = false,
    val wifiLevel: Int? = null,
    val wifiMaxLevel: Int = 0,
)

data class UiState_T4(
    val screen: Screen_T4 = Screen_T4.SETUP,
    val deviceOwner: Boolean = false,
    val usageAccess: Boolean = false,
    val dashboard: Dashboard_T4 = Dashboard_T4(),
    val deviceStatus: DeviceStatus_T17 = DeviceStatus_T17(),
    val launchableApps: List<LaunchableApp_T4> = emptyList(),
    val history: List<DailyHistory_T4> = emptyList(),
    val selectedHistoryDay: Long? = null,
    val selectedHistoryPackage: String? = null,
    val selectedPackage: String? = null,
    val selectedLimits: List<DailyLimitEntity_T4> = emptyList(),
    val pendingRemoval: String? = null,
    val error: String? = null,
    val notice: String? = null,
    val pinLockedUntilMillis: Long? = null,
    val busy: Boolean = true,
)

internal const val PIN_LOCK_MESSAGE_T10 = "PIN неверный. Ввод заблокирован на 2 минуты"

class FcontrolViewModel_T4(application: Application) : AndroidViewModel(application) {
    private val app = application.fcontrolApplication_T4
    private val repository = app.repository
    private val policy = app.policyController
    private val mutableState = MutableStateFlow(UiState_T4())
    private var pinUnlockJob: Job? = null
    private var launchActivationJob: Job? = null
    private var launchActivationFailed = false
    val state: StateFlow<UiState_T4> = mutableState.asStateFlow()

    fun startChildSession() {
        if (launchActivationJob?.isActive == true) return
        launchActivationFailed = false
        launchActivationJob = execute(onFailure = { launchActivationFailed = true }) {
            repository.initializeDefaults()
            if (policy.isDeviceOwner() && repository.hasPin()) {
                repository.setChildMode(true)
            }
            loadState()
        }
    }

    fun refresh() {
        if (launchActivationJob?.isActive == true || launchActivationFailed) return
        execute { loadState() }
    }

    private suspend fun loadState() {
        repository.initializeDefaults()
        val owner = policy.isDeviceOwner()
        val access = policy.hasUsageAccess()
        val hasPin = repository.hasPin()
        val childMode = repository.isChildMode()
        val pinLockedUntil = repository.activePinLockUntilMillis()
        if (owner && (childMode || !hasPin)) {
            policy.prepareHomeForActiveSession(repository.allowedPackages())
        }
        val screen = when {
            !owner || !access -> Screen_T4.SETUP
            !hasPin -> Screen_T4.CREATE_PIN
            childMode -> Screen_T4.CHILD
            else -> Screen_T4.PIN
        }
        mutableState.value = mutableState.value.copy(
            screen = screen,
            deviceOwner = owner,
            usageAccess = access,
            dashboard = repository.dashboard(),
            deviceStatus = readDeviceStatus(),
            busy = false,
            error = if (screen == Screen_T4.PIN && pinLockedUntil != null) PIN_LOCK_MESSAGE_T10 else null,
            pinLockedUntilMillis = pinLockedUntil,
        )
        schedulePinUnlock(pinLockedUntil)
    }

    fun createPin(pin: String, confirmation: String) = execute {
        require(pin == confirmation) { "PIN не совпадает" }
        repository.savePin(pin)
        repository.setChildMode(true)
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.CHILD,
            dashboard = repository.dashboard(),
            error = null,
            pinLockedUntilMillis = null,
            busy = false,
        )
    }

    fun requestAdmin() {
        val locked = mutableState.value.pinLockedUntilMillis?.let { it > System.currentTimeMillis() } == true
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.PIN,
            pendingRemoval = null,
            error = if (locked) PIN_LOCK_MESSAGE_T10 else null,
        )
    }

    fun requestRemoval(packageName: String) {
        val locked = mutableState.value.pinLockedUntilMillis?.let { it > System.currentTimeMillis() } == true
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.PIN,
            pendingRemoval = packageName,
            error = if (locked) PIN_LOCK_MESSAGE_T10 else null,
        )
    }

    fun verifyPin(pin: String) = execute {
        val authentication = repository.authenticateParentPin(pin)
        if (authentication.authenticated) {
            val pendingRemoval = mutableState.value.pendingRemoval
            if (pendingRemoval != null) {
                repository.removeApp(pendingRemoval)
                syncAllowlist()
                mutableState.value = mutableState.value.copy(
                    screen = Screen_T4.CHILD,
                    dashboard = repository.dashboard(),
                    pendingRemoval = null,
                    error = null,
                    pinLockedUntilMillis = null,
                    busy = false,
                )
            } else {
                mutableState.value = mutableState.value.copy(
                    screen = Screen_T4.ADMIN,
                    error = null,
                    notice = null,
                    pinLockedUntilMillis = null,
                    busy = false,
                )
            }
        } else {
            mutableState.value = mutableState.value.copy(
                error = PIN_LOCK_MESSAGE_T10,
                pinLockedUntilMillis = authentication.lockedUntilMillis,
                busy = false,
            )
            schedulePinUnlock(authentication.lockedUntilMillis)
        }
    }

    fun showChild() = execute {
        repository.setChildMode(true)
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.CHILD,
            dashboard = repository.dashboard(),
            error = null,
            busy = false,
        )
    }

    fun showAddApp(query: String = "") = execute {
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.ADD_APP,
            launchableApps = repository.launchableApps(query),
            error = null,
            busy = false,
        )
    }

    fun addApp(packageName: String) = execute {
        repository.addApp(packageName)
        syncAllowlist()
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.ADMIN,
            dashboard = repository.dashboard(),
            busy = false,
        )
    }

    fun renameApp(packageName: String, label: String, query: String, onSaved: () -> Unit) = execute {
        repository.renameApp(packageName, label)
        mutableState.value = mutableState.value.copy(
            launchableApps = repository.launchableApps(query),
            dashboard = repository.dashboard(),
            busy = false,
            error = null,
        )
        onSaved()
    }

    fun removeApp(packageName: String) = execute {
        repository.removeApp(packageName)
        syncAllowlist()
        mutableState.value = mutableState.value.copy(
            dashboard = repository.dashboard(),
            busy = false,
        )
    }

    fun editLimits(packageName: String) = execute {
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.LIMITS,
            selectedPackage = packageName,
            selectedLimits = repository.limits(packageName),
            error = null,
            busy = false,
        )
    }

    fun saveLimits(values: List<Pair<Int, Boolean>>, periods: List<Pair<Int, Int>>) = execute {
        val packageName = requireNotNull(mutableState.value.selectedPackage)
        repository.saveWeek(packageName, values, periods)
        syncAllowlist()
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.ADMIN,
            dashboard = repository.dashboard(),
            busy = false,
        )
    }

    fun copyMonday() = execute {
        val packageName = requireNotNull(mutableState.value.selectedPackage)
        repository.copyMonday(packageName)
        mutableState.value = mutableState.value.copy(selectedLimits = repository.limits(packageName), busy = false)
    }

    fun showHistory() = execute {
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.HISTORY,
            history = repository.history(),
            selectedHistoryDay = null,
            selectedHistoryPackage = null,
            error = null,
            busy = false,
        )
    }

    fun showHistoryDay(epochDay: Long) {
        check(mutableState.value.history.any { it.epochDay == epochDay }) { "День истории не найден" }
        mutableState.value = mutableState.value.copy(
            selectedHistoryDay = epochDay,
            selectedHistoryPackage = null,
            error = null,
        )
    }

    fun showHistoryApp(packageName: String) {
        val selectedDay = mutableState.value.selectedHistoryDay
        check(
            mutableState.value.history
                .firstOrNull { it.epochDay == selectedDay }
                ?.apps
                ?.any { it.packageName == packageName } == true,
        ) { "Приложение в истории не найдено" }
        mutableState.value = mutableState.value.copy(selectedHistoryPackage = packageName, error = null)
    }

    fun backHistory() {
        val current = mutableState.value
        when {
            current.selectedHistoryPackage != null -> {
                mutableState.value = current.copy(selectedHistoryPackage = null, error = null)
            }

            current.selectedHistoryDay != null -> {
                mutableState.value = current.copy(selectedHistoryDay = null, error = null)
            }

            else -> showChild()
        }
    }

    fun refreshDashboard() {
        viewModelScope.launch {
            runCatching { repository.dashboard() }
                .onSuccess { dashboard ->
                    mutableState.value = mutableState.value.copy(dashboard = dashboard, deviceStatus = readDeviceStatus())
                }
        }
    }

    @Suppress("DEPRECATION") // The supported WifiManager API returns the current station connection on API 33+.
    private fun readDeviceStatus(): DeviceStatus_T17 {
        val now = LocalDateTime.now()
        val wifi = app.getSystemService(WifiManager::class.java)
        val connection = wifi?.connectionInfo
        val connected = wifi?.isWifiEnabled == true && connection?.supplicantState == SupplicantState.COMPLETED
        val battery = app.getSystemService(BatteryManager::class.java)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
        val signal = if (app.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS)) {
            app.getSystemService(TelephonyManager::class.java).signalStrength?.level
        } else null
        val weekday = DAY_NAMES_T4[now.dayOfWeek.value - 1]
        val month = HEADER_MONTHS_T22[now.monthValue - 1]
        return DeviceStatus_T17(
            date = "$weekday $month-${now.format(DateTimeFormatter.ofPattern("dd"))}",
            time = now.format(DateTimeFormatter.ofPattern("HH:mm")),
            batteryPercent = battery,
            cellularLevel = signal,
            wifiConnected = connected,
            wifiLevel = if (connected) wifi.calculateSignalLevel(connection.rssi) else null,
            wifiMaxLevel = if (connected) wifi.maxSignalLevel else 0,
        )
    }

    fun showAdmin() {
        mutableState.value = mutableState.value.copy(screen = Screen_T4.ADMIN, error = null)
    }

    fun showChangePin() {
        mutableState.value = mutableState.value.copy(screen = Screen_T4.CHANGE_PIN, error = null, notice = null)
    }

    fun changePin(currentPin: String, newPin: String, confirmation: String) = execute {
        require(newPin == confirmation) { "Новый PIN не совпадает" }
        check(repository.changePin(currentPin, newPin)) { "Неверный действующий PIN" }
        mutableState.value = mutableState.value.copy(
            screen = Screen_T4.ADMIN,
            error = null,
            notice = "PIN изменён",
            busy = false,
        )
    }

    fun markParentMode(onSaved: () -> Unit) = execute {
        repository.setChildMode(false)
        mutableState.value = mutableState.value.copy(busy = false)
        onSaved()
    }

    private suspend fun syncAllowlist() {
        policy.refreshAllowlist(repository.allowedPackages())
    }

    private fun schedulePinUnlock(lockedUntilMillis: Long?) {
        pinUnlockJob?.cancel()
        if (lockedUntilMillis == null) return
        pinUnlockJob = viewModelScope.launch {
            delay((lockedUntilMillis - System.currentTimeMillis()).coerceAtLeast(0L))
            val activeLock = repository.activePinLockUntilMillis()
            if (activeLock != null) {
                pinUnlockJob = null
                schedulePinUnlock(activeLock)
                return@launch
            }
            val current = mutableState.value
            if (current.pinLockedUntilMillis == lockedUntilMillis) {
                mutableState.value = current.copy(
                    pinLockedUntilMillis = null,
                    error = if (current.error == PIN_LOCK_MESSAGE_T10) null else current.error,
                )
            }
        }
    }

    private fun execute(
        onFailure: (Throwable) -> Unit = {},
        block: suspend () -> Unit,
    ): Job {
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        return viewModelScope.launch {
            runCatching { block() }
                .onFailure { error ->
                    onFailure(error)
                    mutableState.value = mutableState.value.copy(
                        busy = false,
                        error = error.message ?: "Операция не выполнена",
                    )
                }
        }
    }
}
