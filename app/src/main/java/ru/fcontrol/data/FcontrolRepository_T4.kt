package ru.fcontrol.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.fcontrol.BuildConfig
import ru.fcontrol.domain.AppUsageHistory_T6
import ru.fcontrol.domain.DailyHistory_T4
import ru.fcontrol.domain.Dashboard_T4
import ru.fcontrol.domain.DailyAccessPeriod_T17
import ru.fcontrol.domain.LaunchableApp_T4
import ru.fcontrol.domain.ManagedApp_T4
import ru.fcontrol.domain.UsageSession_T6
import ru.fcontrol.security.PinRecord_T4
import ru.fcontrol.security.PinVerifier_T4
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class ParentPinAuthentication_T10(
    val authenticated: Boolean,
    val lockedUntilMillis: Long?,
)

class FcontrolRepository_T4(
    private val context: Context,
    private val database: FcontrolDatabase_T4,
) {
    private val dao = database.dao()
    private val usageMutex = Mutex()

    suspend fun clearForFunctionalTest() {
        check(BuildConfig.DEBUG) { "Очистка доступна только в debug-сборке" }
        usageMutex.withLock { database.clearAllTables() }
    }

    suspend fun initializeDefaults() {
        if (dao.setting(KEY_DEFAULTS_INITIALIZED) != null) return
        val packages = buildSet {
            resolvePackage(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))?.let(::add)
            Telephony.Sms.getDefaultSmsPackage(context)?.let(::add)
            context.getSystemService(TelecomManager::class.java).defaultDialerPackage?.let(::add)
        }
        database.withTransaction {
            packages.forEach { packageName -> addAppInternal(packageName) }
            dao.saveSetting(SettingEntity_T4(KEY_DEFAULTS_INITIALIZED, "true"))
        }
    }

    suspend fun hasPin(): Boolean = dao.setting(KEY_PIN_VERIFIER) != null

    suspend fun savePin(pin: String) {
        val record = PinVerifier_T4.create(pin)
        database.withTransaction {
            dao.saveSetting(SettingEntity_T4(KEY_PIN_SALT, record.salt))
            dao.saveSetting(SettingEntity_T4(KEY_PIN_VERIFIER, record.verifier))
            dao.deleteSetting(KEY_PIN_LOCK_UNTIL)
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val salt = dao.setting(KEY_PIN_SALT)?.value ?: return false
        val verifier = dao.setting(KEY_PIN_VERIFIER)?.value ?: return false
        return PinVerifier_T4.verify(pin, PinRecord_T4(salt, verifier))
    }

    suspend fun activePinLockUntilMillis(): Long? =
        database.withTransaction {
            val nowMillis = System.currentTimeMillis()
            val lockedUntil = dao.setting(KEY_PIN_LOCK_UNTIL)?.value?.toLongOrNull()
            if (lockedUntil != null && lockedUntil > nowMillis) {
                lockedUntil
            } else {
                if (lockedUntil != null) dao.deleteSetting(KEY_PIN_LOCK_UNTIL)
                null
            }
        }

    suspend fun authenticateParentPin(pin: String): ParentPinAuthentication_T10 = database.withTransaction {
        val nowMillis = System.currentTimeMillis()
        val lockedUntil = dao.setting(KEY_PIN_LOCK_UNTIL)?.value?.toLongOrNull()
        if (lockedUntil != null && lockedUntil > nowMillis) {
            return@withTransaction ParentPinAuthentication_T10(
                authenticated = false,
                lockedUntilMillis = lockedUntil,
            )
        }
        if (lockedUntil != null) dao.deleteSetting(KEY_PIN_LOCK_UNTIL)

        val salt = dao.setting(KEY_PIN_SALT)?.value
        val verifier = dao.setting(KEY_PIN_VERIFIER)?.value
        val authenticated = salt != null && verifier != null &&
            PinVerifier_T4.verify(pin, PinRecord_T4(salt, verifier))
        if (authenticated) {
            ParentPinAuthentication_T10(authenticated = true, lockedUntilMillis = null)
        } else {
            val newLockedUntil = nowMillis + PIN_LOCK_DURATION_MILLIS_T10
            dao.saveSetting(SettingEntity_T4(KEY_PIN_LOCK_UNTIL, newLockedUntil.toString()))
            ParentPinAuthentication_T10(authenticated = false, lockedUntilMillis = newLockedUntil)
        }
    }

    suspend fun changePin(currentPin: String, newPin: String): Boolean {
        val replacement = PinVerifier_T4.create(newPin)
        return database.withTransaction {
            val salt = dao.setting(KEY_PIN_SALT)?.value ?: return@withTransaction false
            val verifier = dao.setting(KEY_PIN_VERIFIER)?.value ?: return@withTransaction false
            if (!PinVerifier_T4.verify(currentPin, PinRecord_T4(salt, verifier))) {
                return@withTransaction false
            }
            dao.saveSetting(SettingEntity_T4(KEY_PIN_SALT, replacement.salt))
            dao.saveSetting(SettingEntity_T4(KEY_PIN_VERIFIER, replacement.verifier))
            dao.deleteSetting(KEY_PIN_LOCK_UNTIL)
            true
        }
    }

    suspend fun isChildMode(): Boolean = dao.setting(KEY_CHILD_MODE)?.value != "false"

    suspend fun setChildMode(enabled: Boolean) {
        dao.saveSetting(SettingEntity_T4(KEY_CHILD_MODE, enabled.toString()))
    }

    suspend fun addApp(packageName: String) = database.withTransaction { addAppInternal(packageName) }

    private suspend fun addAppInternal(packageName: String) {
        val packageManager = context.packageManager
        val info = packageManager.getApplicationInfo(packageName, 0)
        val existing = dao.managedApp(packageName)
        val label = existing?.label ?: packageManager.getApplicationLabel(info).toString()
        dao.saveManagedApp(existing?.copy(allowed = true) ?: ManagedAppEntity_T4(packageName, label, allowed = true))
        if (dao.dailyLimits(packageName).isEmpty()) {
            dao.saveDailyLimits((1..7).map { day -> DailyLimitEntity_T4(packageName, day, 60, false) })
        }
    }

    suspend fun removeApp(packageName: String) {
        database.withTransaction {
            val app = dao.managedApp(packageName)
            dao.deleteDailyLimits(packageName)
            if (app != null) dao.saveManagedApp(app.copy(allowed = false))
        }
    }

    suspend fun renameApp(packageName: String, label: String) {
        val name = label.trim()
        require(name.isNotEmpty()) { "Введите название приложения" }
        context.packageManager.getApplicationInfo(packageName, 0)
        database.withTransaction {
            val existing = dao.managedApp(packageName)
            dao.saveManagedApp(existing?.copy(label = name) ?: ManagedAppEntity_T4(packageName, name, allowed = false))
        }
    }

    suspend fun saveWeek(packageName: String, limits: List<Pair<Int, Boolean>>, periods: List<Pair<Int, Int>>? = null) {
        require(limits.size == 7)
        require(periods == null || periods.size == 7)
        periods?.forEach { DailyAccessPeriod_T17(it.first, it.second) }
        database.withTransaction {
            val current = dao.dailyLimits(packageName).associateBy { it.dayOfWeek }
            dao.saveDailyLimits(limits.mapIndexed { index, value ->
                val previous = current[index + 1]
                DailyLimitEntity_T4(packageName, index + 1, value.first.coerceAtLeast(0), value.second,
                    periods?.get(index)?.first ?: previous?.startMinute ?: 0,
                    periods?.get(index)?.second ?: previous?.endMinute ?: 1440)
            })
        }
    }

    suspend fun copyMonday(packageName: String) {
        val monday = dao.dailyLimit(packageName, 1) ?: DailyLimitEntity_T4(packageName, 1, 60, false)
        dao.saveDailyLimits((1..7).map { monday.copy(dayOfWeek = it) })
    }

    suspend fun dashboard(date: LocalDate? = null, time: LocalTime? = null): Dashboard_T4 {
        val now = LocalDateTime.now()
        val apps = dao.allowedApps().map { entity -> managedApp(entity, date ?: now.toLocalDate(), time ?: now.toLocalTime()) }
        return Dashboard_T4(
            apps = apps,
            totalLimitMillis = apps.filterNot { it.unlimited }.sumOf { it.limitMinutes * 60_000L },
            totalRemainingMillis = apps.filterNot { it.unlimited }.sumOf(ManagedApp_T4::remainingMillis),
        )
    }

    suspend fun limits(packageName: String): List<DailyLimitEntity_T4> = dao.dailyLimits(packageName)

    suspend fun launchableApps(query: String = ""): List<LaunchableApp_T4> {
        val stored = dao.managedApps().associateBy { it.packageName }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .asSequence()
            .map {
                val saved = stored[it.activityInfo.packageName]
                LaunchableApp_T4(it.activityInfo.packageName,
                    saved?.label ?: it.loadLabel(context.packageManager).toString(), saved?.allowed == true)
            }
            .filter {
                it.packageName != context.packageName &&
                    it.label.contains(query, ignoreCase = true)
            }
            .distinctBy(LaunchableApp_T4::packageName)
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    suspend fun allowedPackages(date: LocalDate? = null, time: LocalTime? = null): List<String> =
        dashboard(date, time).apps.filterNot(ManagedApp_T4::blocked).map(ManagedApp_T4::packageName)

    suspend fun addUsage(packageName: String, elapsedMillis: Long, date: LocalDate = LocalDate.now()) {
        if (elapsedMillis <= 0) return
        usageMutex.withLock {
            database.withTransaction { addUsageInternal(packageName, elapsedMillis, date.toEpochDay()) }
        }
    }

    suspend fun recordUsageSession(
        packageName: String,
        elapsedMillis: Long,
        date: LocalDate,
        startedAtMillis: Long,
        endedAtMillis: Long,
        sessionId: Long?,
    ): Long? {
        if (elapsedMillis <= 0L) return sessionId
        return recordUsageSessions(
            date,
            mapOf(packageName to UsageSession_T6(startedAtMillis, endedAtMillis, elapsedMillis)),
            if (sessionId == null) emptyMap() else mapOf(packageName to sessionId),
        ).getValue(packageName)
    }

    suspend fun recordUsageSessions(
        date: LocalDate,
        intervals: Map<String, UsageSession_T6>,
        previousIds: Map<String, Long>,
    ): Map<String, Long> {
        val epochDay = date.toEpochDay()
        return usageMutex.withLock {
            database.withTransaction {
                intervals.mapValues { (packageName, interval) ->
                    val (start, end, duration) = interval
                    require(duration > 0L)
                    addUsageInternal(packageName, duration, epochDay)
                    val existing = previousIds[packageName]?.let { dao.usageSession(it) }
                    if (existing != null && existing.packageName == packageName && existing.epochDay == epochDay) {
                        dao.updateUsageSession(
                            existing.copy(
                                endedAtMillis = maxOf(existing.endedAtMillis, end, start),
                                durationMillis = existing.durationMillis + duration,
                            ),
                        )
                        existing.id
                    } else {
                        dao.insertUsageSession(
                            UsageSessionEntity_T6(
                                packageName = packageName,
                                epochDay = epochDay,
                                startedAtMillis = start,
                                endedAtMillis = maxOf(start, end),
                                durationMillis = duration,
                            ),
                        )
                    }
                }
            }
        }
    }

    suspend fun managedApp(packageName: String, date: LocalDate? = null, time: LocalTime? = null): ManagedApp_T4? {
        val now = LocalDateTime.now()
        val app = dao.managedApp(packageName) ?: return null
        return managedApp(app, date ?: now.toLocalDate(), time ?: now.toLocalTime())
    }

    suspend fun history(): List<DailyHistory_T4> = database.withTransaction {
        val labels = dao.managedApps().associate { it.packageName to it.label }
        val sessions = dao.usageSessions().groupBy { it.epochDay to it.packageName }
        dao.usageHistory()
            .groupBy(DailyUsageEntity_T4::epochDay)
            .map { (epochDay, usageRows) ->
                val apps = usageRows.map { usage ->
                    AppUsageHistory_T6(
                        packageName = usage.packageName,
                        label = labels[usage.packageName] ?: usage.packageName,
                        usedMillis = usage.durationMillis,
                        sessions = sessions[epochDay to usage.packageName].orEmpty().map { session ->
                            UsageSession_T6(
                                startedAtMillis = session.startedAtMillis,
                                endedAtMillis = session.endedAtMillis,
                                usedMillis = session.durationMillis,
                            )
                        },
                    )
                }.sortedBy { it.label.lowercase() }
                DailyHistory_T4(epochDay, apps.sumOf(AppUsageHistory_T6::usedMillis), apps)
            }
            .sortedByDescending(DailyHistory_T4::epochDay)
    }

    private suspend fun addUsageInternal(packageName: String, elapsedMillis: Long, epochDay: Long) {
        val existing = dao.dailyUsage(packageName, epochDay)
        dao.saveDailyUsage(
            DailyUsageEntity_T4(packageName, epochDay, (existing?.durationMillis ?: 0L) + elapsedMillis),
        )
    }

    private suspend fun managedApp(entity: ManagedAppEntity_T4, date: LocalDate, time: LocalTime): ManagedApp_T4 {
        val limit = dao.dailyLimit(entity.packageName, date.dayOfWeek.value)
            ?: DailyLimitEntity_T4(entity.packageName, date.dayOfWeek.value, 60, false)
        val usage = dao.dailyUsage(entity.packageName, date.toEpochDay())?.durationMillis ?: 0L
        return ManagedApp_T4(entity.packageName, entity.label, entity.allowed, usage, limit.minutes, limit.unlimited,
            DailyAccessPeriod_T17(limit.startMinute, limit.endMinute), time)
    }

    private fun resolvePackage(intent: Intent): String? =
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

    companion object {
        private const val KEY_DEFAULTS_INITIALIZED = "defaults_initialized"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_VERIFIER = "pin_verifier"
        private const val KEY_PIN_LOCK_UNTIL = "pin_lock_until"
        private const val KEY_CHILD_MODE = "child_mode"
        private const val PIN_LOCK_DURATION_MILLIS_T10 = 120_000L
    }
}
