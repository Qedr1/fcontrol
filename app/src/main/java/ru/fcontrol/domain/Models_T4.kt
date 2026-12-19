package ru.fcontrol.domain

import java.time.LocalTime

data class DailyAccessPeriod_T17(val startMinute: Int = 0, val endMinute: Int = 1440) {
    init {
        require(startMinute in 0..1439 && endMinute in 1..1440 && startMinute < endMinute) {
            "Конец периода должен быть позже начала в пределах одного дня"
        }
    }

    fun contains(time: LocalTime): Boolean = time.hour * 60 + time.minute in startMinute until endMinute
}

data class ManagedApp_T4(
    val packageName: String,
    val label: String,
    val allowed: Boolean,
    val usedMillis: Long,
    val limitMinutes: Int,
    val unlimited: Boolean,
    val accessPeriod: DailyAccessPeriod_T17 = DailyAccessPeriod_T17(),
    val observedTime: LocalTime = LocalTime.MIN,
) {
    val blocked: Boolean
        get() = !allowed || !accessPeriod.contains(observedTime) ||
            (!unlimited && (limitMinutes == 0 || usedMillis >= limitMinutes * 60_000L))

    val remainingMillis: Long
        get() = if (unlimited) Long.MAX_VALUE else (limitMinutes * 60_000L - usedMillis).coerceAtLeast(0L)
}

data class LaunchableApp_T4(
    val packageName: String,
    val label: String,
    val added: Boolean = false,
)

data class DailyHistory_T4(
    val epochDay: Long,
    val usedMillis: Long,
    val apps: List<AppUsageHistory_T6>,
)

data class AppUsageHistory_T6(
    val packageName: String,
    val label: String,
    val usedMillis: Long,
    val sessions: List<UsageSession_T6>,
)

data class UsageSession_T6(
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val usedMillis: Long,
)

data class Dashboard_T4(
    val apps: List<ManagedApp_T4> = emptyList(),
    val totalLimitMillis: Long = 0L,
    val totalRemainingMillis: Long = 0L,
)
