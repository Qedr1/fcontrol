package ru.fcontrol.runtime

import android.app.Notification
import android.app.PendingIntent
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import ru.fcontrol.fcontrolApplication_T4

/** Uses the originating application's call notification and activity token, never a launcher intent. */
class IncomingCallListener_T15 : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val updates = Channel<Unit>(Channel.CONFLATED)
    private var connected = false
    private var calls: Map<String, CallNotification> = emptyMap()
    private val opened = mutableSetOf<String>()
    private val canceled = mutableMapOf<String, PendingIntent>()

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            fcontrolApplication_T4.policyController.childSessionActive.collect { updates.trySend(Unit) }
        }
        scope.launch {
            for (update in updates) {
                try {
                    reconcile()
                } catch (error: SecurityException) {
                    clearCalls()
                    Log.e(TAG, "Could not reconcile incoming-call access", error)
                }
            }
        }
    }

    override fun onListenerConnected() {
        connected = true
        updates.trySend(Unit)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (isCallNotification(sbn.notification) || sbn.key in calls) updates.trySend(Unit)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isCallNotification(sbn.notification) || sbn.key in calls) updates.trySend(Unit)
    }

    override fun onListenerDisconnected() {
        connected = false
        clearCalls()
    }

    override fun onDestroy() {
        connected = false
        clearCalls()
        updates.close()
        scope.cancel()
        super.onDestroy()
    }

    private fun reconcile() {
        val app = fcontrolApplication_T4
        if (!connected || !app.policyController.childSessionActive.value) {
            clearCalls()
            return
        }
        val previous = calls
        val previousByPackage = previous.values.groupBy(CallNotification::sourcePackage)
        val snapshot = activeNotifications ?: run {
            clearCalls()
            Log.w(TAG, "Notification snapshot unavailable")
            return
        }
        val next = buildMap {
            for (sbn in snapshot) {
                val notification = sbn.notification
                val former = previous[sbn.key]
                if (!isCallNotification(notification) && former == null) continue
                val incoming = isIncoming(notification)
                val formerForPackage = previousByPackage[sbn.packageName].orEmpty()
                val intent = if (incoming) {
                    notification.fullScreenIntent ?: notification.contentIntent
                } else null
                val packages = if (incoming) {
                    if (intent == null || !intent.isActivity || intent.creatorPackage == packageName ||
                        canceled[sbn.key] == intent
                    ) continue
                    val creator = intent.creatorPackage ?: continue
                    setOf(sbn.packageName, creator)
                } else if (former != null) {
                    // Updating the same call notification is not a call-completion event.
                    former.packages
                } else if (isOngoing(notification) && formerForPackage.isNotEmpty()) {
                    formerForPackage.flatMapTo(mutableSetOf()) { it.packages }
                } else continue
                put(sbn.key, CallNotification(sbn.packageName, packages, intent, incoming))
            }
        }
        canceled.keys.retainAll(snapshot.map { it.key }.toSet())
        opened.retainAll(next.keys)
        next.filter { (key, call) -> call.incoming && previous[key]?.incoming == false }
            .keys.forEach(opened::remove)
        calls = next
        app.policyController.replaceIncomingCalls(next.mapValues { it.value.packages })
        for ((key, call) in next) {
            if (!call.incoming || !opened.add(key)) continue
            val intent = checkNotNull(call.intent)
            try {
                app.policyController.showIncomingCall(key, intent)
                Log.i(TAG, "Requested incoming-call activity for ${call.sourcePackage}")
            } catch (error: PendingIntent.CanceledException) {
                canceled[key] = intent
                calls = calls - key
                app.policyController.replaceIncomingCalls(calls.mapValues { it.value.packages })
                Log.w(TAG, "Incoming-call activity token was canceled for ${call.sourcePackage}", error)
            }
        }
    }

    private fun clearCalls() {
        calls = emptyMap()
        opened.clear()
        canceled.clear()
        fcontrolApplication_T4.policyController.replaceIncomingCalls(emptyMap())
    }

    private fun isCallNotification(notification: Notification): Boolean =
        notification.category == Notification.CATEGORY_CALL || callType(notification) in setOf(
            Notification.CallStyle.CALL_TYPE_INCOMING,
            Notification.CallStyle.CALL_TYPE_ONGOING,
        )

    private fun isIncoming(notification: Notification): Boolean =
        notification.category == Notification.CATEGORY_CALL ||
            callType(notification) == Notification.CallStyle.CALL_TYPE_INCOMING

    private fun isOngoing(notification: Notification): Boolean =
        callType(notification) == Notification.CallStyle.CALL_TYPE_ONGOING ||
            (notification.category == Notification.CATEGORY_CALL && notification.flags and Notification.FLAG_ONGOING_EVENT != 0)

    private fun callType(notification: Notification): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            notification.extras.getInt(Notification.EXTRA_CALL_TYPE, Notification.CallStyle.CALL_TYPE_UNKNOWN)
        } else 0

    private data class CallNotification(
        val sourcePackage: String,
        val packages: Set<String>,
        val intent: PendingIntent?,
        val incoming: Boolean,
    )

    private companion object {
        const val TAG = "IncomingCallListener_T15"
    }
}
