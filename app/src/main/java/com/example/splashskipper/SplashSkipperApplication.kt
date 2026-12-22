package com.example.splashskipper

import android.app.Application
import com.example.splashskipper.di.AppContainer

class SplashSkipperApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
