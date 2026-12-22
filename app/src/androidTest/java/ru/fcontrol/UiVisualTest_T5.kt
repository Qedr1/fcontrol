package ru.fcontrol

import android.graphics.Bitmap
import android.os.BatteryManager
import android.net.wifi.WifiManager
import android.net.wifi.SupplicantState
import android.telephony.TelephonyManager
import android.text.InputType
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.By
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val EXPECTED_DAY_NAMES = listOf("ПНД", "ВТР", "СРД", "ЧТВ", "ПТН", "СБТ", "ВСК")

abstract class UiVisualScenario_T5(private val scenario: Scenario_T5) : FunctionalDeviceTest_T4() {
    @Before
    fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test
    fun visualRequirement() {
        when (scenario.id) {
            "child-theme" -> childDashboardUsesDarkThemeAndVerticalAppTiles()
            "daily-limit" -> dashboardShowsTodayLimitAndRemainingMinutes()
            "weekly-table" -> weeklyLimitsUseThreeColumnBorderlessTable()
            "pin-create" -> pinCreationFormStartsAtTop()
            "pin-entry" -> parentPinFormStartsAtTop()
            "pin-change-keyboard" -> changedPinFieldsUseNumericKeyboard()
            else -> error("Неизвестный визуальный сценарий: ${scenario.id}")
        }
    }

    private fun childDashboardUsesDarkThemeAndVerticalAppTiles() {
        val targets = configureDashboard()
        DeviceTestSupport_T4.launch()

        val screenshot = requireNotNull(
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(),
        )
        assertDark(screenshot, screenshot.width / 2, screenshot.height / 16)

        val icon = DeviceTestSupport_T4.device.wait(
            Until.findObject(By.desc("Иконка ${targets.first.packageName}")),
            5_000L,
        )
        assertNotNull("У иконки приложения нет доступного описания", icon)
        val label = requireNode(By.text(targets.first.label))
        val limits = requireNode(By.text("60/24 мин."))
        assertTrue("Иконка должна находиться над названием", icon.visibleBounds.bottom <= label.visibleBounds.top)
        assertTrue("Название должно находиться над лимитами", label.visibleBounds.bottom <= limits.visibleBounds.top)
        DeviceTestSupport_T4.requireText("∞")
        val device = DeviceTestSupport_T4.device
        val settings = requireNode(By.text("Настройки")).visibleBounds
        val history = requireNode(By.text("История")).visibleBounds
        assertEquals(1, device.findObjects(By.text("История")).size)
        assertTrue("В шапке осталась иконка истории", !device.hasObject(By.desc("История")))
        assertTrue("История должна быть справа от настроек в одной строке",
            settings.right < history.left && settings.centerY() == history.centerY())
        assertTrue("Кнопки должны быть под приложениями",
            limits.visibleBounds.bottom <= minOf(settings.top, history.top))
    }

    private fun dashboardShowsTodayLimitAndRemainingMinutes() {
        configureDashboard()
        DeviceTestSupport_T4.launch()

        DeviceTestSupport_T4.requireText("60/24 мин.")
        DeviceTestSupport_T4.requireText("∞")
    }

    private fun weeklyLimitsUseThreeColumnBorderlessTable() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        DeviceTestSupport_T4.configureChild(target = target, unlimited = false)
        val name = "Плеер с длинным названием для проверки недельного расписания"
        runBlocking {
            DeviceTestSupport_T4.context.fcontrolApplication_T4.repository.renameApp(target.packageName, name)
        }
        openAdmin()
        DeviceTestSupport_T4.clickTextOrDescription("Лимиты ${target.packageName}")

        val appBounds = requireNode(By.text(name)).visibleBounds
        val initialCopy = requireNode(By.text("Копировать понедельник")).visibleBounds
        val initialSave = requireNode(By.text("Сохранить")).visibleBounds
        val dayHeader = requireNode(By.text("День"))
        val limitHeader = requireNode(By.text("Лимит"))
        val unlimitedHeader = requireNode(By.text("Без лимита"))
        val firstLimit = requireNode(By.desc("Лимит минут день 1"))
        val firstSwitch = requireNode(By.desc("Без лимита день 1"))
        assertTrue(dayHeader.visibleBounds.centerX() < limitHeader.visibleBounds.centerX())
        assertTrue(limitHeader.visibleBounds.centerX() < unlimitedHeader.visibleBounds.centerX())

