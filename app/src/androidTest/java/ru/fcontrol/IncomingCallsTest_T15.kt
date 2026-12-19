package ru.fcontrol

import android.Manifest
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.os.Bundle
import android.telecom.TelecomManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.admin.FcontrolDeviceAdminReceiver
import java.util.regex.Pattern

/** Requires an external caller and a person to answer, reject, or cancel each real call. */
class IncomingCallsTest_T15 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
    }

    @Test fun incomingCallUsesNativeWindowAndRestoresRestrictions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val provider = requireNotNull(args.getString("callProvider")) { "Specify callProvider for a real incoming call" }
        val nativeUi = args.getString("callUiPackage") ?: provider
        val callWindowMarker = Pattern.compile(args.getString("callWindowMarker") ?: "(?iu).*(ответить|принять|answer|accept).*")
        require(listOf(provider, nativeUi).all { it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) })
        val scenarios = args.getString("callScenario")?.let(::listOf) ?: listOf("allowed", "blocked", "expired")
        require(scenarios.all { it in listOf("allowed", "blocked", "expired") })
        val context = DeviceTestSupport_T4.context
        val app = context.fcontrolApplication_T4
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        val telecom = context.getSystemService(TelecomManager::class.java)
        val admin = ComponentName(context, FcontrolDeviceAdminReceiver::class.java)
        val configurator = Configurator.getInstance()
        val idleTimeout = configurator.waitForIdleTimeout
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.READ_PHONE_STATE)
        try {
            configurator.setWaitForIdleTimeout(0)
            for (scenario in scenarios) {
                assertFalse("Finish the preceding call before preparing $scenario", telecom.isInCall)
                DeviceTestSupport_T4.resetPolicyData()
                DeviceTestSupport_T4.configureChild()
                runBlocking {
                    app.repository.addApp(provider)
                    app.repository.saveWeek(provider, List(7) { 60 to true })
                    when (scenario) {
                        "blocked" -> app.repository.removeApp(provider)
                        "expired" -> DeviceTestSupport_T4.setTodayLimit(provider, 0)
                    }
                    app.policyController.refreshAllowlist(app.repository.allowedPackages())
                }
                DeviceTestSupport_T4.launch()
                assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
                assertEquals(scenario == "allowed", manager.isLockTaskPermitted(provider))
                val baseline = manager.getLockTaskPackages(admin).toSet()
                instrumentation.sendStatus(2, Bundle().apply {
                    putString("stream", "\nT15 READY: provider=$provider scenario=$scenario. Place a real incoming call, then answer, reject, or cancel it.\n")
                })
                assertTrue("No real incoming call arrived", waitUntil(180_000L) { telecom.isInCall })
                assertTrue("Original call window did not appear", waitUntil(15_000L) {
                    val device = DeviceTestSupport_T4.device
                    device.currentPackageName == nativeUi &&
                        (device.hasObject(By.text(callWindowMarker)) || device.hasObject(By.desc(callWindowMarker)))
                })
                assertTrue("Native call package is not allowed during the call", manager.isLockTaskPermitted(nativeUi))
                instrumentation.sendStatus(2, Bundle().apply {
                    putString("stream", "\nT15 WINDOW VERIFIED: $provider $scenario. Answer, reject, or cancel the real call now.\n")
                })
                assertEquals(
                    DevicePolicyManager.LOCK_TASK_FEATURE_HOME or DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD,
                    manager.getLockTaskFeatures(admin),
                )
                assertEquals(ActivityManager.LOCK_TASK_MODE_LOCKED, context.getSystemService(ActivityManager::class.java).lockTaskModeState)
                assertTrue("Call did not finish", waitUntil(180_000L) {
                    if (telecom.isInCall) {
                        assertTrue("Policy update revoked an active call", manager.isLockTaskPermitted(nativeUi))
                        false
                    } else true
                })
                assertTrue("Temporary call access survived call completion", waitUntil(10_000L) {
                    manager.getLockTaskPackages(admin).toSet() == baseline
                })
                assertEquals(scenario == "allowed", manager.isLockTaskPermitted(provider))
                DeviceTestSupport_T4.device.pressHome()
                assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
                DeviceTestSupport_T4.device.openNotification()
                assertFalse(DeviceTestSupport_T4.waitForPackage("com.android.systemui", 2_000L))
                assertTrue(DeviceTestSupport_T4.device.hasObject(By.desc("Настройки")))
                assertTrue("The fixture PIN changed", runBlocking { app.repository.verifyPin("2468") })
            }
        } finally {
            configurator.setWaitForIdleTimeout(idleTimeout)
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    private fun waitUntil(timeoutMillis: Long, condition: () -> Boolean): Boolean =
        DeviceTestSupport_T4.device.wait(object : SearchCondition<Boolean>() {
            override fun apply(searchable: Searchable): Boolean = condition()
        }, timeoutMillis)
}

