# TPlayer 可优化项修复计划

> 来源：《TPlayer 项目可优化项详细评估报告》（4 路代码级审计：播放器核心 / Compose UI / 数据与网络 / 构建与 CI）。
> 本文档把评估报告中的 43 项发现转为可执行计划，标注每轮的落地范围、验证方式与验收标准。

---

## 批次总览

| 批次 | 目标 | 范围 | 状态 |
|---|---|---|---|
| **迭代 1** | P0 安全合规 + 资源泄漏止血 + 高 ROI 性能速赢 | 26 项（A1-A7 / B1-B6 / C1-C3 / D1-D8 / E1 / F1），全部本地完成 | ✅ 已实施并通过构建验收（assemble + 41 单测 + debug/release lint + 首轮真机验收，见文末记录） |
| 迭代 2 | CI 质量门禁、Room 迁移测试、converter 修复、R8 保守收窄、SelectionManager 引用清理 | 5 组（#31/#32/#30 保守/#33 最小） | ✅ 已实施（提交 0428f04 + 设备验证提交），真机迁移测试 2/2 通过 |
| 迭代 3 | 连接池、巨型文件拆分、lint 基线清理 | 5 项 | 待启动 |
| 里程碑级 | APK 体积治理、Baseline Profile、SAF 迁移、单测补全 | 6 项 | 设计中 |

---

## 迭代 1 实施清单（19 项）

### A. 安全合规（对应报告 #1 #2 #7 #9 #10 #11）

| # | 报告项 | 文件 | 改动 | 状态 |
|---|---|---|---|---|
| A1 | #1 FileProvider 暴露文件系统根 | `app/src/main/res/xml/provider_paths.xml` | 删除 `<root-path>`（文件系统根暴露面清零）；`external-path`/`external-cache-path` 保留根路径但补注释说明各自的必要性与最小化理由（external cache 仅本应用可写、只分享单个更新 APK；external-path 覆盖用户任意视频目录无法收窄） | ✅ |
| A2 | #2 备份明文导出凭据 + 丢 `useHttps` | `preferences/SettingsManager.kt` | `writeNetworkConnection` 不再写出 `username/password`，补写 `useHttps`；`readNetworkConnection` 读 `useHttps`（旧备份缺省 `false`，向后兼容） | ✅ |
| A3 | #7 Wyzie Key 进日志 / Response 未关闭 | `repository/wyzie/WyzieSearchRepository.kt` | `download()` 的 `Response` 增加 try/finally `close()`（失败路径不再占住连接池）；错误日志/异常中的 URL 经 `redactApiKey()` 掩码 `&key=` | ✅ |
| A4 | #9 App Links 全域名接管 | `app/src/main/AndroidManifest.xml` | 移除 `android:autoVerify="true"`（保留 scheme+mime 入口，由系统 chooser 决定，不再做 AppLink 校验） | ✅ |
| A5 | #10 MediaScanReceiver 可被任意触发 | `app/src/main/AndroidManifest.xml` | `android:exported="false"` | ✅ |
| A6 | #11 死属性与过期注释 | `app/src/main/AndroidManifest.xml`、`ui/player/PlayerActivity.kt` | 删 `requestLegacyExternalStorage`（minSdk 35 下无效）；修 `PlayerActivity` 过期 minSdk 26 注释 | ✅ |
| A7 | #8 全局 cleartext（需产品决策） | `res/xml/network_security_config.xml` | 不改行为：补注释说明"为什么必须全局放行"与后续收敛方向（domain-config 方案），待产品决策 | ✅（仅注释） |

### B. 播放器核心（对应报告 #3 #6 #9 #12 #13 #23）

