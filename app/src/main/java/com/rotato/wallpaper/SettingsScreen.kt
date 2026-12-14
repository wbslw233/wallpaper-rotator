package com.rotato.wallpaper

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.Rotator
import com.rotato.wallpaper.core.WallpaperSizes
import com.rotato.wallpaper.service.ScreenWatcherService
import com.rotato.wallpaper.ui.ChoiceChip
import com.rotato.wallpaper.ui.Palette
import com.rotato.wallpaper.ui.RotatoTopBar
import com.rotato.wallpaper.util.EventLog
import com.rotato.wallpaper.util.LogExport
import com.rotato.wallpaper.util.Oem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 保活设置 + 运行日志，从主页左栏底部进入，不再占首屏。 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onReload: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var auto by remember { mutableStateOf(Prefs.autoEnabled) }
    var running by remember { mutableStateOf(ScreenWatcherService.isRunning) }
    var logs by remember { mutableStateOf<List<String>>(emptyList()) }
    var paused by remember { mutableStateOf(Prefs.isPaused()) }
    var message by remember { mutableStateOf("") }
    var timerMin by remember { mutableStateOf(Prefs.timerMinutes) }
    var timerTarget by remember { mutableStateOf(Prefs.timerTarget) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    // 互斥提示。只写在日志块里没人看得见，改成顶部的临时横幅
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(notice) {
        if (notice.isNotBlank()) {
            delay(4500)
            notice = ""
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            running = ScreenWatcherService.isRunning
            paused = Prefs.isPaused()
            logs = EventLog.lines(40)
            nowMs = System.currentTimeMillis()
            delay(1200)
        }
    }

    /** 选挡位 = 重新起算，避免刚点「1 分」就立刻换一张 */
    fun setTimer(minutes: Int) {
        timerMin = minutes
        Prefs.timerMinutes = minutes
        Prefs.timerLastAt = System.currentTimeMillis()
        // 与「自动随机切换」互斥：后开的赢
        if (minutes > 0 && Prefs.autoEnabled) {
            Prefs.autoEnabled = false
            auto = false
            notice = "已关闭「自动随机切换」：两个功能互斥，以后打开的为准"
        }
        ScreenWatcherService.refreshConfig(ctx)
        if (minutes > 0 && !ScreenWatcherService.isRunning) {
            startWatcher(ctx)
            if (message.isBlank()) message = "已顺带启动监听服务"
        }
    }

    fun setTarget(target: String) {
        timerTarget = target
        Prefs.timerTarget = target
        ScreenWatcherService.refreshConfig(ctx)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { LogExport.writeTo(ctx, uri) }
                message = if (ok) "日志已保存" else "保存失败"
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        RotatoTopBar(title = "设置与日志", subtitle = "保活、运行状态、导出", onBack = onBack)

        if (notice.isNotBlank()) {
            Row(
                Modifier
                    .padding(horizontal = 26.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Palette.SurfaceHigh)
                    .border(1.dp, Palette.Accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(notice, fontSize = 13.sp, color = Palette.Accent, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(10.dp))
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp, vertical = 8.dp)
        ) {
            Block {
                SettingSwitch(
                    title = "自动随机切换",
                    desc = "灭屏亮屏、横竖屏切换时自动换图（与定时换图互斥）",
                    checked = auto
                ) { on ->
                    // 与「定时换图」互斥：后开的赢
                    if (on && Prefs.timerMinutes > 0) {
                        Prefs.timerMinutes = 0
                        timerMin = 0
                        notice = "已关闭「定时换图」：两个功能互斥，以后打开的为准"
                        ScreenWatcherService.refreshConfig(ctx)
                    }
                    auto = on
                    Prefs.autoEnabled = on
                    if (on && !ScreenWatcherService.isRunning) startWatcher(ctx)
                }
                Divider()
                SettingSwitch(
                    title = "深色主题",
                    desc = if (Palette.isDark) "当前为深色" else "当前为浅色",
                    checked = Palette.isDark
                ) {
                    Palette.setDark(it)
                    Prefs.darkTheme = it
                }
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("监听服务", fontSize = 15.sp, color = Palette.Text)
                        Spacer(Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (running) Palette.Accent else Palette.Warn)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (running) "运行中" else "未运行",
                                fontSize = 13.sp,
                                color = Palette.Muted
                            )
                        }
                    }
                    Text(
                        if (running) "停止" else "启动",
                        fontSize = 14.sp,
                        color = Palette.Accent,
                        modifier = Modifier.clickable {
                            if (running) {
                                ctx.stopService(Intent(ctx, ScreenWatcherService::class.java))
                                running = false
                            } else {
                                startWatcher(ctx)
                                message = "已启动，请确认通知栏有常驻通知"
                            }
                        }
                    )
                }
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("临时暂停换图", fontSize = 15.sp, color = Palette.Text)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (paused) "已暂停，${android.text.format.DateFormat.format("HH:mm", Prefs.pauseUntil)} 后恢复"
                            else "暂停 1 小时内不会自动换图",
                            fontSize = 13.sp,
                            color = Palette.Muted
                        )
                    }
                    Text(
                        if (paused) "恢复" else "暂停",
                        fontSize = 14.sp,
                        color = if (paused) Palette.Accent else Palette.Muted,
                        modifier = Modifier.clickable {
                            if (paused) Prefs.clearPause() else Prefs.pauseFor(60L * 60L * 1000L)
                            paused = Prefs.isPaused()
                        }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Block {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("定时换图", fontSize = 15.sp, color = Palette.Text)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (timerMin <= 0) "按固定间隔换图，灭着屏也会换"
                            else "每 ${timerMinLabel(timerMin)} · ${Rotator.targetName(timerTarget)}",
                            fontSize = 13.sp,
                            color = Palette.Muted
                        )
                    }
                    if (timerMin > 0) {
                        val remain = Prefs.timerLastAt + timerMin * 60_000L - nowMs
                        Text(
                            if (remain <= 0) "即将更换" else "${(remain + 59_999) / 60_000} 分钟后",
                            fontSize = 12.sp,
                            color = if (paused) Palette.Warn else Palette.Accent
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("间隔", fontSize = 12.sp, color = Palette.Muted)
                Spacer(Modifier.height(7.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 1, 5, 10, 30, 60).forEach { m ->
                        ChoiceChip(
                            label = if (m == 0) "关" else timerMinLabel(m),
                            active = timerMin == m,
                            modifier = Modifier.weight(1f)
                        ) { setTimer(m) }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("换哪个", fontSize = 12.sp, color = Palette.Muted)
                Spacer(Modifier.height(7.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(Rotator.TARGET_LOCK, Rotator.TARGET_HOME, Rotator.TARGET_BOTH).forEach { t ->
                        ChoiceChip(
                            label = Rotator.targetName(t),
                            active = timerTarget == t,
                            modifier = Modifier.weight(1f)
                        ) { setTarget(t) }
                    }
                }

                if (timerMin > 0) {
                    // 固定优先：被手动固定的槽，定时到点会跳过
                    val pool = WallpaperSizes.currentPool(ctx)
                    val targetSlots = when (timerTarget) {
                        Rotator.TARGET_LOCK -> listOf("锁屏")
                        Rotator.TARGET_HOME -> listOf("桌面")
                        else -> listOf("锁屏", "桌面")
                    }
                    val blocked = targetSlots.filter {
                        Prefs.pinned(
                            if (it == "锁屏") Prefs.SLOT_LOCK else Prefs.SLOT_HOME,
                            pool
                        )
                    }
                    if (blocked.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "${blocked.joinToString("、")}已手动固定，定时到点会跳过，不会把它换掉。",
                            fontSize = 12.sp,
                            color = Palette.Warn,
                            lineHeight = 18.sp
                        )
                    }
                }

                if (timerMin > 0 && (!running || paused)) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (paused) "当前处于暂停状态，定时换图也会停；恢复后才继续。"
                        else "监听服务没运行，定时换图不会生效，点上面的「启动」或重开本页。",
                        fontSize = 12.sp,
                        color = Palette.Warn,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Block {
                Text("通知栏快捷开关", fontSize = 15.sp, color = Palette.Text)
                Spacer(Modifier.height(3.dp))
                Text(
                    "下拉通知栏 → 点「编辑」（铅笔图标）→ 把「换一张」拖进快捷开关。之后在面板里点一下就换，不用打开 App。",
                    fontSize = 13.sp,
                    color = Palette.Muted,
                    lineHeight = 20.sp
                )
            }

            Spacer(Modifier.height(18.dp))

            Block {
                Text("保活设置（小米必做）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Palette.Text)
                Spacer(Modifier.height(4.dp))
                Text("不做这三项，服务会在后台被杀，灭屏就不再换图。", fontSize = 12.sp, color = Palette.Muted)
                Spacer(Modifier.height(10.dp))
                LinkRow("1. 自启动") { Oem.openAutostart(ctx) }
                LinkRow("2. 省电策略 → 无限制") { Oem.requestIgnoreBattery(ctx) }
                LinkRow("3. 最近任务里上锁") { Oem.openAppDetails(ctx) }
            }

            Spacer(Modifier.height(18.dp))

            Block {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("运行日志", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Palette.Text)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "导出",
                        fontSize = 13.sp,
                        color = Palette.Accent,
                        modifier = Modifier.clickable { exportLauncher.launch(LogExport.fileName()) }
                    )
                }
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(message, fontSize = 12.sp, color = Palette.Accent)
                }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    if (logs.isEmpty()) {
                        Text("暂无日志", fontSize = 12.sp, color = Palette.Muted)
                    }
                    logs.forEach { line ->
                        Text(
                            line,
                            fontSize = 12.sp,
                            color = if (line.contains(" E ")) Palette.Warn else Palette.Muted,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Block {
                Row(Modifier.fillMaxWidth()) {
                    Text("图库占用", fontSize = 14.sp, color = Palette.Text)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${ImageStore.diskUsageBytes() / 1024 / 1024} MB · ${ImageStore.list().size} 张",
                        fontSize = 14.sp,
                        color = Palette.Muted,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

/** 间隔文案：60 分钟按「1h」显示，其余按分钟 */
private fun timerMinLabel(min: Int): String = if (min >= 60) "${min / 60}h" else "${min}分"

@Composable
private fun Block(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Surface)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
}

@Composable
private fun SettingSwitch(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = Palette.Text)
            Spacer(Modifier.height(3.dp))
            Text(desc, fontSize = 13.sp, color = Palette.Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.Bg,
                checkedTrackColor = Palette.Accent,
                uncheckedThumbColor = Palette.Muted,
                uncheckedTrackColor = Palette.SurfaceHigh
            )
        )
    }
}

@Composable
private fun LinkRow(label: String, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 14.sp,
        color = Palette.Accent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = 9.dp)
    )
}
