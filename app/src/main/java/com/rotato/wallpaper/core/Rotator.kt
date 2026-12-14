package com.rotato.wallpaper.core

import android.content.Context
import com.rotato.wallpaper.util.EventLog

/**
 * 换图核心。横屏池与竖屏池互相独立：
 * - 每个池有自己的图片集合，各自纯随机、有放回；
 * - 每个池的锁屏槽 / 桌面槽独立固定，互不影响；
 * - 目标池为空时不换图，保持当前壁纸。
 */
object Rotator {

    const val COOLDOWN_MS = 5 * 60 * 1000L

    const val TARGET_LOCK = "lock"
    const val TARGET_HOME = "home"
    const val TARGET_BOTH = "both"

    fun targetName(target: String): String = when (target) {
        TARGET_LOCK -> "锁屏"
        TARGET_HOME -> "桌面"
        else -> "全换"
    }

    /**
     * 换图结果。[changed] 是真正被换掉的槽位数，定时换图靠它判断「这次算不算生效」。
     */
    data class RotationResult(val summary: String, val changed: Int)

    /**
     * @param pool  期望使用的池；真正执行时会再按当前朝向校验一次
     * @param force true 表示忽略冷却（手动换图、旋转触发、定时换图）
     * @param advanceCooldown 是否刷新冷却时间。旋转触发的换图不计入冷却，
     *                        否则每次转屏都会把灭屏换图的时间表往后推 5 分钟。
     * @param target 只换哪个槽：lock / home / both
     * @param skipPinned 定时换图专用：槽位被手动固定时直接跳过，不重贴。
     *                   手动换图传 false，固定槽仍然重贴一次（保持原语义）。
     * @return 给界面看的一句话结果
     */
    fun rotate(
        ctx: Context,
        pool: String,
        force: Boolean = false,
        advanceCooldown: Boolean = true,
        target: String = TARGET_BOTH
    ): String = rotateDetailed(ctx, pool, force, advanceCooldown, target).summary

    @Synchronized
    fun rotateDetailed(
        ctx: Context,
        pool: String,
        force: Boolean = false,
        advanceCooldown: Boolean = true,
        target: String = TARGET_BOTH,
        skipPinned: Boolean = false
    ): RotationResult {
        // 换图要 1~2 秒，期间设备可能又转回去了，所以执行前必须按实时朝向再对一次
        val live = WallpaperSizes.currentPool(ctx)
        val usePool = if (live == pool) {
            pool
        } else {
            EventLog.i("方向已变为${Prefs.poolName(live)}，实际改用${Prefs.poolName(live)}池")
            live
        }
        val name = Prefs.poolName(usePool)

        val items = ImageStore.list().filter { it.pool == usePool }
        if (items.isEmpty()) {
            EventLog.w("${name}池为空，保持当前壁纸")
            return RotationResult("${name}池还没有图片", 0)
        }

        val gap = System.currentTimeMillis() - Prefs.lastSwitchAt
        if (!force && gap in 0 until COOLDOWN_MS) {
            val left = (COOLDOWN_MS - gap) / 1000
            EventLog.i("冷却中，还需 ${left}s 才允许换图")
            return RotationResult("冷却中，${left} 秒后才换", 0)
        }

        val done = ArrayList<String>(2)
        val skipped = ArrayList<String>(2)
        var changed = 0

        // 固定的槽位不是「跳过」，而是「重新贴上固定的那张」。
        // 否则从另一个方向转回来时，屏幕上还留着上一个方向的图。
        if (target != TARGET_HOME) {
            val lockPinned = Prefs.pinned(Prefs.SLOT_LOCK, usePool)
            val lockFixedId = Prefs.current(Prefs.SLOT_LOCK, usePool)
            if (lockPinned && lockFixedId.isNotBlank()) {
                if (skipPinned) {
                    // 定时换图不动手动固定的图：连重贴都没有，直接跳
                    skipped += "锁屏"
                } else if (WallpaperEngine.setLock(ctx, ImageStore.lockFile(lockFixedId))) {
                    val label = items.firstOrNull { it.id == lockFixedId }?.name ?: lockFixedId
                    done += "锁屏 固定「$label」"
                }
            } else {
                val e = items.random()
                if (WallpaperEngine.setLock(ctx, ImageStore.lockFile(e.id))) {
                    Prefs.setCurrent(Prefs.SLOT_LOCK, usePool, e.id)
                    Prefs.setResumePending(Prefs.SLOT_LOCK, usePool, false)
                    done += "锁屏 ${e.name}"
                    changed++
                }
            }
        }

        if (target != TARGET_LOCK) {
            val homePinned = Prefs.pinned(Prefs.SLOT_HOME, usePool)
            val homeFixedId = Prefs.current(Prefs.SLOT_HOME, usePool)
            if (homePinned && homeFixedId.isNotBlank()) {
                if (skipPinned) {
                    skipped += "桌面"
                } else if (WallpaperEngine.setHome(ctx, ImageStore.homeFile(homeFixedId))) {
                    val label = items.firstOrNull { it.id == homeFixedId }?.name ?: homeFixedId
                    done += "桌面 固定「$label」"
                }
            } else {
                val e = items.random()
                if (WallpaperEngine.setHome(ctx, ImageStore.homeFile(e.id))) {
                    Prefs.setCurrent(Prefs.SLOT_HOME, usePool, e.id)
                    Prefs.setResumePending(Prefs.SLOT_HOME, usePool, false)
                    done += "桌面 ${e.name}"
                    changed++
                }
            }
        }

        if (advanceCooldown) Prefs.lastSwitchAt = System.currentTimeMillis()
        Prefs.lastPool = usePool

        val parts = ArrayList<String>(done.size + skipped.size)
        parts += done
        if (skipped.isNotEmpty()) parts += "${skipped.joinToString("/")} 已固定，跳过"
        val summary = if (parts.isEmpty()) "换图失败，详见日志" else parts.joinToString(" / ")
        if (done.isNotEmpty()) {
            Prefs.lastResult = summary
            WallpaperEvents.bump()
        }
        EventLog.i("换图完成（${name}池 / ${targetName(target)}）→ $summary")
        return RotationResult(summary, changed)
    }

