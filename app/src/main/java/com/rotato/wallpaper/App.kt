package com.rotato.wallpaper

import android.app.Application
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.util.EventLog

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        EventLog.init(filesDir)
        Prefs.init(this)
        ImageStore.init(this)
        EventLog.i("App 启动 v${runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()}")
    }
}
