package ru.fcontrol.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Rebuilds launcher badge counts from Android's current, ranked notification snapshot. */
class NotificationBadgeListener_T16 : NotificationListenerService() {
    override fun onListenerConnected() = refreshCounts()

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) = refreshCounts(rankingMap)

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap) = refreshCounts(rankingMap)

    override fun onNotificationRankingUpdate(rankingMap: RankingMap) = refreshCounts(rankingMap)

    override fun onListenerDisconnected() {
        mutableCounts.value = emptyMap()
    }

    override fun onDestroy() {
        mutableCounts.value = emptyMap()
        super.onDestroy()
    }

    private fun refreshCounts(rankingMap: RankingMap = currentRanking) {
        try {
            val snapshot = activeNotifications ?: run {
                mutableCounts.value = emptyMap()
                Log.w(TAG, "Notification snapshot unavailable")
                return
            }
            val ranking = Ranking()
            val totals = mutableMapOf<String, Long>()
            for (sbn in snapshot) {
                if (sbn.user != Process.myUserHandle() || !rankingMap.getRanking(sbn.key, ranking) ||
                    !ranking.canShowBadge() || ranking.isSuspended
                ) continue
                val notification = sbn.notification
                if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) continue
                if (ranking.channel?.id == NotificationChannel.DEFAULT_CHANNEL_ID &&
                    notification.flags and Notification.FLAG_ONGOING_EVENT != 0
                ) continue
                val extras = notification.extras
                if (extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrEmpty() &&
                    extras.getCharSequence(Notification.EXTRA_TEXT).isNullOrEmpty()
                ) continue
                totals[sbn.packageName] = (totals[sbn.packageName] ?: 0L) + notification.number.coerceAtLeast(1)
            }
            mutableCounts.value = totals.mapValues { (_, count) -> count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }
        } catch (error: SecurityException) {
            mutableCounts.value = emptyMap()
            Log.e(TAG, "Could not read Android notification badges", error)
        }
    }

    companion object {
        private const val TAG = "NotificationBadge_T16"
        // NotificationListenerService delivers these callbacks on the main thread (API 24+).
        private val mutableCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
        val counts: StateFlow<Map<String, Int>> = mutableCounts.asStateFlow()
    }
}
