package com.example.splashskipper

import android.app.Application
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.service.KeepAliveController
import com.example.splashskipper.service.ServiceRuntime

class SplashSkipperApplication : Application() {
    lateinit var container: AppContainer
        private set
    private var keepAliveController: KeepAliveController? = null

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        keepAliveController = KeepAliveController(
            context = this,
            scope = container.appScope,
            settingsFlow = container.settingsRepository.state,
            connectedFlow = ServiceRuntime.connected
        )
    }
}
