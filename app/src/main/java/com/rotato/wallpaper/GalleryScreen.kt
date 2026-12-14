package com.rotato.wallpaper

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rotato.wallpaper.core.Entry
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.WallpaperEvents
import com.rotato.wallpaper.ui.ConfirmCard
import com.rotato.wallpaper.ui.DeleteOneDialog
import com.rotato.wallpaper.ui.Palette
import com.rotato.wallpaper.ui.PinDialog
import com.rotato.wallpaper.ui.RotatoTopBar
import com.rotato.wallpaper.ui.WallTile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    images: List<Entry>,
    initialPool: String,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    onOpenCrop: (String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val isWide = cfg.screenWidthDp >= 900 && cfg.screenWidthDp > cfg.screenHeightDp

    var sortMode by rememberSaveable { mutableStateOf(0) }
    var groupByBatch by rememberSaveable { mutableStateOf(true) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var askDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pinTarget by remember { mutableStateOf<Entry?>(null) }
    var deleteTarget by remember { mutableStateOf<Entry?>(null) }
    var pool by rememberSaveable { mutableStateOf(initialPool) }

    val source = remember(images, pool) { images.filter { it.pool == pool } }
    val landCount = images.count { it.pool == Prefs.POOL_LAND }
    val portCount = images.count { it.pool == Prefs.POOL_PORT }

    val sorted = remember(source, sortMode) {
        when (sortMode) {
            1 -> source.sortedBy { it.addedAt }
            2 -> source.sortedBy { it.name }
            else -> source.sortedByDescending { it.addedAt }
        }
    }
    val groups = remember(sorted, groupByBatch) {
        if (!groupByBatch) listOf("" to sorted)
        else sorted.groupBy { it.batch }.map { it.key to it.value }
    }
    val batchLabels = remember(source) {
        ImageStore.batches(source).associate { it.id to it.label }
    }
    // 跟随换图事件刷新：正在用作壁纸的那张要标出来
    val wpv = WallpaperEvents.version
    val usedLock = remember(wpv, pool) { Prefs.current(Prefs.SLOT_LOCK, pool) }
    val usedHome = remember(wpv, pool) { Prefs.current(Prefs.SLOT_HOME, pool) }
    val poolIsLand = pool == Prefs.POOL_LAND
    androidx.compose.runtime.LaunchedEffect(source.size) {
        if (source.isNotEmpty() && !Prefs.galleryHintSeen) Prefs.galleryHintSeen = true
    }
    val sortLabel = when (sortMode) {
        1 -> "最早"
        2 -> "名称"
        else -> "最新"
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        RotatoTopBar(
            title = if (selecting) "已选 ${selected.size} 张" else "${Prefs.poolName(pool)}池 ${source.size} 张",
            subtitle = when {
                selecting -> "点图片增减选择"
                source.isEmpty() -> "这个池还没有图片，去主页导入"
                !Prefs.galleryHintSeen -> "点图片调整构图，长按更多操作"
                else -> null
            },
            onBack = { if (selecting) selecting = false else onBack() },
            actions = {
                Text(
                    if (selecting) "取消" else "选择",
                    fontSize = 13.sp,
                    color = Palette.Accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            selecting = !selecting
                            if (!selecting) selected = emptySet()
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        )

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GChip("横屏", pool == Prefs.POOL_LAND) {
                pool = Prefs.POOL_LAND
                selected = emptySet()
            }
            Spacer(Modifier.width(8.dp))
            GChip("竖屏", pool == Prefs.POOL_PORT) {
                pool = Prefs.POOL_PORT
                selected = emptySet()
            }
            Spacer(Modifier.weight(1f))
            Text(
                sortLabel,
                fontSize = 12.sp,
                color = Palette.Muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { sortMode = (sortMode + 1) % 3 }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "分组",
                fontSize = 12.sp,
                color = if (groupByBatch) Palette.Accent else Palette.Muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { groupByBatch = !groupByBatch }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 20.dp)
        ) {
            groups.forEach { (batch, list) ->
                if (groupByBatch && batch.isNotEmpty()) {
                    stickyHeader {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(Palette.Bg)
                                .padding(top = 16.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                batchLabels[batch] ?: batch,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Palette.Text
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("${list.size} 张", fontSize = 12.sp, color = Palette.Muted)
                        }
                    }
                }
                items(list.chunked(if (isWide) 4 else 3)) { rowItems ->
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEach { entry ->
                            WallTile(
                                entry = entry,
                                modifier = Modifier.weight(1f),
                                selected = entry.id in selected,
                                showOrientation = entry.isLandscape != poolIsLand,
                                usage = when {
                                    entry.id == usedLock && entry.id == usedHome -> "锁屏 桌面"
                                    entry.id == usedLock -> "锁屏"
                                    entry.id == usedHome -> "桌面"
                                    else -> null
                                },
                                onClick = {
                                    if (selecting) {
                                        selected = if (entry.id in selected) selected - entry.id
                                        else selected + entry.id
                                    } else {
                                        onOpenCrop(entry.id)
                                    }
                                },
                                onLongClick = { if (!selecting) pinTarget = entry }
                            )
                        }
                        repeat((if (isWide) 4 else 3) - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (selecting) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Palette.Surface)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (selected.isEmpty()) "全选" else "取消全选",
                    fontSize = 14.sp,
                    color = Palette.Text,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            selected = if (selected.isEmpty()) source.map { it.id }.toSet() else emptySet()
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (selected.isEmpty()) Palette.SurfaceHigh else Palette.Warn)
                        .clickable(enabled = selected.isNotEmpty() && !busy) { askDelete = true }
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                ) {
                    Text(
                        if (busy) "删除中…" else "删除 ${selected.size} 张",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (selected.isEmpty()) Palette.Muted else Palette.Bg
                    )
                }
            }
        }
    }

    PinDialog(
        entry = pinTarget,
        onDismiss = { pinTarget = null },
        onOpenCrop = onOpenCrop,
        onPinned = { pinTarget = null },
        onDelete = { deleteTarget = it },
        onMovePool = { target ->
            val id = pinTarget?.id
            pinTarget = null
            if (id != null) {
                scope.launch {
                    busy = true
                    withContext(Dispatchers.IO) { ImageStore.moveToPool(ctx, listOf(id), target) }
                    busy = false
                    onChanged()
                }
            }
        }
    )

    DeleteOneDialog(
        entry = deleteTarget,
        onDismiss = { deleteTarget = null },
        onDeleted = { onChanged() }
    )

    if (askDelete) {
        ConfirmCard(
            title = "删除 ${selected.size} 张图片？",
            message = "只从 App 图库里移除，相册里的原图不受影响。正在用作壁纸的会保持不动。",
            confirmText = "删除",
            danger = true,
            onConfirm = {
                askDelete = false
                scope.launch {
                    busy = true
                    val ids = selected.toList()
                    withContext(Dispatchers.IO) { ImageStore.remove(ids) }
                    busy = false
                    selected = emptySet()
                    selecting = false
                    onChanged()
                }
            },
            onDismiss = { askDelete = false }
        )
    }
}

@Composable
private fun GChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Palette.SurfaceHigh else Palette.Surface)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = if (active) Palette.Text else Palette.Muted
        )
    }
}
