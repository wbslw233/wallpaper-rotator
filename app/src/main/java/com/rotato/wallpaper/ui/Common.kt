package com.rotato.wallpaper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rotato.wallpaper.core.Entry
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.core.Rotator
import com.rotato.wallpaper.core.WallpaperSizes
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 顶栏。和主页同一套节奏：左右留白 28，标题 21sp，副标题 12sp，
 * 不加底板，靠留白和字号分层，不再是一排「卡片头」。
 */
@Composable
fun RotatoTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 28.dp, top = 24.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                BackChevron(Modifier.size(width = 11.dp, height = 18.dp))
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, fontSize = 12.sp, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions?.invoke()
    }
}

/** 返回箭头：画出来的折线，比「‹」字符更稳，尺寸也可控 */
@Composable
fun BackChevron(modifier: Modifier = Modifier, color: Color = Palette.Text) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.74f, h * 0.06f)
            lineTo(w * 0.24f, h * 0.5f)
            lineTo(w * 0.74f, h * 0.94f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = h * 0.14f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/** 矢量太阳 / 月亮。不用 emoji，避免在安卓上被渲染成彩色字形 */
@Composable
fun SunMoonIcon(dark: Boolean, modifier: Modifier = Modifier, tint: Color = Palette.Muted) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        if (dark) {
            drawCircle(tint, radius = r * 0.40f, center = c)
            for (i in 0 until 8) {
                val a = (Math.PI / 4 * i).toFloat()
                val dx = cos(a)
                val dy = sin(a)
                drawLine(
                    color = tint,
                    start = Offset(c.x + dx * r * 0.66f, c.y + dy * r * 0.66f),
                    end = Offset(c.x + dx * r * 0.98f, c.y + dy * r * 0.98f),
                    strokeWidth = r * 0.15f,
                    cap = StrokeCap.Round
                )
            }
        } else {
            val outer = Path().apply {
                addOval(Rect(c.x - r * 0.94f, c.y - r * 0.94f, c.x + r * 0.94f, c.y + r * 0.94f))
            }
            val inner = Path().apply {
                addOval(Rect(c.x - r * 0.36f, c.y - r * 1.06f, c.x + r * 1.10f, c.y + r * 0.40f))
            }
            val moon = Path().apply { op(outer, inner, PathOperation.Difference) }
            drawPath(moon, tint)
        }
    }
}

/**
 * 图片格子。主页和图库共用同一个形状（4:3）。
 *
 * 角标只在「图片方向和所在池不一致」时出现：横屏池里的横图不标，
 * 手动挪进竖屏池的横图才标「横」，反之同理。
 * 左下角的胶囊表示这张正在被哪个槽位使用，和角标分处两个角，不会打架。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WallTile(
    entry: Entry,
    modifier: Modifier = Modifier,
    aspect: Float = 4f / 3f,
    selected: Boolean = false,
    showOrientation: Boolean = false,
    usage: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Palette.SurfaceHigh)
            .border(
                width = 1.dp,
                color = if (Palette.isDark) Color.Transparent else Palette.Line.copy(alpha = 0.75f),
                shape = RoundedCornerShape(12.dp)
            )
            .then(
                if (selected) Modifier.border(2.dp, Palette.Accent, RoundedCornerShape(12.dp))
                else Modifier
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .aspectRatio(aspect)
    ) {
        AsyncImage(
            model = ImageStore.lockFile(entry.id),
            contentDescription = entry.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )

        if (showOrientation) {
            TilePill(
                text = entry.ratioLabel,
                accent = false,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
            )
        }

        if (usage != null) {
            TilePill(
                text = usage,
                accent = true,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
            )
        }

        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Palette.Accent),
                contentAlignment = Alignment.Center
            ) {
                Text("✓", fontSize = 12.sp, color = Palette.OnAccent)
            }
        }
    }
}

@Composable
private fun TilePill(text: String, accent: Boolean, modifier: Modifier = Modifier) {
    // 强调的胶囊用「深色底 + 强调色描边 + 强调色文字」，
    // 不再铺满一整块绿：一屏里可能同时有好几张在用，实心绿会抢掉照片的注意力。
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x99000000))
            .then(
                if (accent) Modifier.border(
                    1.dp,
                    Palette.Accent.copy(alpha = 0.85f),
                    RoundedCornerShape(4.dp)
                ) else Modifier
            )
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(
            text,
            fontSize = 10.sp,
            color = if (accent) Palette.Accent else Color(0xE6FFFFFF)
        )
    }
}

/**
 * 底部操作面板。替换掉 Material3 默认 AlertDialog 的圆角矩形，
 * 用和主页一致的圆角、分隔线与文字层级，滑入出现。
 */
