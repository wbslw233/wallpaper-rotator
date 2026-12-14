package com.rotato.wallpaper.util

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import com.rotato.wallpaper.core.BitmapUtils
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.WallpaperEngine
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.WallpaperSizes
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 把现场信息打包成一段纯文本，方便直接发给我看。 */
object LogExport {

    fun fileName(): String =
        "rotato-log-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".txt"

    fun buildReport(ctx: Context): String {
        val sb = StringBuilder()
        sb.appendLine("===== 随机壁纸 诊断报告 =====")
        sb.appendLine("时间: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        sb.appendLine("设备: ${Build.BRAND} ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("ROM: ${Build.DISPLAY}")
        sb.appendLine("MIUI: ${miuiVersion()}")
        sb.appendLine("App: ${appVersion(ctx)}")
        sb.appendLine()
        sb.appendLine("--- 尺寸 ---")
        sb.appendLine(runCatching { WallpaperSizes.describe(ctx) }.getOrDefault("读取失败"))
        val lockStored = runCatching { WallpaperEngine.storedSize(ctx, WallpaperManager.FLAG_LOCK) }
            .getOrDefault(0 to 0)
        val homeStored = runCatching { WallpaperEngine.storedSize(ctx, WallpaperManager.FLAG_SYSTEM) }
            .getOrDefault(0 to 0)
        sb.appendLine("系统实际存储 锁屏 ${lockStored.first}x${lockStored.second} / 桌面 ${homeStored.first}x${homeStored.second}")
        sb.appendLine()
        sb.appendLine("--- 设置 ---")
        sb.appendLine(runCatching { Prefs.dumpState() }.getOrDefault("读取失败"))
        sb.appendLine()
        sb.appendLine("--- 图库 ---")
        val items = runCatching { ImageStore.list() }.getOrDefault(emptyList())
        sb.appendLine("图片数量: ${items.size}")
        sb.appendLine("占用空间: ${ImageStore.diskUsageBytes() / 1024 / 1024} MB")
        items.take(30).forEach {
            val outLock = runCatching { BitmapUtils.probeFile(ImageStore.lockFile(it.id)) }.getOrDefault(0 to 0)
            val outHome = runCatching { BitmapUtils.probeFile(ImageStore.homeFile(it.id)) }.getOrDefault(0 to 0)
            sb.appendLine(
                "  ${it.id} ${it.name} 源 ${it.srcW}x${it.srcH} ${it.ratioLabel} " +
                    "pool=${it.pool} fit=${it.fit} fx=${it.fx} fy=${it.fy} zoom=${it.zoom}"
            )
            sb.appendLine("     输出 锁屏 ${outLock.first}x${outLock.second} / 桌面 ${outHome.first}x${outHome.second}")
        }
        if (items.size > 30) sb.appendLine("  … 其余 ${items.size - 30} 张省略")
        sb.appendLine()
        sb.appendLine("--- 日志 ---")
        sb.append(EventLog.dump())
        return sb.toString()
    }

    fun writeTo(ctx: Context, target: android.net.Uri): Boolean = runCatching {
        val text = buildReport(ctx)
        ctx.contentResolver.openOutputStream(target)?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        }
        EventLog.i("日志已导出")
        true
    }.getOrElse {
        EventLog.e("日志导出失败", it)
        false
    }

    fun snapshotFile(ctx: Context): File {
        val f = File(ctx.cacheDir, fileName())
        runCatching { f.writeText(buildReport(ctx)) }
        return f
    }

    private fun appVersion(ctx: Context): String = runCatching {
        val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        "${p.versionName} (${p.longVersionCode})"
    }.getOrDefault("unknown")

    private fun miuiVersion(): String = runCatching {
        val c = Class.forName("android.os.SystemProperties")
        val m = c.getMethod("get", String::class.java)
        val incremental = m.invoke(null, "ro.miui.ui.version.name") as? String
        val region = m.invoke(null, "ro.miui.ui.version.code") as? String
        "${incremental ?: "?"} / ${region ?: "?"}"
    }.getOrDefault("读取受限")
}
