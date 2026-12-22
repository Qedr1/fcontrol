package ru.fcontrol.policy

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import android.telecom.TelecomManager
import android.telecom.InCallService
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.fcontrol.admin.FcontrolDeviceAdminReceiver
import ru.fcontrol.runtime.UsageMonitorService_T4
import ru.fcontrol.ui.MainActivity_T4

class DevicePolicyController_T4(private val context: Context) {
    private val devicePolicyManager = context.getSystemService(DevicePolicyManager::class.java)
    private val activityManager = context.getSystemService(ActivityManager::class.java)
    private val admin = ComponentName(context, FcontrolDeviceAdminReceiver::class.java)
    private val fcontrolHome = ComponentName(context, MainActivity_T4::class.java)
    private var homeSessionActive = true
    private val mutableChildSessionActive = MutableStateFlow(false)
    val childSessionActive: StateFlow<Boolean> = mutableChildSessionActive.asStateFlow()
    private var normalAllowedPackages: Set<String> = setOf(context.packageName)
    private var incomingCalls: Map<String, Set<String>> = emptyMap()

    fun isDeviceOwner(): Boolean = devicePolicyManager.isDeviceOwnerApp(context.packageName)

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        return appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccess(activity: Activity) {
        activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    @Synchronized
    fun makeFcontrolDefaultHome() {
        check(isDeviceOwner()) { "fcontrol не является Device Owner" }
        homeSessionActive = true
        makeDefaultHome(fcontrolHome)
    }

    @Synchronized
    fun prepareHomeForActiveSession(allowedPackages: Collection<String>) {
        if (homeSessionActive) prepareDeviceOwnerHome(allowedPackages)
    }

    @Synchronized
    fun prepareDeviceOwnerHome(allowedPackages: Collection<String>) {
        check(isDeviceOwner()) { "fcontrol не является Device Owner" }
        listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION).forEach { permission ->
            if (devicePolicyManager.getPermissionGrantState(admin, context.packageName, permission) !=
                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
            ) {
                check(devicePolicyManager.setPermissionGrantState(
                    admin, context.packageName, permission, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED,
                )) { "Не удалось разрешить чтение названия Wi-Fi сети" }
            }
        }
        updateNormalAllowlist(allowedPackages)
        devicePolicyManager.setLockTaskFeatures(
            admin,
            DevicePolicyManager.LOCK_TASK_FEATURE_HOME or DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD,
        )
        makeDefaultHome(fcontrolHome)
    }

    @Synchronized
    fun applyChildPolicy(allowedPackages: Collection<String>) {
        if (!homeSessionActive) return
        prepareDeviceOwnerHome(allowedPackages)
        CHILD_RESTRICTIONS.forEach { devicePolicyManager.addUserRestriction(admin, it) }
        devicePolicyManager.setStatusBarDisabled(admin, true)
        mutableChildSessionActive.value = true
    }

    @Synchronized
    fun enterChildMode(activity: ComponentActivity, allowedPackages: Collection<String>) {
        if (!homeSessionActive) return
        applyChildPolicy(allowedPackages)
        if (activityManager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE &&
            devicePolicyManager.isLockTaskPermitted(context.packageName) && activity.isForeground()
        ) {
            try {
                activity.startLockTask()
            } catch (error: IllegalArgumentException) {
                // Android can move another task to the front before the binder call arrives.
                Log.w("DevicePolicy_T4", "Lock Task rejected, retry on foreground return", error)
            }
        }
        ContextCompat.startForegroundService(context, Intent(context, UsageMonitorService_T4::class.java))
    }

    @Synchronized
    fun exitChildMode(activity: Activity) {
        check(isDeviceOwner()) { "fcontrol не является Device Owner" }
        val home = homeIntent()
        val flags = PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
        val resolved = context.packageManager.resolveActivity(home, flags)
            ?: error("Штатный лаунчер устройства не найден")
        val systemHome = ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name)
        check(
            systemHome != fcontrolHome && resolved.priority >= 0 &&
                context.packageManager.queryIntentActivities(home, flags).any {
                    ComponentName(it.activityInfo.packageName, it.activityInfo.name) == systemHome
                },
        ) { "Не удалось однозначно определить штатный лаунчер устройства" }
        homeSessionActive = false
        mutableChildSessionActive.value = false
        incomingCalls = emptyMap()
        writeEffectiveAllowlist()
        if (activityManager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) activity.stopLockTask()
        makeDefaultHome(systemHome)
        CHILD_RESTRICTIONS.forEach { devicePolicyManager.clearUserRestriction(admin, it) }
        devicePolicyManager.setStatusBarDisabled(admin, false)
        context.stopService(Intent(context, UsageMonitorService_T4::class.java))
        activity.startActivity(home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        activityManager.appTasks.forEach { it.finishAndRemoveTask() }
    }

