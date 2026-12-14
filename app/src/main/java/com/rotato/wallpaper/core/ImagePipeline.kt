package com.rotato.wallpaper.core

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.view.WindowManager
import com.rotato.wallpaper.util.EventLog
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object WallpaperSizes {
    private const val MAX_SIDE = 3600

    /** 当前设备朝向属于哪个池。以资源配置为准，比窗口尺寸更及时 */
    fun currentPool(ctx: Context): String {
        return when (ctx.resources.configuration.orientation) {
            Configuration.ORIENTATION_PORTRAIT -> Prefs.POOL_PORT
            Configuration.ORIENTATION_LANDSCAPE -> Prefs.POOL_LAND
            else -> {
                val b = screenBounds(ctx)
                if (b[0] >= b[1]) Prefs.POOL_LAND else Prefs.POOL_PORT
            }
        }
    }

    /** 某个池的目标尺寸：横屏池取长边为宽，竖屏池取短边为宽 */
    fun poolSize(ctx: Context, pool: String): IntArray {
        val b = screenBounds(ctx)
        val long = max(b[0], b[1]).coerceIn(1, MAX_SIDE)
        val short = min(b[0], b[1]).coerceIn(1, MAX_SIDE)
        return if (pool == Prefs.POOL_PORT) intArrayOf(short, long) else intArrayOf(long, short)
    }

    /** v2 前缀用于强制旧版本生成的图片重新渲染 */
    fun signature(ctx: Context): String {
        val l = poolSize(ctx, Prefs.POOL_LAND)
        val p = poolSize(ctx, Prefs.POOL_PORT)
        return "v3:${l[0]}x${l[1]}|${p[0]}x${p[1]}"
    }

    fun describe(ctx: Context): String {
        val l = poolSize(ctx, Prefs.POOL_LAND)
        val p = poolSize(ctx, Prefs.POOL_PORT)
        return "横 ${l[0]}x${l[1]} · 竖 ${p[0]}x${p[1]}"
    }

    fun screenSize(ctx: Context): IntArray = screenBounds(ctx)

    private fun screenBounds(ctx: Context): IntArray {
        val measured = runCatching {
            val wm = ctx.getSystemService(WindowManager::class.java)
            val r = wm.maximumWindowMetrics.bounds
            intArrayOf(r.width(), r.height())
        }.getOrNull()
        if (measured != null && measured[0] > 0 && measured[1] > 0) return measured
        val dm = ctx.resources.displayMetrics
        return intArrayOf(dm.widthPixels, dm.heightPixels)
    }
}

object BitmapUtils {

    /**
     * 统一按 sRGB 解码。
     * 小米相机的 HDR / 广色域照片解码后是浮点广色域位图，
     * 直接压成 8bit JPEG 会丢掉色调映射，看起来就发暗发闷。
     */
    private fun ImageDecoder.applySrgb() {
        allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        isMutableRequired = false
        runCatching { setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB)) }
    }

    /** 保持原始比例，最长边不超过 maxSide */
    fun decodeMaxSide(ctx: Context, uri: Uri, maxSide: Int): Bitmap {
        val source = ImageDecoder.createSource(ctx.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.applySrgb()
            val sw = info.size.width.coerceAtLeast(1)
            val sh = info.size.height.coerceAtLeast(1)
            val longest = max(sw, sh)
            if (longest > maxSide) {
                val s = maxSide.toFloat() / longest
                decoder.setTargetSize(
                    (sw * s).roundToInt().coerceAtLeast(1),
                    (sh * s).roundToInt().coerceAtLeast(1)
                )
            }
        }
    }

    fun decodeFile(file: File, maxSide: Int): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxSide * 2 && sample < 16) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        return runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
    }

    /** 只读文件头拿原始尺寸，用来判断横竖 */
    fun probe(ctx: Context, uri: Uri): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        }
        return o.outWidth to o.outHeight
    }

    fun probeFile(file: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        return o.outWidth to o.outHeight
    }

    fun saveJpeg(bmp: Bitmap, file: File, quality: Int = 92) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
    }

    /**
     * 裁掉图片自带的纯黑边（很多网上下载的图会自带上下黑边）。
     * 只在黑边占比不超过 maxFraction 时生效，且裁完必须保留至少 50% 面积，避免误伤暗调照片。
     */
    fun trimBlackBorders(src: Bitmap, maxFraction: Float = 0.22f, threshold: Int = 8): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 16 || h < 16) return src

        val maxX = (w * maxFraction).toInt()
        val maxY = (h * maxFraction).toInt()
        val row = IntArray(w)
        val col = IntArray(h)

        fun blackAt(c: Int): Boolean {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            return r <= threshold && g <= threshold && b <= threshold
        }

        fun rowBlack(y: Int): Boolean {
            src.getPixels(row, 0, w, 0, y, w, 1)
            for (i in 0 until w) if (!blackAt(row[i])) return false
            return true
        }

        fun colBlack(x: Int): Boolean {
            src.getPixels(col, 0, 1, x, 0, 1, h)
            for (i in 0 until h) if (!blackAt(col[i])) return false
            return true
        }

        var top = 0
        while (top < maxY && rowBlack(top)) top++
        var bottom = 0
        while (bottom < maxY && rowBlack(h - 1 - bottom)) bottom++
        var left = 0
        while (left < maxX && colBlack(left)) left++
        var right = 0
        while (right < maxX && colBlack(w - 1 - right)) right++

        if (top == 0 && bottom == 0 && left == 0 && right == 0) return src

        val nw = w - left - right
        val nh = h - top - bottom
        if (nw < w * 0.5f || nh < h * 0.5f) {
            EventLog.w("黑边占比过大，放弃裁剪 上$top 下$bottom 左$left 右$right")
            return src
        }
        EventLog.i("裁掉黑边 上$top 下$bottom 左$left 右$right")
        return Bitmap.createBitmap(src, left, top, nw, nh)
    }
}
