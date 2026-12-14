package com.rotato.wallpaper

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.rotato.wallpaper.core.Entry
import com.rotato.wallpaper.core.ExternalCheck
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.Rotator
import com.rotato.wallpaper.core.WallpaperEvents
import com.rotato.wallpaper.core.WallpaperSizes
import com.rotato.wallpaper.service.ScreenWatcherService
import com.rotato.wallpaper.ui.DeleteOneDialog
import com.rotato.wallpaper.ui.GearIcon
import com.rotato.wallpaper.ui.Palette
import com.rotato.wallpaper.ui.SunMoonIcon
import com.rotato.wallpaper.ui.WallTile
import com.rotato.wallpaper.ui.PinDialog
import com.rotato.wallpaper.util.EventLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主页：左侧固定「当前状态 + 操作」，右侧铺开图片。
 * 逻辑与之前完全一致，只是把一列纵向流改成了双栏，充分利用平板宽度。
 */
@Composable
fun HomeScreen(
    images: List<Entry>,
    displaySeed: Int,
    onShuffle: () -> Unit,
    onReload: () -> Unit,
    onOpenGallery: (String) -> Unit,
    onOpenCrop: (String) -> Unit,
    onOpenPicker: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var auto by remember { mutableStateOf(Prefs.autoEnabled) }
    var running by remember { mutableStateOf(ScreenWatcherService.isRunning) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var longPress by remember { mutableStateOf<Entry?>(null) }
    var deleteTarget by remember { mutableStateOf<Entry?>(null) }
    var tick by remember { mutableStateOf(0) }

    val config = LocalConfiguration.current
    val devicePool = remember(config.orientation) { WallpaperSizes.currentPool(ctx) }
    // 手动切池是「临时查看」，但要能扛过进图库/裁剪再返回：
    // 用 rememberSaveable 存，并且只在设备方向真的变了时才清空。
    // 旧写法是 remember + LaunchedEffect(devicePool)，两个问题叠在一起——
    // 主页一离开组合就丢值，重进还会被这个 effect 再清一遍，于是永远弹回当前方向池。
    var manualPool by rememberSaveable { mutableStateOf<String?>(null) }
    var manualBase by rememberSaveable { mutableStateOf(devicePool) }
    LaunchedEffect(devicePool) {
        if (devicePool != manualBase) {
            manualPool = null
            manualBase = devicePool
        }
    }
    val activePool = manualPool ?: devicePool

    LaunchedEffect(Unit) {
        while (true) {
            running = ScreenWatcherService.isRunning
            auto = Prefs.autoEnabled
            tick++
            delay(800)
        }
    }

    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        ExternalCheck.run(ctx, "（启动检查）")
        Prefs.logState("启动状态")
        if (Prefs.autoEnabled && !ScreenWatcherService.isRunning) {
            startWatcher(ctx)
            EventLog.w("启动时发现监听服务未运行，已自动拉起")
        }
    }

    val wpVersion = WallpaperEvents.version
    val landCount = images.count { it.pool == Prefs.POOL_LAND }
    val portCount = images.count { it.pool == Prefs.POOL_PORT }
    val poolImages = remember(images, activePool) { images.filter { it.pool == activePool } }

    val lockCurrent = remember(wpVersion, images, activePool, tick) {
        images.firstOrNull { it.id == Prefs.current(Prefs.SLOT_LOCK, activePool) }
    }
    val homeCurrent = remember(wpVersion, images, activePool, tick) {
        images.firstOrNull { it.id == Prefs.current(Prefs.SLOT_HOME, activePool) }
    }
    val lockPinned = Prefs.pinned(Prefs.SLOT_LOCK, activePool)
    val homePinned = Prefs.pinned(Prefs.SLOT_HOME, activePool)
    val lockPending = Prefs.resumePending(Prefs.SLOT_LOCK, activePool)
    val homePending = Prefs.resumePending(Prefs.SLOT_HOME, activePool)
    val paused = Prefs.isPaused()

    val shown = remember(poolImages, displaySeed, activePool) {
        if (poolImages.isEmpty()) emptyList()
        else {
            val rnd = kotlin.random.Random(displaySeed)
            val pendingIds = Prefs.pendingShow
            val forced = poolImages.filter { it.id in pendingIds }.shuffled(rnd)
            val rest = poolImages.filterNot { it.id in pendingIds }.shuffled(rnd)
            (forced + rest).take(SHOW_COUNT)
        }
    }
    LaunchedEffect(images) {
        if (images.isNotEmpty() && Prefs.pendingShow.isNotEmpty()) Prefs.clearPendingShow()
    }

    val size = remember(activePool) { WallpaperSizes.poolSize(ctx, activePool) }
    val usageMb = remember(images) { (ImageStore.diskUsageBytes() / 1024 / 1024).toInt() }
    val sig = remember { WallpaperSizes.signature(ctx) }
    var sigAck by remember { mutableStateOf(false) }
    val sigDirty = !sigAck && images.isNotEmpty() && Prefs.targetSignature != sig

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        HomeHeader(
            running = running,
            auto = auto,
            paused = paused,
            size = size,
            poolLabel = Prefs.poolName(activePool),
            onOpenSettings = onOpenSettings
        )

        if (!running) {
            ThinBanner(
                text = "监听服务没有在运行，现在不会自动换图",
                action = "恢复",
                onAction = { startWatcher(ctx); message = "已尝试恢复监听服务" }
            )
        }
        if (sigDirty) {
            ThinBanner(
                text = "有 ${images.size} 张图片是旧版本生成的，需要重新生成",
                action = if (busy) "处理中…" else "重新生成",
                onAction = {
                    if (!busy) scope.launch {
                        busy = true
                        message = "正在重新生成…"
                        val ok = withContext(Dispatchers.IO) { ImageStore.reworkAll(ctx, images) }
                        withContext(Dispatchers.IO) { Rotator.refreshCurrent(ctx) }
                        Prefs.targetSignature = sig
                        sigAck = true
                        busy = false
                        message = "已重新生成 $ok 张"
                        onReload()
                    }
                }
            )
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // 只有"够宽且横着"才算宽屏：竖屏平板宽度也有 983dp，
            // 但那时右栏会被挤成一条缝，必须回落到单列
            if (maxWidth >= 900.dp && maxWidth > maxHeight) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(start = 28.dp, end = 28.dp, top = 6.dp, bottom = 22.dp)
                ) {
                    Column(Modifier.width(420.dp).fillMaxHeight()) {
                        RailContent(
                            lockCurrent = lockCurrent,
                            homeCurrent = homeCurrent,
                            lockPinned = lockPinned,
                            homePinned = homePinned,
                            lockPending = lockPending,
                            homePending = homePending,
                            busy = busy,
                            message = message,
                            onResetLock = {
                                Prefs.setPinned(Prefs.SLOT_LOCK, activePool, false)
                                Prefs.setResumePending(Prefs.SLOT_LOCK, activePool, true)
                            },
                            onResetHome = {
                                Prefs.setPinned(Prefs.SLOT_HOME, activePool, false)
                                Prefs.setResumePending(Prefs.SLOT_HOME, activePool, true)
                            },
                            onShuffle = {
                                scope.launch {
                                    busy = true
                                    val live = WallpaperSizes.currentPool(ctx)
                                    message = withContext(Dispatchers.IO) {
                                        Rotator.rotate(ctx, live, force = true)
                                    }
                                    if (live != activePool) message = "${Prefs.poolName(live)}池：$message"
                                    busy = false
                                }
                            },
                            onImport = onOpenPicker,
                            usageMb = usageMb
                        )
                    }
                    Spacer(Modifier.width(22.dp))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        GridContent(
                            shown = shown,
                            activePool = activePool,
                            landCount = landCount,
                            portCount = portCount,
                            total = poolImages.size,
                            onPoolChange = { manualPool = it },
                            onShuffle = onShuffle,
                            onOpen = onOpenCrop,
                            onLongPress = { longPress = it },
                            onOpenGallery = { onOpenGallery(activePool) }
                        )
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    RailContent(
                        lockCurrent = lockCurrent,
                        homeCurrent = homeCurrent,
                        lockPinned = lockPinned,
                        homePinned = homePinned,
                        lockPending = lockPending,
                        homePending = homePending,
                        busy = busy,
                        message = message,
                        onResetLock = {
                            Prefs.setPinned(Prefs.SLOT_LOCK, activePool, false)
                            Prefs.setResumePending(Prefs.SLOT_LOCK, activePool, true)
                        },
                        onResetHome = {
                            Prefs.setPinned(Prefs.SLOT_HOME, activePool, false)
                            Prefs.setResumePending(Prefs.SLOT_HOME, activePool, true)
                        },
                        onShuffle = {
                            scope.launch {
                                busy = true
                                val live = WallpaperSizes.currentPool(ctx)
                                message = withContext(Dispatchers.IO) {
                                    Rotator.rotate(ctx, live, force = true)
                                }
                                if (live != activePool) message = "${Prefs.poolName(live)}池：$message"
                                busy = false
                            }
                        },
                        onImport = onOpenPicker,
                        usageMb = usageMb,
                        compact = true
                    )
                    Spacer(Modifier.height(18.dp))
                    GridContent(
                        shown = shown,
                        activePool = activePool,
                        landCount = landCount,
                        portCount = portCount,
                        total = poolImages.size,
                        onPoolChange = { manualPool = it },
                        onShuffle = onShuffle,
                        onOpen = onOpenCrop,
                        onLongPress = { longPress = it },
                        onOpenGallery = { onOpenGallery(activePool) },
                        // 窄屏没有高度约束，用固定行高的网格
                        fixedHeight = true
                    )
                }
            }
        }
    }

    PinDialog(
        entry = longPress,
        onDismiss = { longPress = null },
        onOpenCrop = onOpenCrop,
        onPinned = { message = it; longPress = null },
        onDelete = { deleteTarget = it }
    )

    DeleteOneDialog(
        entry = deleteTarget,
        onDismiss = { deleteTarget = null },
        onDeleted = { message = it; onReload() }
    )
}

