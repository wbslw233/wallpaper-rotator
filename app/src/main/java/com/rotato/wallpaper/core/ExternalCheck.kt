package com.rotato.wallpaper.core

import android.app.WallpaperManager
import android.content.Context
import com.rotato.wallpaper.util.EventLog

/**
 * 检测「用户在系统设置 / 主题里手动改过壁纸」。
 * 发现外部修改就把该槽位转成固定，否则下一次亮屏会把用户刚选的图覆盖掉。
 */
object ExternalCheck {

    private const val GUARD_MS = 15_000L

    fun run(ctx: Context, reason: String = "") {
        val wm = WallpaperManager.getInstance(ctx)
        val lockId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrDefault(-1)
        val homeId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
        if (lockId < 0 || homeId < 0) return

        // 刚由本 App 设置过：系统可能重排了 id，只同步不判定为外部修改，
        // 否则会在每次换图后把槽位误锁成「已固定」，之后再也不换。
        if (System.currentTimeMillis() - Prefs.lastOurSetAt < GUARD_MS) {
            Prefs.lockWallpaperId = lockId
            Prefs.homeWallpaperId = homeId
            return
        }

        val pool = WallpaperSizes.currentPool(ctx)
        val poolName = Prefs.poolName(pool)

        val known = Prefs.lockWallpaperId
        if (known != 0 && lockId != known) {
            Prefs.setPinned(Prefs.SLOT_LOCK, pool, true)
            EventLog.w("检测到锁屏壁纸被外部修改（$known → $lockId），${poolName}锁屏已转为固定$reason")
        }

        val knownHome = Prefs.homeWallpaperId
        if (knownHome != 0 && homeId != knownHome) {
            Prefs.setPinned(Prefs.SLOT_HOME, pool, true)
            EventLog.w("检测到桌面壁纸被外部修改（$knownHome → $homeId），${poolName}桌面已转为固定$reason")
        }

        Prefs.lockWallpaperId = lockId
        Prefs.homeWallpaperId = homeId
    }
}
