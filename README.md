# TPlayer

<p align="center">
  <b>基于 mpv 的 Android 视频播放器，默认中文界面</b>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%2015%2B-brightgreen.svg" />
  <img src="https://img.shields.io/badge/minSdk-35-orange.svg" />
  <img src="https://img.shields.io/badge/Kotlin-2.3.20-purple.svg" />
  <img src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" />
  <a href="https://github.com/viceren/TPlayer/actions"><img src="https://github.com/viceren/TPlayer/actions/workflows/build.yml/badge.svg" /></a>
</p>

TPlayer 是在 **mpvEx** 基础上独立维护的 Android 视频播放器分支，使用 libmpv 作为播放内核，界面基于 Jetpack Compose + Material 3。

项目当前**仅适配 Android 15 / 16 / 17（API 35 / 36 / 37）**，且仅提供 **arm64-v8a** 架构，不再兼容旧版 Android 或 32 位设备。

> 源码包名为 `live.alist.mpv.gp`，应用 ID 为 `com.viceren.tplayer`，与上游保持命名空间兼容。

---

## 功能

### 播放

- 基于 libmpv 的音视频播放，支持硬件解码、软件解码与自定义 `mpv.conf`
- 本地文件、`content://`、`file://` 与网络串流（HTTP/HTTPS、RTSP、RTMP、UDP 等，取决于 mpv）
- 多音轨、多字幕轨切换，字幕延迟、音轨延迟、播放速度调节
- 手势控制：亮度、音量、横向滑动进度、双击快进/快退、缩放
- 画中画（PiP）、后台播放（MediaSession + 前台通知）
- 播放列表、自动连播、随机播放、循环模式
- A-B 循环、逐帧步进、章节跳转、睡眠定时、片头/片尾跳过
- Anime4K 与自定义着色器（shader）
- 音频均衡器
- 截图，支持 PNG / JPEG / WebP，可选择是否包含字幕

HDR、杜比视界等能力取决于设备硬件解码器与系统支持，应用本身不保证所有设备均可启用。

### 文件与网络

- 本地视频浏览：文件夹列表、视频列表、缩略图、排序、搜索、最近播放
- 私密文件夹（隐藏受保护目录）
- 网络存储：**SMB**、**FTP**、**WebDAV**
- M3U / M3U8 播放列表
- 网络流代理与自动连接管理
- 媒体库刷新、扫描结果监听

### 字幕

- 内嵌字幕与外挂字幕：ASS / SSA / SRT / VTT / PGS 等（由 mpv 支持）
- 字幕字体目录、字号/样式/位置/边距等渲染设置
- 在线字幕搜索：
  - **迅雷字幕**：无需 API Key
  - **Wyzie**：需在设置页手动填写 API Key；未填写时该搜索源不会发起请求
- 自动匹配与自动加载字幕
- 本地 AI 语音转字幕：基于 sherpa-onnx + libavaudioext，支持 SenseVoice、Dolphin、Paraformer、NeMo 等模型，模型按需下载
- 在线语音转字幕：OpenAI 兼容的 `/v1/audio/transcriptions` 接口（Groq / OpenAI / SiliconFlow 等）
- 字幕翻译：ML Kit 离线翻译、Google、Bing

### 界面与设置

- Jetpack Compose + Material 3，支持浅色/深色/跟随系统
- 默认简体中文，可在设置中切换为 English 或跟随系统
- 主题编辑器与自定义配色
- 播放器控制布局编辑器（按钮顺序、显示/隐藏）
- 手势、解码器、音频、字幕、文件夹等独立设置页
- 设置项搜索
- 通过 XML 备份 / 恢复全部设置
- 更新检查（仅 `standard` 渠道）

---

## 支持范围

| 项目 | 值 |
|---|---|
| 最低系统 | Android 15（API 35） |
| 目标系统 | Android 17（API 37） |
| 编译 SDK | API 37（`platforms;android-37.0`） |
| ABI | arm64-v8a |
| 界面语言 | 简体中文（默认）、English、跟随系统 |

---

## 构建

### 环境要求

- JDK 17
- Android SDK，需安装 API 37 平台与对应 Build Tools（当前 SDK 仓库中包名为 `platforms;android-37.0`，位于 canary 渠道）

```bash
sdkmanager --channel=3 "platforms;android-37.0" "build-tools;37.0.0"
```

### 常用命令

```bash
# 标准渠道 Debug
./gradlew assembleStandardDebug

# 三个分发渠道 Release
./gradlew assembleStandardRelease
./gradlew assemblePlaystoreRelease
./gradlew assembleFdroidRelease
```

产物位置：