@Composable
private fun HomeHeader(
    running: Boolean,
    auto: Boolean,
    paused: Boolean,
    size: IntArray,
    poolLabel: String,
    onOpenSettings: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 600.dp ||
            LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        if (narrow) {
            Column(Modifier.padding(start = 28.dp, end = 22.dp, top = 22.dp, bottom = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title()
                    Spacer(Modifier.weight(1f))
                    ThemeToggle()
                    Spacer(Modifier.width(8.dp))
                    SettingsButton(onOpenSettings)
                }
                Spacer(Modifier.height(10.dp))
                MetaRow(running, auto, paused, size, poolLabel)
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Title()
                Spacer(Modifier.weight(1f))
                MetaRow(running, auto, paused, size, poolLabel)
                Spacer(Modifier.width(12.dp))
                ThemeToggle()
                Spacer(Modifier.width(8.dp))
                SettingsButton(onOpenSettings)
            }
        }
    }
}

/** 设置入口：和主题按钮同尺寸的圆底，里面是手绘齿轮 */
@Composable
private fun SettingsButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Palette.Surface)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        GearIcon(Modifier.size(17.dp))
    }
}

@Composable
private fun Title() {
    Text("随机壁纸", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = Palette.Text)
}

@Composable
private fun MetaRow(
    running: Boolean,
    auto: Boolean,
    paused: Boolean,
    size: IntArray,
    poolLabel: String
) {
    val (label, dotColor) = when {
        !running -> "未运行" to Palette.Warn
        paused -> "已暂停" to Palette.Warn
        !auto -> "已关闭" to Palette.Muted
        else -> "监听中" to Palette.Accent
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(7.dp))
            Text(label, fontSize = 12.sp, color = Palette.Muted)
            HeaderDivider()
            Text(
                "$poolLabel ${size[0]}×${size[1]}",
                fontSize = 12.sp,
                color = Palette.Muted,
                fontFamily = FontFamily.Monospace
            )
            HeaderDivider()
            Text(
                if (Prefs.lastSwitchAt <= 0) "尚未换过" else "上次 ${ago(Prefs.lastSwitchAt)}",
                fontSize = 12.sp,
                color = Palette.Muted,
                fontFamily = FontFamily.Monospace
            )
        }
        // 定时换图单独一行：串在上面那行里，手机上会把整行挤出屏幕
        if (Prefs.timerMinutes > 0) {
            Spacer(Modifier.height(5.dp))
            Text(
                "定时 每 ${Prefs.timerMinutes} 分钟 · ${Rotator.targetName(Prefs.timerTarget)}",
                fontSize = 11.sp,
                color = Palette.Accent.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
private fun HeaderDivider() {
    Box(
        Modifier
            .padding(horizontal = 12.dp)
            .size(width = 1.dp, height = 10.dp)
            .background(Palette.Line)
    )
}

@Composable
private fun ThemeToggle() {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Palette.Surface)
            .clickable {
                val next = !Palette.isDark
                Palette.setDark(next)
                Prefs.darkTheme = next
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (Palette.isDark) "☀" else "☾",
            fontSize = 17.sp,
            color = Palette.Muted
        )
    }
}

