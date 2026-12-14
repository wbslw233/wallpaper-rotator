package com.rotato.wallpaper.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot

/**
 * 换图版本号。服务在后台换完壁纸后调用 bump()，
 * 主页读到它就会立刻重组，缩略图和状态不用等轮询。
 */
object WallpaperEvents {
    var version by mutableStateOf(0)
        private set

    fun bump() {
        // 可能从后台线程调用，放进快照里写，保证线程安全和重组通知
        runCatching { Snapshot.withMutableSnapshot { version++ } }
    }
}
