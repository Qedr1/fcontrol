package ru.fcontrol

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.database.sqlite.SQLiteDatabase
import android.media.AudioManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import androidx.test.uiautomator.Until
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import ru.fcontrol.data.DailyLimitEntity_T4
import ru.fcontrol.domain.LaunchableApp_T4
import ru.fcontrol.ui.MainActivity_T4
import ru.fcontrol.runtime.UsageMonitorService_T4
import ru.fcontrol.admin.FcontrolDeviceAdminReceiver
import java.io.FileInputStream
import java.time.LocalDate

object DeviceTestSupport_T4 {
    val context: Context
        get() = ApplicationProvider.getApplicationContext()

    val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    fun requireTargetPhone() {
        require(context.getSystemService(android.os.UserManager::class.java).isSystemUser) {
            "Для тестов нужен основной пользователь Android"
        }
    }

    fun requireDeviceOwner() {
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        check(manager.isDeviceOwnerApp(context.packageName)) { "ru.fcontrol должен быть Device Owner" }
    }

    fun requireUsageAccess() {
        check(context.fcontrolApplication_T4.policyController.hasUsageAccess()) {
            "Для теста нужен включённый доступ к статистике использования"
        }
    }

    fun resetPolicyData() = runBlocking {
        context.stopService(Intent(context, UsageMonitorService_T4::class.java))
        context.fcontrolApplication_T4.repository.clearForFunctionalTest()
    }

    fun defaultApps(): List<LaunchableApp_T4> {
        val packageManager = context.packageManager
        val packages = buildSet {
            packageManager.resolveActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let(::add)
            Telephony.Sms.getDefaultSmsPackage(context)?.let(::add)
            context.getSystemService(TelecomManager::class.java).defaultDialerPackage?.let(::add)
        }
        return packages.map { packageName ->
            val info = packageManager.getApplicationInfo(packageName, 0)
            LaunchableApp_T4(packageName, packageManager.getApplicationLabel(info).toString())
        }
    }