@Composable
private fun ThinBanner(text: String, action: String, onAction: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (Palette.isDark) Color(0x1AE3A24B) else Color(0x14B26F14))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, fontSize = 13.sp, color = Palette.Warn, modifier = Modifier.weight(1f))
        Text(action, fontSize = 13.sp, color = Palette.Warn, modifier = Modifier.clickable { onAction() })
    }
}

@Composable
private fun RailContent(
    lockCurrent: Entry?,
    homeCurrent: Entry?,
    lockPinned: Boolean,
    homePinned: Boolean,
    lockPending: Boolean,
    homePending: Boolean,
    busy: Boolean,
    message: String,
    onResetLock: () -> Unit,
    onResetHome: () -> Unit,
    onShuffle: () -> Unit,
    onImport: () -> Unit,
    usageMb: Int,
    compact: Boolean = false
) {
    Column(Modifier.fillMaxWidth()) {
        if (!compact) Text("当前壁纸", fontSize = 12.sp, color = Palette.Muted)
        if (!compact) Spacer(Modifier.height(10.dp))

        SlotRow(
            label = "锁屏",
            entry = lockCurrent,
            pinned = lockPinned,
            pending = lockPending,
            onReset = onResetLock
        )
        if (!homePinned) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(1.dp)
                    .background(Palette.Line)
            )
        }
        SlotRow(
            label = "桌面",
            entry = homeCurrent,
            pinned = homePinned,
            pending = homePending,
            onReset = onResetHome
        )

        Spacer(Modifier.height(18.dp))
        PrimaryButton(if (busy) "处理中…" else "随机一下", enabled = !busy, onClick = onShuffle)
        Spacer(Modifier.height(9.dp))
        GhostButton("导入图片", onClick = onImport)

        if (message.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(message, fontSize = 12.sp, color = Palette.Muted, lineHeight = 18.sp)
        }

        if (!compact) {
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.weight(1f))
                Text(
                    "图库 $usageMb MB",
                    fontSize = 12.sp,
                    color = Palette.Muted,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun SlotRow(
    label: String,
    entry: Entry?,
    pinned: Boolean,
    pending: Boolean,
    onReset: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (pinned) {
                    if (Palette.isDark) Color(0x16E3A24B) else Color(0x12B26F14)
                } else Color.Transparent
            )
            .padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 固定态左侧色条：一眼定位哪一槽被锁住
        Box(
            Modifier
                .width(3.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (pinned) Palette.Warn else Color.Transparent)
        )
        Spacer(Modifier.width(11.dp))

        Box(
            Modifier
                .size(width = 80.dp, height = 104.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Palette.SurfaceHigh)
        ) {
            if (entry != null) {
                AsyncImage(
                    model = ImageStore.lockFile(entry.id),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = Palette.Muted)
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    pinned -> "已固定"
                    pending -> "下一次随机改变"
                    else -> "当前随机改变"
                },
                fontSize = 17.sp,
                fontWeight = if (pinned) FontWeight.SemiBold else FontWeight.Medium,
                color = if (pinned) Palette.Warn else Palette.Text
            )
            Spacer(Modifier.height(5.dp))
            if (pinned) {
                Text(
                    "恢复随机",
                    fontSize = 12.sp,
                    color = Palette.Accent,
                    modifier = Modifier.clickable { onReset() }
                )
            } else {
                Text(
                    if (pending) "已取消固定" else "亮屏时自动换",
                    fontSize = 12.sp,
                    color = Palette.Muted
                )
            }
        }
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(11.dp))
            .border(
                width = 1.dp,
                color = if (enabled) Palette.Accent else Palette.Line,
                shape = RoundedCornerShape(11.dp)
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (enabled) Palette.Accent else Palette.Muted)
    }
}