        val firstDay = requireNode(By.text("ПНД"))
        val secondDay = requireNode(By.text("ВТР"))
        val density = DeviceTestSupport_T4.context.resources.displayMetrics.density
        assertTrue("Название приложения должно быть над таблицей", appBounds.bottom <= dayHeader.visibleBounds.top)
        assertEquals(88f * density, (secondDay.visibleBounds.top - firstDay.visibleBounds.top).toFloat(), 2f)
        assertEquals(48f * density, firstLimit.visibleBounds.height().toFloat(), 1f)
        assertEquals(40f * density, requireNode(By.desc("Начало периода день 1")).visibleBounds.height().toFloat(), 1f)
        assertTrue(firstDay.visibleBounds.centerX() < firstLimit.visibleBounds.centerX())
        assertTrue(firstLimit.visibleBounds.centerX() < firstSwitch.visibleBounds.centerX())
        assertBorderless(firstLimit)
        val scroller = androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true))
        EXPECTED_DAY_NAMES.forEachIndexed { index, name ->
            scroller.scrollIntoView(androidx.test.uiautomator.UiSelector().description("Лимит минут день ${index + 1}"))
            DeviceTestSupport_T4.requireText(name)
            requireNode(By.desc("Лимит минут день ${index + 1}"))
            requireNode(By.desc("Без лимита день ${index + 1}"))
            scroller.scrollIntoView(androidx.test.uiautomator.UiSelector().description("Конец периода день ${index + 1}"))
            requireNode(By.desc("Начало периода день ${index + 1}"))
            requireNode(By.desc("Конец периода день ${index + 1}"))
        }
        scroller.scrollToEnd(10)
        assertTrue(requireNode(By.desc("Конец периода день 7")).visibleBounds.bottom <= initialCopy.top)
        assertEquals(appBounds, requireNode(By.text(name)).visibleBounds)
        val copyMonday = requireNode(By.text("Копировать понедельник"))
        val save = requireNode(By.text("Сохранить"))
        assertEquals(initialCopy, copyMonday.visibleBounds)
        assertEquals(initialSave, save.visibleBounds)
        val screenshot = requireNotNull(
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(),
        )
        val screenCenter = DeviceTestSupport_T4.device.displayWidth / 2
        val actionDefects = mutableListOf<String>()
        if (copyMonday.visibleBounds.bottom >= save.visibleBounds.top) {
            actionDefects += "Сохранить должно находиться ниже Копировать понедельник"
        }
        if (kotlin.math.abs(copyMonday.visibleBounds.centerX() - screenCenter) > 8) {
            actionDefects += "Копировать понедельник должно быть выровнено по центру экрана"
        }
        if (kotlin.math.abs(save.visibleBounds.centerX() - screenCenter) > 8) {
            actionDefects += "Сохранить должно быть выровнено по центру экрана"
        }
        if (!hasBlueOutline(screenshot, copyMonday)) {
            actionDefects += "Копировать понедельник должно иметь голубую рамку"
        }
        if (!hasBlueOutline(screenshot, save)) {
            actionDefects += "Сохранить должно иметь голубую рамку"
        }
        assertTrue("Дефекты блока действий: ${actionDefects.joinToString()}", actionDefects.isEmpty())
    }

    private fun pinCreationFormStartsAtTop() {
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.requireText("Создайте PIN")
        val firstField = DeviceTestSupport_T4.device.findObjects(By.clazz("android.widget.EditText")).first()
        assertTrue(
            "Форма создания PIN должна начинаться в верхней трети экрана",
            firstField.visibleBounds.top < DeviceTestSupport_T4.device.displayHeight / 3,
        )
        assertNumericPinKeyboards_T11(2)
    }

    private fun parentPinFormStartsAtTop() {
        DeviceTestSupport_T4.configureChild()
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        DeviceTestSupport_T4.requireText("Родительский доступ")
        val field = DeviceTestSupport_T4.device.findObjects(By.clazz("android.widget.EditText")).first()
        assertTrue(
            "Форма ввода PIN должна начинаться в верхней трети экрана",
            field.visibleBounds.top < DeviceTestSupport_T4.device.displayHeight / 3,
        )
        assertNumericPinKeyboards_T11(1, parentEntry = true)
    }

    private fun changedPinFieldsUseNumericKeyboard() {
        DeviceTestSupport_T4.configureChild()
        openAdmin()
        DeviceTestSupport_T4.clickTextOrDescription("Сменить PIN")
        DeviceTestSupport_T4.requireText("Смена PIN")
        if (DeviceTestSupport_T4.shell("dumpsys input_method").contains("mInputShown=true")) {
            DeviceTestSupport_T4.device.pressBack()
            assertTrue(waitForPinIme_T11(shown = false))
        }
        assertNumericPinKeyboards_T11(3)
    }

    private fun assertNumericPinKeyboards_T11(expectedFields: Int, parentEntry: Boolean = false) {
        val device = DeviceTestSupport_T4.device
        val fieldSelector = By.pkg("ru.fcontrol").clazz("android.widget.EditText")
        assertEquals("Должны быть проверены все поля PIN", expectedFields, device.findObjects(fieldSelector).size)
        val defects = mutableListOf<String>()
        repeat(expectedFields) { index ->
            val field = device.findObjects(fieldSelector)[index]
            field.click()
            assertTrue("Клавиатура должна открыться", waitForPinIme_T11(shown = true))
            if (!waitForPinIme_T11(shown = true, numericPassword = true)) {
                defects += "Поле ${index + 1}: открылась не цифровая клавиатура PIN"
            } else {
                val ime = DeviceTestSupport_T4.shell("settings get secure default_input_method").trim()
                val keyboard = device.findObjects(By.pkg(requireNotNull(android.content.ComponentName.unflattenFromString(ime)).packageName))
                val labels = keyboard.flatMap { listOfNotNull(it.text, it.contentDescription) }
                assertTrue(
                    "На клавиатуре должны быть все цифры 0–9",
                    ('0'..'9').all { it.toString() in labels },
                )
                assertTrue(
                    "В цифровой раскладке не должно быть буквенных клавиш",
                    labels.none { it.matches(Regex("[A-Za-zА-Яа-яЁё]")) },
                )
                val digits = if (parentEntry) listOf("1", "0", "2") else listOf("1", "0", "2", "9")
                digits.forEach { digit ->
                    DeviceTestSupport_T4.clickTextOrDescription(digit)
                }
                assertTrue("PIN должен быть замаскирован", field.accessibilityNodeInfo.isPassword)
                assertTrue("Введённые цифры должны отображаться масками", field.wait(Until.textEquals("•".repeat(digits.size)), 5_000L))
                // A partial entry checks the keyboard without starting authentication in this read scenario.
                if (!parentEntry) {
                    DeviceTestSupport_T4.clickTextOrDescription("7")
                    assertEquals("PIN должен оставаться ограничен четырьмя цифрами", "•".repeat(4), field.text)
                }
            }
            if (DeviceTestSupport_T4.shell("dumpsys input_method").contains("mInputShown=true")) device.pressBack()
            assertTrue("После закрытия клавиатура должна исчезнуть", waitForPinIme_T11(shown = false))
        }
        assertTrue("Дефекты клавиатуры PIN: ${defects.joinToString()}", defects.isEmpty())
    }

    private fun waitForPinIme_T11(shown: Boolean, numericPassword: Boolean = false): Boolean =
        DeviceTestSupport_T4.device.wait(object : SearchCondition<Boolean>() {
            override fun apply(searchable: Searchable): Boolean {
                val dump = DeviceTestSupport_T4.shell("dumpsys input_method")
                if (!dump.contains("mInputShown=$shown")) return false
                if (!numericPassword) return true
                val inputType = Regex("mCurrentEditorInfo:\\s*\\n\\s*inputType=0x([0-9a-fA-F]+)")
                    .find(dump)?.groupValues?.get(1)?.toInt(16)
                return inputType == (InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
            }
        }, 5_000L)

    private fun configureDashboard(): Pair<ru.fcontrol.domain.LaunchableApp_T4, ru.fcontrol.domain.LaunchableApp_T4> {
        val targets = DeviceTestSupport_T4.realLaunchableApps(2)
        val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
        runBlocking {
            app.repository.initializeDefaults()
            app.repository.savePin("2468")
            app.repository.setChildMode(true)
            targets.forEach { app.repository.addApp(it.packageName) }
            app.repository.saveWeek(targets[0].packageName, List(7) { 60 to false })
            app.repository.addUsage(targets[0].packageName, 36 * 60_000L)
            app.repository.saveWeek(targets[1].packageName, List(7) { 0 to true })
        }
        return targets[0] to targets[1]
    }

    private fun openAdmin() {
        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        DeviceTestSupport_T4.device.findObjects(By.clazz("android.widget.EditText")).first().text = "2468"
        DeviceTestSupport_T4.requireText("Добавить приложение")
    }

    private fun requireNode(selector: androidx.test.uiautomator.BySelector): UiObject2 =
        requireNotNull(DeviceTestSupport_T4.device.wait(Until.findObject(selector), 5_000L))

    private fun assertDark(bitmap: Bitmap, x: Int, y: Int) {
        val color = bitmap.getPixel(x.coerceIn(0, bitmap.width - 1), y.coerceIn(0, bitmap.height - 1))
        val luminance = (
            0.2126 * android.graphics.Color.red(color) +
                0.7152 * android.graphics.Color.green(color) +
                0.0722 * android.graphics.Color.blue(color)
            )
        assertTrue("Верхняя поверхность должна быть тёмной, luminance=$luminance", luminance < 100.0)
    }

    private fun assertBorderless(field: UiObject2) {
        val screenshot = requireNotNull(
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(),
        )
        val bounds = field.visibleBounds
        val y = (bounds.top + 2).coerceIn(1, screenshot.height - 2)
        val outsideY = (bounds.top - 3).coerceIn(0, screenshot.height - 1)
        val start = (bounds.left + 8).coerceAtLeast(0)
        val end = (bounds.right - 8).coerceAtMost(screenshot.width - 1)
        val differences = (start..end step 4).map { x ->
            colorDistance(screenshot.getPixel(x, y), screenshot.getPixel(x, outsideY))
        }
        assertTrue(
            "Поле лимита не должно иметь верхнюю рамку",
            differences.average() < 18.0,
        )
    }

    private fun hasBlueOutline(bitmap: Bitmap, label: UiObject2): Boolean {
        val button = label.parent.children.firstOrNull { it.className == "android.widget.Button" } ?: label.parent
        val bounds = button.visibleBounds
        val startX = (bounds.left + bounds.width() / 4).coerceAtLeast(0)
        val endX = (bounds.right - bounds.width() / 4).coerceAtMost(bitmap.width - 1)
        val topEnd = (bounds.top + 8).coerceAtMost(bitmap.height - 1)
        val bottomStart = (bounds.bottom - 8).coerceAtLeast(0)
        return (startX..endX step 2).any { x ->
            (bounds.top.coerceAtLeast(0)..topEnd).any { y -> isBlueAccent(bitmap.getPixel(x, y)) } ||
                (bottomStart until bounds.bottom.coerceAtMost(bitmap.height)).any { y ->
                    isBlueAccent(bitmap.getPixel(x, y))
                }
        }
    }

    private fun isBlueAccent(color: Int): Boolean =
        android.graphics.Color.blue(color) >= 150 &&
            android.graphics.Color.blue(color) - maxOf(
                android.graphics.Color.red(color),
                android.graphics.Color.green(color),
            ) >= 20

    private fun colorDistance(first: Int, second: Int): Int =
        kotlin.math.abs(android.graphics.Color.red(first) - android.graphics.Color.red(second)) +
            kotlin.math.abs(android.graphics.Color.green(first) - android.graphics.Color.green(second)) +
            kotlin.math.abs(android.graphics.Color.blue(first) - android.graphics.Color.blue(second))

}

