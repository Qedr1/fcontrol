package ru.fcontrol

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.fcontrol.admin.FcontrolDeviceAdminReceiver

class DeviceProvisioningTest_T4 : FunctionalDeviceTest_T4() {
    @Before fun target() = DeviceTestSupport_T4.requireTargetPhone()

    @Test fun provisioningRequiresDeviceOwner() {
        val manager = DeviceTestSupport_T4.context.getSystemService(DevicePolicyManager::class.java)
        assertTrue("fcontrol не назначен Device Owner", manager.isDeviceOwnerApp(DeviceTestSupport_T4.context.packageName))
        DeviceTestSupport_T4.resetPolicyData()
        runBlocking {
            val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
            app.repository.initializeDefaults()
            app.policyController.applyChildPolicy(app.repository.allowedPackages())
        }
        val admin = ComponentName(DeviceTestSupport_T4.context, FcontrolDeviceAdminReceiver::class.java)
        assertTrue(manager.isLockTaskPermitted(DeviceTestSupport_T4.context.packageName))
        assertEquals(DevicePolicyManager.LOCK_TASK_FEATURE_HOME, manager.getLockTaskFeatures(admin))
        val restrictions = manager.getUserRestrictions(admin)
        listOf(
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_INSTALL_APPS,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_CREATE_WINDOWS,
        ).forEach { restriction -> assertTrue("Не применено ограничение $restriction", restrictions.getBoolean(restriction)) }
        val home = DeviceTestSupport_T4.context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )
        assertEquals(DeviceTestSupport_T4.context.packageName, home?.activityInfo?.packageName)
    }
}
