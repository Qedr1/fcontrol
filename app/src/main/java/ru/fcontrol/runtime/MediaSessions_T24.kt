package ru.fcontrol.runtime

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/** Only the monitor coroutine owns controllers. Android callbacks merely request a fresh observation. */
internal class MediaSessions_T24(context: Context) : AutoCloseable {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val components = listOf(
        ComponentName(context, NotificationBadgeListener_T16::class.java),
        ComponentName(context, IncomingCallListener_T15::class.java),
    )
    private val handler = Handler(Looper.getMainLooper())
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { changes.trySend(Unit) }
    private var listener: ComponentName? = null
    private val controllers = mutableMapOf<MediaSession.Token, MediaController>()
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) { changes.trySend(Unit) }
        override fun onSessionDestroyed() { changes.trySend(Unit) }
    }
    private var accessError = false

    fun playing(): List<MediaController> {
        try {
            val enabled = components.firstOrNull(notifications::isNotificationListenerAccessGranted)
            if (listener != enabled) {
                disconnect()
                if (enabled != null) {
                    manager.addOnActiveSessionsChangedListener(sessionsChanged, enabled, handler)
                    listener = enabled
                }
            }
            if (enabled == null) {
                if (!accessError) Log.w(TAG, "Notification access unavailable for playback monitoring")
                accessError = true
                return emptyList()
            }
            val current = manager.getActiveSessions(enabled).associateBy { it.sessionToken }
            for (token in controllers.keys - current.keys) {
                controllers.remove(token)?.unregisterCallback(callback)
            }
            for ((token, controller) in current) {
                if (token in controllers) continue
                controller.registerCallback(callback, handler)
                controllers[token] = controller
            }
            accessError = false
            return controllers.values.filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        } catch (error: SecurityException) {
            if (!accessError) Log.w(TAG, "Unable to observe active media sessions", error)
            accessError = true
            disconnect()
            return emptyList()
        }
    }

    suspend fun awaitChange() {
        // Keep a periodic check for schedule boundaries, new grants and players that ignore a pause.
        withTimeoutOrNull(1_000L) { changes.receive() }
    }

    private fun disconnect() {
        if (listener != null) manager.removeOnActiveSessionsChangedListener(sessionsChanged)
        listener = null
        controllers.values.forEach { it.unregisterCallback(callback) }
        controllers.clear()
    }

    override fun close() {
        disconnect()
        changes.close()
    }

    private companion object {
        const val TAG = "MediaSessions_T24"
    }
}
