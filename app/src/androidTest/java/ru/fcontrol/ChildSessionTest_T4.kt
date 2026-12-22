package ru.fcontrol

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.telecom.TelecomManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.ui.MainActivity_T4

class ChildSessionTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun childSessionDeniesUnknownPackages() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        val expectedHome = ComponentName(DeviceTestSupport_T4.context, MainActivity_T4::class.java)
        val launchDefects = mutableListOf<String>()
        for (persistedChildMode in listOf(false, true)) {
            DeviceTestSupport_T4.closeFixtureTasks_T12()
            DeviceTestSupport_T4.resetPolicyData()
            DeviceTestSupport_T4.configureChild(target = target)
            runBlocking {
                val repository = DeviceTestSupport_T4.context.fcontrolApplication_T4.repository
                DeviceTestSupport_T4.defaultApps().forEach { app ->
                    repository.saveWeek(app.packageName, List(7) { 60 to true })
                }
                repository.setChildMode(false)
            }
            DeviceTestSupport_T4.useSystemHomeFixture_T12()
            runBlocking {
                DeviceTestSupport_T4.context.fcontrolApplication_T4.repository.setChildMode(persistedChildMode)
            }
            DeviceTestSupport_T4.launch()
            DeviceTestSupport_T4.requireText("Настройки")
            assertFalse(DeviceTestSupport_T4.device.hasObject(androidx.test.uiautomator.By.text("Родительский доступ")))
            if (!DeviceTestSupport_T4.waitForState_T12 {
                DeviceTestSupport_T4.resolvedHome_T12() == expectedHome &&
                    DeviceTestSupport_T4.shell("cmd role get-role-holders --user 0 android.app.role.HOME").trim() ==
                    DeviceTestSupport_T4.context.packageName &&
                    DeviceTestSupport_T4.launcherOwnsLockTask()
            }) {
                launchDefects += "childMode=$persistedChildMode: запуск не восстановил детский Home и Lock Task"
            }
            runBlocking {
                val repository = DeviceTestSupport_T4.context.fcontrolApplication_T4.repository
                assertTrue("Запуск должен сохранить детский режим", repository.isChildMode())
                assertTrue("Сохранённый PIN должен остаться действующим", repository.verifyPin("2468"))
            }
        }
        val activityManager = DeviceTestSupport_T4.context.getSystemService(ActivityManager::class.java)
        val existingTaskId = activityManager.appTasks.single().taskInfo.taskId
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        DeviceTestSupport_T4.requireText("Родительский доступ")
        DeviceTestSupport_T4.context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(expectedHome)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        DeviceTestSupport_T4.device.waitForIdle()
        DeviceTestSupport_T4.requireText("Настройки")
        assertFalse(DeviceTestSupport_T4.device.hasObject(androidx.test.uiautomator.By.text("Родительский доступ")))
        assertEquals("Повторный запуск должен использовать существующую задачу", existingTaskId, activityManager.appTasks.single().taskInfo.taskId)
        assertTrue("Повторный запуск должен сохранить детский режим", runBlocking {
            DeviceTestSupport_T4.context.fcontrolApplication_T4.repository.isChildMode()
        })
        assertTrue("Дефекты запуска: ${launchDefects.joinToString()}", launchDefects.isEmpty())
        val dialer = DeviceTestSupport_T4.context.getSystemService(TelecomManager::class.java).defaultDialerPackage
        (DeviceTestSupport_T4.defaultApps() + target).forEach { app ->
            DeviceTestSupport_T4.clickTextOrDescription(app.label)
            assertTrue("Не открылся ${app.packageName}", DeviceTestSupport_T4.waitForPackage(app.packageName))
            assertTrue("Потерян корень Lock Task при запуске ${app.packageName}", DeviceTestSupport_T4.launcherOwnsLockTask())
            if (app.packageName == dialer) {
                DeviceTestSupport_T4.device.pressBack()
            } else {
                DeviceTestSupport_T4.device.pressHome()
            }
            assertTrue(DeviceTestSupport_T4.waitForPackage(DeviceTestSupport_T4.context.packageName))
            assertTrue(DeviceTestSupport_T4.launcherOwnsLockTask())
        }
        DeviceTestSupport_T4.shell("am start -a android.settings.SETTINGS")
        assertFalse(DeviceTestSupport_T4.waitForPackage("com.android.settings", 2_000L))
        DeviceTestSupport_T4.device.openNotification()
        assertFalse(DeviceTestSupport_T4.waitForPackage("com.android.systemui", 2_000L))
        DeviceTestSupport_T4.device.pressRecentApps()
        assertTrue(DeviceTestSupport_T4.waitForPackage(DeviceTestSupport_T4.context.packageName))
        DeviceTestSupport_T4.verifyHardwareVolumeAndForeground()
    }
}
