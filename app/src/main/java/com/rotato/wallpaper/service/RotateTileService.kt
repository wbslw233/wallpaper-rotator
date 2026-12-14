package com.rotato.wallpaper.service

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.Rotator
import com.rotato.wallpaper.core.WallpaperSizes
import com.rotato.wallpaper.util.EventLog
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 通知栏快捷开关：点一下就地换一张。
 *
 * 设计取向：下拉面板里点一下就要见到效果，所以不打开 App、不弹任何提示，
 * 换完把结果显示成磁贴副标题（「锁屏 a.jpg」），面板还开着就能看到。
 * 顺手把监听服务拉起来，否则灭屏换图和定时换图都会停。
 */
class RotateTileService : TileService() {

    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    @Volatile
    private var busy = false

    override fun onStartListening() {
        super.onStartListening()
        updateTile(null)
    }

    override fun onClick() {
        super.onClick()
        if (busy) return
        busy = true
        updateTile(null)

        val ctx = applicationContext
        if (!ScreenWatcherService.isRunning) {
            runCatching {
                ContextCompat.startForegroundService(
                    ctx,
                    Intent(ctx, ScreenWatcherService::class.java)
                )
                EventLog.i("快捷磁贴：顺手拉起监听服务")
            }.onFailure { EventLog.e("快捷磁贴拉起服务失败", it) }
        }

        EventLog.i("快捷磁贴：立即换一张")
        worker.execute {
            val result = runCatching {
                Rotator.rotate(ctx, WallpaperSizes.currentPool(ctx), force = true)
            }.getOrElse { e ->
                EventLog.e("快捷磁贴换图失败", e)
                "换图失败，详见日志"
            }
            ui.post {
                busy = false
                updateTile(result)
            }
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun updateTile(result: String?) {
        val tile = qsTile ?: return
        tile.state = if (busy) Tile.STATE_UNAVAILABLE else Tile.STATE_INACTIVE
        tile.label = "换一张"
        tile.subtitle = when {
            busy -> "正在更换…"
            result != null -> clip(result)
            Prefs.timerMinutes > 0 ->
                "每 ${Prefs.timerMinutes} 分钟 · ${Rotator.targetName(Prefs.timerTarget)}"
            else -> "点一下换锁屏+桌面"
        }
        runCatching { tile.updateTile() }
    }

    /** 副标题在面板里只有一行，超出就被截断，干脆自己截并加省略号 */
    private fun clip(text: String): String =
        if (text.length <= 18) text else text.take(17) + "…"
}
