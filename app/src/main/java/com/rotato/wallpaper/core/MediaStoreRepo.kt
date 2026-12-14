package com.rotato.wallpaper.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat

data class PhotoItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val width: Int,
    val height: Int,
    val dateAdded: Long,
    val bucket: String
) {
    val isLandscape: Boolean get() = width >= height
    val ratioLabel: String get() = if (isLandscape) "横" else "竖"
}

/** 交给确认页/导入流程的轻量结构 */
data class PickedPhoto(
    val uri: Uri,
    val width: Int,
    val height: Int,
    val name: String
) {
    val isLandscape: Boolean get() = width >= height
    val ratioLabel: String get() = if (isLandscape) "横" else "竖"
}

object MediaStoreRepo {

    fun requiredPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )

        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun hasPermission(ctx: Context): Boolean {
        fun granted(p: String) =
            ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

        return when {
            Build.VERSION.SDK_INT >= 34 ->
                granted(Manifest.permission.READ_MEDIA_IMAGES) ||
                    granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

            Build.VERSION.SDK_INT >= 33 -> granted(Manifest.permission.READ_MEDIA_IMAGES)
            else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    /** 只拿到「部分照片」授权时，只读得到用户挑的那几张 */
    fun isPartialOnly(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        fun granted(p: String) =
            ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
        return !granted(Manifest.permission.READ_MEDIA_IMAGES) &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    }

    fun queryAll(ctx: Context, limit: Int = 2000): List<PhotoItem> {
        val filtered = runQuery(ctx, limit, "${MediaStore.Images.Media.IS_PENDING}=0")
        if (filtered.isNotEmpty()) return filtered
        // 个别 ROM 对 IS_PENDING 过滤不兼容，退化成不过滤
        return runQuery(ctx, limit, null)
    }

    private fun runQuery(ctx: Context, limit: Int, selection: String?): List<PhotoItem> {
        val out = ArrayList<PhotoItem>(256)
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        runCatching {
            ctx.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val iName = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val iW = c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val iH = c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val iDate = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val iBucket = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(iId)
                    val w = c.getInt(iW)
                    val h = c.getInt(iH)
                    if (w <= 0 || h <= 0) continue
                    out.add(
                        PhotoItem(
                            id = id,
                            uri = android.content.ContentUris.withAppendedId(collection, id),
                            name = c.getString(iName) ?: "照片",
                            width = w,
                            height = h,
                            dateAdded = c.getLong(iDate),
                            bucket = c.getString(iBucket) ?: "其他"
                        )
                    )
                }
            }
        }
        return out
    }
}