```text
app/build/outputs/apk/standard/debug/app-standard-arm64-v8a-debug.apk
app/build/outputs/apk/standard/release/app-standard-arm64-v8a-release-unsigned.apk
```

### 分发渠道

| Flavor | 更新检查 | 存储模式 | 说明 |
|---|---|---|---|
| `standard` | 开启 | 全盘存储 | 面向 GitHub 发布 |
| `playstore` | 关闭 | 分区存储 | 面向 Google Play |
| `fdroid` | 关闭 | 全盘存储 | 面向 F-Droid |

`debug` 与 `preview` 构建会附加 `.debug` / `.preview` 应用 ID 后缀，可与正式版共存。

---

## 项目结构

```text
app/src/main/java/live/alist/mpv/gp/
├── domain/          # 业务领域：AI 字幕、Anime4K、媒体、网络、播放状态、最近播放、缩略图、翻译
├── repository/      # 数据源：迅雷字幕、Wyzie、字幕聚合
├── ui/
│   ├── browser/     # 文件浏览、网络流、播放列表、最近播放
│   ├── player/      # mpv 播放器、控制层、播放服务、PiP、投屏
│   ├── preferences/ # 设置页、主题编辑器、控制布局编辑器
│   ├── mediainfo/   # 媒体信息
│   └── theme/       # Compose 主题
├── preferences/     # 偏好设置定义与导入导出
├── database/        # Room 数据库
├── di/              # Koin 依赖注入模块
├── presentation/    # 导航、通用组件、崩溃页
└── utils/           # 媒体、文件、更新、权限、Locale 等工具

app/src/main/jniLibs/arm64-v8a/   # sherpa-onnx / 音频抽取等原生库
app/src/main/res/values/          # 英文默认资源
app/src/main/res/values-zh-rCN/   # 简体中文资源
app/schemas/                      # Room schema
```

---

## 技术栈

| 类别 | 选型 |
|---|---|
| 语言 / 构建 | Kotlin 2.3.20、AGP 9.1.0、Gradle 9.4.1、JDK 17 |
| UI | Jetpack Compose、Material 3、Navigation 3 |
| 依赖注入 | Koin 4.2.0 |
| 数据 | Room 2.8.4、Kotlin Serialization、SharedPreferences |
| 播放内核 | libmpv（`libs/mpv-android-lib-v0.0.1.aar`） |
| 网络 | OkHttp 5、SMBJ、Apache Commons Net、Sardine（WebDAV）、NanoHTTPD |
| 媒体信息 | mediainfoAndroid |
| 字幕与翻译 | ML Kit Translate、sherpa-onnx |
| 其他 | FSAF、MediaSession、MediaRouter、Compose Preference、Seeker、Reorderable |

---

## CI / 发布

- `.github/workflows/build.yml`：PR 构建 `assembleStandardRelease` 并上传产物
- `.github/workflows/release.yml`：推送 `vX.Y.Z` 标签时构建 `standard` / `playstore` / `fdroid` 三个渠道并签名发布
- 另有 `pre-release.yml`、`preview.yml`、`auto-release.yml` 用于预发布与自动构建

---

## 已知限制

- 投屏：目前仅接入 MediaRouter 设备发现，远程播放尚未实现
- Wyzie 在线字幕需要用户自备 API Key，且其 `/search` 接口依赖 TMDb / IMDb ID
- 不包含 Plex、Emby、Jellyfin、Subsonic、DLNA 等媒体服务器客户端
- 本地 AI 语音转字幕模型体积较大，需在应用内按需下载
- 仅支持 arm64-v8a 与 Android 15 及以上系统

---

## 致谢

本项目建立在以下开源项目与生态之上：

- [mpvEx](https://github.com/marlboro-advance/mpvEx) — 项目派生基础
- [mpv-android](https://github.com/mpv-android/mpv-android) — libmpv Android JNI 封装
- [mpvKt](https://github.com/abdallahmehiz/mpvKt) — Kotlin 封装与播放器组件参考
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — 本地离线语音识别
- [mpv](https://mpv.io/) — 播放内核
- AndroidX、Jetpack Compose、Koin、Room、OkHttp、SMBJ、Sardine、NanoHTTPD、ML Kit 等开源库

---

## 许可证

除另有说明外，本仓库源代码基于 **Apache License 2.0** 发布，详见 [LICENSE](LICENSE)。

第三方原生库、模型与依赖仍遵循其各自许可证（GPL / LGPL / Apache 2.0 / MIT 等）。

---

## 免责声明

TPlayer 为独立开源项目，与 mpv、mpv-android、mpvEx 及其他提及项目无隶属或背书关系。所有商标与品牌归其各自所有者所有。
