package com.rotato.wallpaper.core

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import com.rotato.wallpaper.util.EventLog
import java.io.File
import java.io.FileInputStream

object WallpaperEngine {

    fun setLock(ctx: Context, file: File): Boolean = set(ctx, file, WallpaperManager.FLAG_LOCK)

    fun setHome(ctx: Context, file: File): Boolean = set(ctx, file, WallpaperManager.FLAG_SYSTEM)

    private fun set(ctx: Context, file: File, which: Int): Boolean {
        val label = if (which == WallpaperManager.FLAG_LOCK) "锁屏" else "桌面"
        if (!file.exists()) {
            EventLog.e("$label 壁纸文件缺失：${file.name}")
            return false
        }
        val wm = WallpaperManager.getInstance(ctx)

        // 优先用 setBitmap：尺寸完全由调用方决定，
        // 部分 OEM 在 setStream 上会按自己的画布做二次缩放，导致上下留黑。
        val viaBitmap = runCatching {
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: error("decode failed")
            try {
                wm.setBitmap(bmp, null, true, which)
            } finally {
                bmp.recycle()
            }
        }

        if (viaBitmap.isFailure) {
            EventLog.w("$label setBitmap 失败，回退 setStream：${viaBitmap.exceptionOrNull()?.message}")
            val viaStream = runCatching {
                FileInputStream(file).use { input -> wm.setStream(input, null, true, which) }
            }
            if (viaStream.isFailure) {
                EventLog.e("设置$label 失败 ${file.name}", viaStream.exceptionOrNull())
                return false
            }
        }

        return try {
            val id = wm.getWallpaperId(which)
            if (which == WallpaperManager.FLAG_LOCK) Prefs.lockWallpaperId = id else Prefs.homeWallpaperId = id
            Prefs.lastOurSetAt = System.currentTimeMillis()
            EventLog.i("设置$label 成功 ${file.name} wallpaperId=$id")
            true
        } catch (t: Throwable) {
            EventLog.e("$label 设置后读取状态失败", t)
            false
        }
    }

    /** 系统实际保存下来的壁纸尺寸，用来判断黑边出在生成端还是系统端 */
    fun storedSize(ctx: Context, which: Int): Pair<Int, Int> = runCatching {
        val wm = WallpaperManager.getInstance(ctx)
        val d = wm.getDrawable(which)
        if (d == null) 0 to 0 else d.intrinsicWidth to d.intrinsicHeight
    }.getOrDefault(0 to 0)
}
