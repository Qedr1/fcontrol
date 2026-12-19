package ru.fcontrol

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PinChangeTest_T5 : FunctionalDeviceTest_T4() {
    @Before
    fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
        DeviceTestSupport_T4.configureChild()
    }

    @Test
    fun changePinRequiresCurrentPinAndPersistsNewPin() {
        openAdmin("2468")
        DeviceTestSupport_T4.clickTextOrDescription("Сменить PIN")
        DeviceTestSupport_T4.requireText("Смена PIN")

        val fields = DeviceTestSupport_T4.device.findObjects(By.clazz("android.widget.EditText"))
        assertTrue("Для смены PIN нужны три поля", fields.size == 3)
        fields[0].text = "2468"
        fields[1].text = "864"
        fields[2].text = "864"
        assertFalse(
            "Недопустимый новый PIN нельзя сохранить",
            DeviceTestSupport_T4.device.findObject(By.text("Сохранить")).parent.isEnabled,
        )

        fields[0].text = "1357"
        fields[1].text = "8642"
        fields[2].text = "8642"
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
        DeviceTestSupport_T4.requireText("Неверный действующий PIN")
        assertPins(oldExpected = true, newExpected = false)

        fields[0].text = "2468"
        fields[1].text = "8642"
        fields[2].text = "8643"
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
        DeviceTestSupport_T4.requireText("Новый PIN не совпадает")
        assertPins(oldExpected = true, newExpected = false)

        fields[2].text = "8642"
        DeviceTestSupport_T4.clickTextOrDescription("Сохранить")
        DeviceTestSupport_T4.requireText("PIN изменён")
        assertPins(oldExpected = false, newExpected = true)

        DeviceTestSupport_T4.device.pressHome()
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        val login = pinField()
        login.text = "2468"
        DeviceTestSupport_T4.requireText("PIN неверный. Ввод заблокирован на 2 минуты")
        DeviceTestSupport_T4.expirePinLockForFunctionalTest()
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        val unlockedLogin = pinField()
        unlockedLogin.text = "8642"
        DeviceTestSupport_T4.requireText("Выйти")
    }

    private fun openAdmin(pin: String) {
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        pinField().text = pin
        DeviceTestSupport_T4.requireText("Выйти")
    }

    private fun pinField() = requireNotNull(DeviceTestSupport_T4.device.wait(
        Until.findObject(By.pkg("ru.fcontrol").clazz("android.widget.EditText")), 5_000L,
    ))

    private fun assertPins(oldExpected: Boolean, newExpected: Boolean) = runBlocking {
        val repository = DeviceTestSupport_T4.context.fcontrolApplication_T4.repository
        assertTrue(repository.verifyPin("2468") == oldExpected)
        assertTrue(repository.verifyPin("8642") == newExpected)
    }
}