| # | 报告项 | 文件 | 改动 | 状态 |
|---|---|---|---|---|
| B1 | #3 EventObserver 静态单例泄漏 Activity | `ui/player/PlayerActivity.kt` | `cleanupMPV()` 中 `mpv.removeObserver(playerObserver)` 提到早退判断**之前**无条件执行（手动后台播放只保留 MPV 内核，UI observer 必须摘除） | ✅ |
| B2 | #6 onDestroy 落库与 destroy 竞态 | `ui/player/PlayerActivity.kt` | `saveVideoPlaybackState()` 重构：主线程一次性捕获全部 MPV/UI 快照，IO 协程只做 DB 读+写；同时把保存任务从 `lifecycleScope` 改为直接运行在 `playbackStateHandoffScope`（SupervisorJob+IO，不随生命周期取消） | ✅ |
| B3 | #12 起播主线程截帧 8MB | `ui/player/PlayerActivity.kt`、`ui/player/MediaPlaybackService.kt` | `startBackgroundPlayback()` 先起服务再异步生成缩略图：`FastThumbnails.generateAsync(path, pos, 512, false)`（参照 `ThumbnailRepository` 既有用法），失败回退 `grabThumbnail(512)`；两处 grab 点统一走 `requestNotificationThumbnailAsync()` | ✅ |
| B4 | #13 位置轮询在主线程 | `ui/player/PlayerViewModel.kt` | 轮询循环改 `viewModelScope.launch(Dispatchers.Default)` | ✅ |
| B5 | #9 Service 高频观察 time-pos | `ui/player/MediaPlaybackService.kt` | 去掉 `observeProperty("time-pos")`，改 1Hz 协程循环驱动 `updatePlaybackPosition()+updateNotification()`（pause/标题事件仍即时） | ✅ |
| B6 | #23 每秒大图重建通知/Session | `ui/player/MediaPlaybackService.kt` | `updateMediaSession()` 拆分：metadata（标题/艺术家/时长/大图）仅在签名变化时重建；播放位置只走轻量 `setPlaybackState` | ✅ |
| B7 | #13-A 双 MediaSession 并存（需较大重构） | — | **本轮不动**，列入迭代 2（统一由 Service 唯一持有） | 延期 |

### C. 网络串流（对应报告 #4 #5）

| # | 报告项 | 文件 | 改动 | 状态 |
|---|---|---|---|---|
| C1 | #4 `connect()` 失败不断开客户端 | `repository/NetworkRepository.kt` | 失败路径先 `client.disconnect()`（幂等、吞异常，覆盖 onFailure/异常/listFiles 三条路径）；`activeClients` 改 `ConcurrentHashMap` | ✅ |
| C2 | #4 `onCleared()` 在已取消作用域 launch | `ui/browser/networkstreaming/NetworkStreamingViewModel.kt` | 改为调用 `NetworkRepository.disconnectAllAsync()`（仓库内应用级 scope，`SupervisorJob+IO`） | ✅ |
| C3 | #5 `activeStreams` 只增不减 | `ui/browser/networkstreaming/proxy/NetworkStreamingProxy.kt`、`ui/player/PlayerActivity.kt` | `StreamInfo` 加 `lastAccessTime`，`serve()` 每次刷新；守护线程 60s 清扫空闲 >30min 的流；`registerStream` 时驱逐同一 connectionId 的旧视频流；新增 `unregisterAllStreams()`/`getInstanceIfRunning()`，在 `cleanupMPV()` 确认停止播放（非后台继续）时调用 | ✅ |
| C4 | #5 每 Range 请求全量重连（连接池） | — | **本轮不动**，列入迭代 2（SMB Session/DiskShare 池 + FTP 控制连接复用） | 延期 |

### D. UI/Compose 性能（对应报告 #13 #14 #16 #20 #22 #25 及低优项）

| # | 报告项 | 文件 | 改动 | 状态 |
|---|---|---|---|---|
| D1 | #14 MainScreen 60fps 轮询 | `ui/browser/MainScreen.kt` | 6 个共享字段改 `mutableStateOf`，组合内直读即自动重组，删除 `while(true)+delay(16)` 轮询 | ✅ |
| D2 | #16 LaunchedEffect 以滚动偏移为 key | `ui/browser/fab/FabScrollHelper.kt`、`ui/browser/videolist/VideoListScreen.kt`、`ui/browser/filesystem/FileSystemBrowserScreen.kt` | 改 `snapshotFlow { index to offset }.collect { … }`，逻辑不变 | ✅ |
| D3 | #20 列表无 key + item 内 O(n²) | `ui/browser/folderlist/FolderListScreen.kt` | grid/list 均加 `key = { it.bucketId }`；`foldersWithNewCount` 改 `remember(...) { associate { … } }` 查表；`recentlyPlayedFilePath` 的 parent 预计算 | ✅ |
| D4 | #22 拖动进度条每帧 seek | `ui/player/PlayerViewModel.kt` | `seekTo()` 复用 60ms 合并窗（`pendingSeekTarget` + `seekCoalesceJob`），拖动期间只记目标值 | ✅ |
| D5 | #25 Theme 每次重组重建 ColorScheme | `ui/theme/Theme.kt` | `when` 整体包进 `remember(context, appTheme, useDarkTheme, amoledMode, override*, ...)` | ✅ |
| D6 | 低优：SimpleDateFormat 每次分配 | `ui/browser/cards/VideoCard.kt` | 模块级 `private val` 复用 | ✅ |
| D7 | 低优：LazyListState 未 remember / isRefreshing 恒 false | `ui/browser/networkstreaming/NetworkBrowserScreen.kt` | `networkListState` 提到 `when` 分支外 `remember`；`onRefresh` 前置 `isRefreshing.value = true` + finally 复位 | ✅ |
| D8 | 低优：#39 VideoScanUtils runBlocking | `utils/storage/VideoScanUtils.kt` | 同步 API 无法直接改挂起 → 补注释说明调用线程约束与后续协程化方向 | ✅（仅注释） |

