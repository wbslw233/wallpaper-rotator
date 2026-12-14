package com.rotato.wallpaper

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rotato.wallpaper.core.BitmapUtils
import com.rotato.wallpaper.core.CropRenderer
import com.rotato.wallpaper.core.Entry
import com.rotato.wallpaper.core.FitMode
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.Rotator
import com.rotato.wallpaper.core.WallpaperSizes
import com.rotato.wallpaper.ui.ConfirmCard
import com.rotato.wallpaper.ui.Palette
import com.rotato.wallpaper.ui.RotatoTopBar
import com.rotato.wallpaper.ui.SmallAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun CropScreen(
    entry: Entry?,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    if (entry == null) {
        RotatoTopBar(title = "图片不存在", onBack = onBack)
        return
    }
    val item: Entry = entry
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val poolSize = remember(item.pool) { WallpaperSizes.poolSize(ctx, item.pool) }
    val aspect = poolSize[0].toFloat() / poolSize[1]

    var fx by remember(item.id) { mutableStateOf(item.fx) }
    var fy by remember(item.id) { mutableStateOf(item.fy) }
    var zoom by remember(item.id) { mutableStateOf(item.zoom.coerceIn(1f, 4f)) }
    var fit by remember(item.id) { mutableStateOf(item.fit) }
    var bmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var imageBitmap by remember(item.id) { mutableStateOf<ImageBitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var askApplyAll by remember { mutableStateOf(false) }
    // 「全图」：预览框里显示完整原图并标出壁纸实际显示的范围。只在裁剪模式下有意义
    var showFull by remember(item.id) { mutableStateOf(false) }
    // 数量放到后台算，list() 会逐个探测文件，不能放在组合里同步跑
    var totalCount by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        totalCount = withContext(Dispatchers.IO) { ImageStore.list().size }
    }

    // 切到非裁剪方式时自动退出全图（那时没有「裁掉的部分」可看）
    LaunchedEffect(fit) {
        if (fit != FitMode.CROP) showFull = false
    }

    LaunchedEffect(item.id) {
        val loaded = withContext(Dispatchers.IO) {
            BitmapUtils.decodeFile(ImageStore.srcFile(item.id), 1800)
        }
        bmp = loaded
        imageBitmap = loaded?.asImageBitmap()
    }

    val doSave: () -> Unit = {
        if (!busy) {
            scope.launch {
                busy = true
                val ok = withContext(Dispatchers.IO) {
                    ImageStore.updateTransform(ctx, item.id, fx, fy, zoom, fit)
                }
                val refreshed = if (ok) {
                    withContext(Dispatchers.IO) { Rotator.refreshIfActive(ctx, item.id) }
                } else ""
                busy = false
                message = when {
                    !ok -> "保存失败，详见日志"
                    refreshed.isNotEmpty() -> "已保存，并刷新了当前$refreshed 壁纸"
                    else -> "已保存，下次换图时生效"
                }
                if (ok) onSaved()
            }
        }
    }

    fun pin(lock: Boolean) {
        if (busy) return
        scope.launch {
            busy = true
            withContext(Dispatchers.IO) {
                ImageStore.updateTransform(ctx, item.id, fx, fy, zoom, fit)
                if (lock) Rotator.pinLock(ctx, item) else Rotator.pinHome(ctx, item)
            }
            busy = false
            message = if (lock) "已设为锁屏并固定" else "已设为桌面并固定"
            onSaved()
        }
    }

    Scaffold(containerColor = Palette.Bg) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).background(Palette.Bg)) {
            RotatoTopBar(
                title = item.name,
                subtitle = "${item.srcW}×${item.srcH} · ${FitMode.label(fit)}",
                onBack = onBack,
                actions = {
                    if (fit == FitMode.CROP) {
                        SmallAction(
                            if (showFull) "退出全图" else "全图",
                            if (showFull) Palette.Accent else Palette.Muted
                        ) { showFull = !showFull }
                    }
                    SmallAction("重置", Palette.Muted) {
                        fx = 0.5f
                        fy = 0.5f
                        zoom = 1f
                        message = "已重置为居中、基于原图 100%"
                    }
                }
            )

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth >= 900.dp && maxWidth > maxHeight

                val preview: @Composable (Modifier) -> Unit = { m ->
                    CropPreview(
                        modifier = m,
                        aspect = aspect,
                        fit = fit,
                        fx = fx,
                        fy = fy,
                        zoom = zoom,
                        srcW = bmp?.width ?: 0,
                        srcH = bmp?.height ?: 0,
                        image = imageBitmap,
                        cropMode = fit == FitMode.CROP,
                        showFull = showFull,
                        onTransform = { nfx, nfy, nz ->
                            fx = nfx
                            fy = nfy
                            zoom = nz
                        }
                    )
                }

                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(start = 40.dp, end = 24.dp, top = 8.dp, bottom = 8.dp)
                        ) {
                            preview(Modifier.fillMaxWidth().weight(1f))
                            Text(
                                "${item.poolLabel}池 ${poolSize[0]}×${poolSize[1]}　基于原图 ${(zoom * 100).roundToInt()}%",
                                fontSize = 12.sp,
                                color = Palette.Muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            )
                        }
                        Column(
                            Modifier
                                .width(240.dp)
                                .fillMaxHeight()
                                .padding(start = 28.dp, end = 32.dp, top = 8.dp)
                        ) {
                            FitPanel(
                                compact = true,
                                fit = fit,
                                onFit = { fit = it },
                                hasRaw = ImageStore.hasRawSrc(item.id)
                            )
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        preview(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp, vertical = 8.dp))
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            FitPanel(
                                compact = false,
                                fit = fit,
                                onFit = { fit = it },
                                hasRaw = ImageStore.hasRawSrc(item.id)
                            )
                            Text(
                                "${item.poolLabel}池 ${poolSize[0]}×${poolSize[1]}　基于原图 ${(zoom * 100).roundToInt()}%",
                                fontSize = 12.sp,
                                color = Palette.Muted,
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                            )
                        }
                    }
                }
            }

            if (message.isNotBlank()) {
                Text(
                    message,
                    fontSize = 12.sp,
                    color = Palette.Accent,
                    modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)
                )
            }

            CropActionBar(
                busy = busy,
                totalCount = totalCount,
                onApplyAll = { askApplyAll = true },
                onPinLock = { pin(true) },
                onPinHome = { pin(false) },
                onSave = doSave
            )
        }
    }

    if (askApplyAll) {
        ConfirmCard(
            title = "套用到全部图片？",
            message = "所有图片都会改成当前的填充方式和取景参数，各自的构图会被覆盖。",
            confirmText = "套用",
            onConfirm = {
                askApplyAll = false
                scope.launch {
                    busy = true
                    message = "正在处理…"
                    val items = withContext(Dispatchers.IO) { ImageStore.list() }
                    val ok = withContext(Dispatchers.IO) {
                        ImageStore.reworkAll(
                            ctx, items,
                            applyFx = fx, applyFy = fy, applyZoom = zoom, applyFit = fit
                        )
                    }
                    withContext(Dispatchers.IO) { Rotator.refreshCurrent(ctx) }
                    busy = false
                    message = "已套用到 $ok 张"
                    onSaved()
                }
            },
            onDismiss = { askApplyAll = false }
        )
    }
}

