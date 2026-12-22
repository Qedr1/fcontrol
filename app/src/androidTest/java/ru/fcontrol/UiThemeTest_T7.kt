package ru.fcontrol

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.math.abs

@RunWith(Parameterized::class)
class UiThemeTest_T7 : FunctionalDeviceTest_T4() {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "@visual")
        fun screens(): List<Array<Any>> = listOf(emptyArray())
    }

    @Before
    fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test
    fun anthraciteBlueThemeKeepsDirectHeadingReadable() {
        DeviceTestSupport_T4.launch()

        val heading = requireNode(By.text("Создайте PIN"))
        val initialScreenshot = screenshot()
        assertColorNear(
            actual = initialScreenshot.getPixel(8, heading.visibleBounds.centerY()),
            expected = Color.rgb(0x17, 0x19, 0x1C),
            tolerance = 3,
            message = "Корневая поверхность должна иметь антрацитовый фон #17191C",
        )
        assertTrue(
            "Заголовок на прямом экране должен быть светлым и читаемым",
            maximumLuminance(initialScreenshot, heading.visibleBounds) > 150.0,
        )

    }

    @Test
    fun adminActionsShareOneHorizontalPanel() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        DeviceTestSupport_T4.configureChild(target = target)
        kotlinx.coroutines.runBlocking {
            DeviceTestSupport_T4.realLaunchableApps(12).filterNot { it.packageName == target.packageName }.forEach {
                DeviceTestSupport_T4.context.fcontrolApplication_T4.repository.addApp(it.packageName)
            }
            DeviceTestSupport_T4.context.fcontrolApplication_T4.repository.renameApp(
                target.packageName, "Очень длинное название приложения для проверки строки",
            )
        }
        DeviceTestSupport_T4.launch()
        val grid = requireNode(By.scrollable(true)).visibleBounds
        assertActionRow(grid.bottom, "Настройки", "История")
        DeviceTestSupport_T4.clickTextOrDescription("Настройки")
        DeviceTestSupport_T4.requireText("Родительский доступ")
        DeviceTestSupport_T4.device.findObjects(By.clazz("android.widget.EditText")).first().text = "2468"
        DeviceTestSupport_T4.requireText("Настройки")

        val apps = kotlinx.coroutines.runBlocking {
            DeviceTestSupport_T4.context.fcontrolApplication_T4.repository.dashboard().apps
        }
        val panelBefore = requireNode(By.desc("Родительские действия")).visibleBounds
        val list = requireNode(By.scrollable(true))
        assertTrue("Список не должен перекрывать управление", list.visibleBounds.bottom <= panelBefore.top)
        val initial = screenshot()
        val firstPackage = apps.first().packageName
        assertTrue("История доступна только на главном экране",
            !DeviceTestSupport_T4.device.hasObject(By.desc("История")) &&
                !DeviceTestSupport_T4.device.hasObject(By.text("История")))
        val add = DeviceTestSupport_T4.device.findObjects(By.desc("Добавить приложение")).single()
        assertTrue("Добавление должно быть только в панели управления", panelBefore.contains(add.visibleBounds))
        listOf("Назад", "Переименовать $firstPackage", "Удалить $firstPackage").forEach {
            val bounds = requireNode(By.desc(it)).visibleBounds
            val radius = (20 * DeviceTestSupport_T4.context.resources.displayMetrics.density).toInt()
            val x = bounds.centerX()
            val y = bounds.centerY()
            assertContainsBlueAccent(initial, Rect(x - 2, y - radius - 1, x + 2, y - radius + 3))
            assertContainsBlueAccent(initial, Rect(x - 2, y + radius - 3, x + 2, y + radius + 1))
        }
        val scroller = UiScrollable(UiSelector().scrollable(true))
        val actionBounds = apps.map { app ->
            scroller.scrollIntoView(UiSelector().description("Лимиты ${app.packageName}"))
            val row = requireNode(By.desc("Лимиты ${app.packageName}"))
            val edit = requireNode(By.desc("Переименовать ${app.packageName}"))
            val delete = requireNode(By.desc("Удалить ${app.packageName}"))
            assertTrue("Обе иконки должны оставаться внутри строки", row.visibleBounds.contains(edit.visibleBounds) && row.visibleBounds.contains(delete.visibleBounds))
            assertTrue("Иконки должны располагаться справа рядом", edit.visibleBounds.right <= delete.visibleBounds.left &&
                abs(edit.visibleBounds.centerY() - delete.visibleBounds.centerY()) <= 8)
            edit.visibleBounds.right to delete.visibleBounds.right
        }
        assertTrue("Иконки всех приложений должны быть выровнены по правому краю",
            actionBounds.map { it.first }.maxOrNull()!! - actionBounds.map { it.first }.minOrNull()!! <= 8 &&
                actionBounds.map { it.second }.maxOrNull()!! - actionBounds.map { it.second }.minOrNull()!! <= 8)
        assertTrue("Текстовой кнопки удаления быть не должно", !DeviceTestSupport_T4.device.hasObject(By.text("Удалить")))

        scroller.scrollToEnd(10)
        assertTrue(!DeviceTestSupport_T4.device.hasObject(By.desc("Лимиты ${apps.first().packageName}")))
        val panel = requireNode(By.desc("Родительские действия"))
        assertTrue("Панель не должна сдвигаться при прокрутке", panel.visibleBounds == panelBefore)
        val title = requireNode(By.text("Управление"))
        assertTrue("Заголовок должен находиться внутри плашки", panel.visibleBounds.contains(title.visibleBounds))
        val actions = assertActionRow(title.visibleBounds.bottom, "Добавить", "PIN", "Выйти")
        val pin = DeviceTestSupport_T4.device.findObjects(By.desc("Сменить PIN")).single()
        assertTrue("Описание смены PIN должно относиться к средней кнопке", actions[1].contains(pin.visibleBounds))
        assertTrue("Все кнопки должны помещаться в панели", actions.all { panelBefore.contains(it) })
        val adminScreenshot = screenshot()
        assertColorNear(
            actual = adminScreenshot.getPixel(panel.visibleBounds.right - 24, title.visibleBounds.centerY()),
            expected = Color.rgb(0x25, 0x2A, 0x31),
            tolerance = 3,
            message = "Плашка управления должна иметь фон #252A31",
        )
    }

    private fun assertActionRow(top: Int, vararg labels: String): List<Rect> {
        val image = screenshot()
        val density = DeviceTestSupport_T4.context.resources.displayMetrics.density
        val buttons = labels.map { label ->
            val text = DeviceTestSupport_T4.device.findObjects(By.text(label)).single()
            val bounds = text.visibleBounds
            val button = requireNotNull(text.parent).visibleBounds
            assertTrue("Кнопка «$label» перекрывает содержимое", button.top >= top)
            assertTrue("Надпись «$label» не помещается", button.contains(bounds) && bounds.width() > 0)
            assertContainsBlueAccent(image, bounds)
            val inset = (4 * density).toInt()
            assertContainsBlueAccent(image, Rect(button.left + inset, bounds.top, bounds.left - inset, bounds.bottom))
            button
        }
        buttons.zipWithNext().forEach { (left, right) ->
            assertTrue("Кнопки должны идти слева направо в одном ряду",
                left.right <= right.left && abs(left.centerY() - right.centerY()) <= 1)
        }
        return buttons
    }

    private fun requireNode(selector: androidx.test.uiautomator.BySelector): UiObject2 =
        requireNotNull(DeviceTestSupport_T4.device.wait(Until.findObject(selector), 5_000L))

    private fun screenshot(): Bitmap = requireNotNull(
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(),
    )

    private fun assertColorNear(actual: Int, expected: Int, tolerance: Int, message: String) {
        val distance = maxOf(
            abs(Color.red(actual) - Color.red(expected)),
            abs(Color.green(actual) - Color.green(expected)),
            abs(Color.blue(actual) - Color.blue(expected)),
        )
        assertTrue("$message, максимальное отклонение=$distance", distance <= tolerance)
    }

    private fun maximumLuminance(bitmap: Bitmap, bounds: Rect): Double {
        var maximum = 0.0
        for (x in bounds.left.coerceAtLeast(0) until bounds.right.coerceAtMost(bitmap.width)) {
            for (y in bounds.top.coerceAtLeast(0) until bounds.bottom.coerceAtMost(bitmap.height)) {
                val color = bitmap.getPixel(x, y)
                maximum = maxOf(
                    maximum,
                    0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color),
                )
            }
        }
        return maximum
    }

    private fun assertContainsBlueAccent(bitmap: Bitmap, bounds: Rect) {
        val containsBlue = (bounds.left.coerceAtLeast(0) until bounds.right.coerceAtMost(bitmap.width)).any { x ->
            (bounds.top.coerceAtLeast(0) until bounds.bottom.coerceAtMost(bitmap.height)).any { y ->
                val color = bitmap.getPixel(x, y)
                Color.blue(color) >= 150 && Color.blue(color) - maxOf(Color.red(color), Color.green(color)) >= 20
            }
        }
        assertTrue("Текст и рамка активной кнопки должны быть голубыми в области $bounds", containsBlue)
    }
}
