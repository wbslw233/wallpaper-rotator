package com.rotato.wallpaper.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

object FitMode {
    const val CROP = "crop"
    const val STRETCH = "stretch"
    const val FIT = "fit"
    const val TILE = "tile"

    val all = listOf(CROP, STRETCH, FIT, TILE)

    fun label(mode: String): String = when (mode) {
        STRETCH -> "拉伸"
        FIT -> "适应"
        TILE -> "平铺"
        else -> "裁剪"
    }

    fun hint(mode: String): String = when (mode) {
        STRETCH -> "强行拉满整屏，画面会变形"
        FIT -> "完整显示原图，不足的地方留黑边"
        TILE -> "缩小后重复拼贴铺满"
        else -> "等比放大铺满，超出部分裁掉"
    }
}

/**
 * 按不同的填充方式把源图渲染成目标尺寸。
 * 裁剪模式下 (fx, fy) 是取景焦点，zoom 是额外放大倍数。
 */
object CropRenderer {

    /**
     * 裁剪模式下，源图在目标画布上的绘制矩形。
     *
     * 注意 left/top 是「绘制位置」而不是「裁剪偏移」：
     * 视图窗口在放大图上的起点是 (fx*dw - w/2)，要把那段窗口对齐到画布左上角，
     * 绘制位置必须是它的相反数，否则图片会整体向右/向下平移，露出黑边。
     * 取值范围 (dw-w, 0]，保证任何情况下都盖满画布。
     */
    fun destRect(srcW: Int, srcH: Int, w: Int, h: Int, fx: Float, fy: Float, zoom: Float): RectF {
        val z = zoom.coerceIn(1f, 4f)
        val scale = maxOf(w.toFloat() / srcW, h.toFloat() / srcH) * z
        val dw = srcW * scale
        val dh = srcH * scale
        val minLeft = -max(0f, dw - w)
        val minTop = -max(0f, dh - h)
        val left = (w / 2f - fx.coerceIn(0f, 1f) * dw).coerceIn(minLeft, 0f)
        val top = (h / 2f - fy.coerceIn(0f, 1f) * dh).coerceIn(minTop, 0f)
        return RectF(left, top, left + dw, top + dh)
    }

    fun render(
        src: Bitmap,
        w: Int,
        h: Int,
        fx: Float,
        fy: Float,
        zoom: Float,
        fit: String
    ): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        when (fit) {
            FitMode.STRETCH -> canvas.drawBitmap(
                src, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), paint
            )

            FitMode.FIT -> {
                val s = min(w.toFloat() / src.width, h.toFloat() / src.height)
                val dw = src.width * s
                val dh = src.height * s
                val left = (w - dw) / 2f
                val top = (h - dh) / 2f
                canvas.drawBitmap(src, null, RectF(left, top, left + dw, top + dh), paint)
            }

            FitMode.TILE -> {
                val tileH = h / 2f
                val tileW = max(1f, tileH * src.width / src.height)
                var y = 0f
                while (y < h) {
                    var x = 0f
                    while (x < w) {
                        canvas.drawBitmap(src, null, RectF(x, y, x + tileW, y + tileH), paint)
                        x += tileW
                    }
                    y += tileH
                }
            }

            else -> canvas.drawBitmap(
                src, null, destRect(src.width, src.height, w, h, fx, fy, zoom), paint
            )
        }
        return out
    }
}
