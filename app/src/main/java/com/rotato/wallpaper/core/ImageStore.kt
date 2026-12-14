package com.rotato.wallpaper.core

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.rotato.wallpaper.util.EventLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class Entry(
    val id: String,
    val name: String,
    val addedAt: Long,
    val batch: String = LEGACY_BATCH,
    val fx: Float = 0.5f,
    val fy: Float = 0.5f,
    val zoom: Float = 1f,
    val fit: String = FitMode.CROP,
    val pool: String = Prefs.POOL_LAND,
    val srcW: Int = 0,
    val srcH: Int = 0
) {
    val isLandscape: Boolean get() = srcW >= srcH && srcW > 0
    val ratioLabel: String get() = if (srcW <= 0) "?" else if (isLandscape) "横" else "竖"
    val poolLabel: String get() = Prefs.poolName(pool)

    companion object {
        const val LEGACY_BATCH = "legacy"
    }
}

data class BatchInfo(val id: String, val count: Int, val newest: Long) {
    val label: String
        get() = if (id == Entry.LEGACY_BATCH) "早期导入"
        else runCatching {
            val d = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).parse(id)
            if (d == null) id else SimpleDateFormat("MM-dd HH:mm", Locale.US).format(d)
        }.getOrDefault(id)
}

object ImageStore {
    private const val MAX_SRC_SIDE = 3000
    private const val SRC_QUALITY = 95

