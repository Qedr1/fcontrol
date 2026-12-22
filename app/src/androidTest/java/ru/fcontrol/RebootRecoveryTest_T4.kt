package ru.fcontrol

import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.runtime.restoreAfterUnlock_T4
import ru.fcontrol.ui.MainActivity_T4

class RebootRecoveryTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun rebootRestoresChildMode() = runBlocking {
        val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
        DeviceTestSupport_T4.configureChild()
        app.repository.setChildMode(false)
        val dialer = requireNotNull(app.getSystemService(TelecomManager::class.java).defaultDialerPackage)
        app.repository.saveWeek(dialer, List(7) { 60 to true })
        val dialerIntent = requireNotNull(app.packageManager.getLaunchIntentForPackage(dialer))
        val lifecycle = ActivityLifecycleMonitorRegistry.getInstance()
        val interrupt = ActivityLifecycleCallback { activity, stage ->
            if (activity is MainActivity_T4 && stage == Stage.RESUMED) activity.startActivity(dialerIntent)
        }
        lifecycle.addLifecycleCallback(interrupt)
        try {
            restoreAfterUnlock_T4(app)
            assertTrue("Звонилка должна прервать запуск", DeviceTestSupport_T4.waitForPackage(dialer))
        } finally {
            lifecycle.removeLifecycleCallback(interrupt)
        }
        val ordinaryLaunch = dialerLockTaskAuth(dialer)
        DeviceTestSupport_T4.device.pressBack()
        assertTrue(DeviceTestSupport_T4.waitForPackage(app.packageName))
        DeviceTestSupport_T4.requireText("Настройки")
        assertTrue("После возврата первым должен закрепиться fcontrol",
            DeviceTestSupport_T4.waitForState_T12 { DeviceTestSupport_T4.launcherOwnsLockTask() })
        assertTrue(app.repository.isChildMode())
        val manager = DeviceTestSupport_T4.context.getSystemService(DevicePolicyManager::class.java)
        assertTrue(manager.isLockTaskPermitted(DeviceTestSupport_T4.context.packageName))
        val home = DeviceTestSupport_T4.context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )
        assertEquals(DeviceTestSupport_T4.context.packageName, home?.activityInfo?.packageName)
        DeviceTestSupport_T4.clickTextOrDescription("Приложение $dialer")
        assertTrue(DeviceTestSupport_T4.waitForPackage(dialer))
        assertEquals("Плитка изменила режим запуска звонилки", ordinaryLaunch, dialerLockTaskAuth(dialer))
        assertTrue(DeviceTestSupport_T4.launcherOwnsLockTask())
        DeviceTestSupport_T4.device.pressBack()
        assertTrue(DeviceTestSupport_T4.waitForPackage(app.packageName))
    }

    private fun dialerLockTaskAuth(dialer: String): String {
        val task = DeviceTestSupport_T4.shell("dumpsys activity recents")
            .substringAfter("* Recent #0:", "").substringBefore("* Recent #")
        check("mActivityComponent=$dialer/" in task) { "Звонилка не является текущей задачей" }
        return requireNotNull(Regex("mLockTaskAuth=(LOCK_TASK_AUTH_[A-Z_]+)").find(task)) {
            "Android не вернул режим Lock Task звонилки"
        }.groupValues[1]
    }
}
