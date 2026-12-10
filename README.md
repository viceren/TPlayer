# TPlayer

<p align="center">
  <b>基于 mpv 的 Android 视频播放器，默认中文界面</b>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%2015%2B-brightgreen.svg" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-orange.svg" />
  <img src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" />
  <a href="https://github.com/viceren/TPlayer/actions"><img src="https://github.com/viceren/TPlayer/actions/workflows/build.yml/badge.svg" /></a>
</p>

TPlayer 是在 mpvEx 基础上独立维护的 Android 视频播放器，使用 libmpv 作为播放内核，界面基于 Jetpack Compose + Material 3。

仅支持 **Android 15 / 16 / 17（API 35 / 36 / 37）** 与 **arm64-v8a**，包名为 `com.viceren.tplayer`。首次启动默认简体中文。

## 功能

**播放**

- libmpv 内核，支持硬解/软解、自定义 `mpv.conf`、本地文件与网络流
- 多音轨与多字幕轨切换，字幕/音轨延迟、倍速调节
- 手势控制（亮度、音量、进度、双击快进、缩放）
- 画中画、后台播放、播放列表与自动连播
- A-B 循环、逐帧步进、章节、睡眠定时
- Anime4K 与自定义着色器、音频均衡器、截图

**文件与网络**

- 本地视频浏览，缩略图、排序、搜索、最近播放、私密文件夹
- SMB / FTP / WebDAV 网络存储
- M3U / M3U8 播放列表

**字幕**

- ASS / SSA / SRT / VTT / PGS 等格式
- 在线字幕：迅雷字幕（免 Key）、Wyzie（需在设置页填写 API Key，未填写则不启用）
- 本地语音转字幕：sherpa-onnx + libavaudioext，模型按需下载
- 在线语音转字幕：OpenAI 兼容 `/v1/audio/transcriptions`
- 字幕翻译：ML Kit 离线 / Google / Bing

**界面与设置**

- Jetpack Compose + Material 3，浅色 / 深色 / 跟随系统
- 界面语言下拉切换：简体中文 / English / 跟随系统
- 主题编辑器、播放器控制布局编辑器
- 设置项搜索与 XML 备份 / 恢复

## 构建

需要 JDK 17、Android SDK（API 37 平台包为 `platforms;android-37.0`，位于 canary 渠道）：

```bash
sdkmanager --channel=3 "platforms;android-37.0" "build-tools;37.0.0"
```

**APK 一律由 GitHub Actions 构建并下载，不在本地构建 APK**（本地 Windows 构建
存在 AGP worker 文件锁与构建时长问题，详见 [BUILD.md](BUILD.md)）：

```bash
# 下载最新 main 的 debug APK（可直接装机）
gh run download --repo viceren/TPlayer --name tplayer-debug-<SHORT_SHA>
adb install -r app-standard-arm64-v8a-debug.apk
```

本地只保留快速检查（单测 / lint / 编译）：

```bash
./gradlew testStandardDebugUnitTest compileStandardDebugKotlin lintStandardDebug
```

发布用 release 产物位于
`app/build/outputs/apk/standard/release/app-standard-arm64-v8a-release-unsigned.apk`，
由 CI 加签后用于 GitHub Release。

更多本地命令、故障排查（文件锁、schema 缺失等）见 [BUILD.md](BUILD.md)。

## 项目结构

```text
app/src/main/java/com/viceren/tplayer/
├── domain/          # AI 字幕、Anime4K、网络、翻译等业务逻辑
├── repository/      # 迅雷 / Wyzie 字幕数据源
├── ui/              # 文件浏览、播放器、设置、媒体信息、主题
├── preferences/     # 偏好设置定义与导入导出
├── database/        # Room 数据库
├── di/              # Koin 模块
├── presentation/    # 导航、通用组件、崩溃页
└── utils/           # 媒体、文件、更新、权限、Locale
```

## CI

- `build-apk.yml`：**push 到 `main` 构建可直接安装的 debug APK** 并上传 artifact（默认的取包渠道）
- `build.yml`：PR 构建 `standard` Release 并上传产物
- `release.yml`：推送 `vX.Y.Z` 标签构建、签名并发布到 GitHub Releases
- `auto-release.yml`：推送到 `main` 自动构建
- `preview.yml`：手动预览构建

## 已知限制

- 投屏仅接入 MediaRouter 设备发现，远程播放尚未实现
- Wyzie 需要自备 API Key，其搜索依赖 TMDb / IMDb ID
- 不包含 Plex、Emby、Jellyfin、Subsonic、DLNA 客户端
- 语音转字幕模型体积较大，需在应用内下载

## 致谢与许可

基于 mpvEx 派生，播放内核为 [mpv](https://mpv.io/)，并依赖 [mpv-android](https://github.com/mpv-android/mpv-android)、[mpvKt](https://github.com/abdallahmehiz/mpvKt)、[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 及 AndroidX、Compose、Koin、Room、OkHttp、SMBJ、Sardine、ML Kit 等开源库。

本仓库源代码基于 **Apache License 2.0** 发布，详见 [LICENSE](LICENSE)。第三方库与模型遵循各自许可证。

TPlayer 为独立项目，与 mpv、mpv-android、mpvEx 无隶属或背书关系，相关商标归各自所有者。
