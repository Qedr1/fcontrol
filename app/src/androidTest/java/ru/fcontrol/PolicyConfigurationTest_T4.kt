package ru.fcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PolicyConfigurationTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun policyConfigurationPersists() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        val repository = DeviceTestSupport_T4.context.fcontrolApplication_T4.repository
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.requireText("Создайте PIN")
        val createFields = DeviceTestSupport_T4.device.findObjects(androidx.test.uiautomator.By.clazz("android.widget.EditText"))
        createFields[0].text = "2468"
        createFields[1].text = "2468"
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        DeviceTestSupport_T4.requireText("Родительский доступ")
        val field = DeviceTestSupport_T4.device.findObjects(androidx.test.uiautomator.By.clazz("android.widget.EditText")).first()
        field.text = "2468"
        DeviceTestSupport_T4.requireText("Добавить приложение")

        DeviceTestSupport_T4.clickTextOrDescription("Добавить приложение")
        val search = requireNotNull(
            DeviceTestSupport_T4.device.wait(
                androidx.test.uiautomator.Until.findObject(
                    androidx.test.uiautomator.By.clazz("android.widget.EditText"),
                ),
                5_000L,
            ),
        )
        search.text = target.label
        DeviceTestSupport_T4.clickTextOrDescription("Добавить ${target.packageName}")
        DeviceTestSupport_T4.requireText("Удалить ${target.packageName}")
        DeviceTestSupport_T4.clickTextOrDescription("Лимиты ${target.packageName}")
        DeviceTestSupport_T4.requireText("Недельные лимиты")
        val limitFields = DeviceTestSupport_T4.device.findObjects(androidx.test.uiautomator.By.clazz("android.widget.EditText"))
        limitFields[0].text = "0"
        DeviceTestSupport_T4.clickTextOrDescription("Копировать понедельник")
        DeviceTestSupport_T4.clickTextOrDescription("Без лимита день 3")
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")

        kotlinx.coroutines.runBlocking {
            assertTrue(repository.verifyPin("2468"))
            assertFalse(repository.verifyPin("1357"))
            val stored = repository.limits(target.packageName)
            assertEquals(7, stored.size)
            assertEquals(0, stored.first { it.dayOfWeek == 1 }.minutes)
            assertTrue(stored.first { it.dayOfWeek == 3 }.unlimited)
            assertEquals(target.label, repository.dashboard().apps.first { it.packageName == target.packageName }.label)
        }

        DeviceTestSupport_T4.clickTextOrDescription("Назад")
        DeviceTestSupport_T4.longClickTextOrDescription("Приложение ${target.packageName}")
        DeviceTestSupport_T4.requireText("Родительский доступ")
        DeviceTestSupport_T4.device.findObjects(androidx.test.uiautomator.By.clazz("android.widget.EditText")).first().text = "2468"
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeout(5_000L) {
                while (repository.dashboard().apps.any { it.packageName == target.packageName }) {
                    kotlinx.coroutines.delay(100L)
                }
            }
            assertFalse(repository.dashboard().apps.any { it.packageName == target.packageName })
        }
    }
}