/** Exercises a real outgoing call and removes the dialer through the authenticated parent UI. */
class OutgoingCallsTest_T17 : FunctionalDeviceTest_T4() {
    @Test fun outgoingCallShowsNativeWindowAndRevokesDialerDependency() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        val context = DeviceTestSupport_T4.context
        val telecom = context.getSystemService(TelecomManager::class.java)
        val dialer = requireNotNull(telecom.defaultDialerPackage)
        val nativeUi = requireNotNull(InstrumentationRegistry.getArguments().getString("callUiPackage")) {
            "Specify the observed native call-window package in callUiPackage"
        }
        val callDispatcher = requireNotNull(InstrumentationRegistry.getArguments().getString("callDispatcherPackage")) {
            "Specify the observed system call-dispatcher package in callDispatcherPackage"
        }
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val configurator = Configurator.getInstance()
        val idleTimeout = configurator.waitForIdleTimeout
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.READ_PHONE_STATE)
        try {
            configurator.setWaitForIdleTimeout(0)
            assertFalse("Finish any active call before verification", telecom.isInCall)
            DeviceTestSupport_T4.resetPolicyData()
            DeviceTestSupport_T4.configureChild()
            DeviceTestSupport_T4.launch()
            assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
            assertTrue("Default dialer must be permitted", manager.isLockTaskPermitted(dialer))
            assertTrue("System call-window dependency must be permitted before dialing", manager.isLockTaskPermitted(nativeUi))
            assertTrue("System call-dispatcher dependency must be permitted before dialing", manager.isLockTaskPermitted(callDispatcher))
            DeviceTestSupport_T4.clickTextOrDescription("Иконка $dialer")
            assertTrue(DeviceTestSupport_T4.waitForPackage(dialer))
            instrumentation.sendStatus(2, Bundle().apply {
                putString("stream", "\nT17 OUTGOING READY: Dial the agreed second phone manually. Keep the call open until WINDOW VERIFIED.\n")
            })
            assertTrue("No outgoing call started", waitUntil { telecom.isInCall })
            assertTrue("Native outgoing call window did not appear", waitUntil(15_000L) {
                DeviceTestSupport_T4.device.currentPackageName == nativeUi &&
                    DeviceTestSupport_T4.device.hasObject(By.pkg(nativeUi))
            })
            assertEquals(ActivityManager.LOCK_TASK_MODE_LOCKED, context.getSystemService(ActivityManager::class.java).lockTaskModeState)
            instrumentation.sendStatus(2, Bundle().apply {
                putString("stream", "\nT17 OUTGOING WINDOW VERIFIED: Answer and end the real call now.\n")
            })
            assertTrue("Real outgoing call did not finish", waitUntil { !telecom.isInCall })
            DeviceTestSupport_T4.device.pressHome()
            assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
            DeviceTestSupport_T4.device.waitForIdle(5_000L)
            DeviceTestSupport_T4.clickTextOrDescription("Настройки")
            val pin = DeviceTestSupport_T4.device.wait(
                androidx.test.uiautomator.Until.findObject(By.pkg(context.packageName).clazz("android.widget.EditText")), 5_000L,
            )
            requireNotNull(pin) { "Parent PIN form did not appear" }.text = "2468"
            val tile = DeviceTestSupport_T4.device.wait(
                androidx.test.uiautomator.Until.findObject(By.desc("Лимиты $dialer")), 5_000L,
            )
            requireNotNull(tile)
            DeviceTestSupport_T4.clickTextOrDescription("Удалить $dialer")
            assertTrue("Removing dialer must revoke its dependency", waitUntil(10_000L) {
                !manager.isLockTaskPermitted(dialer) && !manager.isLockTaskPermitted(nativeUi) &&
                    !manager.isLockTaskPermitted(callDispatcher)
            })
        } finally {
            configurator.setWaitForIdleTimeout(idleTimeout)
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    private fun waitUntil(timeoutMillis: Long = 180_000L, condition: () -> Boolean): Boolean =
        DeviceTestSupport_T4.device.wait(object : SearchCondition<Boolean>() {
            override fun apply(searchable: Searchable): Boolean = condition()
        }, timeoutMillis)
}
