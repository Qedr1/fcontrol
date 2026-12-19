package ru.fcontrol

import kotlinx.coroutines.runBlocking
import org.junit.After

abstract class FunctionalDeviceTest_T4 {
    @After
    fun leaveConfiguredChildMode() {
        val app = DeviceTestSupport_T4.context.fcontrolApplication_T4
        if (!app.policyController.isDeviceOwner()) return
        runBlocking {
            app.repository.initializeDefaults()
            app.repository.savePin("2468")
            app.repository.setChildMode(true)
            app.policyController.applyChildPolicy(app.repository.allowedPackages())
        }
    }
}
