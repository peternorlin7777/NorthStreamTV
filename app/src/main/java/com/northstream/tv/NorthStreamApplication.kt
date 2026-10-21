package com.northstream.tv

import android.app.Application
import com.northstream.tv.core.AppContainer

class NorthStreamApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
