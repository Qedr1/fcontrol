package ru.fcontrol

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.os.SystemClock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RecentAppsGestureTest_T4 : FunctionalDeviceTest_T4() {
    private val packageName: String
        get() = DeviceTestSupport_T4.context.packageName

    @Before
    fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test
    fun recentAppsGestureCannotCloseLauncher() {
        DeviceTestSupport_T4.configureChild()
        DeviceTestSupport_T4.launch()
        assertTrue(DeviceTestSupport_T4.waitForPackage(packageName))
        assertChildShellRemainsLocked("до жеста Overview")

        performOverviewGesture()
        assertChildShellRemainsLocked("после жеста Overview")

        val width = DeviceTestSupport_T4.device.displayWidth
        val height = DeviceTestSupport_T4.device.displayHeight
        DeviceTestSupport_T4.device.swipe(
            width / 2,
            height * 2 / 3,
            width / 2,
            height / 5,
            30,
        )
        DeviceTestSupport_T4.device.waitForIdle()
        assertChildShellRemainsLocked("после попытки смахнуть карточку fcontrol")

        DeviceTestSupport_T4.shell("input keyevent KEYCODE_APP_SWITCH")
        DeviceTestSupport_T4.device.waitForIdle()
        assertChildShellRemainsLocked("после системной команды Overview")

        DeviceTestSupport_T4.device.pressHome()
        assertTrue(DeviceTestSupport_T4.waitForPackage(packageName))
        assertChildShellRemainsLocked("после Home")
    }

    private fun performOverviewGesture() {
        val width = DeviceTestSupport_T4.device.displayWidth
        val height = DeviceTestSupport_T4.device.displayHeight
        val x = width / 2
        DeviceTestSupport_T4.shell("input motionevent DOWN $x ${height - 5}")
        DeviceTestSupport_T4.shell("input motionevent MOVE $x ${height * 7 / 8}")
        DeviceTestSupport_T4.shell("input motionevent MOVE $x ${height * 4 / 5}")
        SystemClock.sleep(1_000L)
        DeviceTestSupport_T4.shell("input motionevent UP $x ${height * 4 / 5}")
        DeviceTestSupport_T4.device.waitForIdle()
    }

    private fun assertChildShellRemainsLocked(stage: String) {
        val context = DeviceTestSupport_T4.context
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val devicePolicyManager = context.getSystemService(DevicePolicyManager::class.java)
        val windowState = DeviceTestSupport_T4.shell("dumpsys window")
        val activityState = DeviceTestSupport_T4.shell("dumpsys activity activities")
        val home = DeviceTestSupport_T4.shell(
            "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME",
        )
        val serviceState = DeviceTestSupport_T4.shell("dumpsys activity services $packageName")

        assertTrue("fcontrol потерял фокус $stage", DeviceTestSupport_T4.waitForPackage(packageName, 3_000L))
        assertFalse(
            "Экран недавних приложений получил фокус $stage",
            windowState.lineSequence()
                .filter { it.contains("mCurrentFocus=") || it.contains("mFocusedApp=") }
                .any { it.contains("com.android.quickstep.RecentsActivity") },
        )
        assertFalse(
            "Карусель недавних приложений стала видимой $stage",
            activityState.lineSequence()
                .filter { it.contains("type=recents") }
                .any { it.contains("visible=true") || it.contains("visibleRequested=true") },
        )
        assertTrue(
            "Lock Task отключён $stage",
            activityManager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_LOCKED,
        )
        assertTrue("fcontrol перестал быть Home $stage", home.contains(packageName))
        assertTrue("Задача fcontrol удалена $stage", activityState.contains("$packageName/.ui.MainActivity_T4"))
        assertTrue("Device Owner потерян $stage", devicePolicyManager.isDeviceOwnerApp(packageName))
        assertTrue("fcontrol исключён из Lock Task allowlist $stage", devicePolicyManager.isLockTaskPermitted(packageName))
        assertTrue("Монитор использования остановлен $stage", serviceState.contains("UsageMonitorService_T4"))
    }
}