/** 预览区：按目标比例居中；裁剪模式下可双指缩放、单指拖动，切到全图后看完整原图+取景框 */
@Composable
private fun CropPreview(
    modifier: Modifier,
    aspect: Float,
    fit: String,
    fx: Float,
    fy: Float,
    zoom: Float,
    srcW: Int,
    srcH: Int,
    image: ImageBitmap?,
    cropMode: Boolean,
    showFull: Boolean,
    onTransform: (Float, Float, Float) -> Unit
) {
    val curFx = rememberUpdatedState(fx)
    val curFy = rememberUpdatedState(fy)
    val curZoom = rememberUpdatedState(zoom)
    val curW = rememberUpdatedState(srcW)
    val curH = rememberUpdatedState(srcH)
    val curFull = rememberUpdatedState(cropMode && showFull)
    val cb = rememberUpdatedState(onTransform)

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val boxW = minOf(maxWidth, maxHeight * aspect)
        val boxH = boxW / aspect
        val fullView = cropMode && showFull

        Box(
            Modifier
                .width(boxW)
                .height(boxH)
                .clip(RoundedCornerShape(12.dp))
                .background(Palette.SurfaceHigh)
                .border(
                    width = 1.dp,
                    color = if (Palette.isDark) Color.Transparent else Palette.Line.copy(alpha = 0.75f),
                    shape = RoundedCornerShape(12.dp)
                )
                .then(
                    if (cropMode) Modifier.pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            val w = curW.value
                            val h = curH.value
                            if (w <= 0 || h <= 0) return@detectTransformGestures
                            val nextZoom = (curZoom.value * zoomChange).coerceIn(1f, 4f)
                            // 图像在屏幕上的实际宽度：全图模式是「整图适应」，裁剪模式是「铺满×zoom」。
                            // 拖动量除以这个宽度才是焦点位移的比例，两种模式可以共用一套算法。
                            val drawnW = if (curFull.value) {
                                w * min(size.width.toFloat() / w, size.height.toFloat() / h)
                            } else {
                                w * max(size.width.toFloat() / w, size.height.toFloat() / h) * nextZoom
                            }
                            val drawnH = if (curFull.value) {
                                h * min(size.width.toFloat() / w, size.height.toFloat() / h)
                            } else {
                                h * max(size.width.toFloat() / w, size.height.toFloat() / h) * nextZoom
                            }
                            // 全图模式下整图一定不溢出框，不能用「溢出才可拖」判定，
                            // 否则取景框永远拖不动；越界由 destRect 自己钳住
                            val nfx = if (curFull.value || drawnW > size.width) {
                                (curFx.value - pan.x / drawnW).coerceIn(0f, 1f)
                            } else curFx.value
                            val nfy = if (curFull.value || drawnH > size.height) {
                                (curFy.value - pan.y / drawnH).coerceIn(0f, 1f)
                            } else curFy.value
                            cb.value(nfx, nfy, nextZoom)
                        }
                    } else Modifier
                )
        ) {
            if (image != null) {
                Canvas(Modifier.fillMaxSize()) {
                    val W = size.width
                    val H = size.height
                    when {
                        fullView -> drawFullView(image, W, H, fx, fy, zoom)

                        else -> when (fit) {
                            FitMode.STRETCH -> drawImage(
                                image = image,
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(W.roundToInt(), H.roundToInt())
                            )

                            FitMode.FIT -> {
                                val s = min(W / image.width, H / image.height)
                                val dw = image.width * s
                                val dh = image.height * s
                                drawImage(
                                    image = image,
                                    dstOffset = IntOffset(
                                        ((W - dw) / 2f).roundToInt(),
                                        ((H - dh) / 2f).roundToInt()
                                    ),
                                    dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
                                )
                            }

                            FitMode.TILE -> {
                                val tileH = H / 2f
                                val tileW = max(1f, tileH * image.width / image.height)
                                var y = 0f
                                while (y < H) {
                                    var x = 0f
                                    while (x < W) {
                                        drawImage(
                                            image = image,
                                            dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                                            dstSize = IntSize(tileW.roundToInt(), tileH.roundToInt())
                                        )
                                        x += tileW
                                    }
                                    y += tileH
                                }
                            }

                            else -> {
                                val r = CropRenderer.destRect(
                                    image.width, image.height,
                                    W.roundToInt(), H.roundToInt(),
                                    fx, fy, zoom
                                )
                                drawImage(
                                    image = image,
                                    dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()),
                                    dstSize = IntSize(r.width().roundToInt(), r.height().roundToInt())
                                )
                            }
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在载入原图…", fontSize = 14.sp, color = Palette.Muted)
                }
            }

            if (fullView) {
                Text(
                    "框内即壁纸显示的部分 · 可直接拖动取景",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x88000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            } else {
                var hintVisible by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(3000)
                    hintVisible = false
                }
                if (cropMode && hintVisible) {
                    Text(
                        "双指缩放 · 拖动移位",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x88000000))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * 全图视图：整张原图等比铺进框内，框外压暗，白框标出最终会被壁纸看到的那块。
 *
 * 白框的位置由裁剪参数反推：裁剪视图里整幅画布等于原图的 [W/scale, H/scale] 区域，
 * 起点是 -destRect.left/scale。换算到「整图适应」的坐标系就是 乘上适应比例 F。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFullView(
    image: ImageBitmap,
    W: Float,
    H: Float,
    fx: Float,
    fy: Float,
    zoom: Float
) {
    val F = min(W / image.width, H / image.height)
    val dw = image.width * F
    val dh = image.height * F
    val ox = (W - dw) / 2f
    val oy = (H - dh) / 2f

    drawImage(
        image = image,
        dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
        dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
    )

    val r = CropRenderer.destRect(
        image.width, image.height, W.roundToInt(), H.roundToInt(), fx, fy, zoom
    )
    val s = r.width() / image.width
    if (s <= 0f) return

    val left = (ox + (-r.left / s) * F).coerceIn(0f, W)
    val top = (oy + (-r.top / s) * F).coerceIn(0f, H)
    val right = (ox + (W - r.left) / s * F).coerceIn(0f, W)
    val bottom = (oy + (H - r.top) / s * F).coerceIn(0f, H)

    val dim = Color.Black.copy(alpha = 0.58f)
    drawRect(dim, Offset(0f, 0f), Size(W, top))
    drawRect(dim, Offset(0f, bottom), Size(W, H - bottom))
    drawRect(dim, Offset(0f, top), Size(left, bottom - top))
    drawRect(dim, Offset(right, top), Size(W - right, bottom - top))

    drawRect(
        color = Color.White.copy(alpha = 0.92f),
        topLeft = Offset(left, top),
        size = Size(right - left, bottom - top),
        style = Stroke(width = 2f)
    )
}

/**
 * 填充方式。宽屏时收成一行「填充 裁剪 更改」，点开才展开四项——
 * 95% 的时间只用「裁剪」，把四个按钮常年摆着是浪费。
 * 窄屏保持 2×2 常开。
 */
@Composable
private fun FitPanel(
    compact: Boolean,
    fit: String,
    onFit: (String) -> Unit,
    hasRaw: Boolean
) {
    var expanded by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        if (compact) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("填充", fontSize = 12.sp, color = Palette.Muted)
                Spacer(Modifier.width(10.dp))
                Text(FitMode.label(fit), fontSize = 15.sp, color = Palette.Text)
                Spacer(Modifier.weight(1f))
                Text(
                    if (expanded) "收起" else "更改",
                    fontSize = 12.sp,
                    color = Palette.Accent
                )
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitMode.all.forEach { mode ->
                        FitChip(FitMode.label(mode), fit == mode, Modifier.fillMaxWidth()) { onFit(mode) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(FitMode.hint(fit), fontSize = 12.sp, color = Palette.Muted, lineHeight = 18.sp)
        } else {
            Text("填充方式", fontSize = 14.sp, color = Palette.Text)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FitMode.all.forEach { mode ->
                    FitChip(FitMode.label(mode), fit == mode, Modifier.weight(1f)) { onFit(mode) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(FitMode.hint(fit), fontSize = 12.sp, color = Palette.Muted, lineHeight = 18.sp)
        }

        if (!hasRaw) {
            Spacer(Modifier.height(12.dp))
            Text(
                "这张是早期导入的数据，没有原始副本，重新裁剪会有轻微画质损失。",
                fontSize = 12.sp,
                color = Palette.Warn,
                lineHeight = 18.sp
            )
        }
    }
}


@Composable
private fun FitChip(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Palette.SurfaceHigh else Palette.Surface)
            .border(
                width = 1.dp,
                color = if (active) Palette.Accent else Palette.Line,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 14.sp, color = if (active) Palette.Accent else Palette.Muted)
    }
}

/** 底部操作条：宽屏一行横排，窄屏分三行 */
@Composable
private fun CropActionBar(
    busy: Boolean,
    totalCount: Int,
    onApplyAll: () -> Unit,
    onPinLock: () -> Unit,
    onPinHome: () -> Unit,
    onSave: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().background(Palette.Surface)) {
        val narrow = maxWidth < 720.dp
        if (narrow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SaveButton(busy, Modifier.fillMaxWidth(), onSave)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineButton("设为锁屏", Modifier.weight(1f), onPinLock)
                    LineButton("设为桌面", Modifier.weight(1f), onPinHome)
                }
                Text(
                    if (totalCount > 0) "应用到全部 $totalCount 张" else "应用到全部",
                    fontSize = 12.sp,
                    color = Palette.Accent,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onApplyAll() }
                        .padding(vertical = 8.dp)
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (totalCount > 0) "应用到全部 $totalCount 张" else "应用到全部",
                    fontSize = 12.sp,
                    color = Palette.Accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onApplyAll() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
                Spacer(Modifier.weight(1f))
                LineButton("设为锁屏", Modifier, onPinLock)
                Spacer(Modifier.width(10.dp))
                LineButton("设为桌面", Modifier, onPinHome)
                Spacer(Modifier.width(10.dp))
                SaveButton(busy, Modifier.width(132.dp), onSave)
            }
        }
    }
}

@Composable
private fun SaveButton(busy: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(46.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (busy) Palette.SurfaceHigh else Palette.CtaBg)
            .clickable(enabled = !busy) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (busy) "处理中…" else "保存",
            fontSize = 14.sp,
            color = if (busy) Palette.Muted else Palette.CtaText
        )
    }
}

@Composable
private fun LineButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(46.dp)
            .clip(RoundedCornerShape(11.dp))
            .border(1.dp, Palette.Line, RoundedCornerShape(11.dp))
            .clickable { onClick() }
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 14.sp, color = Palette.Text)
    }
}
