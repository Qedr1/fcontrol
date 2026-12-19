package ru.fcontrol

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class UsageHistoryTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun usageHistoryMatchesSessions() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.fcontrolApplication_T4
        app.repository.initializeDefaults()
        app.repository.dashboard().apps.forEach { defaultApp ->
            app.repository.saveWeek(defaultApp.packageName, List(7) { 60 to true })
        }
        val targets = DeviceTestSupport_T4.realLaunchableApps(3)
        targets.forEach { app.repository.addApp(it.packageName) }
        app.repository.saveWeek(targets[0].packageName, List(7) { 5 to false })
        app.repository.saveWeek(targets[1].packageName, List(7) { 10 to false })
        app.repository.saveWeek(targets[2].packageName, List(7) { 0 to true })
        app.repository.addUsage(targets[0].packageName, 60_000L)
        app.repository.addUsage(targets[1].packageName, 120_000L)
        app.repository.addUsage(targets[2].packageName, 180_000L)

        val dashboard = app.repository.dashboard()
        assertEquals(15 * 60_000L, dashboard.totalLimitMillis)
        assertEquals(12 * 60_000L, dashboard.totalRemainingMillis)
        assertTrue(dashboard.apps.first { it.packageName == targets[2].packageName }.unlimited)
        val history = app.repository.history().single { it.epochDay == LocalDate.now().toEpochDay() }
        val historyApps = history.apps.filter { row -> targets.any { it.packageName == row.packageName } }
        assertEquals(360_000L, history.usedMillis)
        assertEquals(setOf(60_000L, 120_000L, 180_000L), historyApps.mapTo(mutableSetOf()) { it.usedMillis })
        assertTrue(historyApps.all { it.sessions.isEmpty() })
        app.repository.removeApp(targets[0].packageName)
        assertTrue(
            app.repository.history().flatMap { it.apps }
                .any { it.packageName == targets[0].packageName && it.label == targets[0].label },
        )
    }
}