@Composable
private fun GhostButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Palette.Text)
    }
}

@Composable
private fun GridContent(
    shown: List<Entry>,
    activePool: String,
    landCount: Int,
    portCount: Int,
    total: Int,
    onPoolChange: (String) -> Unit,
    onShuffle: () -> Unit,
    onOpen: (String) -> Unit,
    onLongPress: (Entry) -> Unit,
    onOpenGallery: () -> Unit,
    fixedHeight: Boolean = false
) {
    val usedLock = Prefs.current(Prefs.SLOT_LOCK, activePool)
    val usedHome = Prefs.current(Prefs.SLOT_HOME, activePool)
    val poolIsLand = activePool == Prefs.POOL_LAND

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PoolChip("横屏池 $landCount", activePool == Prefs.POOL_LAND) { onPoolChange(Prefs.POOL_LAND) }
            Spacer(Modifier.width(8.dp))
            PoolChip("竖屏池 $portCount", activePool == Prefs.POOL_PORT) { onPoolChange(Prefs.POOL_PORT) }
            Spacer(Modifier.weight(1f))
            Text(
                "换一批",
                fontSize = 12.sp,
                color = Palette.Muted,
                modifier = Modifier.clickable { onShuffle() }
            )
        }
        Spacer(Modifier.height(14.dp))

        if (fixedHeight) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shown.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { e ->
                            Box(Modifier.weight(1f)) {
                                HomeTile(e, usedLock, usedHome, poolIsLand, onOpen, onLongPress)
                            }
                        }
                        repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                items(shown, key = { it.id }) { e ->
                    HomeTile(e, usedLock, usedHome, poolIsLand, onOpen, onLongPress)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "共 $total 张 · 主页展示 ${shown.size} 张",
                fontSize = 12.sp,
                color = Palette.Muted
            )
            Spacer(Modifier.weight(1f))
            Text(
                "查看全部",
                fontSize = 12.sp,
                color = Palette.Accent,
                modifier = Modifier.clickable { onOpenGallery() }
            )
        }
    }
}