    private lateinit var dir: File
    private val indexFile: File get() = File(dir, "index.json")

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "wallpapers")
        if (!dir.exists()) dir.mkdirs()
    }

    fun newBatchId(): String = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())

    fun lockFile(id: String) = File(dir, "${id}_lock.jpg")
    fun homeFile(id: String) = File(dir, "${id}_home.jpg")
    fun rawSrcFile(id: String) = File(dir, "${id}_src.jpg")

    /** 旧数据没有原始副本，退化用桌面图当源，重裁会略损画质 */
    fun srcFile(id: String): File {
        val raw = rawSrcFile(id)
        return if (raw.exists()) raw else homeFile(id)
    }

    fun hasRawSrc(id: String): Boolean = rawSrcFile(id).exists()

    @Synchronized
    fun list(): List<Entry> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(indexFile.readText())
            val out = ArrayList<Entry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank() || !lockFile(id).exists()) continue
                var w = o.optInt("w", 0)
                var h = o.optInt("h", 0)
                if (w <= 0 || h <= 0) {
                    val probe = BitmapUtils.probeFile(lockFile(id))
                    w = probe.first
                    h = probe.second
                }
                out.add(
                    Entry(
                        id = id,
                        name = o.optString("name", "照片"),
                        addedAt = o.optLong("at", 0L),
                        batch = o.optString("batch", Entry.LEGACY_BATCH),
                        fx = o.optDouble("fx", 0.5).toFloat(),
                        fy = o.optDouble("fy", 0.5).toFloat(),
                        zoom = o.optDouble("zoom", 1.0).toFloat(),
                        fit = o.optString("fit", FitMode.CROP),
                        pool = o.optString("pool", if (w >= h) Prefs.POOL_LAND else Prefs.POOL_PORT),
                        srcW = w,
                        srcH = h
                    )
                )
            }
            out
        } catch (t: Throwable) {
            EventLog.e("读取图库索引失败", t)
            emptyList()
        }
    }

    fun batches(items: List<Entry> = list()): List<BatchInfo> =
        items.groupBy { it.batch }
            .map { (k, v) -> BatchInfo(k, v.size, v.maxOf { it.addedAt }) }
            .sortedByDescending { if (it.id == Entry.LEGACY_BATCH) 0L else it.newest }

    /**
     * 导入：解码一份上限 3000 长的原始副本，再按当前焦点/亮度渲染锁屏与桌面两份。
     */
    @Synchronized
    fun add(ctx: Context, uri: Uri, batch: String): Entry? {
        val id = UUID.randomUUID().toString().replace("-", "").take(12)
        val name = displayName(ctx, uri)
        return try {
            val decoded = BitmapUtils.decodeMaxSide(ctx, uri, MAX_SRC_SIDE)
            // 先裁掉原图自带的黑边，否则这些黑边会一路带到壁纸里
            val bmp = BitmapUtils.trimBlackBorders(decoded)
            if (bmp !== decoded) decoded.recycle()
            BitmapUtils.saveJpeg(bmp, rawSrcFile(id), SRC_QUALITY)

            val entry = Entry(
                id = id,
                name = name,
                addedAt = System.currentTimeMillis(),
                batch = batch,
                fx = 0.5f,
                fy = 0.5f,
                zoom = 1f,
                fit = FitMode.CROP,
                pool = if (bmp.width >= bmp.height) Prefs.POOL_LAND else Prefs.POOL_PORT,
                srcW = bmp.width,
                srcH = bmp.height
            )
            renderEntry(ctx, entry, bmp)
            bmp.recycle()

            writeIndex(list() + entry)
            EventLog.i("导入「$name」${entry.srcW}x${entry.srcH} ${entry.ratioLabel} → ${entry.poolLabel}池")
            entry
        } catch (t: Throwable) {
            EventLog.e("导入失败「$name」", t)
            runCatching {
                lockFile(id).delete(); homeFile(id).delete(); rawSrcFile(id).delete()
            }
            null
        }
    }

    /** 用 src 里的原始副本重新渲染两份壁纸 */
    fun renderEntry(ctx: Context, entry: Entry, src: Bitmap? = null): Boolean {
        val bitmap = src ?: BitmapUtils.decodeFile(srcFile(entry.id), MAX_SRC_SIDE)
        if (bitmap == null) {
            EventLog.e("找不到可用的源图 ${entry.id}")
            return false
        }
        return try {
            val lock = WallpaperSizes.poolSize(ctx, entry.pool)
            val home = lock

            val lockBmp = CropRenderer.render(bitmap, lock[0], lock[1], entry.fx, entry.fy, entry.zoom, entry.fit)
            BitmapUtils.saveJpeg(lockBmp, lockFile(entry.id), 94)
            lockBmp.recycle()

            val homeBmp = CropRenderer.render(bitmap, home[0], home[1], entry.fx, entry.fy, entry.zoom, entry.fit)
            BitmapUtils.saveJpeg(homeBmp, homeFile(entry.id), 92)
            homeBmp.recycle()

            if (src == null) bitmap.recycle()
            true
        } catch (t: Throwable) {
            EventLog.e("渲染失败 ${entry.id}", t)
            if (src == null) bitmap.recycle()
            false
        }
    }

    /** 修改构图并重新渲染 */
    @Synchronized
    fun updateTransform(
        ctx: Context,
        id: String,
        fx: Float,
        fy: Float,
        zoom: Float,
        fit: String
    ): Boolean {
        val items = list()
        val old = items.firstOrNull { it.id == id } ?: return false
        val updated = old.copy(fx = fx, fy = fy, zoom = zoom, fit = fit)
        writeIndex(items.map { if (it.id == id) updated else it })
        return renderEntry(ctx, updated)
    }

    /** 批量重做（重新生成尺寸 / 批量套用构图），返回成功数量 */
    @Synchronized
    fun reworkAll(
        ctx: Context,
        targets: List<Entry>,
        applyFx: Float? = null,
        applyFy: Float? = null,
        applyZoom: Float? = null,
        applyFit: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Int {
        if (targets.isEmpty()) return 0
        var done = 0
        val changed = ArrayList<Entry>(targets.size)
        targets.forEachIndexed { index, e ->
            val updated = e.copy(
                fx = applyFx ?: e.fx,
                fy = applyFy ?: e.fy,
                zoom = applyZoom ?: e.zoom,
                fit = applyFit ?: e.fit
            )
            if (renderEntry(ctx, updated)) {
                done++
                changed.add(updated)
            }
            onProgress(index + 1, targets.size)
        }
        val map = changed.associateBy { it.id }
        writeIndex(list().map { map[it.id] ?: it })
        EventLog.i("批量重做完成 $done/${targets.size}")
        return done
    }

    /** 把图片挪到另一个方向的池，并按新尺寸重新渲染 */
    @Synchronized
    fun moveToPool(ctx: Context, ids: Collection<String>, pool: String): Int {
        val set = ids.toSet()
        if (set.isEmpty()) return 0
        val items = list()
        val targets = items.filter { it.id in set && it.pool != pool }.map { it.copy(pool = pool) }
        var done = 0
        targets.forEach { if (renderEntry(ctx, it)) done++ }
        val map = targets.associateBy { it.id }
        writeIndex(items.map { map[it.id] ?: it })
        EventLog.i("移动 ${targets.size} 张到${Prefs.poolName(pool)}池，成功 $done")
        return done
    }

    @Synchronized
    fun remove(ids: Collection<String>) {
        val set = ids.toSet()
        if (set.isEmpty()) return
        // 删掉的如果正是某个槽位在用的图，把该槽位的固定和记录一起清掉，
        // 否则这个槽会一直指向一个不存在的文件，之后换图一直失败。
        for (pool in listOf(Prefs.POOL_LAND, Prefs.POOL_PORT)) {
            for (slot in listOf(Prefs.SLOT_LOCK, Prefs.SLOT_HOME)) {
                if (Prefs.current(slot, pool) in set) {
                    Prefs.setCurrent(slot, pool, "")
                    Prefs.setPinned(slot, pool, false)
                    Prefs.setResumePending(slot, pool, false)
                    EventLog.w("删除的图片正在${Prefs.poolName(pool)}${if (slot == Prefs.SLOT_LOCK) "锁屏" else "桌面"}使用，已解除固定")
                }
            }
        }
        Prefs.pendingShow = Prefs.pendingShow - set
        writeIndex(list().filterNot { it.id in set })
        set.forEach { id ->
            runCatching {
                lockFile(id).delete()
                homeFile(id).delete()
                rawSrcFile(id).delete()
            }
        }
        EventLog.i("删除 ${set.size} 张图片")
    }

    @Synchronized
    private fun writeIndex(items: List<Entry>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("at", it.addedAt)
                    .put("batch", it.batch)
                    .put("fx", it.fx.toDouble())
                    .put("fy", it.fy.toDouble())
                    .put("zoom", it.zoom.toDouble())
                    .put("fit", it.fit)
                    .put("pool", it.pool)
                    .put("w", it.srcW)
                    .put("h", it.srcH)
            )
        }
        indexFile.writeText(arr.toString())
    }

    fun diskUsageBytes(): Long =
        dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    private fun displayName(ctx: Context, uri: Uri): String {
        var name: String? = null
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) name = c.getString(0)
                }
        }
        return name?.takeIf { it.isNotBlank() } ?: "照片"
    }
}