@Composable
fun ActionSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }

        Box(
            Modifier
                .fillMaxSize()
                .background(if (shown) Color(0x99000000) else Color.Transparent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visible = shown,
                enter = slideInVertically(initialOffsetY = { it / 4 }) + fadeIn()
            ) {
                Column(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Palette.Surface)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { }
                    ) { content() }

                    Spacer(Modifier.height(10.dp))

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Palette.Surface)
                            .clickable { onDismiss() }
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Palette.Text)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetRow(
    title: String,
    sub: String? = null,
    color: Color = Palette.Text,
    onClick: () -> Unit
) {
    Column(Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, color = color)
                if (sub != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(sub, fontSize = 12.sp, color = Palette.Muted)
                }
            }
        }
    }
}

@Composable
private fun SheetDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
}

/**
 * 长按图片后的操作面板。
 *
 * 设计意图：这不是一份「动作清单」，而是回答「这张图怎么用」——
 * 先用真实比例把它铺成壁纸的样子（唯一的记忆点），再让两个槽位成为可以「放进去」的目标，
 * 而不是两行写着「设为锁屏壁纸」的文字。
 */
@Composable
fun PinDialog(
    entry: Entry?,
    onDismiss: () -> Unit,
    onOpenCrop: (String) -> Unit,
    onPinned: (String) -> Unit,
    onMovePool: ((String) -> Unit)? = null,
    onDelete: ((Entry) -> Unit)? = null
) {
    val target = entry ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val size = remember(target.pool) { WallpaperSizes.poolSize(ctx, target.pool) }
    val aspect = size[0].toFloat() / size[1]
    val onLock = Prefs.current(Prefs.SLOT_LOCK, target.pool) == target.id
    val onHome = Prefs.current(Prefs.SLOT_HOME, target.pool) == target.id

    ActionSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            // 记忆点：这张图真的铺成壁纸的样子。竖图会缩到 300dp 高，不撑爆面板
            Box(
                Modifier.fillMaxWidth().padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .heightIn(max = 240.dp)
                        .aspectRatio(aspect)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Palette.SurfaceHigh)
                ) {
                    AsyncImage(
                        model = ImageStore.lockFile(target.id),
                        contentDescription = target.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }

            Text(
                target.name,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.Text,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(16.dp))

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                SlotTarget(
                    label = "锁屏",
                    active = onLock,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { Rotator.pinLock(ctx, target) }
                            onPinned(if (ok) "${target.poolLabel}锁屏已固定为 ${target.name}" else "设置失败，详见日志")
                        }
                    }
                )
                Spacer(Modifier.width(10.dp))
                SlotTarget(
                    label = "桌面",
                    active = onHome,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { Rotator.pinHome(ctx, target) }
                            onPinned(if (ok) "${target.poolLabel}桌面已固定为 ${target.name}" else "设置失败，详见日志")
                        }
                    }
                )
            }

            Spacer(Modifier.height(14.dp))
            SheetDivider()

            Row(Modifier.fillMaxWidth()) {
                SheetCell("调整构图", Modifier.weight(1f)) {
                    onDismiss()
                    onOpenCrop(target.id)
                }
                if (onMovePool != null) {
                    val other = if (target.pool == Prefs.POOL_LAND) Prefs.POOL_PORT else Prefs.POOL_LAND
                    Box(Modifier.width(1.dp).height(48.dp).background(Palette.Line))
                    SheetCell("移到${Prefs.poolName(other)}池", Modifier.weight(1f)) {
                        onMovePool(other)
                    }
                }
            }

            if (onDelete != null) {
                Spacer(Modifier.height(6.dp))
                SheetDivider()
                SheetCell("删除这张图片", Modifier.fillMaxWidth().height(54.dp), color = Palette.Warn) {
                    onDismiss()
                    onDelete(target)
                }
            }
        }
    }
}