    @Synchronized
    fun launchAllowed(activity: ComponentActivity, packageName: String) {
        if (!homeSessionActive || !mutableChildSessionActive.value || packageName !in normalAllowedPackages ||
            !devicePolicyManager.isLockTaskPermitted(packageName)
        ) return
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: error("У пакета нет запускаемой Activity")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Only the launcher starts Lock Task. A tile must never initiate a new session.
        if (activity.isForeground() && activityManager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_LOCKED) {
            activity.startActivity(launchIntent)
        }
    }

    @Synchronized
    fun refreshAllowlist(allowedPackages: Collection<String>) {
        if (!isDeviceOwner()) return
        updateNormalAllowlist(allowedPackages)
    }

    @Synchronized
    fun replaceIncomingCalls(calls: Map<String, Set<String>>) {
        val next = if (homeSessionActive && mutableChildSessionActive.value) {
            calls.mapValues { (_, packages) -> packages.toSet() }
        } else emptyMap()
        if (next == incomingCalls) return
        if (isDeviceOwner()) writeEffectiveAllowlist(calls = next)
        incomingCalls = next
    }

    @Synchronized
    fun showIncomingCall(key: String, pendingIntent: PendingIntent) {
        if (!homeSessionActive || !mutableChildSessionActive.value || key !in incomingCalls) return
        val options = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
        }
        pendingIntent.send(context, 0, null, null, null, null, options.toBundle())
    }

    @Synchronized
    fun enforceUsageLimits(blockedForeground: String?, blockedPlayers: List<MediaController>) {
        if (!isDeviceOwner() || !homeSessionActive || !mutableChildSessionActive.value) return
        for (player in blockedPlayers) {
            try {
                val state = player.playbackState ?: continue
                if (state.state != PlaybackState.STATE_PLAYING) continue
                val controls = player.transportControls
                val supportsPause = state.actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE) != 0L
                val supportsStop = state.actions and PlaybackState.ACTION_STOP != 0L
                if (supportsStop && !supportsPause) controls.stop() else controls.pause()
            } catch (error: SecurityException) {
                Log.w("DevicePolicy_T4", "Media control denied for ${player.packageName}", error)
            }
        }
        if (blockedForeground != null && incomingCalls.values.none { blockedForeground in it }) bringHome()
    }

    private fun updateNormalAllowlist(allowedPackages: Collection<String>) {
        val telecom = context.getSystemService(TelecomManager::class.java)
        val next = buildSet {
            addAll(allowedPackages)
            add(context.packageName)
            if (telecom.defaultDialerPackage in allowedPackages) {
                context.packageManager.resolveActivity(
                    Intent(Intent.ACTION_CALL, Uri.parse("tel:")),
                    PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY,
                )?.activityInfo?.packageName?.let { add(it) }
                context.packageManager.queryIntentServices(
                    Intent(InCallService.SERVICE_INTERFACE),
                    PackageManager.MATCH_SYSTEM_ONLY or PackageManager.GET_META_DATA,
                ).map { it.serviceInfo }.filter {
                    it.permission == Manifest.permission.BIND_INCALL_SERVICE &&
                        it.metaData?.getBoolean(TelecomManager.METADATA_IN_CALL_SERVICE_UI) == true
                }.forEach { add(it.packageName) }
            }
        }
        writeEffectiveAllowlist(normalPackages = next)
        normalAllowedPackages = next
    }

    private fun writeEffectiveAllowlist(
        normalPackages: Set<String> = normalAllowedPackages,
        calls: Map<String, Set<String>> = incomingCalls,
    ) {
        val packages = normalPackages + calls.values.flatten()
        devicePolicyManager.setLockTaskPackages(admin, packages.toTypedArray())
    }

    fun bringHome() {
        context.startActivity(
            Intent(context, MainActivity_T4::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    @Synchronized
    private fun makeDefaultHome(component: ComponentName) {
        context.packageManager.queryIntentActivities(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .distinct()
            .forEach { devicePolicyManager.clearPackagePersistentPreferredActivities(admin, it) }
        devicePolicyManager.addPersistentPreferredActivity(admin, homeFilter(), component)
    }

    private fun homeIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    private fun homeFilter() = IntentFilter(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_HOME)
        addCategory(Intent.CATEGORY_DEFAULT)
    }

    private fun ComponentActivity.isForeground(): Boolean =
        lifecycle.currentState == Lifecycle.State.RESUMED && hasWindowFocus() && !isFinishing && !isDestroyed

    companion object {
        private val CHILD_RESTRICTIONS = listOf(
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_INSTALL_APPS,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_CREATE_WINDOWS,
        )
    }
}
