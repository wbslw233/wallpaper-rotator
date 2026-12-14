package com.rotato.wallpaper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage
import com.rotato.wallpaper.core.MediaStoreRepo
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.PhotoItem
import com.rotato.wallpaper.core.PickedPhoto
import com.rotato.wallpaper.ui.Palette
import com.rotato.wallpaper.ui.RotatoTopBar
import com.rotato.wallpaper.ui.SmallAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val MAX_PICK = 60

/**
 * 自建相册：点缩略图直接全屏看大图，缩略图左上角圆圈负责多选。
 * 系统选择器改不了按钮和入口，只能自己实现这一层。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerScreen(
    onBack: () -> Unit,
    onNext: (List<PickedPhoto>) -> Unit,
    onUseSystemPicker: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var granted by remember { mutableStateOf(MediaStoreRepo.hasPermission(ctx)) }
    var loading by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var bucket by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var previewIndex by remember { mutableStateOf(-1) }
    var partial by remember { mutableStateOf(MediaStoreRepo.isPartialOnly(ctx)) }
    var reloadKey by remember { mutableStateOf(0) }
    var askedOnce by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        granted = MediaStoreRepo.hasPermission(ctx)
        partial = MediaStoreRepo.isPartialOnly(ctx)
        reloadKey++
    }

    LaunchedEffect(Unit) {
        if (!granted && !askedOnce) {
            askedOnce = true
            permLauncher.launch(MediaStoreRepo.requiredPermissions())
        }
    }

    LaunchedEffect(granted, reloadKey) {
        if (!granted) return@LaunchedEffect
        // 首次进页面才盖住整个网格；下拉刷新时保留现有内容，只转顶部指示器
        if (all.isEmpty()) loading = true else refreshing = true
        val fresh = withContext(Dispatchers.IO) { MediaStoreRepo.queryAll(ctx) }
        all = fresh
        // 刷新期间被删掉的照片要从已选里摘掉，否则底部计数会对不上
        val ids = fresh.mapTo(HashSet()) { it.id }
        if (selected.any { it !in ids }) selected = selected.intersect(ids)
        loading = false
        refreshing = false
    }

    val shown = remember(all, bucket) {
        if (bucket == null) all else all.filter { it.bucket == bucket }
    }
    val buckets = remember(all) {
        all.map { it.bucket }.distinct().take(20)
    }

    val toggle: (Long) -> Unit = { id ->
        selected = when {
            id in selected -> selected - id
            selected.size >= MAX_PICK -> selected
            else -> selected + id
        }
    }

    if (!granted) {
        Scaffold(containerColor = Palette.Bg) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                RotatoTopBar(
                    title = "选择照片",
                    subtitle = "需要相册读取权限",
                    onBack = onBack
                )
                PermissionPanel(
                    onRequest = { permLauncher.launch(MediaStoreRepo.requiredPermissions()) },
                    onUseSystemPicker = onUseSystemPicker
                )
            }
        }
        return
    }

    Scaffold(containerColor = Palette.Bg) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            RotatoTopBar(
                title = "选择照片",
                subtitle = if (!Prefs.pickerHintSeen) "点图片看大图，点左上角圆圈直接多选" else null,
                onBack = onBack
            )
            LaunchedEffect(shown.size) {
                if (shown.isNotEmpty() && !Prefs.pickerHintSeen) Prefs.pickerHintSeen = true
            }

            if (partial) {
                Text(
                    "当前只允许访问部分照片。想要看到全部，请在系统设置里把照片权限改为「允许所有」。",
                    fontSize = 12.sp,
                    color = Palette.Warn,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (buckets.size > 1) {
                Box(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BucketChip("全部", bucket == null) { bucket = null }
                        buckets.forEach { b ->
                            BucketChip(b, bucket == b) { bucket = b }
                        }
                    }
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .width(56.dp)
                            .height(32.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Palette.Bg)
                                )
                            )
                    )
                }
            }

            val ptrState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { if (!refreshing) reloadKey++ },
                modifier = Modifier.weight(1f),
                state = ptrState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = ptrState,
                        isRefreshing = refreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = Palette.Surface,
                        color = Palette.Accent
                    )
                }
            ) {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Palette.Accent)
                    }
                } else if (shown.isEmpty()) {
                    // 空态也要可滚动，否则下拉手势传不到刷新容器
                    Box(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("没有读到照片，下拉可重新读取", fontSize = 14.sp, color = Palette.Muted)
                    }
                } else {
                    val groups = remember(shown) {
                        shown.groupBy { dayKey(it.dateAdded) }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(104.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        groups.forEach { (key, list) ->
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        dayLabel(key),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Palette.Text
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("${list.size} 张", fontSize = 12.sp, color = Palette.Muted)
                                }
                            }
                            itemsIndexed(list, key = { _, item -> item.id }) { _, item ->
                                val order = selected.toList().indexOf(item.id)
                                PhotoCell(
                                    item = item,
                                    order = if (order >= 0) order + 1 else 0,
                                    onClick = { previewIndex = shown.indexOf(item) },
                                    onToggle = { toggle(item.id) }
                                )
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val picked = shown.filter { it.id in selected }
                val landN = picked.count { it.isLandscape }
                val portN = picked.size - landN

                Column(Modifier.weight(1f)) {
                    Text(
                        if (selected.isEmpty()) "还没有选中照片" else "已选 ${selected.size} 张",
                        fontSize = 14.sp,
                        color = if (selected.isEmpty()) Palette.Muted else Palette.Text
                    )
                    Text(
                        if (selected.isEmpty()) "最多 $MAX_PICK 张"
                        else "横 $landN · 竖 $portN　最多 $MAX_PICK 张",
                        fontSize = 12.sp,
                        color = Palette.Muted
                    )
                }
                if (shown.isNotEmpty()) {
                    Text(
                        if (selected.size >= shown.size) "取消全选" else "全选 ${shown.size}",
                        fontSize = 13.sp,
                        color = Palette.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                selected = if (selected.size >= shown.size) emptySet()
                                else shown.take(MAX_PICK).map { it.id }.toSet()
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                Button(
                    onClick = {
                        if (selected.isEmpty()) return@Button
                        val ordered = selected.mapNotNull { id -> all.firstOrNull { it.id == id } }
                        onNext(ordered.map { PickedPhoto(it.uri, it.width, it.height, it.name) })
                    },
                    enabled = selected.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.CtaBg,
                        contentColor = Palette.CtaText
                    )
                ) { Text("下一步") }
            }
        }
    }

    if (previewIndex >= 0 && shown.isNotEmpty()) {
        BackHandler { previewIndex = -1 }
        val pagerState = rememberPagerState(initialPage = previewIndex.coerceIn(0, shown.size - 1)) { shown.size }
        val current = shown[pagerState.currentPage]
        val chosen = current.id in selected

        Box(Modifier.fillMaxSize().background(Color(0xF00B0B0F))) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                AsyncImage(
                    model = shown[page].uri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(vertical = 60.dp),
                    contentScale = ContentScale.Fit
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallAction("关闭") { previewIndex = -1 }
                Spacer(Modifier.width(10.dp))
                Text(
                    "${pagerState.currentPage + 1} / ${shown.size}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Palette.Text
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${current.ratioLabel}屏 ${current.width}×${current.height}",
                    fontSize = 13.sp,
                    color = Palette.Muted
                )
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                Slider(
                    value = pagerState.currentPage.toFloat(),
                    onValueChange = { v -> scope.launch { pagerState.scrollToPage(v.roundToInt()) } },
                    valueRange = 0f..(shown.size - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .align(Alignment.CenterHorizontally),
                    colors = SliderDefaults.colors(
                        thumbColor = Palette.Accent,
                        activeTrackColor = Palette.Accent,
                        inactiveTrackColor = Palette.SurfaceHigh
                    )
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { toggle(current.id) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (chosen) Palette.SurfaceHigh else Palette.Accent,
                            contentColor = if (chosen) Palette.Text else Palette.Bg
                        )
                    ) { Text(if (chosen) "已选，点此取消" else "选这张") }
                    Spacer(Modifier.weight(1f))
                    Text("已选 ${selected.size} 张", fontSize = 13.sp, color = Palette.Muted)
                }
            }
        }
    }
}

@Composable
private fun PhotoCell(
    item: PhotoItem,
    order: Int,
    onClick: () -> Unit,
    onToggle: () -> Unit
) {
    val picked = order > 0
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(Palette.SurfaceHigh)
            .clickable { onClick() }
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )

        // 选中：整块加一层遮罩，扫一眼就能看出选了哪几张
        if (picked) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        if (Palette.isDark) Color(0x384FD1A5) else Color(0x2E128F6C)
                    )
            )
        }

        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(4.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (picked) Palette.Accent else Color(0x55000000))
                .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                .clickable { onToggle() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (picked) "$order" else "",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.OnAccent,
                textAlign = TextAlign.Center
            )
        }

        // 只标竖图：横图占多数，标出来是噪音
        if (!item.isLandscape) {
            Text(
                "竖",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x8C000000))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun BucketChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) Palette.Accent else Palette.Surface)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, fontSize = 13.sp, color = if (active) Palette.Bg else Palette.Muted)
    }
}

@Composable
private fun PermissionPanel(onRequest: () -> Unit, onUseSystemPicker: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "需要读取相册才能列出照片",
            fontSize = 17.sp,
            color = Palette.Text,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.padding(top = 6.dp))
        Text(
            "这个权限只用来显示本地照片，App 没有联网权限，图片不会离开设备。",
            fontSize = 13.sp,
            color = Palette.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 10.dp)
        )
        Button(
            onClick = onRequest,
            colors = ButtonDefaults.buttonColors(
                containerColor = Palette.CtaBg,
                contentColor = Palette.CtaText
            )
        ) { Text("允许访问相册") }
        Spacer(Modifier.padding(top = 8.dp))
        SmallAction("不想授权？改用系统选择器") { onUseSystemPicker() }
    }
}

/** DATE_ADDED 是秒，按本地日历日归一 */
private fun dayKey(tsSec: Long): Long {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = tsSec * 1000 }
    return c.get(java.util.Calendar.YEAR) * 10000L +
        (c.get(java.util.Calendar.MONTH) + 1) * 100 +
        c.get(java.util.Calendar.DAY_OF_MONTH)
}

private fun dayLabel(key: Long): String {
    val today = java.util.Calendar.getInstance()
    val tKey = today.get(java.util.Calendar.YEAR) * 10000L +
        (today.get(java.util.Calendar.MONTH) + 1) * 100 +
        today.get(java.util.Calendar.DAY_OF_MONTH)
    val y = today.clone() as java.util.Calendar
    y.add(java.util.Calendar.DAY_OF_MONTH, -1)
    val yKey = y.get(java.util.Calendar.YEAR) * 10000L +
        (y.get(java.util.Calendar.MONTH) + 1) * 100 +
        y.get(java.util.Calendar.DAY_OF_MONTH)

    return when (key) {
        tKey -> "今天"
        yKey -> "昨天"
        else -> "${(key / 100 % 100).toInt()} 月 ${(key % 100).toInt()} 日"
    }
}
