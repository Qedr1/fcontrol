package ru.fcontrol.runtime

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.fcontrol.R
import ru.fcontrol.fcontrolApplication_T4
import java.time.LocalDate
import java.time.ZoneId

class UsageMonitorService_T4 : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var powerManager: PowerManager
    private var monitorJob: Job? = null
    private var activePackage: String? = null
    private var lastEventTimestamp = 0L
    private var lastTickElapsed = 0L
    private var lastObservedDate = LocalDate.now()
    private var activeSessionId: Long? = null
    private var activeSessionPackage: String? = null
    private var activeSessionDate: LocalDate? = null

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
        lastTickElapsed = SystemClock.elapsedRealtime()
        monitorJob = scope.launch { monitor() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun monitor() {
        val app = fcontrolApplication_T4
        var lastAllowedPackages: Set<String>? = null
        while (scope.isActive) {
            val nowWall = System.currentTimeMillis()
            updateActivePackage(lastEventTimestamp, nowWall)

            val nowElapsed = SystemClock.elapsedRealtime()
            val delta = (nowElapsed - lastTickElapsed).coerceIn(0L, 2_000L)
            lastTickElapsed = nowElapsed
            val now = java.time.Instant.ofEpochMilli(nowWall).atZone(ZoneId.systemDefault())
            val today = now.toLocalDate()
            if (today != lastObservedDate) {
                lastObservedDate = today
                resetActiveSession()
            }
            val allowedPackages = app.repository.allowedPackages(today, now.toLocalTime())
            val allowedSet = allowedPackages.toSet()
            if (allowedSet != lastAllowedPackages) {
                app.policyController.refreshAllowlist(allowedPackages)
                lastAllowedPackages = allowedSet
            }
            val packageName = activePackage
            if (powerManager.isInteractive && packageName != null && packageName != this@UsageMonitorService_T4.packageName) {
                val managed = app.repository.managedApp(packageName, today, now.toLocalTime())
                if (managed != null && !managed.blocked) {
                    if (activeSessionPackage != packageName || activeSessionDate != today) resetActiveSession()
                    val elapsedSincePeriodStart = now.toLocalTime().toNanoOfDay() / 1_000_000L -
                        managed.accessPeriod.startMinute * 60_000L
                    val countedMillis = minOf(delta, elapsedSincePeriodStart.coerceAtLeast(0L))
                    val startedAtMillis = nowWall - countedMillis
                    activeSessionId = app.repository.recordUsageSession(
                        packageName = packageName,
                        elapsedMillis = countedMillis,
                        date = today,
                        startedAtMillis = startedAtMillis,
                        endedAtMillis = nowWall,
                        sessionId = activeSessionId,
                    )
                    activeSessionPackage = packageName
                    activeSessionDate = today
                    val updated = app.repository.managedApp(packageName, today, now.toLocalTime())
                    if (updated?.blocked == true) {
                        app.policyController.enforceUsageLimit(packageName, app.repository.allowedPackages(today, now.toLocalTime()))
                        resetActiveSession()
                    }
                } else {
                    if (managed != null && managed.blocked) {
                        app.policyController.enforceUsageLimit(packageName, allowedPackages)
                    }
                    resetActiveSession()
                }
            } else {
                resetActiveSession()
            }
            delay(1_000L)
        }
    }

    private fun updateActivePackage(from: Long, to: Long) {
        val previous = activePackage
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
        if (previous != observed) resetActiveSession()
    }

    private fun resetActiveSession() {
        activeSessionId = null
        activeSessionPackage = null
        activeSessionDate = null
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
