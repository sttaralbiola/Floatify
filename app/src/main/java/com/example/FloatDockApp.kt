package com.example

import android.app.Application
import com.example.data.AppCatalogRepository
import com.example.data.SettingsRepository
import com.example.shizuku.ShizukuManager

class FloatDockApp : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var appCatalogRepository: AppCatalogRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        appCatalogRepository = AppCatalogRepository(this)
        ShizukuManager.init(this)
    }
}