data class Scenario_T5(val id: String, val title: String) {
    override fun toString(): String = title
}

@RunWith(Parameterized::class)
class ChildDashboardVisualTest_T5(scenario: Scenario_T5) : UiVisualScenario_T5(scenario) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> = visualScenario_T5(
            "child-theme",
            "@visual child dashboard uses dark tiles with Settings and History below",
        )
    }
}

@RunWith(Parameterized::class)
class DailyLimitVisualTest_T5(scenario: Scenario_T5) : UiVisualScenario_T5(scenario) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> = visualScenario_T5(
            "daily-limit",
            "@visual dashboard shows today's limit and remaining minutes",
        )
    }
}

@RunWith(Parameterized::class)
class WeeklyLimitsVisualTest_T5(scenario: Scenario_T5) : UiVisualScenario_T5(scenario) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> = visualScenario_T5(
            "weekly-table",
            "@visual weekly limits show the app, compact days and fixed outlined actions",
        )
    }
}

@RunWith(Parameterized::class)
class PinCreationVisualTest_T5(scenario: Scenario_T5) : UiVisualScenario_T5(scenario) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> = visualScenario_T5(
            "pin-create",
            "@visual PIN creation form starts at the top and uses numeric keyboards",
        )
    }
}

@RunWith(Parameterized::class)
class ParentPinVisualTest_T5(scenario: Scenario_T5) : UiVisualScenario_T5(scenario) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> = visualScenario_T5(
            "pin-entry",
            "@visual parent PIN form starts at the top and uses a numeric keyboard",
        )
    }
}

