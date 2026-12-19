package ru.fcontrol

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class UsagePeriodTest_T17 : FunctionalDeviceTest_T4() {
    @Test fun unlimitedAppOpensAndClosesWithItsRealTimePeriod() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
        val target = DeviceTestSupport_T4.realLaunchableApp()
        DeviceTestSupport_T4.configureChild(target = target, unlimited = true)
        DeviceTestSupport_T4.launch()
        // Leave 10-70 seconds before the next tested minute, even when setup ends near a minute boundary.
        val opening = LocalDateTime.now().plusSeconds(70)
        val start = opening.hour * 60 + opening.minute
        val end = start + 1
        val context = DeviceTestSupport_T4.context
        val repository = context.fcontrolApplication_T4.repository
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        runBlocking {
            repository.saveWeek(target.packageName, List(7) { 60 to true }, List(7) { start to end })
        }
        assertTrue("Application must be denied before its period", waitFor(10_000L) {
            !manager.isLockTaskPermitted(target.packageName)
        })
        assertTrue("Opening period must grant access without restarting fcontrol", waitFor(75_000L) {
            manager.isLockTaskPermitted(target.packageName)
        })
        DeviceTestSupport_T4.clickTextOrDescription("Иконка ${target.packageName}")
        assertTrue(DeviceTestSupport_T4.waitForPackage(target.packageName))
        assertTrue("Period end must close the foreground app and revoke access even with unlimited minutes", waitFor(75_000L) {
            !manager.isLockTaskPermitted(target.packageName) &&
                DeviceTestSupport_T4.device.currentPackageName == context.packageName
        })
        assertEquals(ActivityManager.LOCK_TASK_MODE_LOCKED,
            context.getSystemService(ActivityManager::class.java).lockTaskModeState)
        DeviceTestSupport_T4.clickTextOrDescription("Иконка ${target.packageName}")
        assertEquals(context.packageName, DeviceTestSupport_T4.device.currentPackageName)
    }

    private fun waitFor(timeout: Long, condition: () -> Boolean): Boolean =
        DeviceTestSupport_T4.device.wait(object : SearchCondition<Boolean>() {
            override fun apply(searchable: Searchable): Boolean = condition()
        }, timeout)
}
