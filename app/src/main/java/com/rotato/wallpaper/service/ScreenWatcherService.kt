package com.rotato.wallpaper.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rotato.wallpaper.MainActivity
import com.rotato.wallpaper.R
import com.rotato.wallpaper.core.ExternalCheck
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.Rotator
import com.rotato.wallpaper.core.WallpaperSizes
import com.rotato.wallpaper.util.EventLog
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 常驻前台服务：静态注册收不到 SCREEN_ON / SCREEN_OFF，
 * 只能在存活的进程里动态注册，所以必须有一个前台服务撑着。
 */
class ScreenWatcherService : Service() {

    companion object {
        const val CHANNEL_ID = "rotate_channel"
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.rotato.wallpaper.action.STOP"
        const val ACTION_ROTATE_NOW = "com.rotato.wallpaper.action.ROTATE_NOW"
        const val ACTION_PAUSE = "com.rotato.wallpaper.action.PAUSE"
        const val ACTION_REFRESH = "com.rotato.wallpaper.action.REFRESH"
        const val PAUSE_DURATION_MS = 60L * 60L * 1000L
        private const val ROTATE_SETTLE_MS = 300L

        /** 定时换图的检查周期。15 秒一跳，既够 1 分钟挡位的精度，又几乎不耗电 */
        private const val TIMER_TICK_MS = 15_000L

        @Volatile
        var isRunning: Boolean = false
            private set

        /** 设置里改完定时参数后，让常驻通知的文案跟上 */
        fun refreshConfig(ctx: Context) {
            if (!isRunning) return
            runCatching {
                ctx.startService(
                    Intent(ctx, ScreenWatcherService::class.java).setAction(ACTION_REFRESH)
                )
            }
        }
    }

    private var worker: ExecutorService? = null
    private var receiver: BroadcastReceiver? = null
    private var lastPool: String = ""
    private val handler = Handler(Looper.getMainLooper())

    /** 拖尾防抖：连续翻转只在设备停稳后换一次 */
    private val rotateOnRotation = Runnable {
        if (!Prefs.autoEnabled) return@Runnable
        if (Prefs.isPaused()) {
            EventLog.i("已暂停换图，跳过方向变化")
            return@Runnable
        }
        submit {
            Rotator.rotate(
                this,
                WallpaperSizes.currentPool(this),
                force = true,
                advanceCooldown = false
            )
        }
    }