### E. 体积（对应报告 #29）

| # | 报告项 | 文件 | 改动 | 状态 |
|---|---|---|---|---|
| E1 | #29 libc++_shared.so 未 strip | `app/libs/mpv-android-lib-v0.0.1.aar` | 用 NDK `llvm-strip --strip-unneeded` 重写 AAR 内该 `.so`（9,290,184 → 1,374,336 字节，AAR 25.76→23.84MB）。**实证修正：APK 体积收益为 0** —— 构建产物验证见下 | ✅（结论修正） |

**E1 实证结论（重要）**：审计报告称"release APK 无谓 +7.5MB，全项目 ROI 最高"。实际构建验证否定了该前提：
- 本次改动前会话开始时 debug APK 的 jniLibs 未压缩总量已是 **98,671,400 字节（25 个 .so）**；
- 改动后重新构建的 debug APK 与 release APK 的 jniLibs 总量**完全相同（98,671,400）**，且 `libc++_shared.so` 在两个包内均为 **1,374,336 字节**（= strip 后大小）。
- 原因：Gradle 的 `stripStandardDebug/ReleaseDebugSymbols` 任务对 AAR 内预编译 `.so` 同样生效，`debugSymbolLevel = "none"` 只控制"是否把符号收进包"，并不阻止 strip。审计代理仅做了静态检查未实际构建，故得出错误结论。
- 保留 AAR 修改（仓库二进制 -1.9MB，无行为影响，且规避未来构建配置变化时再次打入未 strip 库的风险）；复现命令：`llvm-strip --strip-unneeded`（NDK 28.2 自带）对 AAR 内 `jni/arm64-v8a/libc++_shared.so` 重打包。

### F. 构建门禁修复（本轮新增，评估报告未列）

| # | 问题 | 文件 | 改动 | 状态 |
|---|---|---|---|---|
| F1 | `lintStandardDebug` 13 个 `LocalContextGetResourceValueCall` **错误**卡死构建（存量：基线 stale，旧行号 759/887 → 现 762/890，另有 11 处从未入基线；均来自已提交代码，与本轮改动无关） | `ui/preferences/AdvancedPreferencesScreen.kt`（12 处）、`ui/browser/playlist/PlaylistDetailScreen.kt`（1 处） | 无参文案在组合期用 `stringResource` 预捕获；带动态参数的格式串（backup_failed/clear_failed/log_save_failed）改 `applicationContext.getString(...)`（Toast/剪贴板场景对配置变化不敏感） | ✅ |

**附带发现**：lint 基线已严重 stale——本次 lint 报告"74 条基线条目已不在项目中找到"，建议迭代 2 用 `gradlew updateLintBaseline` 重建基线（会顺带清掉大部分已修复条目），再按 #43 分批清零剩余项。

---

## 迭代 2/3 与里程碑

### 迭代 2 —— 已实施（提交 0428f04 + 设备验证补丁）

