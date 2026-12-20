package com.ytm15.app

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        Images.init(this)
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
