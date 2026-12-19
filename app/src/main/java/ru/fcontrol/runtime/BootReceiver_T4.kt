package ru.fcontrol.runtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ru.fcontrol.fcontrolApplication_T4
import ru.fcontrol.ui.MainActivity_T4

class BootReceiver_T4 : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in SUPPORTED_ACTIONS) return
        val userManager = context.getSystemService(UserManager::class.java)
        if (!userManager.isUserUnlocked) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                restoreAfterUnlock_T4(context)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}

suspend fun restoreAfterUnlock_T4(context: Context) {
    val app = context.fcontrolApplication_T4
    if (!app.policyController.isDeviceOwner()) return
    if (app.repository.hasPin()) {
        app.repository.setChildMode(true)
        app.policyController.applyChildPolicy(app.repository.allowedPackages())
        ContextCompat.startForegroundService(context, Intent(context, UsageMonitorService_T4::class.java))
    } else {
        app.policyController.prepareDeviceOwnerHome(app.repository.allowedPackages())
    }
    context.startActivity(
        Intent(context, MainActivity_T4::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )
}
