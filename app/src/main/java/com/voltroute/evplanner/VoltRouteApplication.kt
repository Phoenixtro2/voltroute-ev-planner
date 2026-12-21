package com.voltroute.evplanner

import android.app.Application
import com.voltroute.evplanner.di.AppContainer

class VoltRouteApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
