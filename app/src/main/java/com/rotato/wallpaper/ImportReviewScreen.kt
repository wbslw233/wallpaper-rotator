package com.rotato.wallpaper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.PickedPhoto
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.WallpaperSizes
import com.rotato.wallpaper.ui.Palette
import com.rotato.wallpaper.ui.RotatoTopBar
import com.rotato.wallpaper.ui.SmallAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 确认页：最后过一遍选中的图，可以排除单张、跳着看，然后正式导入。 */
@Composable
fun ImportReviewScreen(
    photos: List<PickedPhoto>,
    onBack: () -> Unit,
    onImported: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var excluded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var viewerIndex by remember { mutableStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }

    val kept = photos.filterNot { it.uri.toString() in excluded }
    val portrait = kept.count { !it.isLandscape }
    val landscape = kept.size - portrait

    Scaffold(containerColor = Palette.Bg) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            RotatoTopBar(
                title = "确认 ${kept.size} 张",
                subtitle = null,
                onBack = onBack,
                actions = {
                    Text(
                        if (kept.isEmpty()) "全部保留" else "全部排除",
                        fontSize = 13.sp,
                        color = Palette.Muted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                excluded = if (kept.isEmpty()) emptySet()
                                else photos.map { it.uri.toString() }.toSet()
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            )

            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp)
            ) {
                Text(
                    "将导入 $landscape 张到横屏池，$portrait 张到竖屏池",
                    fontSize = 13.sp,
                    color = Palette.Text
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(200.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(photos, key = { _, p -> p.uri.toString() }) { index, photo ->
                    val key = photo.uri.toString()
                    val isExcluded = key in excluded
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Palette.SurfaceHigh)
                            .clickable { viewerIndex = index }
                    ) {
                        AsyncImage(
                            model = photo.uri,
                            contentDescription = photo.name,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (isExcluded) 0.32f else 1f),
                            contentScale = ContentScale.Crop
                        )
                        if (isExcluded) {
                            Box(Modifier.fillMaxSize().background(Color(0x400B0B0F)))
                        }

                        // 保留 / 排除：一眼可辨，一步切换
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (isExcluded) Color(0x66000000) else Palette.Accent)
                                .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                                .clickable {
                                    excluded = if (isExcluded) excluded - key else excluded + key
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (!isExcluded) {
                                Text("✓", fontSize = 13.sp, color = Palette.OnAccent)
                            }
                        }

                        Text(
                            photo.ratioLabel,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(5.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0x8C000000))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(
                    progress = { if (kept.isEmpty()) 0f else done.toFloat() / kept.size },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = Palette.Accent,
                    trackColor = Palette.SurfaceHigh
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onBack, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("返回", color = Palette.Text)
                }
                Button(
                    onClick = {
                        if (kept.isEmpty()) return@Button
                        scope.launch {
                            busy = true
                            done = 0
                            val batch = ImageStore.newBatchId()
                            val newIds = ArrayList<String>()
                            withContext(Dispatchers.IO) {
                                kept.forEachIndexed { i, p ->
                                    ImageStore.add(ctx, p.uri, batch)?.let { newIds.add(it.id) }
                                    withContext(Dispatchers.Main) { done = i + 1 }
                                }
                            }
                            Prefs.markPendingShow(newIds)
                            Prefs.targetSignature = WallpaperSizes.signature(ctx)
                            busy = false
                            onImported()
                        }
                    },
                    enabled = !busy && kept.isNotEmpty(),
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.CtaBg,
                        contentColor = Palette.CtaText
                    )
                ) {
                    Text(if (busy) "导入中 $done / ${kept.size}" else "开始导入")
                }
            }
        }
    }

    if (viewerIndex >= 0 && photos.isNotEmpty()) {
        BackHandler { viewerIndex = -1 }
        val pagerState = rememberPagerState(initialPage = viewerIndex.coerceIn(0, photos.size - 1)) { photos.size }
        val current = photos[pagerState.currentPage]

        Box(Modifier.fillMaxSize().background(Color(0xF00B0B0F))) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                AsyncImage(
                    model = photos[page].uri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(vertical = 56.dp),
                    contentScale = ContentScale.Fit
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallAction("关闭") { viewerIndex = -1 }
                Spacer(Modifier.width(10.dp))
                Text(
                    "${pagerState.currentPage + 1} / ${photos.size}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = Palette.Text
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "${current.ratioLabel}屏 ${current.width}×${current.height}",
                    fontSize = 13.sp,
                    color = Palette.Muted
                )
                Spacer(Modifier.weight(1f))
                val isExcluded = current.uri.toString() in excluded
                SmallAction(
                    if (isExcluded) "恢复这张" else "排除这张",
                    if (isExcluded) Palette.Accent else Palette.Warn
                ) {
                    val key = current.uri.toString()
                    excluded = if (isExcluded) excluded - key else excluded + key
                }
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                Slider(
                    value = pagerState.currentPage.toFloat(),
                    onValueChange = { v ->
                        scope.launch { pagerState.scrollToPage(v.roundToInt()) }
                    },
                    valueRange = 0f..(photos.size - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .align(Alignment.CenterHorizontally),
                    colors = SliderDefaults.colors(
                        thumbColor = Palette.Accent,
                        activeTrackColor = Palette.Accent,
                        inactiveTrackColor = Palette.SurfaceHigh
                    )
                )
                Text("已排除 ${excluded.size} 张", fontSize = 13.sp, color = Palette.Muted)
            }
        }
    }
}
