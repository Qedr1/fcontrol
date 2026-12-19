package ru.fcontrol

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class NotificationBadgesVisualTest_T16(private val title: String) {
    @Test
    fun notificationsUpdateVisibleBadges() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        val context = DeviceTestSupport_T4.context
        val manager = context.getSystemService(NotificationManager::class.java)
        check(manager.areNotificationsEnabled()) { "Grant POST_NOTIFICATIONS before verification and restore its original permission afterward" }
        val originalBadging = DeviceTestSupport_T4.shell("settings get secure notification_badging").trim()
        try {
            DeviceTestSupport_T4.shell("settings put secure notification_badging 1")
            DeviceTestSupport_T4.resetPolicyData()
            DeviceTestSupport_T4.configureChild()
            runBlocking { context.fcontrolApplication_T4.repository.addApp(context.packageName) }
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Badge verification", NotificationManager.IMPORTANCE_LOW))
            manager.createNotificationChannel(NotificationChannel(NO_BADGE_CHANNEL, "No badge verification", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            })
            DeviceTestSupport_T4.launch()
            assertTrue(waitFor { manager.activeNotifications.any { it.id == 41 && it.tag == null } })
            assertBadge(context.packageName, 1)
            post(manager, 1)
            assertBadge(context.packageName, 2)
            post(manager, 1, count = 7)
            assertBadge(context.packageName, 8)
            post(manager, 2, category = Notification.CATEGORY_MISSED_CALL)
            assertBadge(context.packageName, 9)
            post(manager, 3, group = "messages", summary = true)
            assertBadge(context.packageName, 9)
            post(manager, 4, group = "messages", count = 3)
            assertBadge(context.packageName, 12)
            post(manager, 5, channel = NO_BADGE_CHANNEL, count = 20)
            assertBadge(context.packageName, 12)
            post(manager, 1, count = 101)
            assertBadge(context.packageName, 106)
            manager.cancel(TAG, 1)
            manager.cancel(TAG, 2)
            assertBadge(context.packageName, 4)
            DeviceTestSupport_T4.shell("settings put secure notification_badging 0")
            assertBadge(context.packageName, 0)
            DeviceTestSupport_T4.shell("settings put secure notification_badging 1")
            assertBadge(context.packageName, 4)
            DeviceTestSupport_T4.shell("cmd notification disallow_listener $LISTENER 0")
            assertBadge(context.packageName, 0)
            DeviceTestSupport_T4.shell("cmd notification allow_listener $LISTENER 0")
            assertBadge(context.packageName, 4)
            recreateActivity()
            assertBadge(context.packageName, 4)
            manager.cancel(TAG, 3)
            manager.cancel(TAG, 4)
            manager.cancel(TAG, 5)
            assertBadge(context.packageName, 1)
        } finally {
            (1..5).forEach { manager.cancel(TAG, it) }
            manager.deleteNotificationChannel(CHANNEL)
            manager.deleteNotificationChannel(NO_BADGE_CHANNEL)
            if (originalBadging == "null") {
                DeviceTestSupport_T4.shell("settings delete secure notification_badging")
            } else {
                DeviceTestSupport_T4.shell("settings put secure notification_badging $originalBadging")
            }
            DeviceTestSupport_T4.shell("cmd notification allow_listener $LISTENER 0")
            DeviceTestSupport_T4.clickTextOrDescription("Настройки")
            DeviceTestSupport_T4.device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000L).text = "2468"
            DeviceTestSupport_T4.clickTextOrDescription("Выйти")
        }
    }

    private fun post(
        manager: NotificationManager,
        id: Int,
        count: Int = 0,
        category: String = Notification.CATEGORY_MESSAGE,
        group: String? = null,
        summary: Boolean = false,
        channel: String = CHANNEL,
    ) {
        val notification = Notification.Builder(DeviceTestSupport_T4.context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Badge verification")
            .setContentText("Android notification $id")
            .setCategory(category)
            .setNumber(count)
            .setGroup(group)
            .setGroupSummary(summary)
            .build()
        manager.notify(TAG, id, notification)
        assertTrue(waitFor { manager.activeNotifications.any { it.tag == TAG && it.id == id && it.notification.number == count } })
    }

    private fun assertBadge(packageName: String, count: Int) {
        val description = "Уведомления $packageName: $count"
        if (count == 0) {
            assertTrue("Badge must disappear", DeviceTestSupport_T4.device.wait(
                Until.gone(By.descStartsWith("Уведомления $packageName:")), 10_000L,
            ))
            return
        }
        val badge = DeviceTestSupport_T4.device.wait(Until.findObject(By.desc(description)), 10_000L)
        assertNotNull("Missing badge $description", badge)
        val icon = DeviceTestSupport_T4.device.findObject(By.desc("Иконка $packageName"))
        assertNotNull("Missing icon for badge", icon)
        val bounds = requireNotNull(badge).visibleBounds
        val iconBounds = requireNotNull(icon).visibleBounds
        assertTrue("Badge must be at the upper-right of its icon", bounds.centerX() >= iconBounds.centerX() && bounds.centerY() <= iconBounds.centerY())
        val label = count.toString()
        assertTrue("Badge number must be rendered", badge.text == label || badge.children.any { it.text == label })
        val screenshot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        try {
            assertTrue("Badge must occupy visible pixels", bounds.width() > 0 && bounds.height() > 0 && bounds.right <= screenshot.width)
        } finally {
            screenshot.recycle()
        }
    }

    private fun recreateActivity() {
        var previous: ru.fcontrol.ui.MainActivity_T4? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val monitor = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
            val activity = monitor.getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                .filterIsInstance<ru.fcontrol.ui.MainActivity_T4>().single()
            previous = activity
            activity.recreate()
        }
        assertTrue("The replacement activity must reach RESUMED before badge verification", waitFor {
            var recreated = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                recreated = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .any { it is ru.fcontrol.ui.MainActivity_T4 && it !== previous }
            }
            recreated
        })
    }

    private fun waitFor(condition: () -> Boolean): Boolean = DeviceTestSupport_T4.device.wait(object : SearchCondition<Boolean>() {
        override fun apply(searchable: Searchable): Boolean = condition()
    }, 10_000L)

    companion object {
        private const val CHANNEL = "badge_verification_T16"
        private const val NO_BADGE_CHANNEL = "badge_disabled_verification_T16"
        private const val TAG = "badge_verification_T16"
        private const val LISTENER = "ru.fcontrol/ru.fcontrol.runtime.NotificationBadgeListener_T16"

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<String>> = listOf(arrayOf("@visual Android notification badge lifecycle"))
    }
}
