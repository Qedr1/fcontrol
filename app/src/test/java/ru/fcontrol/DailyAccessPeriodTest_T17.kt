package ru.fcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fcontrol.domain.DailyAccessPeriod_T17
import ru.fcontrol.domain.ManagedApp_T4
import java.time.LocalTime

class DailyAccessPeriodTest_T17 {
    @Test fun accessIncludesStartAndExcludesEnd() {
        val period = DailyAccessPeriod_T17(18 * 60, 22 * 60)
        listOf(
            LocalTime.of(17, 59, 59) to false,
            LocalTime.of(18, 0) to true,
            LocalTime.of(21, 59, 59) to true,
            LocalTime.of(22, 0) to false,
        ).forEach { (time, expected) -> assertEquals(time.toString(), expected, period.contains(time)) }
        listOf(LocalTime.MIN, LocalTime.NOON, LocalTime.MAX).forEach {
            assertTrue("Existing full-day limits must allow $it", DailyAccessPeriod_T17().contains(it))
        }
    }

    @Test fun unlimitedMinutesStillRespectPeriodAndExhaustedQuotaStillBlocks() {
        val period = DailyAccessPeriod_T17(1080, 1320)
        val base = ManagedApp_T4("test.app", "Test", true, 0L, 60, false,
            accessPeriod = period, observedTime = LocalTime.of(19, 0))
        assertEquals(false, base.blocked)
        assertTrue(base.copy(usedMillis = 60 * 60_000L).blocked)
        assertEquals(false, base.copy(usedMillis = 60 * 60_000L, unlimited = true).blocked)
        assertTrue(base.copy(unlimited = true, observedTime = LocalTime.of(22, 0)).blocked)
        assertTrue(base.copy(allowed = false, unlimited = true).blocked)
        assertTrue(base.copy(limitMinutes = 0).blocked)
    }

    @Test fun invalidOrOvernightIntervalsAreRejected() {
        listOf(-1 to 60, 1440 to 1440, 0 to 1441, 60 to 60, 1320 to 1080).forEach { (start, end) ->
            val result = runCatching { DailyAccessPeriod_T17(start, end) }
            assertTrue("Invalid period $start-$end accepted", result.exceptionOrNull() is IllegalArgumentException)
        }
    }
}
