package ru.fcontrol

import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PolicyEditsTest_T17 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun weeklyPeriodsPersistAndCopyMonday() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        DeviceTestSupport_T4.configureChild(target = target)
        openAdmin()
        DeviceTestSupport_T4.clickTextOrDescription("Лимиты ${target.packageName}")
        node("Начало периода день 1").text = "18:00"
        node("Конец периода день 1").text = "22:00"
        // The interval is part of Monday's copied settings, alongside minutes and unlimited mode.
        scrollToText("Копировать понедельник")
        DeviceTestSupport_T4.clickTextOrDescription("Копировать понедельник")
        scrollToText("Сохранить")
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
        DeviceTestSupport_T4.requireText("Настройки")
        val repository = DeviceTestSupport_T4.context.fcontrolApplication_T4.repository
        runBlocking {
            assertEquals(7, repository.limits(target.packageName).size)
            repository.limits(target.packageName).forEach {
                assertEquals(1080, it.startMinute)
                assertEquals(1320, it.endMinute)
            }
        }
        DeviceTestSupport_T4.clickTextOrDescription("Лимиты ${target.packageName}")
        assertEquals("18:00", node("Начало периода день 1").text)
        assertEquals("22:00", node("Конец периода день 1").text)
        node("Конец периода день 1").text = "17:00"
        scrollToText("Сохранить")
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
        assertTrue(DeviceTestSupport_T4.device.wait(Until.hasObject(By.textContains("Конец периода")), 5_000L))
        runBlocking { assertEquals(1320, repository.limits(target.packageName).first().endMinute) }
    }

    @Test fun pencilRenamesAddedAndUnaddedAppsWithoutChangingPolicy() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        val repository = DeviceTestSupport_T4.context.fcontrolApplication_T4.repository
        DeviceTestSupport_T4.configureChild(target = target)
        val originalLimits = runBlocking { repository.limits(target.packageName) }
        openAdmin()
        DeviceTestSupport_T4.clickTextOrDescription("Переименовать ${target.packageName}")
        node("Название ${target.packageName}").text = "Название T17 Настройки"
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
        assertTrue(DeviceTestSupport_T4.device.wait(Until.gone(By.text("Название приложения")), 5_000L))
        DeviceTestSupport_T4.requireText("Название T17 Настройки")
        runBlocking {
            assertEquals("Название T17 Настройки", requireNotNull(repository.managedApp(target.packageName)).label)
            assertTrue(requireNotNull(repository.managedApp(target.packageName)).allowed)
            assertEquals(originalLimits, repository.limits(target.packageName))
        }
        DeviceTestSupport_T4.clickTextOrDescription("Назад")
        DeviceTestSupport_T4.requireText("Название T17 Настройки")
        for (alreadyAdded in listOf(true, false)) {
            DeviceTestSupport_T4.resetPolicyData()
            DeviceTestSupport_T4.configureChild(target = target)
            if (!alreadyAdded) runBlocking { repository.removeApp(target.packageName) }
            val limitsBefore = runBlocking { repository.limits(target.packageName) }
            openAdmin()
            DeviceTestSupport_T4.clickTextOrDescription("Добавить приложение")
            search().text = target.label
            DeviceTestSupport_T4.clickTextOrDescription("Переименовать ${target.packageName}")
            val name = "Название T17 ${if (alreadyAdded) "A" else "B"}"
            node("Название ${target.packageName}").text = name
            DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
            assertTrue(DeviceTestSupport_T4.device.wait(Until.gone(By.text("Название приложения")), 5_000L))
            search().text = name
            DeviceTestSupport_T4.requireText(name)
            runBlocking {
                val app = requireNotNull(repository.managedApp(target.packageName))
                assertEquals(name, app.label)
                assertEquals(alreadyAdded, app.allowed)
                assertEquals(limitsBefore, repository.limits(target.packageName))
            }
            if (!alreadyAdded) {
                DeviceTestSupport_T4.clickTextOrDescription("Добавить ${target.packageName}")
                DeviceTestSupport_T4.requireText("Настройки")
                runBlocking {
                    assertEquals(name, requireNotNull(repository.managedApp(target.packageName)).label)
                    assertTrue(requireNotNull(repository.managedApp(target.packageName)).allowed)
                }
            } else {
                DeviceTestSupport_T4.clickTextOrDescription("Назад")
            }
            DeviceTestSupport_T4.clickTextOrDescription("Назад")
            DeviceTestSupport_T4.requireText(name)
            assertFalse(runBlocking { repository.limits(target.packageName).isEmpty() })
        }
        openAdmin()
        DeviceTestSupport_T4.clickTextOrDescription("Удалить ${target.packageName}")
        assertTrue(DeviceTestSupport_T4.device.wait(Until.gone(By.desc("Лимиты ${target.packageName}")), 5_000L))
        assertFalse(runBlocking { requireNotNull(repository.managedApp(target.packageName)).allowed })
        DeviceTestSupport_T4.clickTextOrDescription("Назад")
        assertFalse(DeviceTestSupport_T4.device.hasObject(By.desc("Иконка ${target.packageName}")))
    }

    private fun openAdmin() {
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        val pin = requireNotNull(DeviceTestSupport_T4.device.wait(
            Until.findObject(By.clazz("android.widget.EditText")), 5_000L,
        ))
        pin.text = "2468"
        DeviceTestSupport_T4.requireText("Настройки")
    }

    private fun node(description: String): UiObject2 {
        val described = requireNotNull(DeviceTestSupport_T4.device.wait(
            Until.findObject(By.desc(description)), 5_000L,
        ))
        // Compose exposes the description as a child of the editable field.
        val field = if (described.className == "android.widget.EditText") described else requireNotNull(described.parent)
        check(field.className == "android.widget.EditText") { "Description does not identify an editable field: $description" }
        return field
    }

    private fun search(): UiObject2 = requireNotNull(DeviceTestSupport_T4.device.wait(
        Until.findObject(By.clazz("android.widget.EditText")), 5_000L,
    ))

    private fun scrollToText(text: String) {
        if (DeviceTestSupport_T4.shell("dumpsys input_method").contains("mInputShown=true")) {
            DeviceTestSupport_T4.device.pressBack()
        }
        androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true))
            .scrollIntoView(androidx.test.uiautomator.UiSelector().text(text))
    }
}
