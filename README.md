<p align="center">
  <img src="docs/screenshots/home-dark.jpg" width="860" alt="主页（深色，双栏）">
</p>

<h1 align="center">随机壁纸 · Rotato</h1>

<p align="center">一个自己用的 Android 壁纸轮换工具：从相册导入图片，按横竖屏分池，灭屏、转屏、定时或点一下就把锁屏和桌面换成新图。</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Compose-2024.10-4285F4?logo=jetpackcompose&logoColor=white" alt="Compose">
  <img src="https://img.shields.io/badge/APK-2.6%20MB-4FD1A5" alt="2.6 MB">
</p>

目标设备：小米平板 6 Pro（MIUI 14 / Android 13）、小米 17 Pro。minSdk 31 / targetSdk 35。

**没有联网权限** —— 图片只在设备本地，不会离开手机。

## 功能

| | |
|---|---|
| **横竖双池** | 导入时按图片方向自动归池，转屏自动从对应池抽图 |
| **四种换图时机** | 灭屏预置（亮屏即见新图）· 转屏切换 · 定时（1/5/10/30/60 分钟）· 手动（磁贴 / 通知栏 / 主页按钮） |
| **四槽独立固定** | 横屏锁屏、横屏桌面、竖屏锁屏、竖屏桌面各自随机、各自可锁 |
| **定时换图** | 目标可选「锁屏 / 桌面 / 全换」；与「自动随机切换」互斥，手动固定的槽位优先 |
| **构图** | 双指缩放 + 拖动取景，「全图」视图白框标出壁纸实际显示范围；裁剪 / 拉伸 / 适应 / 平铺 |
| **图库** | 批次分组、三档排序、批量删除、池间移动；改完构图立即重新应用 |
| **可观测** | App 内实时运行日志、一键导出 |

<p align="center">
  <img src="docs/screenshots/home-light.jpg" width="430" alt="浅色主题">
  <img src="docs/screenshots/settings.jpg" width="430" alt="设置页（真机）">
</p>

## 几个不那么显然的地方

这不是个「定时 setWallpaper」的壳子，真正花时间的是下面这些：

**横竖屏是两个独立的壁纸系统。** 系统不让你给「横屏的桌面」和「竖屏的桌面」分别设图 —— 它们是同一个 `WallpaperManager` 槽位。所以转屏时必须判断当前朝向、从对应池抽图、在 0.3 秒防抖窗口后重新贴一次；执行前还要按实时朝向再校验，因为换一张图要 1~2 秒，期间设备可能已经转回去了。

**固定 ≠ 跳过。** 槽位被固定后，转屏回来时要「重新贴上固定的那张」，否则屏幕上会残留上一个方向的图（被拉伸）。这个语义差异到 v0.13 才理清。

**MIUI 转屏会重建 Activity。** 除 `orientation|screenSize` 外还得声明 `density|fontScale|locale|layoutDirection`，漏一个就会在导入/裁剪页转屏时跳回主页、操作全丢。返回栈和待导入照片另外用 `rememberSaveable` 兜住。

**裁剪的黑边是符号反了。** `CropRenderer.destRect` 里「裁剪偏移」和「绘制位置」差一个负号，从 v0.2 一直带到 v0.8：图片整体右下平移，顶部/左侧露出黑边。这类 bug 只能靠肉眼比对截图定位。

**2.6 MB 是 R8 换来的。** 未混淆时 26 MB（Compose + Coil），开 `isMinifyEnabled + isShrinkResources` 后压到 2.6 MB。

更多逐版记录（含每个 bug 的根因）见 [CHANGELOG.md](CHANGELOG.md)。

## 构建

需要 JDK 17+（开发时用 21）和 Android SDK（compileSdk 35）。

```bash
./gradlew assembleDebug      # 调试包
./gradlew assembleRelease    # 混淆裁剪后的发布包（约 2.6 MB）
```

发布包沿用本机 `~/.android/debug.keystore` 签名，**keystore 不在仓库里**。要自己发版的话，替换 `app/build.gradle.kts` 里的 `signingConfigs`。

## 目录

```
app/src/main/java/com/rotato/wallpaper/
├── core/          换图核心：Rotator（随机/固定/定时）、CropRenderer（裁剪渲染）、
│                  ImageStore（图库与派生文件）、WallpaperEngine（写系统壁纸）、Prefs
├── service/       前台监听服务、开机自启、通知栏磁贴
├── ui/            Palette 配色、通用组件（顶栏 / 齿轮 / 明暗图标 / 弹层）
└── *Screen.kt     主页 / 图库 / 拾图 / 导入确认 / 裁剪 / 设置

design/*.html      界面设计稿（自包含，浏览器直接打开）
docs/              界面改版记录、README 配图
```

界面是自建的一套设计系统（`ui/Theme.kt`）：深/浅两套调色板、三档字号、圆角 11/12；图标全部 Canvas 手绘（返回箭头、明暗切换、齿轮、磁贴），不用字符也不用 emoji —— 后者在不同 ROM 上会被渲染成彩色字形。

## 版本

见 [CHANGELOG.md](CHANGELOG.md)。APK 在 [Releases](../../releases) 里。
