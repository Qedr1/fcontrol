package ru.fcontrol

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.runtime.NotificationBadgeListener_T16
import java.time.LocalDate
import java.time.LocalDateTime

/** Run with a saved profile and a real player prepared with a long local track. */
class MediaUsageTest_T24 {
    private val context = DeviceTestSupport_T4.context
    private val device = DeviceTestSupport_T4.device
    private val repository = context.fcontrolApplication_T4.repository
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, NotificationBadgeListener_T16::class.java)
    private val policy = context.getSystemService(DevicePolicyManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private lateinit var player: String
    private lateinit var other: String
    private lateinit var controller: MediaController

    @Before fun prepare() {
        DeviceTestSupport_T4.requireTargetPhone(allowRealme = true)
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        check(power.isInteractive && !keyguard.isKeyguardLocked)
        val args = InstrumentationRegistry.getArguments()
        player = requireNotNull(args.getString("playerPackage"))
        other = requireNotNull(args.getString("usagePackage"))
        check(setOf(player, other, context.packageName).size == 3)
        for (pkg in listOf(player, other)) check(context.packageManager.getLaunchIntentForPackage(pkg) != null)
        check(sessions.getActiveSessions(listener).none { it.playbackState?.state == PlaybackState.STATE_PLAYING })
        DeviceTestSupport_T4.resetPolicyData()
        DeviceTestSupport_T4.configureChild()
        runBlocking {
            for (pkg in listOf(player, other)) {
                repository.addApp(pkg)
                repository.saveWeek(pkg, List(7) { 30 to false })
            }
        }
        DeviceTestSupport_T4.launch()
        open(player)
        status("Start a long local track in the selected player if it is not already playing.")
        await("Real local playback required", 60_000) {
            val current = sessions.getActiveSessions(listener).singleOrNull {
                it.packageName == player && it.playbackState?.state == PlaybackState.STATE_PLAYING
            }
            if (current != null) controller = current
            current != null && audio.isMusicActive
        }
    }

    @After fun cleanup() {
        if (!::controller.isInitialized) return
        controller.transportControls.pause()
        if (!power.isInteractive) device.wakeUp()
        if (keyguard.isKeyguardLocked) {
            status("Unlock the phone with its existing credential.")
            await("Unlock required", 120_000) { !keyguard.isKeyguardLocked }
        }
    }

    @Test fun concurrentHistoryAndSingleCharge() {
        observe(player, setOf(player))
        device.pressHome()
        open(other)
        observe(other, setOf(player, other))
        val day = runBlocking { repository.history() }.single { it.epochDay == LocalDate.now().toEpochDay() }
        val apps = day.apps.associateBy { it.packageName }
        val music = apps.getValue(player)
        val foreground = apps.getValue(other)
        assertEquals(music.usedMillis, music.sessions.single().usedMillis)
        assertEquals(foreground.usedMillis, foreground.sessions.single().usedMillis)
        assertTrue(music.sessions.single().endedAtMillis > foreground.sessions.single().startedAtMillis)
        assertEquals(music.usedMillis + foreground.usedMillis, day.usedMillis)
        controller.transportControls.pause()
        await("Pause was not effective") { !audio.isMusicActive && !playing() }
        observe(other, setOf(other))
    }

    @Test fun playbackSurvivesScreenOffAndLockScreen() {
        check(keyguard.isDeviceSecure)
        device.sleep()
        await("Device must be asleep") { !power.isInteractive }
        observe(null, setOf(player)) { !power.isInteractive }
        device.wakeUp()
        await("System lock screen required") { power.isInteractive && keyguard.isKeyguardLocked }
        observe(null, setOf(player)) { power.isInteractive && keyguard.isKeyguardLocked }
        controller.transportControls.pause()
        await("Audio continued on lock screen") { !audio.isMusicActive && !playing() }
        observe(null, emptySet()) { keyguard.isKeyguardLocked }
    }

    @Test fun playerLimitStopsOnlyMusicAndRejectsReplay() {
        device.pressHome()
        open(other)
        observe(other, setOf(player, other))
        DeviceTestSupport_T4.setTodayLimit(player, 1)
        await("Player exceeded quota or closed the other app", 75_000) {
            assertEquals(other, device.currentPackageName)
            used(player) >= 60_000 && !policy.isLockTaskPermitted(player) && !audio.isMusicActive
        }
        assertEquals(60_000L, used(player))
        verifyReplayAndRestore()
    }

    @Test fun foregroundLimitLeavesMusicPlaying() {
        device.pressHome()
        open(other)
        observe(other, setOf(player, other))
        DeviceTestSupport_T4.setTodayLimit(other, 1)
        await("Foreground quota did not return to Home", 75_000) {
            assertTrue(playing() && audio.isMusicActive)
            !policy.isLockTaskPermitted(other) && device.currentPackageName == context.packageName
        }
        assertEquals(60_000L, used(other))
        assertTrue(policy.isLockTaskPermitted(player))
        observe(context.packageName, setOf(player))
    }

    @Test fun periodEndStopsUnlimitedPlayer() {
        device.pressHome()
        open(other)
        val start = LocalDateTime.now()
        val closing = start.plusSeconds(75)
        check(closing.toLocalDate() == start.toLocalDate()) { "Run the period test before the last two minutes of the day" }
        val end = closing.hour * 60 + closing.minute
        runBlocking { repository.saveWeek(player, List(7) { 0 to true }, List(7) { 0 to end }) }
        observe(other, setOf(player, other))
        await("Player continued outside its period", 80_000) {
            assertEquals(other, device.currentPackageName)
            !policy.isLockTaskPermitted(player) && !audio.isMusicActive
        }
        verifyReplayAndRestore()
    }

    private fun verifyReplayAndRestore() {
        await("Playback was not stopped") { !audio.isMusicActive && !playing() }
        val replayStart = SystemClock.elapsedRealtime()
        controller.transportControls.play()
        await("Replay continued despite the restriction") {
            assertEquals(other, device.currentPackageName)
            SystemClock.elapsedRealtime() - replayStart >= 1_000 && !audio.isMusicActive && !playing()
        }
        observe(other, setOf(other))
        runBlocking { repository.saveWeek(player, List(7) { 30 to false }, List(7) { 0 to 1440 }) }
        await("Access was not restored") { policy.isLockTaskPermitted(player) }
        controller.transportControls.play()
        await("Playback did not resume after restoring access") { playing() && audio.isMusicActive }
        observe(other, setOf(player, other))
    }

    private fun playing() = sessions.getActiveSessions(listener).any {
        it.packageName == player && it.playbackState?.state == PlaybackState.STATE_PLAYING
    }

    private fun observe(foreground: String?, counted: Set<String>, screen: () -> Boolean = { true }) {
        val before = listOf(player, other).associateWith(::used)
        val start = SystemClock.elapsedRealtime()
        await("Observation interval did not finish", 12_000) {
            if (foreground != null) assertEquals(foreground, device.currentPackageName)
            assertTrue(screen())
            assertEquals(player in counted, playing())
            assertEquals(player in counted, audio.isMusicActive)
            SystemClock.elapsedRealtime() - start >= 6_000
        }
        val duration = SystemClock.elapsedRealtime() - start
        for ((pkg, baseline) in before) {
            val expected = if (pkg in counted) duration else 0L
            val actual = used(pkg) - baseline
            assertTrue("Expected $expected ms for $pkg, got $actual", actual in (expected - 2_000)..(expected + 2_000))
        }
    }

    private fun open(pkg: String) {
        assertTrue(DeviceTestSupport_T4.waitForPackage(context.packageName))
        DeviceTestSupport_T4.clickTextOrDescription("Иконка $pkg")
        assertTrue(DeviceTestSupport_T4.waitForPackage(pkg))
    }

    private fun used(pkg: String) = runBlocking { requireNotNull(repository.managedApp(pkg)).usedMillis }

    private fun status(message: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply { putString("stream", "\n$message\n") })
    }

    private fun await(reason: String, timeout: Long = 8_000, condition: () -> Boolean) {
        assertTrue(reason, device.wait(object : SearchCondition<Boolean>() {
            override fun apply(searchable: Searchable): Boolean = condition()
        }, timeout))
    }
}