| 报告项 | 内容 | 本轮落地 | 状态 |
|---|---|---|---|
| #31 | CI 门禁 | 新建 `.github/actions/sign-apk` composite action（4 个工作流签名样板收敛为一次调用，含 keystore 清理）；5 个工作流全部补 `lintVitalStandardRelease`；`setup-java` 之外加 `gradle/actions/setup-gradle@v4`（持久化 build/configuration cache）；release.yml 上传 R8 `mapping.txt`；preview.yml 换用独立的 `PREVIEW_SIGNING_*` secrets | ✅ |
| #32 | 测试 | 修复 `NetworkProtocolConverter` 未知协议读取即崩（回退 SMB）+ 4 个 JVM 单测；新增 `androidTest` Room 迁移测试（v5→v9 全链路 + DAO 读写断言），`room-testing` 依赖与 androidTest schemas 资源目录配置完成 | ✅（迁移测试已编译打包，**运行时需设备**：`./gradlew connectedStandardDebugAndroidTest`） |
| #30 | R8 | 保守落地：合并三处重复的 `-keepattributes` 为单一权威声明块；`-dontobfuscate` 与 BouncyCastle/SMBJ 宽 keep **保持不动**（需真机 JNI/序列化回归，列入迭代 3） | ◐ 部分 |
| #33 | SelectionManager 静态字段 | 最小安全化：`FileSystemBrowserScreen` 的 `DisposableEffect.onDispose` 里 `updateSelectionState(false, false, null)`，离开浏览器即释放持有 Activity Context 的引用 | ◐ 部分（完整改造待下轮） |
| 备注 | release 单测 | 本项目 AGP 9 **不生成** `testStandardReleaseUnitTest` 任务（实测任务列表确认），CI 以 `lintVitalStandardRelease` 覆盖 R8/资源裁剪路径 + debug 单测全量，workflow 注释已说明 | 结论记录 |

### 迭代 3 / 里程碑（待排期）

### 迭代 3 —— 已实施（2026-12-07）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #44 | FILE_LOADED 丢失兜底 | `onFileLoadRequested()`：每次加载请求 `loadEpoch+1`，事件或兜底命中后记录 `handledLoadEpoch` 防重；400ms/1s/2s/4s 指数轮询，`filename`/`seekable`/`duration` 任一可用即补发 `handleFileLoaded()`；接入 onCreate / onNewIntent / loadPlaylistItem 三个加载点 | ✅ **真机验证通过** |
| #18 | 缩略图缓存串台 | `videoBaseKey` 加入文件身份（MediaStore id / path）+ 磁盘缓存版本号 v2；`loadFromDisk` 按显示目标边长 `inSampleSize` 二分采样（1024px 全解码 4MB → 按需 0.25~1MB） | ✅ 构建验证（缓存 key 变化会一次性重建缩略图缓存，需真机浏览复核） |
| #15 | 搜索防抖 | FileSystemBrowserScreen / FolderListScreen 搜索统一 250ms 防抖 + IO 线程执行 + 直接在 LaunchedEffect 内执行（键变化即取消旧扫描）+ 只接受与当前 query 一致的结果；顺手清理了 FileSystemBrowserScreen 里重复导入的 `kotlinx.coroutines.delay` | ✅ 构建验证 |
| #28 | PlaylistDetail O(n²) | 两处 `allVideos.find{path}` 改 `associateBy { it.path }` 索引 | ✅ 构建验证 |

### 里程碑（待排期）

| 报告项 | 内容 | 方案要点 |
|---|---|---|
| #30 完整 | `-dontobfuscate` + 宽 keep | 移除 `-dontobfuscate`，JNI 触面用 `-keepnames` 精确化；BouncyCastle/SMBJ 逐条 `-whyareyoukeeping` 收窄；需完整回归（sherpa/JNI/序列化，真机） |
| #33 完整 | SelectionManager 机制 | 改 `SelectionHandle` 接口 + 屏幕级 onDispose 两级清理 |
| #34/#35/#4-C | 连接池与双 MediaSession | SMB 会话池（LFU+空闲超时）、FTP `setRestartOffset` 复用；MediaSession 统一由 Service 唯一持有 |
| #32 后续 | repository 测试 | MockWebServer / 内存 SMB 假服务；`connectedStandardDebugAndroidTest` 接入设备轮 |
| #37 | 依赖治理 | JitPack 依赖启用 `verification-metadata.xml`；`androidx.preference` 迁移评估；material3 alpha 收敛到 BOM |
| #38 | 巨型文件 | PlayerActivity(3653 行) 按域拆：intent 解析 / 生命周期清理 / 控制装配 / 播放状态持久化 |
| #40 | 原生库按需分发 | sherpa/GGUF/onnxruntime 迁 Play Asset Delivery 或首用下载；subfont.ttf 14MB 评估必要性 |
| #41 | 启动性能 | `:macrobenchmark` + Baseline Profile；`App.onCreate` 的全盘扫描改 MediaStore 观察者 + WorkManager |
| #42/#43 | SAF 迁移 / lint 基线清零 | SAF 目录浏览替代 `MANAGE_EXTERNAL_STORAGE`；437 条基线重建（`updateLintBaseline`）后按类型批量清理 |
| #19 | N+1 查询 | DAO 加 `IN (:titles)` 批量查询 + `RecentlyPlayedEntity` 索引（随 schema 10 迁移） |

---