@Composable
private fun HomeTile(
    entry: Entry,
    usedLock: String,
    usedHome: String,
    poolIsLand: Boolean,
    onOpen: (String) -> Unit,
    onLongPress: (Entry) -> Unit
) {
    WallTile(
        entry = entry,
        modifier = Modifier.fillMaxWidth(),
        showOrientation = entry.isLandscape != poolIsLand,
        usage = when {
            entry.id == usedLock && entry.id == usedHome -> "锁屏 桌面"
            entry.id == usedLock -> "锁屏"
            entry.id == usedHome -> "桌面"
            else -> null
        },
        onClick = { onOpen(entry.id) },
        onLongClick = { onLongPress(entry) }
    )
}

@Composable
private fun PoolChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Palette.SurfaceHigh else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            fontSize = 13.sp,
            color = if (active) Palette.Text else Palette.Muted
        )
    }
}

internal fun startWatcher(ctx: Context) {
    runCatching {
        ContextCompat.startForegroundService(ctx, Intent(ctx, ScreenWatcherService::class.java))
    }
}

/** 主页一次展示几张：3 列 × 2 行（竖屏 2 列 × 3 行），9 张会多出孤零零的一张 */
private const val SHOW_COUNT = 6

/** 「4 分钟前」这种相对时间 */
internal fun ago(time: Long): String {
    val d = System.currentTimeMillis() - time
    return when {
        d < 60_000 -> "刚刚"
        d < 3_600_000 -> "${d / 60_000} 分钟前"
        d < 86_400_000 -> "${d / 3_600_000} 小时前"
        else -> "${d / 86_400_000} 天前"
    }
}
