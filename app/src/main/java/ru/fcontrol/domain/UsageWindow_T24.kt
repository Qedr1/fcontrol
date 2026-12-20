package ru.fcontrol.domain

import java.time.ZonedDateTime

/** One observation owns the interval up to the next observation, including the final slice before pause. */
class UsageWindow_T24(
    val start: ZonedDateTime,
    private val elapsedMillis: Long,
    foreground: String?,
    private val playing: Set<String>,
    apps: Collection<ManagedApp_T4>,
) {
    private val active = apps.filter { it.packageName == foreground || it.packageName in playing }
    private val blocked = active.filter { it.blocked }.mapTo(mutableSetOf()) { it.packageName }
    val blockedForeground = foreground?.takeIf { it in blocked }
    val blockedPlayers = playing.intersect(blocked)
    val countingPackages = active.mapTo(mutableSetOf()) { it.packageName } - blocked

    fun durationsUntil(endElapsedMillis: Long, stillPlaying: Set<String>): Map<String, Long> = buildMap {
        val elapsed = endElapsedMillis - elapsedMillis
        if (elapsed <= 0) return@buildMap
        for (app in active) {
            val pkg = app.packageName
            if (pkg !in countingPackages) continue
            // A sleeping phone can delay a tick. Only continuous playback supports bridging that gap.
            val observed = if (pkg in playing && pkg in stillPlaying) elapsed else minOf(elapsed, 2_000L)
            val end = start.toLocalDate().atStartOfDay().plusMinutes(app.accessPeriod.endMinute.toLong())
                .let { ZonedDateTime.ofLocal(it, start.zone, start.offset) }
            val remainingPeriod = end.toInstant().toEpochMilli() - start.toInstant().toEpochMilli()
            val duration = minOf(observed, app.remainingMillis, remainingPeriod)
            if (duration > 0) put(pkg, duration)
        }
    }
}
