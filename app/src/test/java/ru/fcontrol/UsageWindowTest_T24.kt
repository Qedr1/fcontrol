package ru.fcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fcontrol.domain.DailyAccessPeriod_T17
import ru.fcontrol.domain.ManagedApp_T4
import ru.fcontrol.domain.UsageWindow_T24
import java.time.ZonedDateTime

class UsageWindowTest_T24 {
    private val now = ZonedDateTime.parse("2026-12-19T13:00:00+03:00")
    private val player = ManagedApp_T4("music", "Player", true, 0, 30, false, observedTime = now.toLocalTime())
    private val chat = player.copy(packageName = "chat")
    private val apps = listOf(player, chat)

    @Test fun independentTenMinuteBudgets() {
        var music = 0L
        var messenger = 0L
        repeat(600) { i ->
            val start = i * 1_000L
            val window = UsageWindow_T24(now.plusSeconds(i.toLong()), start, "chat", setOf("music"), apps)
            val usage = window.durationsUntil(start + 1_000, setOf("music"))
            music += usage.getValue("music")
            messenger += usage.getValue("chat")
        }
        assertEquals(600_000L, music)
        assertEquals(600_000L, messenger)
        assertEquals(1_200_000L, music + messenger)
    }

    @Test fun foregroundAndPlayingFormAUnion() {
        for (foreground in listOf(null, "music", "chat")) {
            for (playing in listOf(emptySet(), setOf("music"), setOf("music", "chat", "unmanaged"))) {
                val window = UsageWindow_T24(now, 0, foreground, playing, apps)
                val usage = window.durationsUntil(1_000, playing)
                for (pkg in listOf("music", "chat")) {
                    assertEquals(if (pkg == foreground || pkg in playing) 1_000L else null, usage[pkg])
                }
                assertEquals(false, usage.containsKey("unmanaged"))
            }
        }
    }

    @Test fun pauseEndsOnlyThePlayerIntervalAndSleepDoesNotErasePlayback() {
        val window = UsageWindow_T24(now, 0, null, setOf("music"), apps)
        assertEquals(mapOf("music" to 15_000L), window.durationsUntil(15_000, setOf("music")))
        assertEquals(mapOf("music" to 275L), window.durationsUntil(275, emptySet()))
        val paused = UsageWindow_T24(now, 275, "chat", emptySet(), apps)
        assertEquals(mapOf("chat" to 1_000L), paused.durationsUntil(1_275, emptySet()))
        assertEquals(emptyMap<String, Long>(), paused.durationsUntil(275, emptySet()))
    }

    @Test fun exhaustionOrScheduleEndClipsOnlyTheAffectedInterval() {
        val ending = now.withSecond(59).withNano(500_000_000)
        val period = DailyAccessPeriod_T17(780, 781)
        val cases = listOf(
            player.copy(limitMinutes = 1, usedMillis = 59_800) to 200L,
            player.copy(unlimited = true, accessPeriod = period) to 500L,
            player.copy(limitMinutes = 0) to null,
            player.copy(allowed = false) to null,
            player.copy(unlimited = true, accessPeriod = DailyAccessPeriod_T17(0, 780)) to null,
        )
        for ((target, expected) in cases) {
            val window = UsageWindow_T24(ending, 0, "chat", setOf("music"),
                listOf(target.copy(observedTime = ending.toLocalTime()), chat))
            val usage = window.durationsUntil(1_000, setOf("music"))
            assertEquals(expected, usage["music"])
            assertEquals(1_000L, usage["chat"])
        }
    }

    @Test fun onlyTheBlockedPackageLosesAccess() {
        for (blocked in listOf(emptySet(), setOf("music"), setOf("chat"), setOf("music", "chat"))) {
            val managed = apps.map { if (it.packageName in blocked) it.copy(limitMinutes = 0) else it }
            val window = UsageWindow_T24(now, 0, "chat", setOf("music"), managed)
            assertEquals("chat".takeIf { it in blocked }, window.blockedForeground)
            assertEquals(blocked.intersect(setOf("music")), window.blockedPlayers)
            assertEquals(setOf("music", "chat") - blocked, window.countingPackages)
        }
    }

    @Test fun reopeningBlockedPlayerIsDeniedUntilAccessReturns() {
        val exhausted = player.copy(usedMillis = 30 * 60_000L)
        val playback = setOf("music")
        for (pkg in listOf(exhausted, player.copy(allowed = false))) {
            for (fg in listOf("music", "chat", null)) {
                val window = UsageWindow_T24(now, 0, fg, playback, listOf(pkg, chat))
                assertEquals(playback, window.blockedPlayers)
                assertEquals(fg?.takeIf { it == "music" }, window.blockedForeground)
            }
        }
        val restored = UsageWindow_T24(now, 0, "chat", playback, apps)
        assertTrue(restored.blockedPlayers.isEmpty())
    }

    @Test fun intervalStopsAtMidnight() {
        val last = now.withHour(23).withMinute(59).withSecond(59).withNano(750_000_000)
        val window = UsageWindow_T24(last, 500, null, setOf("music"), listOf(player.copy(observedTime = last.toLocalTime())))
        assertEquals(mapOf("music" to 250L), window.durationsUntil(1_500, setOf("music")))
    }
}
