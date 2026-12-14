package com.rotato.wallpaper.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * 全局配色。dark 是一个 Compose 状态，所有读取颜色的地方都会在切换时自动重组，
 * 所以不需要把每个界面的颜色都改成参数传递。
 */
object Palette {
    private var darkState by mutableStateOf(true)

    val isDark: Boolean get() = darkState

    fun setDark(value: Boolean) {
        darkState = value
    }

    val Bg: Color get() = if (darkState) Color(0xFF0B0C0F) else Color(0xFFF6F6F3)
    val Surface: Color get() = if (darkState) Color(0xFF131519) else Color(0xFFFFFFFF)
    val SurfaceHigh: Color get() = if (darkState) Color(0xFF1A1D23) else Color(0xFFEDEDE8)
    val Text: Color get() = if (darkState) Color(0xFFE7E9ED) else Color(0xFF16181C)
    val Muted: Color get() = if (darkState) Color(0xFF868C96) else Color(0xFF6B7078)
    val Line: Color get() = if (darkState) Color(0xFF23262C) else Color(0xFFDEDED7)
    val Accent: Color get() = if (darkState) Color(0xFF4FD1A5) else Color(0xFF128F6C)
    val AccentDim: Color get() = if (darkState) Color(0xFF2C7C63) else Color(0xFF9FD9C6)
    val Warn: Color get() = if (darkState) Color(0xFFE3A24B) else Color(0xFFB26F14)

    /** 强调色上的文字颜色 */
    val OnAccent: Color get() = if (darkState) Color(0xFF06110D) else Color(0xFFFFFFFF)

    /**
     * 主行动按钮的底色。两个主题都用强调绿，浅色下的 #128F6C 已经压得足够深，
     * 配白字对比度达标；按钮按内容宽度排布后不再是大色块。
     */
    val CtaBg: Color get() = Accent
    val CtaText: Color get() = if (darkState) Color(0xFF06110D) else Color(0xFFFFFFFF)
}

private val DarkColors = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    primaryContainer = Palette.AccentDim,
    onPrimaryContainer = Palette.Text,
    secondary = Palette.Accent,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.Muted,
    outline = Palette.Line,
    outlineVariant = Palette.Line,
    error = Color(0xFFE24B4A)
)

private val LightColors = lightColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    primaryContainer = Palette.AccentDim,
    onPrimaryContainer = Color(0xFF06382C),
    secondary = Palette.Accent,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.Muted,
    outline = Palette.Line,
    outlineVariant = Palette.Line,
    error = Color(0xFFC0392B)
)

@Composable
fun RotatoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (Palette.isDark) DarkColors else LightColors,
        content = content
    )
}