    /**
     * 定时换图。只在服务存活期间跑，复活时按「距上次换图多久」补一次，
     * 所以灭屏休眠、进程被冻结之后醒来不会连换好几张。
     */
    private val timerTick = object : Runnable {
        override fun run() {
            handler.postDelayed(this, TIMER_TICK_MS)
            val minutes = Prefs.timerMinutes
            if (minutes <= 0) return
            if (Prefs.isPaused()) return
            val interval = minutes * 60_000L
            val gap = System.currentTimeMillis() - Prefs.timerLastAt
            if (gap >= 0 && gap < interval) return
            val target = Prefs.timerTarget
            EventLog.i("定时换图：每 $minutes 分钟，${Rotator.targetName(target)}")
            submit {
                // 只换没被手动固定的槽；固定优先，冲突时跳过那一个
                val r = Rotator.rotateDetailed(
                    this@ScreenWatcherService,
                    WallpaperSizes.currentPool(this@ScreenWatcherService),
                    force = true,
                    target = target,
                    skipPinned = true
                )
                // 计时原点 = 这一次定时换图真正生效（或确认跳过）的时刻。
                // 跳过也推进，否则会每 15 秒重试，日志被刷屏
                Prefs.timerLastAt = System.currentTimeMillis()
                if (r.changed == 0) EventLog.w("定时换图跳过：${r.summary}")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIF_ID, buildNotification())
            }
        }
        if (ok.isFailure) {
            EventLog.e("前台服务启动失败", ok.exceptionOrNull())
            stopSelf()
            return
        }
        isRunning = true
        worker = Executors.newSingleThreadExecutor()
        registerScreenReceiver()
        // 计时原点丢失（首次开启、清过数据）就从现在起算，避免一开服务立刻换一张
        if (Prefs.timerLastAt <= 0L) Prefs.timerLastAt = System.currentTimeMillis()
        handler.postDelayed(timerTick, TIMER_TICK_MS)
        EventLog.i("监听服务已启动")
        // 启动时如果方向和上次记录的不一致，补一次切换
        val pool = WallpaperSizes.currentPool(this)
        lastPool = pool
        if (Prefs.autoEnabled && Prefs.lastPool.isNotBlank() && Prefs.lastPool != pool) {
            submit { Rotator.rotate(this, pool, force = true, advanceCooldown = false) }
        }
    }

    /**
     * 系统方向变化。Service 是 ComponentCallbacks，能直接收到这个回调，
     * 不需要额外注册广播。3 秒防抖，避免反复翻转时疯狂换图。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val pool = if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Prefs.POOL_LAND
        } else {
            Prefs.POOL_PORT
        }
        if (pool == lastPool) return
        lastPool = pool
        EventLog.i("方向变化 → ${Prefs.poolName(pool)}池，停稳后换图")
        if (!Prefs.autoEnabled) return
        handler.removeCallbacks(rotateOnRotation)
        handler.postDelayed(rotateOnRotation, ROTATE_SETTLE_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_ROTATE_NOW -> {
                EventLog.i("通知栏：立即换一张")
                submit { Rotator.rotate(this, WallpaperSizes.currentPool(this), force = true) }
            }

            ACTION_PAUSE -> {
                if (Prefs.isPaused()) {
                    Prefs.clearPause()
                    EventLog.i("通知栏：取消暂停")
                } else {
                    Prefs.pauseFor(PAUSE_DURATION_MS)
                    EventLog.i("通知栏：暂停换图 1 小时")
                }
                refreshNotification()
            }

            ACTION_REFRESH -> refreshNotification()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(rotateOnRotation)
        handler.removeCallbacks(timerTick)
        receiver?.let { runCatching { unregisterReceiver(it) } }
        receiver = null
        worker?.shutdown()
        worker = null
        EventLog.w("监听服务已停止")
        super.onDestroy()
    }

    private fun registerScreenReceiver() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        val pool = WallpaperSizes.currentPool(context)
                        if (!Prefs.autoEnabled) {
                            // 「自动随机切换」关掉就该彻底不换：以前这里漏了判断，灭屏照样换图
                            EventLog.i("灭屏，但「自动随机切换」已关闭")
                        } else if (Prefs.isPaused()) {
                            EventLog.i("灭屏，但已暂停换图")
                        } else {
                            EventLog.i("灭屏 → 预置下一组壁纸（${Prefs.poolName(pool)}池）")
                            submit { Rotator.rotate(context, pool, force = false) }
                        }
                    }

                    Intent.ACTION_SCREEN_ON -> {
                        EventLog.i("亮屏（此时锁屏已是新图）")
                    }

                    Intent.ACTION_USER_PRESENT -> {
                        EventLog.i("解锁")
                        submit { ExternalCheck.run(context, "（解锁检查）") }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
    }

    private fun submit(block: () -> Unit) {
        val exec = worker ?: return
        runCatching { exec.execute { runCatching { block() } } }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_MIN
        )
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun actionIntent(action: String): PendingIntent = PendingIntent.getService(
        this,
        action.hashCode(),
        Intent(this, ScreenWatcherService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat)
        .setContentTitle(getString(R.string.notif_title))
        .setContentText(
            when {
                Prefs.isPaused() -> "已暂停，${clockOf(Prefs.pauseUntil)} 后恢复"
                Prefs.timerMinutes > 0 ->
                    "每 ${Prefs.timerMinutes} 分钟自动换 ${Rotator.targetName(Prefs.timerTarget)}"
                else -> getString(R.string.notif_text)
            }
        )
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setOngoing(true)
        .setSilent(true)
        .setShowWhen(false)
        .addAction(0, "换一张", actionIntent(ACTION_ROTATE_NOW))
        .addAction(0, if (Prefs.isPaused()) "取消暂停" else "暂停 1 小时", actionIntent(ACTION_PAUSE))
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
        .build()

    private fun clockOf(time: Long): String =
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(time))

    private fun refreshNotification() {
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIF_ID, buildNotification())
        }
    }
}
