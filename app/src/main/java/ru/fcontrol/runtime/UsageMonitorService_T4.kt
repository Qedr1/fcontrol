package ru.fcontrol.runtime

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.fcontrol.R
import ru.fcontrol.domain.UsageSession_T6
import ru.fcontrol.domain.UsageWindow_T24
import ru.fcontrol.fcontrolApplication_T4
import java.time.Instant
import java.time.ZoneId

class UsageMonitorService_T4 : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var powerManager: PowerManager
    private var monitorJob: Job? = null
    private var activePackage: String? = null
    private var lastEventTimestamp = 0L

    override fun onCreate() {
        super.onCreate()
        usageStatsManager = getSystemService(UsageStatsManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.monitor_notification))
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
        val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            foregroundServiceType,
        )
        lastEventTimestamp = System.currentTimeMillis() - 86_400_000L
        monitorJob = scope.launch { monitor() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun monitor() = MediaSessions_T24(this).use { media ->
        val app = fcontrolApplication_T4
        val repository = app.repository
        val keyguard = getSystemService(KeyguardManager::class.java)
        val sessionIds = mutableMapOf<String, Long>()
        var previous: UsageWindow_T24? = null
        var lastAllowed: Set<String>? = null
        while (scope.isActive) {
            val nowWall = System.currentTimeMillis()
            val now = Instant.ofEpochMilli(nowWall).atZone(ZoneId.systemDefault())
            val elapsed = SystemClock.elapsedRealtime()
            updateActivePackage(lastEventTimestamp, nowWall)
            val foreground = activePackage?.takeIf {
                it != packageName && powerManager.isInteractive && !keyguard.isKeyguardLocked
            }
            val players = media.playing()
            val playing = players.mapTo(mutableSetOf()) { it.packageName }

            // Finish the old interval before applying the new screen, playback and policy state.
            previous?.let { window ->
                val date = window.start.toLocalDate()
                val start = window.start.toInstant().toEpochMilli()
                val intervals = window.durationsUntil(elapsed, playing).mapValues { (_, duration) ->
                    UsageSession_T6(start, start + duration, duration)
                }
                if (intervals.isNotEmpty()) {
                    sessionIds.putAll(repository.recordUsageSessions(date, intervals, sessionIds))
                }
                if (date != now.toLocalDate()) sessionIds.clear()
            }

            val today = now.toLocalDate()
            val time = now.toLocalTime()
            val apps = repository.dashboard(today, time).apps
            val allowed = apps.filterNot { it.blocked }.mapTo(mutableSetOf()) { it.packageName }
            val managed = apps.associateByTo(mutableMapOf()) { it.packageName }
            // Removed apps are absent from the dashboard but can retain a running window or player.
            for (pkg in playing + listOfNotNull(foreground)) {
                if (pkg !in managed) repository.managedApp(pkg, today, time)?.let { managed[pkg] = it }
            }
            val current = UsageWindow_T24(now, elapsed, foreground, playing, managed.values)
            sessionIds.keys.retainAll(current.countingPackages)
            previous = current
            if (allowed != lastAllowed) app.policyController.refreshAllowlist(allowed)
            if (current.blockedForeground != null || current.blockedPlayers.isNotEmpty()) {
                app.policyController.enforceUsageLimits(
                    current.blockedForeground,
                    players.filter { it.packageName in current.blockedPlayers },
                )
            }
            lastAllowed = allowed
            media.awaitChange()
        }
    }

    private fun updateActivePackage(from: Long, to: Long) {
        var observed = activePackage
        val events = usageStatsManager.queryEvents(from, to)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            // Events can arrive late. Do not advance past events that Android has not returned yet.
            lastEventTimestamp = maxOf(lastEventTimestamp, event.timeStamp)
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> observed = event.packageName
                // An old activity can stop after its replacement has already resumed.
                UsageEvents.Event.ACTIVITY_PAUSED -> if (observed == event.packageName) observed = null
            }
        }
        activePackage = observed
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.monitor_channel), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "fcontrol_usage"
        private const val NOTIFICATION_ID = 41
    }
}
