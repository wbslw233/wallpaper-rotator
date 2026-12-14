package com.rotato.wallpaper.core

import android.content.Context
import android.content.SharedPreferences
import com.rotato.wallpaper.util.EventLog

object Prefs {
    private const val NAME = "rotato"
    private const val KEY_AUTO = "auto"
    private const val KEY_LAST_SWITCH = "last_switch"
    private const val KEY_LOCK_WID = "lock_wid"
    private const val KEY_HOME_WID = "home_wid"
    private const val KEY_PENDING_SHOW = "pending_show"
    private const val KEY_SORT = "sort_mode"
    private const val KEY_TARGET_SIG = "target_sig"
    private const val KEY_LAST_POOL = "last_pool"
    private const val KEY_PAUSE_UNTIL = "pause_until"
    private const val KEY_LAST_SET_AT = "last_set_at"
    private const val KEY_DARK = "dark_theme"
    private const val KEY_HINT_SEEN = "gallery_hint_seen"
    private const val KEY_PICKER_HINT = "picker_hint_seen"
    private const val KEY_TIMER_MIN = "timer_min"
    private const val KEY_TIMER_TARGET = "timer_target"
    private const val KEY_TIMER_LAST = "timer_last"
    private const val KEY_LAST_RESULT = "last_result"

    const val POOL_LAND = "land"
    const val POOL_PORT = "port"
    const val SLOT_LOCK = "lock"
    const val SLOT_HOME = "home"