@RunWith(Parameterized::class)
class PinChangeKeyboardVisualTest_T11(scenario: Scenario_T5) : UiVisualScenario_T5(scenario) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> = visualScenario_T5(
            "pin-change-keyboard",
            "@visual all PIN replacement fields use numeric keyboards",
        )
    }
}

private fun visualScenario_T5(id: String, title: String): List<Array<Any>> =
    listOf(arrayOf(Scenario_T5(id, title)))

/** Keep the configured profile intact. Only a fresh test installation needs a PIN fixture. */
@RunWith(Parameterized::class)
class DeviceStatusVisualTest_T17(private val title: String) {
    @Test fun liveDeviceStatusAppearsInHeader() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        val context = DeviceTestSupport_T4.context
        val device = DeviceTestSupport_T4.device
        runBlocking {
            val repository = context.fcontrolApplication_T4.repository
            if (!repository.hasPin()) repository.savePin("2468")
        }
        val configurator = Configurator.getInstance()
        val idleTimeout = configurator.waitForIdleTimeout
        val wifi = context.getSystemService(WifiManager::class.java)
        var wifiEnabled: Boolean? = null
        val months = listOf("ЯНВ", "ФЕВ", "МАР", "АПР", "МАЙ", "ИЮН", "ИЮЛ", "АВГ", "СЕН", "ОКТ", "НОЯ", "ДЕК")
        val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
        fun hasCurrentHeader(now: LocalDateTime): Boolean {
            val day = now.dayOfMonth.toString().padStart(2, '0')
            val date = "${EXPECTED_DAY_NAMES[now.dayOfWeek.value - 1]} ${months[now.monthValue - 1]}-$day"
            val time = now.format(timeFormat)
            return device.hasObject(By.text(date).desc("Дата $date")) &&
                device.hasObject(By.text(time).desc("Время $time"))
        }
        try {
            configurator.setWaitForIdleTimeout(0)
            DeviceTestSupport_T4.launch()
            assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
            assertTrue("Current weekday, date or time is missing", waitUntil {
                hasCurrentHeader(LocalDateTime.now())
            })
            assertTrue("Real battery percentage is missing", waitUntil {
                val battery = context.getSystemService(BatteryManager::class.java)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                device.hasObject(By.desc("Батарея $battery%"))
            })
            assertTrue("Real cellular signal is missing", waitUntil {
                val level = context.getSystemService(TelephonyManager::class.java).signalStrength?.level
                device.hasObject(By.desc(if (level == null) "Сотовая сеть: нет данных" else "Сотовая сеть: $level из 4"))
            })
            assertStatusSharesOneRow()
            val timeBefore = LocalDateTime.now().format(timeFormat)
            assertTrue("Weekday, date and time did not refresh together", waitUntil(75_000L) {
                val now = LocalDateTime.now()
                now.format(timeFormat) != timeBefore && hasCurrentHeader(now)
            })
            if (InstrumentationRegistry.getArguments().getString("wifiCycle") == "true") {
                wifiEnabled = wifi.isWifiEnabled
                check(wifiEnabled == true) { "Wi-Fi must be enabled before the connection cycle" }
                assertTrue("The Wi-Fi icon must reflect the real system signal level", waitUntil { hasCurrentWifiIcon(wifi) })
                assertTrue("Wi-Fi must have no text label", !device.hasObject(By.textStartsWith("Wi-Fi:")))
                assertStatusSharesOneRow()
                DeviceTestSupport_T4.shell("svc wifi disable")
                assertTrue("Disconnected Wi-Fi icon remains in the header", waitUntil {
                    !wifi.isWifiEnabled && !device.hasObject(By.descStartsWith("Wi-Fi:"))
                })
                DeviceTestSupport_T4.shell("svc wifi enable")
                assertTrue("Reconnected Wi-Fi signal icon is missing", waitUntil(45_000L) { hasCurrentWifiIcon(wifi) })
                assertStatusSharesOneRow()
            }
            val screenshot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            try {
                assertTrue(screenshot.width > 0 && screenshot.height > 0)
                val battery = requireNotNull(device.findObject(By.descContains("Батарея ")))
                assertTrue("Battery must occupy visible header pixels", battery.visibleBounds.width() > 0 &&
                    battery.visibleBounds.bottom < screenshot.height / 4)
            } finally { screenshot.recycle() }
        } finally {
            if (wifiEnabled != null && wifi.isWifiEnabled != wifiEnabled) {
                DeviceTestSupport_T4.shell(if (wifiEnabled == true) "svc wifi enable" else "svc wifi disable")
            }
            configurator.setWaitForIdleTimeout(idleTimeout)
        }
    }

    private fun waitUntil(timeoutMillis: Long = 10_000L, condition: () -> Boolean): Boolean =
        DeviceTestSupport_T4.device.wait(object : SearchCondition<Boolean>() {
            override fun apply(searchable: Searchable): Boolean = condition()
        }, timeoutMillis)

    @Suppress("DEPRECATION")
    private fun hasCurrentWifiIcon(wifi: WifiManager): Boolean {
        val connection = wifi.connectionInfo
        if (!wifi.isWifiEnabled || connection.supplicantState != SupplicantState.COMPLETED) return false
        val level = wifi.calculateSignalLevel(connection.rssi)
        return DeviceTestSupport_T4.device.hasObject(By.desc("Wi-Fi: $level из ${wifi.maxSignalLevel}"))
    }

    private fun assertStatusSharesOneRow() {
        val device = DeviceTestSupport_T4.device
        val bounds = listOfNotNull(
            requireNotNull(device.findObject(By.descStartsWith("Дата "))).visibleBounds,
            requireNotNull(device.findObject(By.descStartsWith("Время "))).visibleBounds,
            requireNotNull(device.findObject(By.descContains("Батарея "))).visibleBounds,
            requireNotNull(device.findObject(By.descStartsWith("Сотовая сеть:"))).visibleBounds,
            device.findObject(By.descStartsWith("Wi-Fi:"))?.visibleBounds,
        )
        assertTrue("Date, time, battery, cellular signal and connected Wi-Fi must share one visible row",
            bounds.all { it.width() > 0 && it.height() > 0 } &&
                bounds.maxOf { it.top } < bounds.minOf { it.bottom })
        assertTrue("Date and time must remain left of the status icons",
            bounds[0].right <= bounds[1].left && bounds[1].right < bounds.drop(2).minOf { it.left })
        assertTrue("Status icons must be aligned to the right half of the header",
            bounds.drop(2).all { it.centerX() > device.displayWidth / 2 })
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<String>> = listOf(arrayOf("@visual live phone status in child header"))
    }
}
