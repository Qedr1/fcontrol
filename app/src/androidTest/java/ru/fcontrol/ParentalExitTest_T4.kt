package ru.fcontrol

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.ui.MainActivity_T4
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList

class ParentalExitTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun parentalExitRequiresPin() {
        val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
        DeviceTestSupport_T4.configureChild()
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        DeviceTestSupport_T4.requireText("Родительский доступ")
        val field = DeviceTestSupport_T4.device.findObjects(By.clazz("android.widget.EditText")).first()
        field.text = "1357"
        DeviceTestSupport_T4.requireText("PIN неверный. Ввод заблокирован на 2 минуты")
        val manager = DeviceTestSupport_T4.context.getSystemService(DevicePolicyManager::class.java)
        assertTrue(manager.isLockTaskPermitted(DeviceTestSupport_T4.context.packageName))

        DeviceTestSupport_T4.expirePinLockForFunctionalTest()
        val launchOrders = listOf(
            listOf(Launch_T12.APP),
            listOf(Launch_T12.HOME),
            listOf(Launch_T12.APP, Launch_T12.HOME),
            listOf(Launch_T12.HOME, Launch_T12.APP),
        )
        val defects = mutableListOf<String>()
        var coveredMultipleTasks = false
        for (launchOrder in launchOrders) {
            DeviceTestSupport_T4.closeFixtureTasks_T12()
            DeviceTestSupport_T4.resetPolicyData()
            DeviceTestSupport_T4.configureChild()
            val expectedData = runBlocking {
                val target = DeviceTestSupport_T4.defaultApps().first()
                app.repository.saveWeek(target.packageName, List(7) { 60 to false })
                val date = LocalDate.now()
                val start = date.atTime(10, 1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                app.repository.recordUsageSession(target.packageName, 12_000L, date, start, start + 12_000L, null)
                val dashboard = app.repository.dashboard()
                Triple(
                    dashboard,
                    dashboard.apps.associate { it.packageName to app.repository.limits(it.packageName) },
                    app.repository.history(),
                )
            }
            check(expectedData.third.isNotEmpty()) { "Для проверки сохранения нужна непустая история" }
            launchOrder.forEach { launch ->
                when (launch) {
                    Launch_T12.APP -> DeviceTestSupport_T4.launch()
                    Launch_T12.HOME -> {
                        runBlocking { app.policyController.prepareDeviceOwnerHome(app.repository.allowedPackages()) }
                        check(DeviceTestSupport_T4.waitForState_T12 {
                            DeviceTestSupport_T4.resolvedHome_T12() == ComponentName(app, MainActivity_T4::class.java) &&
                                DeviceTestSupport_T4.shell("cmd role get-role-holders --user 0 android.app.role.HOME").trim() == app.packageName
                        }) { "Home assignment must finish before the HOME fixture launch" }
                        DeviceTestSupport_T4.device.pressHome()
                    }
                }
                check(DeviceTestSupport_T4.waitForPackage(app.packageName)) { "The launch fixture must show fcontrol: $launchOrder" }
                DeviceTestSupport_T4.requireText("Настройки")
            }
            val taskCount = activityManager_T12().appTasks.size
            assertTrue("Должен быть создан стек $launchOrder", taskCount > 0)
            coveredMultipleTasks = coveredMultipleTasks || taskCount > 1
            DeviceTestSupport_T4.clickTextOrDescription("Настройки")
            DeviceTestSupport_T4.requireText("Родительский доступ")
            DeviceTestSupport_T4.device.findObjects(By.clazz("android.widget.EditText")).first().text = "2468"
            DeviceTestSupport_T4.requireText("Выйти")
            val homeAtDestruction = CopyOnWriteArrayList<ComponentName?>()
            val callback = ActivityLifecycleCallback { activity, stage ->
                if (activity is MainActivity_T4 && stage == Stage.DESTROYED) {
                    homeAtDestruction += DeviceTestSupport_T4.resolvedHome_T12()
                }
            }
            val lifecycle = ActivityLifecycleMonitorRegistry.getInstance()
            lifecycle.addLifecycleCallback(callback)
            try {
                DeviceTestSupport_T4.clickTextOrDescription("Выйти")
                checkExited_T12("$launchOrder: выход", defects)
                if (homeAtDestruction.isEmpty() || homeAtDestruction.any { it != DeviceTestSupport_T4.systemHomeFixture_T12 }) {
                    defects += "$launchOrder: Home не назначен штатному лаунчеру до уничтожения экранов"
                }
                DeviceTestSupport_T4.device.pressBack()
                checkExited_T12("$launchOrder: Назад", defects)
                DeviceTestSupport_T4.device.pressHome()
                checkExited_T12("$launchOrder: Home", defects)
            } finally {
                lifecycle.removeLifecycleCallback(callback)
            }
            assertTrue(manager.isDeviceOwnerApp(DeviceTestSupport_T4.context.packageName))
            if (activityManager_T12().lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) {
                defects += "$launchOrder: Lock Task остался включён"
            }
            if (DeviceTestSupport_T4.shell("dumpsys activity services ru.fcontrol").contains("UsageMonitorService_T4")) {
                defects += "$launchOrder: монитор остался запущен"
            }
            runBlocking {
                assertTrue(app.repository.verifyPin("2468"))
                assertFalse(app.repository.isChildMode())
                assertEquals("Список приложений и остатки должны сохраниться", expectedData.first,
                    app.repository.dashboard(time = expectedData.first.apps.first().observedTime))
                expectedData.second.forEach { (packageName, limits) ->
                    assertEquals("Недельные лимиты должны сохраниться", limits, app.repository.limits(packageName))
                }
                assertEquals("История и интервалы должны сохраниться", expectedData.third, app.repository.history())
            }
        }
        DeviceTestSupport_T4.closeFixtureTasks_T12()
        assertTrue("Проверка должна охватывать несколько собственных стеков", coveredMultipleTasks)
        assertTrue("Дефекты полного выхода: ${defects.joinToString()}", defects.isEmpty())
    }

    private fun activityManager_T12(): ActivityManager =
        DeviceTestSupport_T4.context.getSystemService(ActivityManager::class.java)

    private fun checkExited_T12(stage: String, defects: MutableList<String>) {
        val exited = DeviceTestSupport_T4.waitForState_T12 {
            DeviceTestSupport_T4.device.currentPackageName == DeviceTestSupport_T4.systemHomeFixture_T12.packageName &&
                DeviceTestSupport_T4.resolvedHome_T12() == DeviceTestSupport_T4.systemHomeFixture_T12 &&
                DeviceTestSupport_T4.shell("cmd role get-role-holders --user 0 android.app.role.HOME").trim() ==
                DeviceTestSupport_T4.systemHomeFixture_T12.packageName &&
                activityManager_T12().appTasks.isEmpty() &&
                !Regex("\\* Hist\\s+#\\d+: ActivityRecord\\{[^}]*ru\\.fcontrol/\\.ui\\.MainActivity_T4")
                    .containsMatchIn(DeviceTestSupport_T4.shell("dumpsys activity activities"))
        }
        if (!exited) defects += "$stage: экран или стек fcontrol остался после выхода"
    }

    private enum class Launch_T12 { APP, HOME }
}
