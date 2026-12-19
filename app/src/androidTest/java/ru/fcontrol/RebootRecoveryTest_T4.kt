package ru.fcontrol

import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.runtime.restoreAfterUnlock_T4

class RebootRecoveryTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.requireDeviceOwner()
        DeviceTestSupport_T4.requireUsageAccess()
        DeviceTestSupport_T4.resetPolicyData()
    }

    @Test fun rebootRestoresChildMode() = runBlocking {
        val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
        DeviceTestSupport_T4.configureChild()
        app.repository.setChildMode(false)
        restoreAfterUnlock_T4(DeviceTestSupport_T4.context)
        assertTrue(app.repository.isChildMode())
        val manager = DeviceTestSupport_T4.context.getSystemService(DevicePolicyManager::class.java)
        assertTrue(manager.isLockTaskPermitted(DeviceTestSupport_T4.context.packageName))
        val home = DeviceTestSupport_T4.context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )
        assertEquals(DeviceTestSupport_T4.context.packageName, home?.activityInfo?.packageName)
    }
}
