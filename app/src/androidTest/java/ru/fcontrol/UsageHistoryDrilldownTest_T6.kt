package ru.fcontrol

import android.os.SystemClock
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern

class UsageHistoryDrilldownTest_T6 : FunctionalDeviceTest_T4() {
    @Before
    fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test
    fun allDaysDrillDownToAppsAndObservedSessions() {
        val target = DeviceTestSupport_T4.realLaunchableApp()
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
        DeviceTestSupport_T4.configureChild(target = target, unlimited = true)
        runBlocking {
            app.repository.addUsage(target.packageName, 60_000L, today)
            app.repository.addUsage(target.packageName, 120_000L, yesterday)
        }

        DeviceTestSupport_T4.launch()
        DeviceTestSupport_T4.clickTextOrDescription(target.label)
        assertTrue(DeviceTestSupport_T4.waitForPackage(target.packageName))
        SystemClock.sleep(2_500L)
        DeviceTestSupport_T4.launch()
        assertTrue(DeviceTestSupport_T4.waitForPackage(DeviceTestSupport_T4.context.packageName))
        SystemClock.sleep(1_500L)
        DeviceTestSupport_T4.clickTextOrDescription("История")

        val todayNode = requireNode(By.desc("История дня ${today.toEpochDay()}"))
        val yesterdayNode = requireNode(By.desc("История дня ${yesterday.toEpochDay()}"))
        assertTrue("Новые дни должны быть выше старых", todayNode.visibleBounds.top < yesterdayNode.visibleBounds.top)
        DeviceTestSupport_T4.requireText(dayTitle(today))
        DeviceTestSupport_T4.requireText(dayTitle(yesterday))
        DeviceTestSupport_T4.requireText("Фактическое время дня ${today.toEpochDay()}: 1 мин")
        DeviceTestSupport_T4.requireText("Фактическое время дня ${yesterday.toEpochDay()}: 2 мин")
        todayNode.click()
        DeviceTestSupport_T4.device.waitForIdle()

        DeviceTestSupport_T4.requireText("${target.label}: 1 мин")
        DeviceTestSupport_T4.clickTextOrDescription("История приложения ${target.packageName}")
        val interval = DeviceTestSupport_T4.device.wait(
            Until.findObject(By.text(Pattern.compile("\\d{2}:\\d{2}–\\d{2}:\\d{2} \\d+ мин"))),
            5_000L,
        )
        assertNotNull("Не найден журнал интервалов активности", interval)

        DeviceTestSupport_T4.clickTextOrDescription("Назад")
        DeviceTestSupport_T4.requireText("${target.label}: 1 мин")
        DeviceTestSupport_T4.clickTextOrDescription("Назад")
        DeviceTestSupport_T4.requireText(dayTitle(today))
    }

    private fun dayTitle(date: LocalDate): String =
        "${DAY_NAMES[date.dayOfWeek.value - 1]}, ${date.format(DATE_FORMAT)}"

    private fun requireNode(selector: androidx.test.uiautomator.BySelector) =
        requireNotNull(DeviceTestSupport_T4.device.wait(Until.findObject(selector), 5_000L))

    companion object {
        private val DAY_NAMES = listOf("ПНД", "ВТР", "СРД", "ЧТВ", "ПТН", "СБТ", "ВСК")
        private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    }
}