    fun poolName(pool: String): String = if (pool == POOL_PORT) "竖屏" else "横屏"

    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    }

    var autoEnabled: Boolean
        get() = sp.getBoolean(KEY_AUTO, true)
        set(v) {
            sp.edit().putBoolean(KEY_AUTO, v).apply()
        }

    /** 某个方向池里，某个槽位是否被手动固定 */
    fun pinned(slot: String, pool: String): Boolean =
        sp.getBoolean("pin_${slot}_$pool", false)

    fun setPinned(slot: String, pool: String, value: Boolean) {
        sp.edit().putBoolean("pin_${slot}_$pool", value).apply()
    }

    /** 点了「恢复随机」但还没到下一次换图，用来显示「下一次随机改变」 */
    fun resumePending(slot: String, pool: String): Boolean =
        sp.getBoolean("resume_${slot}_$pool", false)

    fun setResumePending(slot: String, pool: String, value: Boolean) {
        sp.edit().putBoolean("resume_${slot}_$pool", value).apply()
    }

    /** 某个方向池里，某个槽位当前用的是哪张图 */
    fun current(slot: String, pool: String): String =
        sp.getString("cur_${slot}_$pool", "").orEmpty()

    fun setCurrent(slot: String, pool: String, id: String) {
        sp.edit().putString("cur_${slot}_$pool", id).apply()
    }

    /** 本 App 最后一次成功设置壁纸的时间，用于区分「自己改的」和「用户改的」 */
    var lastOurSetAt: Long
        get() = sp.getLong(KEY_LAST_SET_AT, 0L)
        set(v) {
            sp.edit().putLong(KEY_LAST_SET_AT, v).apply()
        }

    /** 导入页引导语是否已经看过 */
    var pickerHintSeen: Boolean
        get() = sp.getBoolean(KEY_PICKER_HINT, false)
        set(v) {
            sp.edit().putBoolean(KEY_PICKER_HINT, v).apply()
        }

    /** 图库操作提示是否已经看过 */
    var galleryHintSeen: Boolean
        get() = sp.getBoolean(KEY_HINT_SEEN, false)
        set(v) {
            sp.edit().putBoolean(KEY_HINT_SEEN, v).apply()
        }

    /** 深色主题，默认 true */
    var darkTheme: Boolean
        get() = sp.getBoolean(KEY_DARK, true)
        set(v) {
            sp.edit().putBoolean(KEY_DARK, v).apply()
        }

    /** 暂停换图到某个时间点，0 表示未暂停 */
    var pauseUntil: Long
        get() = sp.getLong(KEY_PAUSE_UNTIL, 0L)
        set(v) {
            sp.edit().putLong(KEY_PAUSE_UNTIL, v).apply()
        }

    fun isPaused(): Boolean = System.currentTimeMillis() < pauseUntil

    fun pauseFor(ms: Long) {
        pauseUntil = System.currentTimeMillis() + ms
    }

    fun clearPause() {
        pauseUntil = 0L
    }

    /** 上一次换图时的方向，用于启动时对齐 */
    var lastPool: String
        get() = sp.getString(KEY_LAST_POOL, "").orEmpty()
        set(v) {
            sp.edit().putString(KEY_LAST_POOL, v).apply()
        }

    var lastSwitchAt: Long
        get() = sp.getLong(KEY_LAST_SWITCH, 0L)
        set(v) {
            sp.edit().putLong(KEY_LAST_SWITCH, v).apply()
        }

    /** 定时换图间隔（分钟），0 = 关闭。可选 1 / 5 / 10 / 30 / 60 */
    var timerMinutes: Int
        get() = sp.getInt(KEY_TIMER_MIN, 0)
        set(v) {
            sp.edit().putInt(KEY_TIMER_MIN, v).apply()
        }

    /** 定时换图的目标槽位：lock / home / both */
    var timerTarget: String
        get() = sp.getString(KEY_TIMER_TARGET, "both").orEmpty()
        set(v) {
            sp.edit().putString(KEY_TIMER_TARGET, v).apply()
        }

    /** 计时原点 = 最近一次换图的时间，「每 N 分钟」从这里开始数 */
    var timerLastAt: Long
        get() = sp.getLong(KEY_TIMER_LAST, 0L)
        set(v) {
            sp.edit().putLong(KEY_TIMER_LAST, v).apply()
        }

    /** 最近一次换图结果，快捷磁贴的副标题用 */
    var lastResult: String
        get() = sp.getString(KEY_LAST_RESULT, "").orEmpty()
        set(v) {
            sp.edit().putString(KEY_LAST_RESULT, v).apply()
        }

    var lockWallpaperId: Int
        get() = sp.getInt(KEY_LOCK_WID, 0)
        set(v) {
            sp.edit().putInt(KEY_LOCK_WID, v).apply()
        }

    var homeWallpaperId: Int
        get() = sp.getInt(KEY_HOME_WID, 0)
        set(v) {
            sp.edit().putInt(KEY_HOME_WID, v).apply()
        }

    var sortMode: Int
        get() = sp.getInt(KEY_SORT, 0)
        set(v) {
            sp.edit().putInt(KEY_SORT, v).apply()
        }

    /** 上次生成壁纸时使用的目标尺寸，和当前屏幕不一致时要重新生成 */
    var targetSignature: String
        get() = sp.getString(KEY_TARGET_SIG, "").orEmpty()
        set(v) {
            sp.edit().putString(KEY_TARGET_SIG, v).apply()
        }

    /** 新导入、还没在主页展示过的图片 id，展示一次后清空 */
    var pendingShow: Set<String>
        get() = sp.getString(KEY_PENDING_SHOW, "")
            .orEmpty()
            .split(',')
            .filter { it.isNotBlank() }
            .toSet()
        set(v) {
            sp.edit().putString(KEY_PENDING_SHOW, v.joinToString(",")).apply()
        }

    fun markPendingShow(ids: Collection<String>) {
        if (ids.isEmpty()) return
        pendingShow = pendingShow + ids
    }

    fun clearPendingShow() {
        sp.edit().remove(KEY_PENDING_SHOW).apply()
    }

    fun dumpState(): String = buildString {
        append("auto=$autoEnabled sort=$sortMode ")
        append("timer=${timerMinutes}min/${timerTarget} ")
        append("last_pool=${lastPool.ifBlank { "-" }} paused=${isPaused()} ")
        append("锁屏W=${current(SLOT_LOCK, POOL_LAND).ifBlank { "-" }} ")
        append("桌面W=${current(SLOT_HOME, POOL_LAND).ifBlank { "-" }} ")
        append("锁屏V=${current(SLOT_LOCK, POOL_PORT).ifBlank { "-" }} ")
        append("桌面V=${current(SLOT_HOME, POOL_PORT).ifBlank { "-" }} ")
        append("pinW=${pinned(SLOT_LOCK, POOL_LAND)}/${pinned(SLOT_HOME, POOL_LAND)} ")
        append("pinV=${pinned(SLOT_LOCK, POOL_PORT)}/${pinned(SLOT_HOME, POOL_PORT)}")
    }

    fun logState(tag: String) {
        EventLog.i("$tag ${dumpState()}")
    }
}