## 设备验收记录（真机：HONOR PNM-AN20 / Android 17 / API 37，2026-12-07 两次）

> **adb 测试前置条件（重要经验）**：`am start` 以 shell 身份拉起播放器时，应用尚未被授予
> `READ_MEDIA_VIDEO` 运行时权限，MediaStore 访问抛 `SecurityException: has no access`，
> content:// 解析链全部失败 → 文件不加载。需先
> `adb shell pm grant com.viceren.tplayer.debug android.permission.READ_MEDIA_VIDEO`
> （通知还需 `POST_NOTIFICATIONS`）。早期若干轮"服务不启动"的误判即源于此。

### 通过项

| 验证项 | 方法 | 结果 |
|---|---|---|
| Room 迁移测试（v5→v9 全链路 + DAO 断言） | `connectedStandardDebugAndroidTest` | ✅ 2/2 通过 |
| 冷启动 + 播放本地视频 | adb VIEW intent（DCIM 相机视频） | ✅ 无崩溃，MPV 正常初始化播放 |
| 播放状态落库（B2 端到端） | `run-as` 拉取设备 Room 库 + sqlite3 检查 | ✅ `user_version=9`；`PlaybackStateEntity` 记录 speed=1.0/zoom=0.0/sid=-1 等快照字段全部为合理值，退出/暂停落库正常 |
| 内存 | `dumpsys meminfo` 播放后 | ✅ TOTAL PSS ~180MB（含 onnxruntime/sherpa 原生库常驻），Java Heap ~14.5MB，无异常增长 |
| 迭代 2 全量构建 | assemble/lint/lintVital + 41 单测 | ✅ BUILD SUCCESSFUL |

### 已知既有缺陷（真机实证，迭代 3 已修复）

**`MPV_EVENT_FILE_LOADED` 事件在首个文件加载时丢失**（真机实证，非 adb 环境特有）。表现：文件正常加载并渲染，但 `handleFileLoaded()` 不执行——起步时的播放状态恢复、后台播放服务/通知、缩略图、PiP 全部不触发；`MediaSessionService` 状态与实际不符。
**修复（#44）**：`onFileLoadRequested()` 世代计数 + 指数轮询兜底，文件名/seekable/duration 任一可用即补发；三个加载点全部接入。
**真机验证（授权 READ_MEDIA_VIDEO 后）**：
```
FILE_LOADED event missed (epoch=1), applying backfill
Starting background playback for: VID_20240706_135612.mp4
Service start and bind initiated
Restored audio track: 1 (user selection) / Applied subtitle preferences / Saved recently played
```
- `MediaPlaybackService` ServiceRecord 在运行；常驻通知（`mpvex_playback_channel`，3 个媒体控制按钮，vis=PUBLIC）已发出
- **B5/B6 的 1Hz 循环真机确认**：`GlobalDynCoordinator channel=mpvex_playback_channel` 每秒更新 + `onPlaybackStateChanged` 每秒轻量更新
**遗留**：事件为何丢失未定位到根因（疑似 observer 注册与 mpv 核心首帧就绪的竞态）；当前由兜底覆盖，建议后续在 `setupMPV` 注册时机上继续排查。

---

## 验收标准（迭代 1+2）—— 实测结果

| # | 标准 | 结果 |
|---|---|---|
| 1 | `assembleStandardDebug` 通过 | ✅ BUILD SUCCESSFUL |
| 2 | `testStandardDebugUnitTest` 通过 | ✅ 7 个类 41 个用例 0 失败（含迭代 2 新增 4 个 converter 用例） |
| 3 | `lintStandardDebug` 通过 | ✅ 0 错误（原 13 个错误已修），9 个警告（存量） |
| 4 | `assembleStandardRelease` + `lintVitalStandardRelease` + R8 fullMode | ✅ BUILD SUCCESSFUL（release APK 123,237,520 字节） |
| 5 | `libc++_shared.so` strip 复核 | ✅ AAR 内 9,290,184 → 1,374,336，ELF 头完好、19 个条目一致；但 **debug/release APK 的 jniLibs 总量与会话开始前完全一致（98,671,400），Gradle strip 任务本已生效，APK 体积收益为 0**（详见 E1 实证结论） |
| 6 | 真机验收 | ◐ 已做：迁移测试 2/2、冷启动+播放、播放状态落库（DB 快照值正确）、内存正常；服务/通知链路因 #44 既有问题未触发（见设备验收记录）；SMB seek、备份导出 UI 流程仍需人工操作设备验证 |