/** 槽位目标：把「固定」变成可以放进去的地方，并显示这张图是否已经在用 */
@Composable
private fun SlotTarget(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) Palette.SurfaceHigh else Palette.Surface)
            .border(
                width = 1.dp,
                color = if (active) Palette.Accent else Palette.Line,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (active) "已在$label" else "设为$label",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = Palette.Text
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (active) "当前使用中" else "锁定这张",
            fontSize = 12.sp,
            color = if (active) Palette.Accent else Palette.Muted
        )
    }
}

@Composable
private fun SheetCell(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = Palette.Text,
    onClick: () -> Unit
) {
    Box(
        modifier
            .height(48.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(title, fontSize = 14.sp, color = color)
    }
}

/** 统一的确认卡片：删除图片、批量删除、套用到全部都用它 */
@Composable
fun ConfirmCard(
    title: String,
    message: String,
    confirmText: String,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }

        Box(
            Modifier
                .fillMaxSize()
                .background(if (shown) Color(0x99000000) else Color.Transparent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(visible = shown, enter = fadeIn() + expandVertically()) {
                Column(
                    Modifier
                        .padding(horizontal = 24.dp)
                        .widthIn(max = 400.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Palette.Surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { }
                ) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Palette.Text)
                        Spacer(Modifier.height(8.dp))
                        Text(message, fontSize = 13.sp, color = Palette.Muted, lineHeight = 20.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
                    Row(Modifier.fillMaxWidth().height(50.dp)) {
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("取消", fontSize = 15.sp, color = Palette.Muted)
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.Line))
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clickable { onConfirm() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                confirmText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (danger) Palette.Warn else Palette.Accent
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 单张删除的确认框：只从图库移除，不影响系统相册 */
@Composable
fun DeleteOneDialog(
    entry: Entry?,
    onDismiss: () -> Unit,
    onDeleted: (String) -> Unit
) {
    val target = entry ?: return
    val scope = rememberCoroutineScope()

    ConfirmCard(
        title = "删除这张图片？",
        message = "「${target.name}」会从 App 图库里移除，系统相册里的原图不受影响。删除后不可恢复。",
        confirmText = "删除",
        danger = true,
        onConfirm = {
            onDismiss()
            scope.launch {
                withContext(Dispatchers.IO) { ImageStore.remove(listOf(target.id)) }
                onDeleted("已删除 ${target.name}")
            }
        },
        onDismiss = onDismiss
    )
}

/** 分组卡片：一块独立底面，内部自排内容 */
@Composable
fun CardBlock(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Surface)
            .padding(16.dp)
    ) { content() }
}

/**
 * 手绘齿轮（设置入口）。8 个平顶齿 + 中空环，画出来的多边形，
 * 不用系统图标也不用字符——和 BackChevron / SunMoonIcon 是同一套做法。
 * 齿顶/齿谷各占两个点，保证是「方齿」而不是太阳那种圆头射线。
 */
@Composable
fun GearIcon(modifier: Modifier = Modifier, tint: Color = Palette.Muted) {
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        val steps = 32 // 8 齿 × 4 点

        val outline = Path()
        for (i in 0 until steps) {
            val ang = (2.0 * Math.PI * i / steps - Math.PI / 2).toFloat()
            val rad = if (i % 4 < 2) r else r * 0.70f
            val x = c.x + cos(ang) * rad
            val y = c.y + sin(ang) * rad
            if (i == 0) outline.moveTo(x, y) else outline.lineTo(x, y)
        }
        outline.close()

        val hole = Path().apply {
            addOval(
                Rect(
                    c.x - r * 0.33f, c.y - r * 0.33f,
                    c.x + r * 0.33f, c.y + r * 0.33f
                )
            )
        }
        val gear = Path().apply { op(outline, hole, PathOperation.Difference) }
        drawPath(gear, tint)
    }
}

/** 小号文字动作：顶栏右侧、卡片里的次要操作 */
@Composable
fun SmallAction(text: String, color: Color = Palette.Accent, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 13.sp,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

/** 分段选择里的一格：点一下就切到这个挡位 */
@Composable
fun ChoiceChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (active) Palette.SurfaceHigh else Palette.Bg)
            .border(
                width = 1.dp,
                color = if (active) Palette.Accent else Palette.Line,
                shape = RoundedCornerShape(11.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 13.sp,
            color = if (active) Palette.Accent else Palette.Muted,
            maxLines = 1
        )
    }
}
