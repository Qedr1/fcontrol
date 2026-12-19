package ru.fcontrol

import android.app.Application
import ru.fcontrol.data.FcontrolDatabase_T4
import ru.fcontrol.data.FcontrolRepository_T4
import ru.fcontrol.policy.DevicePolicyController_T4

class FcontrolApplication_T4 : Application() {
    lateinit var repository: FcontrolRepository_T4
        private set

    lateinit var policyController: DevicePolicyController_T4
        private set

    override fun onCreate() {
        super.onCreate()
        repository = FcontrolRepository_T4(this, FcontrolDatabase_T4.create(this))
        policyController = DevicePolicyController_T4(this)
    }
}

val android.content.Context.fcontrolApplication_T4: FcontrolApplication_T4
    get() = applicationContext as FcontrolApplication_T4