    fun realLaunchableApps(count: Int): List<LaunchableApp_T4> {
        val packageManager = context.packageManager
        val excluded = defaultApps().mapTo(mutableSetOf()) { it.packageName }.apply {
            add(context.packageName)
            packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL,
            ).mapTo(this) { it.activityInfo.packageName }
            add("com.android.settings")
        }
        val launchables = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL,
        )
        val ordered = launchables
            .distinctBy { it.activityInfo.packageName }
            .filterNot { it.activityInfo.packageName in excluded }
            .take(count)
        require(ordered.size == count) { "На телефоне недостаточно обычных запускаемых приложений" }
        return ordered.map { resolved ->
            LaunchableApp_T4(resolved.activityInfo.packageName, resolved.loadLabel(packageManager).toString())
        }
    }

    fun realLaunchableApp(): LaunchableApp_T4 = realLaunchableApps(1).single()

    fun configureChild(pin: String = "2468", target: LaunchableApp_T4? = null, unlimited: Boolean = true) = runBlocking {
        val app = context.fcontrolApplication_T4
        app.repository.initializeDefaults()
        app.repository.savePin(pin)
        app.repository.setChildMode(true)
        target?.let {
            app.repository.addApp(it.packageName)
            app.repository.saveWeek(it.packageName, List(7) { 60 to unlimited })
        }
    }

    fun setTodayLimit(packageName: String, minutes: Int, unlimited: Boolean = false) = runBlocking {
        val app = context.fcontrolApplication_T4
        val existing = app.repository.limits(packageName).associateBy(DailyLimitEntity_T4::dayOfWeek)
        val today = LocalDate.now().dayOfWeek.value
        app.repository.saveWeek(
            packageName,
            (1..7).map { day ->
                if (day == today) minutes to unlimited
                else existing[day]?.let { it.minutes to it.unlimited } ?: (60 to false)
            },
        )
    }

    fun launch() {
        context.startActivity(
            Intent(context, MainActivity_T4::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        device.waitForIdle()
    }

    val systemHomeFixture_T12: ComponentName by lazy {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
        val resolved = checkNotNull(context.packageManager.resolveActivity(home, flags)) {
            "Не найден штатный лаунчер"
        }
        check(resolved.priority >= 0 && resolved.activityInfo.packageName != context.packageName)
        ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name)
    }

    fun resolvedHome_T12(): ComponentName? = context.packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.MATCH_DEFAULT_ONLY,
    )?.activityInfo?.let { ComponentName(it.packageName, it.name) }

    fun waitForState_T12(condition: () -> Boolean): Boolean = device.wait(object : SearchCondition<Boolean>() {
        override fun apply(searchable: Searchable): Boolean = condition()
    }, 5_000L)

    fun launcherOwnsLockTask(): Boolean {
        val state = shell("dumpsys activity activities")
        val root = state.substringAfter("mLockTaskModeTasks=", "").lineSequence()
            .firstOrNull { it.trimStart().startsWith("#0 ") } ?: return false
        return "mLockTaskModeState=LOCKED" in state &&
            root.substringAfter(" A=", "").substringBefore(' ').substringAfter(':') == context.packageName
    }

    fun useSystemHomeFixture_T12() {
        requireTargetPhone()
        requireDeviceOwner()
        check(context.packageManager.getActivityInfo(systemHomeFixture_T12, 0).exported)
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, FcontrolDeviceAdminReceiver::class.java)
        manager.clearPackagePersistentPreferredActivities(admin, context.packageName)
        manager.addPersistentPreferredActivity(
            admin,
            android.content.IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            },
            systemHomeFixture_T12,
        )
        check(waitForState_T12 {
            resolvedHome_T12() == systemHomeFixture_T12 &&
                shell("cmd role get-role-holders --user 0 android.app.role.HOME").trim() == systemHomeFixture_T12.packageName
        }) { "Не установлен тестовый Home: ${resolvedHome_T12()}" }
    }

    fun closeFixtureTasks_T12() {
        val app = context.fcontrolApplication_T4
        runBlocking { app.repository.setChildMode(false) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            val activities = Stage.values().filter { it != Stage.DESTROYED }
                .flatMap { monitor.getActivitiesInStage(it) }.filterIsInstance<MainActivity_T4>().distinct()
            val current = monitor.getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity_T4>().firstOrNull()
                ?: activities.firstOrNull()
            current?.let(app.policyController::exitChildMode)
            context.getSystemService(ActivityManager::class.java).appTasks.forEach { it.finishAndRemoveTask() }
        }
        check(waitForState_T12 {
            var hasLiveActivity = true
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val monitor = ActivityLifecycleMonitorRegistry.getInstance()
                hasLiveActivity = Stage.values().filter { it != Stage.DESTROYED }
                    .any { stage -> monitor.getActivitiesInStage(stage).any { it is MainActivity_T4 } }
            }
            !hasLiveActivity && context.getSystemService(ActivityManager::class.java).appTasks.isEmpty()
        }) { "Тестовые экраны fcontrol должны быть закрыты" }
    }

    fun requireText(text: String, timeoutMillis: Long = 5_000L) {
        val found = device.wait(Until.findObject(By.text(text)), timeoutMillis)
            ?: device.wait(Until.findObject(By.desc(text)), timeoutMillis)
        assertNotNull("Не найден текст или описание: $text", found)
    }

    fun clickTextOrDescription(text: String, timeoutMillis: Long = 5_000L) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            val found = device.findObject(By.text(text)) ?: device.findObject(By.desc(text))
            if (found != null) {
                try {
                    found.click()
                    device.waitForIdle()
                    return
                } catch (_: StaleObjectException) {
                    continue
                }
            }
            SystemClock.sleep(100L)
        }
        error("Не найден стабильный элемент: $text")
    }

    fun longClickTextOrDescription(text: String, timeoutMillis: Long = 5_000L) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            val found = device.findObject(By.text(text)) ?: device.findObject(By.desc(text))
            if (found != null) {
                try {
                    found.longClick()
                    device.waitForIdle()
                    return
                } catch (_: StaleObjectException) {
                    continue
                }
            }
            SystemClock.sleep(100L)
        }
        error("Не найден стабильный элемент для долгого нажатия: $text")
    }

    fun verifyHardwareVolumeAndForeground() {
        val audio = context.getSystemService(AudioManager::class.java)
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val keyCode = if (before < audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) {
            android.view.KeyEvent.KEYCODE_VOLUME_UP
        } else {
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        }
        device.pressKeyCode(keyCode)
        val deadline = SystemClock.elapsedRealtime() + 3_000L
        var after = before
        while (after == before && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100L)
            after = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        check(after != before) { "Аппаратная регулировка громкости не изменила уровень" }
    }

    fun waitForPackage(packageName: String, timeoutMillis: Long = 8_000L): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (device.currentPackageName == packageName) return true
            SystemClock.sleep(200L)
        }
        return device.currentPackageName == packageName
    }

    fun shell(command: String): String {
        val descriptor: ParcelFileDescriptor = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(command)
        return FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }
    }

    fun storedPinLockUntilMillis(): Long? {
        val database = SQLiteDatabase.openDatabase(
            context.getDatabasePath("fcontrol.db").path,
            null,
            SQLiteDatabase.OPEN_READWRITE,
        )
        return try {
            database.rawQuery(
                "SELECT value FROM settings WHERE `key` = ? LIMIT 1",
                arrayOf("pin_lock_until"),
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).toLongOrNull() else null
            }
        } finally {
            database.close()
        }
    }

    fun expirePinLockForFunctionalTest(afterMillis: Long = 0L) {
        val database = SQLiteDatabase.openDatabase(
            context.getDatabasePath("fcontrol.db").path,
            null,
            SQLiteDatabase.OPEN_READWRITE,
        )
        try {
            database.execSQL(
                "UPDATE settings SET value = ? WHERE `key` = ?",
                arrayOf((System.currentTimeMillis() + afterMillis - 1L).toString(), "pin_lock_until"),
            )
        } finally {
            database.close()
        }
    }
}