    /**
     * 手动指定某一张图，并把该池的该槽位转为固定。
     * 如果这张图属于另一个方向池，只记录固定状态，不立刻套到当前屏幕上
     * （横图设到竖屏上会被裁得很难看），等转到对应方向再生效。
     */
    fun pinLock(ctx: Context, entry: Entry): Boolean {
        val live = WallpaperSizes.currentPool(ctx)
        if (entry.pool != live) {
            Prefs.setPinned(Prefs.SLOT_LOCK, entry.pool, true)
            Prefs.setCurrent(Prefs.SLOT_LOCK, entry.pool, entry.id)
            EventLog.i("固定${entry.poolLabel}锁屏「${entry.name}」，转到${entry.poolLabel}时生效")
            return true
        }
        val ok = WallpaperEngine.setLock(ctx, ImageStore.lockFile(entry.id))
        if (ok) {
            Prefs.setPinned(Prefs.SLOT_LOCK, entry.pool, true)
            Prefs.setCurrent(Prefs.SLOT_LOCK, entry.pool, entry.id)
            WallpaperEvents.bump()
            EventLog.i("手动固定${entry.poolLabel}锁屏「${entry.name}」")
        }
        return ok
    }

    fun pinHome(ctx: Context, entry: Entry): Boolean {
        val live = WallpaperSizes.currentPool(ctx)
        if (entry.pool != live) {
            Prefs.setPinned(Prefs.SLOT_HOME, entry.pool, true)
            Prefs.setCurrent(Prefs.SLOT_HOME, entry.pool, entry.id)
            EventLog.i("固定${entry.poolLabel}桌面「${entry.name}」，转到${entry.poolLabel}时生效")
            return true
        }
        val ok = WallpaperEngine.setHome(ctx, ImageStore.homeFile(entry.id))
        if (ok) {
            Prefs.setPinned(Prefs.SLOT_HOME, entry.pool, true)
            Prefs.setCurrent(Prefs.SLOT_HOME, entry.pool, entry.id)
            WallpaperEvents.bump()
            EventLog.i("手动固定${entry.poolLabel}桌面「${entry.name}」")
        }
        return ok
    }

    /**
     * 改完构图后，如果这张图正作为当前朝向的壁纸在用，立刻重新应用一次。
     * 只刷新当前朝向下正在显示的那两个槽，避免把横屏图盖到竖屏上。
     */
    fun refreshIfActive(ctx: Context, id: String): String {
        if (id.isBlank()) return ""
        val pool = WallpaperSizes.currentPool(ctx)
        val slots = ArrayList<String>(2)
        if (Prefs.current(Prefs.SLOT_LOCK, pool) == id &&
            WallpaperEngine.setLock(ctx, ImageStore.lockFile(id))
        ) slots.add("锁屏")
        if (Prefs.current(Prefs.SLOT_HOME, pool) == id &&
            WallpaperEngine.setHome(ctx, ImageStore.homeFile(id))
        ) slots.add("桌面")
        if (slots.isNotEmpty()) EventLog.i("已刷新当前壁纸：${slots.joinToString("/")} $id")
        return slots.joinToString("/")
    }

    /** 批量重建后调用，把当前朝向正在用的两张也刷一遍 */
    fun refreshCurrent(ctx: Context) {
        val pool = WallpaperSizes.currentPool(ctx)
        refreshIfActive(ctx, Prefs.current(Prefs.SLOT_LOCK, pool))
        refreshIfActive(ctx, Prefs.current(Prefs.SLOT_HOME, pool))
    }

    fun isPinned(slot: String, pool: String): Boolean = Prefs.pinned(slot, pool)

    fun resetPin(slot: String, pool: String) {
        Prefs.setPinned(slot, pool, false)
    }
}
