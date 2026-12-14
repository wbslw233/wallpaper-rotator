package com.rotato.wallpaper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.util.EventLog

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Prefs.autoEnabled) return
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ScreenWatcherService::class.java)
            )
            EventLog.i("开机/更新后自动拉起监听服务（${intent.action}）")
        }.onFailure {
            EventLog.e("自动拉起监听服务失败", it)
        }
    }
}
