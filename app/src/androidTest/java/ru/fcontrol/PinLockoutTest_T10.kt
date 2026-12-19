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

class PinLockoutTest_T10 : FunctionalDeviceTest_T4() {
    @Before
    fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
        DeviceTestSupport_T4.configureChild()
    }

    @Test
    fun invalidPinLocksInputForTwoMinutesAndSurvivesRelaunch() {
        openParentAccess()
        val field = requireNode(By.clazz("android.widget.EditText"))
        assertFalse("Кнопка входа должна отсутствовать", DeviceTestSupport_T4.device.hasObject(By.text("Войти")))
        field.text = "246"
        assertTrue("Три цифры не должны запускать вход", DeviceTestSupport_T4.device.hasObject(By.text("Родительский доступ")))
        assertEquals(null, DeviceTestSupport_T4.storedPinLockUntilMillis())
        field.text = "2468"
        DeviceTestSupport_T4.requireText("Выйти")
        DeviceTestSupport_T4.clickTextOrDescription("Назад")
        openParentAccess()
        val attemptedAt = System.currentTimeMillis()
        requireNode(By.clazz("android.widget.EditText")).text = "1357"

        val message = requireNode(By.text(LOCK_MESSAGE_T10))
        val lockedField = requireNode(By.clazz("android.widget.EditText"))
        assertFalse("Поле PIN должно быть отключено", lockedField.isEnabled)
        assertFalse("Кнопка входа должна отсутствовать", DeviceTestSupport_T4.device.hasObject(By.text("Войти")))
        assertTrue("Сообщение блокировки должно находиться под полем", message.visibleBounds.top >= lockedField.visibleBounds.bottom)

        val lockedUntil = requireNotNull(DeviceTestSupport_T4.storedPinLockUntilMillis())
        assertTrue(
            "Блокировка должна длиться 120 секунд",
            lockedUntil - attemptedAt in 119_000L..125_000L,
        )
        runBlocking {
            val repository = DeviceTestSupport_T4.context.fcontrolApplication_T4.repository
            listOf("2468", "1357").forEach { pin ->
                val authentication = repository.authenticateParentPin(pin)
                assertFalse("Любой PIN должен отклоняться во время блокировки", authentication.authenticated)
                assertEquals("Повторная попытка не должна менять срок", lockedUntil, authentication.lockedUntilMillis)
            }
        }

        DeviceTestSupport_T4.device.pressHome()
        openParentAccess()
        DeviceTestSupport_T4.requireText(LOCK_MESSAGE_T10)
        assertFalse(requireNode(By.clazz("android.widget.EditText")).isEnabled)
        assertFalse(DeviceTestSupport_T4.device.hasObject(By.text("Войти")))
        assertEquals("Срок блокировки должен сохраниться", lockedUntil, DeviceTestSupport_T4.storedPinLockUntilMillis())

        DeviceTestSupport_T4.clickTextOrDescription("Назад")
        DeviceTestSupport_T4.requireText("Настройки")
        val target = DeviceTestSupport_T4.defaultApps().first()
        DeviceTestSupport_T4.longClickTextOrDescription("Приложение ${target.packageName}")
        DeviceTestSupport_T4.requireText(LOCK_MESSAGE_T10)
        assertFalse("Подтверждение удаления должно учитывать общую блокировку", requireNode(By.clazz("android.widget.EditText")).isEnabled)
        assertEquals(lockedUntil, DeviceTestSupport_T4.storedPinLockUntilMillis())

        DeviceTestSupport_T4.expirePinLockForFunctionalTest(afterMillis = 8_000L)
        openParentAccess()
        DeviceTestSupport_T4.requireText(LOCK_MESSAGE_T10)
        assertFalse("До тестового истечения ввод остаётся заблокирован", requireNode(By.clazz("android.widget.EditText")).isEnabled)
        assertTrue(
            "Открытое поле должно автоматически разблокироваться по таймеру",
            DeviceTestSupport_T4.device.wait(
                Until.hasObject(By.clazz("android.widget.EditText").enabled(true)),
                10_000L,
            ),
        )
        assertFalse("После истечения срока сообщение должно исчезнуть", DeviceTestSupport_T4.device.hasObject(By.text(LOCK_MESSAGE_T10)))
        val unlockedField = requireNode(By.clazz("android.widget.EditText"))
        assertTrue("После истечения срока поле должно разблокироваться", unlockedField.isEnabled)
        unlockedField.text = "2468"
        DeviceTestSupport_T4.requireText("Выйти")
    }

    private fun openParentAccess() {
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        DeviceTestSupport_T4.requireText("Родительский доступ")
    }

    private fun requireNode(selector: androidx.test.uiautomator.BySelector): UiObject2 =
        requireNotNull(DeviceTestSupport_T4.device.wait(Until.findObject(selector), 5_000L))

    companion object {
        private const val LOCK_MESSAGE_T10 = "PIN неверный. Ввод заблокирован на 2 минуты"
    }
}
