package ru.fcontrol

import android.app.admin.DevicePolicyManager
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.domain.LaunchableApp_T4

class UsageEnforcementTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun usageLimitFinishesTask() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        DeviceTestSupport_T4.configureChild(target = target, unlimited = false)
        DeviceTestSupport_T4.setTodayLimit(target.packageName, 0)
        val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
        runBlocking { app.policyController.refreshAllowlist(app.repository.allowedPackages()) }
        val manager = DeviceTestSupport_T4.context.getSystemService(DevicePolicyManager::class.java)
        assertFalse("Нулевой лимит оставил пакет в allowlist", manager.isLockTaskPermitted(target.packageName))

        DeviceTestSupport_T4.setTodayLimit(target.packageName, 1)
        runBlocking {
            app.policyController.refreshAllowlist(app.repository.allowedPackages())
        }
        DeviceTestSupport_T4.launch()
        assertTrue(manager.isLockTaskPermitted(DeviceTestSupport_T4.context.packageName))
        DeviceTestSupport_T4.clickTextOrDescription(target.label)
        assertTrue(DeviceTestSupport_T4.waitForPackage(target.packageName))
        val deadline = SystemClock.elapsedRealtime() + 75_000L
        while (manager.isLockTaskPermitted(target.packageName) && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(250L)
        }
        assertFalse("Пакет остался в Lock Task allowlist после лимита", manager.isLockTaskPermitted(target.packageName))
        assertTrue(DeviceTestSupport_T4.waitForPackage(DeviceTestSupport_T4.context.packageName))
    }
}

/** Observe the real app's retained window using an isolated fcontrol policy fixture. */
class UsageForegroundTest_T19 : FunctionalDeviceTest_T4() {
    @Test fun foregroundWindowCountsUntilHome() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        val context = DeviceTestSupport_T4.context
        val device = DeviceTestSupport_T4.device
        val target = InstrumentationRegistry.getArguments().getString("usagePackage") ?: "ru.oneme.app"
        val info = context.packageManager.getApplicationInfo(target, 0)
        DeviceTestSupport_T4.resetPolicyData()
        DeviceTestSupport_T4.configureChild(target = LaunchableApp_T4(
            target, context.packageManager.getApplicationLabel(info).toString()), unlimited = false)
        val repository = context.fcontrolApplication_T4.repository
        fun used(): Long = runBlocking {
            val app = requireNotNull(repository.managedApp(target)) { "Manage $target before testing" }
            check(!app.blocked) { "The observation requires an available app" }
            app.usedMillis
        }
        fun observe(timeout: Long, condition: () -> Boolean): Boolean = device.wait(object : SearchCondition<Boolean>() {
            override fun apply(searchable: Searchable): Boolean = condition()
        }, timeout)
        // Instrumentation restarts the app process, so enter through the launcher to start its monitor.
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Иконка $target")
        assertTrue("The real target window did not open", DeviceTestSupport_T4.waitForPackage(target))
        val before = used()
        assertTrue("Foreground window did not record five seconds of usage", observe(12_000L) {
            assertTrue("Target left the foreground during observation", device.currentPackageName == target)
            used() - before >= 5_000L
        })
        device.pressHome()
        assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
        val atHome = used()
        val started = SystemClock.elapsedRealtime()
        assertTrue("Usage continued after Home", observe(8_000L) {
            assertTrue("Target usage grew in the background", used() - atHome <= 2_000L)
            SystemClock.elapsedRealtime() - started >= 5_000L
        })
    }
}
