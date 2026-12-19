package ru.fcontrol.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import ru.fcontrol.ui.MainActivity_T4

class FcontrolDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        context.startActivity(
            Intent(context, MainActivity_T4::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }
}
