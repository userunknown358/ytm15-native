package com.ytm15.app

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        Images.init(this)
        LocalInstance.init()
        if (Prefs.useLocalInstance) Bg.io { LocalInstance.probe() }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
