# 随机壁纸 · Rotato

一个自己用的 Android 壁纸轮换工具：从相册导入图片，按横竖屏分池，灭屏、转屏、定时或点一下就把锁屏和桌面换成新图。

目标设备：小米平板 6 Pro（MIUI 14 / Android 13）、小米 17 Pro。minSdk 31，targetSdk 35。

**没有联网权限**——图片只在设备本地，不会离开手机。

## 功能

- **横竖双池**：导入时按图片方向自动归池，转屏自动从对应池抽图
- **换图时机**：灭屏预置（亮屏即见新图）/ 转屏切换 / 定时（1、5、10、30、60 分钟）/ 通知栏磁贴、通知按钮、主页按钮手动换
- **四槽独立固定**：横屏锁屏、横屏桌面、竖屏锁屏、竖屏桌面各自随机、各自可锁
- **定时目标可选**：只换锁屏、只换桌面或全换；与「自动随机切换」互斥，手动固定的槽位优先
- **构图**：双指缩放 + 拖动取景，含「全图」视图（标出壁纸实际显示范围）；拉伸 / 适应 / 平铺三种填充方式
- **图库**：按批次分组、三档排序、批量删除、池间移动、改构图后立即重新应用
- **可观测**：App 内实时运行日志、一键导出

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
├── core/          换图核心：Rotator（随机/固定）、CropRenderer（裁剪渲染）、
│                  ImageStore（图库与派生文件）、WallpaperEngine（写系统壁纸）、Prefs
├── service/       前台监听服务、开机自启、通知栏磁贴
├── ui/            Palette 配色、通用组件（顶栏 / 图标 / 弹层）
└── *Screen.kt     主页 / 图库 / 拾图 / 导入确认 / 裁剪 / 设置
design/*.html      界面设计稿（自包含，浏览器直接打开）
docs/              界面改版记录
CHANGELOG.md       逐版变更
```

## 版本

见 [CHANGELOG.md](CHANGELOG.md)。APK 发布在 Releases 里。
