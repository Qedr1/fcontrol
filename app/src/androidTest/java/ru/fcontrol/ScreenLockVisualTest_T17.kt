package ru.fcontrol

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.os.Bundle
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import ru.fcontrol.admin.FcontrolDeviceAdminReceiver

/** Uses the configured system credential and physical power button without replacing app data. */
@RunWith(Parameterized::class)
class ScreenLockVisualTest_T17(private val title: String) {
    @Test
    fun systemLockScreenPreservesChildMode() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        val context = DeviceTestSupport_T4.context
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val policy = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, FcontrolDeviceAdminReceiver::class.java)
        check(keyguard.isDeviceSecure) { "Configure a system screen-lock credential before verification" }
        check(power.isInteractive && !keyguard.isKeyguardLocked) { "Unlock the phone before verification" }
        DeviceTestSupport_T4.launch()
        assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
        assertEquals(
            DevicePolicyManager.LOCK_TASK_FEATURE_HOME or DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD,
            policy.getLockTaskFeatures(admin),
        )
        status("T17 READY: Press the physical power button to turn the screen off, then on. Do not unlock yet.")
        assertTrue("No physical screen-off observed", waitFor { !power.isInteractive })
        assertTrue("System keyguard did not appear after screen-on", waitFor { power.isInteractive && keyguard.isKeyguardLocked })
        assertTrue("System keyguard is occluded", waitFor {
            DeviceTestSupport_T4.shell("dumpsys window policy").lineSequence()
                .any { it.trim().startsWith("mKeyguardOccluded=false ") }
        })
        val lockScreen = DeviceTestSupport_T4.device.findObject(By.pkg("com.android.systemui"))
        assertTrue("Native system lock screen must be visible", lockScreen != null &&
            lockScreen.visibleBounds.width() > 0 && lockScreen.visibleBounds.height() > 0)
        val screenshot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        try {
            assertTrue("Lock screen must occupy rendered pixels", screenshot.width > 0 && screenshot.height > 0)
        } finally {
            screenshot.recycle()
        }
        status("T17 LOCK SCREEN VERIFIED: Unlock manually with the existing system credential.")
        assertTrue("Manual unlock did not finish", waitFor { power.isInteractive && !keyguard.isKeyguardLocked })
        assertTrue("Child launcher did not return after unlock", DeviceTestSupport_T4.waitForPackage(context.packageName))
        assertEquals(ActivityManager.LOCK_TASK_MODE_LOCKED, context.getSystemService(ActivityManager::class.java).lockTaskModeState)
    }

    private fun status(message: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
            putString("stream", "\n$message\n")
        })
    }

    private fun waitFor(condition: () -> Boolean): Boolean = DeviceTestSupport_T4.device.wait(object : SearchCondition<Boolean>() {
        override fun apply(searchable: Searchable): Boolean = condition()
    }, 180_000L)

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<String>> = listOf(arrayOf("@visual System lock screen preserves child mode"))
    }
}
