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

### 迭代 6b —— 真机回归发现的关键修复（2026-12-08）

**背景**：迭代 5 的 #27（setupMPV IO 化）在真机上暴露了两个此前被掩盖的缺陷，本轮修复并用真机验证。

| # | 问题 | 根因 | 修复 | 验证 |
|---|---|---|---|---|
| A | **原生 abort 崩溃**：`FORTIFY: pthread_mutex_lock called on a destroyed mutex`（SIGABRT in DefaultDispatch） | `MPVLib` 是进程级单例，`create/init/destroy` 不可重复执行：① setupMPV 移到 IO 线程后与 `FastThumbnails.initialize`（App.onCreate 主线程）及 MPVView surface 回调的初始化窗口竞争；② singleTask Activity 重建时旧实例清理与新实例初始化重叠 | ① setupMPV 回退为**主线程同步**执行（#27 的收益让位于正确性，过程记录在案）；② 新增 `mpvCoreRefCount` 进程级引用计数——仅首个实例 `create`/`destroy` 核心，非 owner 实例只增减计数 | ✅ 真机 `fatal_count: 0`，播放链路完整 |
| B | setContentView 时序 | binding.root inflate 出 MPVView 即 attach window 初始化 VO，核心未就绪时 JNI 属未定义行为 | 保持 setContentView 在 setupMPV 之前 + 引用计数保证核心先就绪 | ✅ 同上 |

**真机回归通过项**（HONOR PNM-AN20 / Android 17）：
- Room 迁移测试 3/3（v5→v9、**v9→v10 新索引**、DAO 读写）
- 播放全链路：URI 解析 → 自动播放列表 → **#44 兜底触发** → 后台服务启动 → 字幕偏好/音轨恢复 → 最近播放保存（元数据完整）
- B5/B6 的 1Hz 循环：通知每秒更新、播放状态每秒轻量更新
- 退出清理：服务随进程退出、无残留、无崩溃

---

## 迭代 15 —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #44 根因 | FILE_LOADED 事件确定性丢失 | **根因：`isExiting` 自锁死**。`PlayerObserver.event()` 无条件 `if (isExiting) return` 拦掉所有事件，而 `isExiting` 唯一由 `MPV_EVENT_PLAYBACK_RESTART` 复位——该事件本身又被同一守卫拦下。一旦退出流程与首次加载交叠，FILE_LOADED 与 PLAYBACK_RESTART 双双丢失且**永不复位**。修复：PLAYBACK_RESTART 作为"退出态反转"信号放行 | ✅ 构建验证；待真机确认 backfill 不再触发 |
| #38 追加 | 系统 UI/Window flags 域 | **评估后决定不拆**：强耦合 Activity 的 `window`/`windowInsetsController`/`pipHelper`，抽出只增参数传递噪音而无收益 | ✅ 已决策 |

---

## 迭代 10–14 —— 已实施（2026-12-08）

| 提交 | # | 项目 | 落地 |
|---|---|---|---|
| `17332f8` | #2 | 凭据入库加密 | `CredentialCrypto`（AndroidKeyStore AES/GCM，每条独立 IV，AEAD 完整性）；boundary 收口在 `NetworkRepository`（写出加密/读入解密）；消除 `NetworkBrowserScreen` 直接注入 DAO 的绕过路径；启动时一次性迁移存量明文（SP 标志位，失败重试）；`androidTest` 8 个用例 |
| `17332f8` | — | 构建图缺陷修复 | 迭代 2 潜伏缺陷：`stageRoomSchemasForAndroidTest` 输出被 lint 的 androidTest model/analyze 任务读取但未声明依赖，Gradle 9 隐式依赖校验在同一次构建里跑 lint+androidTest 时必失败。已补 `dependsOn` |
| `df94863` | #32 | repository 层测试 | Wyzie 8 例（含 **API Key 脱敏**、语言本地过滤、画质加权排序）+ Online ASR 7 例（fail fast、multipart 形状、临时文件清理）；两个仓库的 `BASE_URL` 改为可注入；单测 41→62 |
| `c10415e` | #38a | HTTP Header 构造域 | `HttpHeaderBuilder.kt` + 10 单测（重点是 MPV `http-header-fields` 的逗号转义）；PlayerActivity 改薄委托 |
| `58cb650` | #14 | viewBinding 移除 | `player_layout.xml` 根 ConstraintLayout→FrameLayout + findViewById；移除 `buildFeatures.viewBinding` 与 View 版 constraintlayout。**第一版方案被真机否决**：SurfaceView 构造器强转 AttributeSet 为 XmlBlock.Parser，伪造桩件必崩。真机回归三层叠加正常 |
| `078ace5` | #30 | 启用 R8 混淆 | 移除 `-dontobfuscate`，release APK 117.5→116.66MB；`-whyareyoukeeping` 实证 BouncyCastle（JCE Provider 反射注册）与 SMBJ（库内成员互引）的宽 keep **不可安全收窄**。混淆后 release 包待真机回归 |
| `7a2f13c` | #40/#41/#42/#8 | 里程碑决策材料 | APK 体积实测拆解（lib 94.1MB 占 80.7%）、Top10 原生库用途、`subfont.ttf` 实证结论、四条路线代价对比 |

---

## 迭代 9b —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #32a | repository 层测试基建 + 首批用例 | 新增依赖：`mockwebserver`（与 okhttp 同版本）、`kotlinx-coroutines-test`、`mockito-kotlin`，全部纳入版本目录（消除 `UseTomlInstead` 告警）；`testOptions.unitTests.isReturnDefaultValues = true` 让 `Log.e`/`Uri.encode` 等 stub 方法返回默认值而非抛异常，使 HTTP 契约测试跑在纯 JVM 上；`XunleiSubtitleRepository` 的 `BASE_URL` 改为可注入构造参数（默认值不变，顺带消除硬编码） | ✅ 6/6 通过 |
| #32a 首例 | `XunleiSubtitleRepositoryTest` | 6 个用例覆盖 `search()` 契约：请求 method/path/query、HTTP 非 2xx → failure(带状态码)、api code≠0 → failure、data 空 → failure、非法 JSON → 优雅 failure、成功路径字段映射（simple_name→displayName 优先、languages 首个、空值回退链） | ✅ 0 失败 |
| #38a 顺带 | ObsoleteSdkInt 清理 | 迁出的两处 `SDK_INT >= TIRAMISU` 判断在 minSdk=35 下恒真，简化为直接调用带类型 API，lint 警告 -2 | ✅ |

**测试基建说明（重要）**：
- JVM 单测下 `android.util.Log` / `android.net.Uri.encode` 会抛 "not mocked"，靠 `isReturnDefaultValues` 解决；因此**只能断言服务端契约**（路径、参数名存在性），真实 URL 编码行为需 androidTest 覆盖——已在代码注释标注
- `mockito-kotlin` 用于桩化只在"保存文件"路径才用到的 `Context`/`SubtitlesPreferences`；若 `search()` 将来开始依赖它们，需改用 Robolectric

---

## 迭代 9 —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #38a | 巨型文件拆分（PlayerActivity） | 按"自包含优先"原则完成两域抽取，**3776 → 3514 行（-262）**：<br>① **Intent/URI/文件名解析域** → `PlayerUtils.kt`（8 个顶层函数：`parsePathFromIntent`/`parsePathFromSendIntent`/`getFileNameFromIntent`/`extractFileNameFromUri`/`extractUriFromIntent`/`getDisplayNameFromUri`/`getPlayableUriFromIntent` + 保留 Activity 薄委托），原 1418-1600 行只依赖 Context，零 Activity 字段访问<br>② **MPV 资源同步域** → 新建 [`MpvAssetSyncer.kt`](app/src/main/java/com/viceren/tplayer/ui/player/MpvAssetSyncer.kt)（config/fonts 同步 + 偏好兜底 + 两个大小写不敏感查找，`MpvAssetSyncer.from(context, ...)` 一次性授权 contentResolver/filesDir，之后不持 Activity 引用） | ✅ 构建验证（单测+assemble+lint+androidTest 全过） |

**拆分原则（后续域沿用）**：优先抽"只依赖 Context/Intent、不碰 Activity 字段"的域——这类抽取行为等价、零风险；强耦合域（播放状态持久化、MediaSession、播放列表、MPV 事件 observer）留到各自独立迭代并配真机回归。

**剩余待拆域**（按耦合度从低到高）：`HTTP Header 解析`（1287-1417）< `系统 UI/Window flags`（897-970）< `播放状态保存/恢复`（2277-2563，已用 `playbackStateHandoffScope` 收敛）< `MPV Event Observers`（1619-2563，最大也是最耦合的一域）。

---

## 迭代 8 —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #37c | androidx.preference 移除 | 全工程对该归档库的唯一用法是 `PreferenceManager.getDefaultSharedPreferences`，已由新建 [`DefaultSharedPreferences.kt`](app/src/main/java/com/viceren/tplayer/preferences/preference/DefaultSharedPreferences.kt) 等价替代（文件名 `<packageName>_preferences` + MODE_PRIVATE 完全一致，用户既有偏好零迁移）；3 处调用点切换；`implementation("androidx.preference:preference-ktx:1.2.1")` 移除，**APK 内 preference 条目数实测为 0**；同时消除 lint 基线中 2 条与该库 `@string/copy` 资源冲突的存量告警来源 | ✅ 构建+APK 验证；**偏好数据零迁移待真机确认**（设备离线） |
| #37b | material3 收敛 BOM | **已评估并否决**：改为跟随 BOM 后编译失败——代码使用 material3 `1.5.0-alpha` 独有实验 API（`ExperimentalMaterial3ExpressiveApi` 在稳定版为 internal；`Arrangement.verticalAlignment` 为 alpha 新增）。结论与前提记录在 `libs.versions.toml` 注释，待 material3 1.5.x 稳定后再收敛 | ✅ 已决策（回退 alpha 钉版） |
| #37a | verification-metadata | **已评估并否决（本轮）**：实测 Gradle 的依赖校验是全有或全无——一旦文件存在，每个产物都要命中 sha256 或有可信签名，没有"只校验 JitPack"的模式；且收窄后连 KSP `symbol-processing-aa-embeddable`、IntelliJ 专用 `kotlinx-coroutines-core-jvm-1.8.0-intellij-14` 等特殊坐标都会失败，任何依赖解析路径变动都要重新生成。结论：暂不启用，待 CI 固定依赖锁后再评估 | ✅ 已决策（文件已删除） |

---

## 迭代 7 —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #34（SMB 部分） | SMB 会话池 | 新建 [`NetworkSessionPool.kt`](app/src/main/java/com/viceren/tplayer/ui/browser/networkstreaming/proxy/NetworkSessionPool.kt)：按 connectionId 缓存已认证 SMB 会话（client/connection/session/share），`MAX_ENTRIES=4` + LFU 淘汰 + 10min 空闲 TTL + `sweepIdle()`；`NetworkStreamingProxy.getStreamWithOffsetSMB` 从池取会话（seek 不再重建 TCP+NTLM协商+session setup+connectShare）；读失败 `invalidateShare()` 触发下次重连；代理关闭/播放结束时 `clearAll()` | ✅ 构建验证（FTP 池化暂缓，见下） |
| #34（FTP 部分） | FTP 会话池 | `NetworkSessionPool` 已内置 FTP 长连接 + `setRestartOffset` 复用能力，但代理侧接线涉及多路径尝试/CWD/编码协商，本轮未接；`getStreamWithOffsetFTP` 保持原“每次新建” | ⏸ 待接（需真机验证 REST 复用正确性） |
| #13-A | 双 MediaSession 统一 | Activity 用 framework `MediaSession`、Service 用 `MediaSessionCompat`，两个独立会话 → 锁屏状态与播放器不同源。合并需重安排播放控制回调归属与后台生命周期，属高回归风险项 | ⏸ 待真机回归 |

---

## 迭代 6 —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #33 完整 | SelectionManager 机制 | 新建 `SelectionHandle` 接口（只暴露 `isInSelectionMode/selectedCount/clear()`，**不含任何 Context**）；`SelectionManager` 实现它；`MainScreen` 静态共享字段与 `updateSelectionState()` 参数类型由 `Any?` 改为 `SelectionHandle?`——进程级 object 不再可能持有 SelectionManager 实现（含 Activity Context） | ✅ 构建验证 |

---

## 迭代 5 —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #26 | 切歌全量元数据抽取 | `refreshPlaylistItems` 的 `evictAll()` 全清改为**增量淘汰**（只移除不在新列表中的条目）；`loadPlaylistMetadataAsync` 改为**先筛未命中条目**（已缓存直接跳过）+ `Semaphore(3)` 并发抽取（原是 chunked(5) 串行处理全部条目，数百集列表每次切歌顺序打开数百个文件） | ✅ 构建验证 |
| #27 | setupMPV 主线程 IO | 资源准备（copyAssets + 用户 MPV 目录同步）移入 `lifecycleScope.launch(Dispatchers.IO)`；MPV `initialize()` 与 observer 注册在 IO 完成后回主线程执行；`playFile` 改为 `pendingPlayFileUri` 缓存、由 `onMpvReady()` 消费，保证初始化时序不回退 | ✅ 构建验证（需真机验证播放启动链路） |
| #9 | manifest 收敛 | PlayerActivity 移除 `file://` scheme 与 `tcp`/`udp` scheme（后者不是 intent scheme）；SEND 移除 `image/*`；MediaInfoActivity 移除 `application/*`（防被任意 App 当文件探针）与 `file://` | ✅ 构建验证 |
| #12 | native 符号链 | `ndk.debugSymbolLevel` 由 `none` 改为 `symbol_table`（.symtab 随包，仅增几百 KB）；新增 `exportNativeSymbols` Gradle 任务，用 NDK `llvm-objcopy --only-keep-debug` 为 `libtplayer_llm.so` 分离 `.so.dbg` 到 `build/native-symbols` 供 CI 上传 | ✅ 构建验证（任务需在 CI 接上传步骤） |
| #14 | viewBinding 清理 | **暂缓**：唯一使用点（player_layout.xml）虽简单，但涉及 8 处 binding 引用与 MPVView/ComposeView/AI 字幕面板三层叠加关系，需真机回归画面与交互。安排在设备可用的迭代 | 待回归 |

---

## 迭代 4 —— 已实施（2026-12-08）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #17 | 卡片级偏好订阅泛滥 | `AndroidPreferenceStore` 的 keyFlow 改为 `shareIn`（**全进程仅一个 SharedPreferences 监听器**，原先每个 `collectAsState` 订阅都会 register/unregister 一个）；每个偏好实例缓存一个 `sharedStateFlow()`（WhileSubscribed 5s），所有卡片订阅共享同一条上游；`collectAsState()` 改用它 | ✅ 构建验证 |
| #19 | N+1 查询 + Room 索引 | `PlaybackStateDao.getVideoDataByTitles` + 仓库层 400 条/片 `IN` 查询；`VideoListViewModel.loadPlaybackInfo` 与 `FolderListViewModel.calculateNewVideoCounts` 改批量（先在文件夹间汇总标题再一次查询）；`RecentlyPlayedEntity` 补 filePath/timestamp/playlistId 索引、`PlaylistItemEntity` 补 (playlistId,filePath) 复合索引；**schema 9→10 + MIGRATION_9_10**（CREATE INDEX IF NOT EXISTS） | ✅ 构建验证；真机迁移测试待设备重连 |
| #12 数据层 | WebDavClient Sardine 生命周期 | `OkHttpSardine(HttpClients.default)` 复用进程级 OkHttpClient（原默认构造自建连接池，`disconnect()` 无法释放）；`getFileStream` 复用已连接的实例（原每条流新建一套） | ✅ 构建验证 |
| 数据层小项 | 仓库层健壮性 | PlaylistDao 新增 `appendItems`/`deleteItemsAndTouchPlaylist`/`clearItemsAndTouchPlaylist`/`reorderPlaylistItemsAndTouch` 四个 `@Transaction` 默认方法（position 计算、updatedAt 刷新、写入单事务原子提交，修观察者闪烁 + 并发 position 重复）；RecentlyPlayedDao 新增 `@Transaction upsertRecentlyPlayed`（修读-改写竞态重复行）；Provider 两个缓存改 `ConcurrentHashMap`；两处仓库 Flow 加 `distinctUntilChanged` | ✅ 构建验证 |
| #24 | ON_RESUME 软刷新 | `BaseBrowserViewModel.onScreenResumed()`（默认无操作）+ 两个 ViewModel 软实现（直接 reload，不清缓存/不扫描/无 1.5s 延迟）；ON_RESUME 调用点切换 | ✅ 构建验证 |
| #21 | 控制层重组下沉 | 根层移除 time-pos/precisePosition/preciseDuration/duration 收集，新增 `PlaybackSeekbar` 包装把 24fps 变化限制在进度条自身；GestureHandler 的 pause/duration/time-pos/speed 改为手势 lambda 内直读 MPV 属性 | ✅ 构建验证 |

---

## 迭代 3 / 里程碑（待排期）

### 迭代 3 —— 已实施（2026-12-07）

| # | 项目 | 落地 | 状态 |
|---|---|---|---|
| #44 | FILE_LOADED 丢失兜底 | `onFileLoadRequested()`：每次加载请求 `loadEpoch+1`，事件或兜底命中后记录 `handledLoadEpoch` 防重；400ms/1s/2s/4s 指数轮询，`filename`/`seekable`/`duration` 任一可用即补发 `handleFileLoaded()`；接入 onCreate / onNewIntent / loadPlaylistItem 三个加载点 | ✅ **真机验证通过** |
| #18 | 缩略图缓存串台 | `videoBaseKey` 加入文件身份（MediaStore id / path）+ 磁盘缓存版本号 v2；`loadFromDisk` 按显示目标边长 `inSampleSize` 二分采样（1024px 全解码 4MB → 按需 0.25~1MB） | ✅ 构建验证（缓存 key 变化会一次性重建缩略图缓存，需真机浏览复核） |
| #15 | 搜索防抖 | FileSystemBrowserScreen / FolderListScreen 搜索统一 250ms 防抖 + IO 线程执行 + 直接在 LaunchedEffect 内执行（键变化即取消旧扫描）+ 只接受与当前 query 一致的结果；顺手清理了 FileSystemBrowserScreen 里重复导入的 `kotlinx.coroutines.delay` | ✅ 构建验证 |
| #28 | PlaylistDetail O(n²) | 两处 `allVideos.find{path}` 改 `associateBy { it.path }` 索引 | ✅ 构建验证 |

### 里程碑（待排期）—— 剩余项全量清单

#### A. 高优先级（正确性/体验影响大、成本可控）

| 报告项 | 内容 | 位置 | 要点 | 工作量 |
|---|---|---|---|---|
| #17 | 卡片级偏好订阅泛滥（滚动性能） | `Preference.kt:42`、`VideoCard/FolderCard` | 每个可见 item 自建 `callbackFlow` 注册 6–8 个 SP 监听器（20 item = 160+），滚动时反复注册/注销，任何偏好变更全屏重组。改：偏好模块 `stateIn(appScope)` 单例，屏幕级收集后以普通参数下传 | 1–2 天 | ✅ 迭代 4 完成 |
| #19 | N+1 查询 + Room 索引 | `FolderListViewModel/VideoListViewModel`、`RecentlyPlayedEntity` | 500 视频文件夹 = 500 次单条 Room 往返；`filePath`/`timestamp` 查询全表扫。DAO 加 `IN (:titles)` 批查 + 索引（随 schema 10 迁移，带 MigrationTestHelper 用例） | 1–2 天 | ✅ 迭代 4 完成 |
| #21 | PlayerControls 根层高频流重组 | `PlayerControls.kt:191`、`GestureHandler.kt:89` | 根组合直接收集 `time-pos` 等（每秒 ~24 次重组整段控件树）。`precisePosition` 下沉到 `SeekbarWithTimers`，手势位置改 `pointerInput` 内直读 | 1.5 天 | ✅ 迭代 4 完成 |
| #24 | ON_RESUME “硬刷新” | `FileSystemBrowserViewModel.kt:171` | 每次从播放器返回：清全部缓存 + 全盘媒体扫描 + 固定 1500ms 延迟 → 列表空白闪烁。区分软恢复与下拉刷新 | 0.5 天 | ✅ 迭代 4 完成 |
| #2 完整 | 凭据入库加密 | `NetworkConnection`（Room 明文） | 导出已在迭代 1 修复，DB 内口令仍明文。EncryptedSharedPreferences/KeyStore 包装后入库 + 一次数据兼容迁移（与 #19 的 schema 10 合并做） | 1–2 天 | 待做（#19 迁移已就位，加密可在 schema 11 单独做） |
| #12 数据层 | WebDavClient Sardine 生命周期失管 | `WebDavClient.kt:47` | 每条流新建 `OkHttpSardine`（独立连接池/线程池），`disconnect()` 不关闭。改用项目统一 `HttpClients` + Basic 拦截器 | 0.5 天 | ✅ 迭代 4 完成 |
| 数据层小项合集 | 仓库层健壮性 | `PlaylistRepository`、`RecentlyPlayedRepositoryImpl`、`NetworkRepository` | 播放列表写入非事务（观察者闪烁、并发 position 重复）；读-改写竞态包 `withTransaction`；两处 `mutableMapOf` 改 `ConcurrentHashMap`；仓库层 Flow 统一 `distinctUntilChanged()` | 合计 1 天 | ✅ 迭代 4 完成 |

#### B. 中优先级（网络/播放体验，多需真机）

| 报告项 | 内容 | 要点 | 工作量 |
|---|---|---|---|
| #34/#35/#4-C | SMB/FTP 连接池 + 双 MediaSession | SMB 会话池（LFU+空闲超时）、FTP `setRestartOffset` 复用（seek 卡顿主因）；MediaSession 统一由 Service 唯一持有（锁屏状态曾不同源） | 连接池 2 天 + Session 1 天，均需真机 |
| #26 | 切歌全量元数据抽取 | `PlayerViewModel.kt:2002`：每次切歌对全播放列表逐项 `MediaMetadataRetriever` 开文件。改懒加载（可见项触发）+ `evictAll` 增量淘汰 | 1 天 | ✅ 迭代 5 完成
| #27 | setupMPV 主线程 IO | `PlayerActivity.kt:916`：onCreate 同步 copyAssets + SAF 字体遍历（大字体目录 ANR 风险）。移 IO + 版本号增量同步，完成后再 `initialize()` | 1 天 | ✅ 迭代 5 完成
| #33 完整 | SelectionManager 机制 | 当前只清引用；改 `SelectionHandle` 接口 + 屏幕级 onDispose 两级清理 | 1 天 | ✅ 迭代 6 完成
| #44 根因 | FILE_LOADED 事件为何丢失 | 兜底已上线，但根因未定位（疑似 observer 注册与 mpv 就绪竞态）。修根因后可移除轮询兜底 | 0.5 天 + 真机 |
| #9 收尾 | manifest 收敛 | 删 `file://`、`tcp/udp` scheme 导出；`MediaInfoActivity` 的 `application/*` 改具体 mime（防任意 App 拿它当文件探针）。需回归分享/打开链路 | 0.5–1 天 | ✅ 迭代 5 完成
| #12 构建 | native 符号链 | mapping.txt 已上传；自研 `libtplayer_llm.so`/sherpa JNI 的 `.so.dbg` 分离上传（release `debugSymbolLevel=none` 不生成，需调整策略） | 0.5 天 | ✅ 迭代 5 完成
| #14 构建 | viewBinding 清理 | 仅为 `player_layout.xml` 一个布局而开（含 View 版 constraintlayout 依赖链）。改纯 Compose 后移除 | 0.5 天 + 回归 | ⏸ 暂缓（需真机回归）
| #8 收尾 | cleartext 收敛 | 全局 HTTP + 信任用户 CA 收敛为 domain-config；**需产品决策**（NAS 明文兼容），方案已写在 `network_security_config.xml` 注释 | 待决策 |

#### C. 质量/构建（多需回归）

| 报告项 | 内容 | 要点 | 工作量 |
|---|---|---|---|
| #30 完整 | R8 规则收窄 | 移除 `-dontobfuscate`；JNI 触面 `-keepnames` 精确化；BouncyCastle/SMBJ 逐条 `-whyareyoukeeping`。**需真机回归**：sherpa-onnx、llama.cpp、kotlinx.serialization 全路径 | 1–2 天 |
| #32 后续 | repository 层测试 | MockWebServer 覆盖 OkHttp 仓库；内存 SMB 假服务覆盖 SmbClient；`connectedStandardDebugAndroidTest` 接入设备轮 | 2 天 |
| #37 | 依赖治理 | JitPack 依赖启用 `verification-metadata.xml`；`androidx.preference` 已归档（评估迁移自有 `PreferenceStore`）；material3 `1.5.0-alpha15` 收敛到 BOM | 1–2 天 |
| #43 | lint 基线清零 | 437 条存量（实测已有 63–74 条“已不在项目中找到”= 基线 stale）。先 `updateLintBaseline` 重建，再按 `ObsoleteSdkInt`(~200)/`UnusedResources`(~200)/`DefaultLocale` 批量清理 | 分批 |

#### D. 里程碑级（大型，独立规划）

| 报告项 | 内容 | 要点 | 工作量 |
|---|---|---|---|
| #38 | 巨型文件拆分 | PlayerActivity 按域拆；`PlayerViewModel`；`VideoCard` grid/list 双份重复实现抽公共子组件 | 见下方拆分进度 |
| #40 | 原生库按需分发 | 见下方「#40 体积决策材料」 | 大 |
| #41 | 启动性能 | 见下方「#41 决策材料」 | 大/中 |
| #42 | SAF 迁移 | 见下方「#42 决策材料」 | 中 |
| #8 收尾 | cleartext 收敛 | 见下方「#8 决策材料」 | 待产品决策 |

---

### #43 lint 基线实测（2026-12-09，替代原估计值）

**当前状态**：`lint-baseline.xml` 共 **437 条**，实际生效过滤 **22 errors + 337 warnings + 9 hints**。

**Stale 条目（已不在项目中找到）：69 条 / 437 = 15.8%**

| 类型 | stale 数 | 说明 |
|---|---|---|
| `UnusedResources` | **53** | 资源已被删/改名但基线条目残留（占比最高） |
| `FrequentlyChangingValue` | 10 | Compose 重构后该检查不再触发 |
| `PrivateResource` | 2 | |
| `ObsoleteSdkInt` | 2 | |
| `GradleDependency` | 1 | 版本升级后条目失效 |
| `UseTomlInstead` | 1 | 改用版本目录后失效 |

**生效条目的 Top 类型**：

| 类型 | 数量 | 清理难度 |
|---|---|---|
| `UnusedResources` | 202 | **低**（多数可安全删除资源；但要区分"真没用"与"动态引用"） |
| `ObsoleteSdkInt` | 52 | **低**（minSdk=35 后大量 SDK_INT 判断恒真，可机械删除） |
| `UseKtx` | 40 | **低**（换成 KTX 扩展，IDE 可自动修复） |
| `LocalContextGetResourceValueCall` | 21 | 中（迭代 1 已修 13 项，剩余需改 compose 替代 API） |
| `DefaultLocale` | 18 | 低（`Locale.getDefault()` → `Locale.US`/`Locale.getDefault(Locale.Category.DISPLAY)`） |
| `GradleDependency`/`NewerVersionAvailable`/`UseTomlInstead` | 30 | **需依赖升级决策**（与 #37 联动） |
| `ModifierParameter`/`FrequentlyChangingValue`/`AutoboxingStateCreation` | 32 | 中（Compose 性能语义，逐处判断） |

**执行进度**（2026-12-09）：

| 批次 | 状态 |
|---|---|
| 1. `updateLintBaseline` 重建 | ✅ 437 → 358；连带**清零 21 个 `LocalContextGetResourceValueCall` Error**（stale 基线掩盖的系统性错误簇） |
| 2. `ObsoleteSdkInt` 52 条 | ✅ **已清零（52 → 1）**：三批共清理 **31 处**，剩余 1 处为 lint 建议不可行（详见下） |
| 3. `DefaultLocale` 18 条 | ✅ **修 4 处真实 bug**，其余经评估为"有意本地化"保留（详见下） |
| 4. `UseKtx` 38 条 | ✅ 34 `toUri` + 6 `edit{}` + 1 `toColorInt`；显式声明 core-ktx（此前靠传递依赖） |
| 5. `UnusedResources` 202 条 | ✅ **清零（150 → 0）**：删 149 string + 1 plurals（默认+中文，共 -2086 行）；删前排除动态引用，删后由 lint 抓出一处中文区遗漏的 plurals（真崩溃点） |
| 6. 依赖类 30 条 | 🔶 第 1 批：版本目录归零 UseTomlInstead + patch/测试依赖升级（Room/Koin BOM/test/constraintlayout/org.json）。**大版本与语言/构建基建升级刻意不动**（Kotlin 2.5、AGP 9.5、compose-bom、core-ktx、okhttp、mockito-kotlin 6.x 等，理由见提交 2e96e2a） |
| 7. Compose 语义类 32 条 | ✅ **已清零（基线 84→46，共 12 轮见下）**：`ModifierParameter`(13) `AutoboxingStateCreation`(9) `AutoboxingStateValueProperty`(5) `ConfigurationScreenWidthHeight`(7) `PluralsCandidate`(7) `ComposableNaming`(1) `TypographyDashes`(1) `NonObservableLocale`(1) `ConstantLocale`(1) `InflateParams`(1) `UseKtx`(1) |

**第 5–12 批明细（基线 84 → 46）：**

| 提交 | 项目 | 要点 |
|---|---|---|
| `ef5da79` | 崩溃处理器 + 装箱 | `GlobalExceptionHandler` 修两个真实缺陷（`exitProcess(0)` 把崩溃伪装成正常退出；不链接默认 handler 导致无声消失）；`AutoboxingStateCreation` 修 8 处热路径数值 state |
| `2e96e2a` | 依赖治理第 1 批 | `UseTomlInstead` 清零（6 处硬编码坐标入目录）；Room/Koin BOM/test/constraintlayout/org.json 升级 |
| `27f9a1f` | `ModifierParameter` 清零 13 处 | 9 个文件，modifier 移到第一个可选参数位；确认全用命名参数故零行为影响 |
| `4be231b` | `ConfigurationScreenWidthHeight` 清零 7 处 | 真实多窗口 bug 类：屏幕尺寸 vs 窗口尺寸；顺带修 5 处 `AutoboxingStateValueProperty`（`.value`→`.intValue`） |
| `a77852a` | `PluralsCandidate` 清零 7 处 | string+%d → plurals，修英文下 "1 subtitles" 复数错误；中文同步 |
| `f1370e0` | 零星 5 项 | `InflateParams`/`ConstantLocale`(真 bug)/`ComposableNaming`/`AutoboxingStateCreation`/`UseKtx` + `TypographyDashes` |
| `d791d4d` | `NonObservableLocale` | 上一条改法的收尾：locale 改走 `LocalConfiguration`（CompositionLocal） |

**当前基线 40 条 = 全部为"经评估后刻意保留"**：

| 类别 | 数量 | 保留理由 |
|---|---|---|
| `DefaultLocale` | 15 | 用户可见展示（日期 `MMM dd`、时长、文件大小、`lowercase` 排序）——**有意本地化**，改成 `Locale.US` 反而是 bug |
| `GradleDependency`(10) + `NewerVersionAvailable`(5) + `AndroidGradlePluginVersion`(1) | 16 | 需联网回归或整包语言版本升级（Kotlin 2.5、AGP 9.5、compose-bom、core-ktx、okhttp、mockito-kotlin 6.x 等），逐项理由见 `2e96e2a` |
| `TrustAllX509TrustManager` ×2 | 2 | 第三方：BouncyCastle 内部 `org.bouncycastle.est.jcajce.JcaJceUtils$1/$2`，本源码对 `org.bouncycastle` 引用数为 0；该库无法移除（JCE Provider 反射注册）。**不全局抑制**——会掩盖将来自己代码里的真问题 |
| `InsecureBaseConfiguration` / `AcceptsUserCertificates` | 2 | 产品决策：SMB/FTP 明文流与 NAS 自签名证书必需 |
| `SelectedPhotoAccess` | 1 | Android 14+ 部分照片访问是功能取舍，非缺陷 |
| `ObsoleteSdkInt` | 1 | `res/mipmap-anydpi-v26`：lint 建议的改法实测会让 AAPT2 报 `mipmap/ic_launcher not found`（自适应图标的 `-v26` 限定符不能仅凭 minSdk>=26 删除） |
| `AppLinkWarning` / `AppBundleLocaleChanges` / `ChromeOsAbiSupport` | 3 | 分别是 AppLink 校验已主动关闭、动态语言切换与 bundle 分发、arm64-only 的有意取舍 |

---

## 迭代 57-64 汇总（死代码清理 / CI 流程重建 / compose 混装致命修复）

**本轮最贵的发现：一个本地全绿、真机 3 秒崩溃的依赖混装 bug。**

### 阶段 A：死代码扫描（迭代 57）

三类扫描，只有一类有产出：

| 扫描项 | 结果 |
|---|---|
| 私有函数从未调用 | 13 候选 → **删 3 个**（51 行）：`seekToWithText`/`seekByWithText`/`createVideoFromFileWithMetadata` |
| 死参数 | 三版扫描器收敛 484→3→**0**（全是误报；可靠判定需 Kotlin parser，文本正则会一直漏） |
| 注释掉的代码 | 41 处 → **0**（全为分节标题/算法步骤注释，本项目注释纪律好） |

保留 11 个 `Preview*`：Compose preview 被 IDE 调用而非代码调用，grep 不到调用点。

### 阶段 B：CI 流程按所有者要求重建（迭代 58-62）

确立三条规则并落地：

1. **APK 一律走 CI 构建并下载**，不在本地构建 APK → 新增 `.github/workflows/build-apk.yml`
2. **产物只保留最新**：artifact 固定名 `tplayer-debug`（upload-artifact@v4 同名即覆盖）
3. **产物只保留一天**：`retention-days: 1` 省 Actions 存储配额
4. **推送需所有者明确指令**（写进 BUILD.md §3.0）

CI 首次运行即失败，且 jobs 列表为空——`failure + jobs 空 = workflow 语法错误`
（不是构建失败）。根因是我写的 `name: Sanity: unit tests` 裸冒号被 YAML
当成嵌套 mapping。已修并写进排查手册。

**顺带修正了两个此前的错误归因**：
- `mergeStandardDebugAndroidTestAssets` "文件被占用"：实为运行 9 小时的
  陈旧 Gradle daemon 持有资源，杀掉即恢复。此前迭代 21/24/41 三次都
  误改为构建配置。
- lint 基线漏过滤：把坐标移进 `versions.toml` 后，警告改报在 toml 上，
  基线条目的 file path 失效 → 冒出"新"告警。

### 阶段 C：compose 依赖混装（迭代 63）——本轮最贵的教训

**本地 240 单测 + lint + 编译 + release 构建全绿，装机 3 秒崩溃**：

```
java.lang.NoSuchMethodError: No virtual method getPan()I in class
androidx/compose/ui/input/pointer/PointerEventType$Companion
	  at androidx.compose.foundation.gestures.ScrollableNode.onPointerEvent
```

根因链：`material3` 钉在 `1.5.0-alpha15`（因代码用了 Expressive 的
alpha-only API）→ 该 alpha 版**自身依赖元数据不同步**：pom 声明
foundation/animation `1.11.0-alpha06`，却用 Gradle constraint 要求
ui `1.11.0-rc01` → APK 里两个档位混装 → 调用链断裂。

BOM（2026.03.00）声明的是 1.10.5，与两者都不同，所以 BOM 没能兜住。

**修复**：显式为 foundation/animation 声明 `1.11.0-rc01`，全部收敛到同一档。

**这条教训的方法论价值**：

> **依赖一致性属于"编译期不报、运行时才炸"的问题。** 编译期 API 兼容，
> 单测和 lint 都在编译期，所以全绿也不能说明依赖没问题。只有装机真跑
> 才能发现。这正是"APK 走 CI + 下载 + 真机验证"流程存在的理由——
> 该流程在上线第一天就抓出了一个能让所有人必崩的 bug。

诊断三步法已写进 BUILD.md §5.2：读 APK 内 `META-INF/*.version` 拿真实版本
→ 查 `dependencies` 输出里谁提升的（认准 `(c)` = constraint）→ 对照 BOM pom。

### 阶段 D：真机验证标准流程（迭代 64）

BUILD.md §4 固化了"下载→卸载→装机→三连授权（含 `MANAGE_EXTERNAL_STORAGE`）→
启动→**必须触摸滚动**→logcat 查崩溃→uiautomator dump 查显示"。

两个易踩点：纯 `am start` 触发不了手势路径；漏给
`MANAGE_EXTERNAL_STORAGE` 会停在权限页，容易被误判为"启动失败"。

### 累计

| 指标 | 值 |
|---|---|
| lint 基线 | **33 条**（437→33，-92.4%） |
| 单测 | **240 个**（105→240，+135） |
| 提交 | **124 个**（91→124，全部已推送） |
| 真机验证覆盖 | compose 混装（已修）、FormatUtils 显示格式（`1.0 GB` 正确）、播放器启动 |

**仍未闭环**：修好后的 CI APK（ci_apk2）已下载但**尚未装机验证**——
设备当前离线。下次设备回来后按 BUILD.md §4 走一遍即可闭环。

---

**用一个"零依赖可测函数"扫描器**（签名参数全是 String/Int/Long/集合等原始类型，
且函数体 >=25 行，同时排除已有测试的类），发现四个**早就可以测、却一直没测**
的纯逻辑。这类"可测性已具备、测试债未还"的目标，是零重构风险的最高性价比：
零改动生产代码（最多只把内联块抽成函数），收益是实打实的回归保护。

| 目标 | 处理 | 单测 |
|---|---|---|
| `M3UParser.parseContent`（113 行，纯 String→String） | 零重构，纯补测试 | **23** |
| `MediaInfoParser.parse`（141 行，纯 String→Object） | 零重构，纯补测试 + 修 KDoc 不实声明 | **20** |
| `sanitizeJsonString`（45 行状态机） | 零重构，纯补测试 | **11** |
| `LibavAudioExtractor.tracks()` 的内联映射 | 抽出 `trackInfoFromRaw` 顶层函数（防 JNI 越界） | **7** |

**依赖治理第 4 批**：navigation3 1.0.1→1.2.2、core-ktx 1.17.0→1.19.1、
okhttp 5.3.2→5.5.1。compose-bom 2026.03→2026.12 **实测失败已回滚**
（`ExposedDropdownMenu` 等 API 解析失败，根因是 material3 被钉在
1.5.0-alpha15 而 BOM 管理的版本与之冲突）。这正面验证了「compose-bom
升级需先解绑 material3」的判断，并留下具体错误信息。

另探测 material3 1.5.0-alpha15 → 1.5.0 稳定版：20 个错误/6 文件，
`ExposedDropdownMenu` 改名、`Slider` 签名变化。**评估为需独立任务**
（改 UI 组件调用方式，风险面与纯逻辑/依赖版本不同类），未在清理流程里夹带。

**四条"写断言前先看实际值"的实证（一条纪律的四次缴费）**：
1. M3UParser：`replaceFirstChar` 只动首字符 → 后续大写保留
2. MediaInfoParser：`_`/`-` 替换不动大小写；裸 URL 的 title 取 basename
3. MediaInfoParser：KDoc 声称支持 `#05`，实现只用于剔除不提取
4. sanitizeJsonString：猜 `\u` 双写猜错 4 次，\
**最后靠 println 打实际值才一次写对**（len 8→8 恒等）

第 4 条之后这条纪律才真正内化。以后写涉及转义/边界字符的断言，
先 probe 再写。

**累计**：lint 基线 **437 → 33**（-92.4%，剩余全为有据可查的保留项）；
单测 **105 → 240**（+135，全部 JVM 单测）；提交 **91 → 114**。

---

**用一个"实现骨架哈希"扫描器找重复**（按括号配平取函数体 → 归一化标识符 → 哈希），
命中并处理三组，另有多组经判定**应保留分开**：

| 重复 | 处数 | 处理 |
|---|---|---|
| `getMimeType` | 3（Ftp/Smb/WebDav 各一份，字节级相同） | ✅ 合并为 `PlayerUtils.videoMimeType`，三处委托 |
| `videoDisplaySize` | 2（GestureHandler 内，字节级相同） | ✅ 合并为 `PlayerUtils.videoDisplaySize`（改为传 viewWidth/viewHeight/videoAspect 的纯函数） |
| `shouldSkipNetwork*Autoload` | 2（AudioOps / SubtitleOps，字节级相同） | ✅ 合并为 `PlayerUtils.shouldSkipNetworkAutoload`，内部复用 `isM3uUri` |

**判定为"应保留分开"的**（对称 API，硬合并需传 flag 反而降可读性）：
`findSubdirCaseInsensitive`/`findFileCaseInsensitive`（isDirectory vs isFile）、
两个 ViewModel `factory`（各绑定自己的 VM 类型，合并需泛型反射）、
`toggleMirroring`/`toggleVerticalFlip`、`setLoopA`/`setLoopB`、
`frameStepForward`/`Backward`、`handleLeft/Right/Center`+Tap、
`downloadXunleiSubtitle`/`downloadSubtitle`、`hideControls`/`autoHideControls`。

**两次"合并引入回退、被测试当场抓住"（本轮最重要的经验）**：
1. `shouldSkipNetworkAutoload`：原实现先 `lowercase` 再比 `== "network stream"`，
   我直接比原名 → `"NETWORK STREAM"` 不再算占位符。
2. `videoMimeType`：原实现 `substringAfterLast('.')` 遇到 `live.ts?token=x`
   取到 `ts?token=x` → null。这次是**有意修复**（strip `?`/`#`），已在 KDoc 注明。

由此新增一类测试：**等价性对照**——把原实现原样抄进测试做
`legacyShouldSkip`，用 187 种输入组合逐一 assert 新旧一致。它证明的是
"没有未预期的行为变化"，比人工列边界断言强得多。后续合并重复代码
都应优先采用这种安全网。

**另修两个自己引入的回归**：
- lint 基线漏过滤：把坐标移进 `libs.versions.toml` 后，`GradleDependency`
  警告改报在 toml 上，基线条目的 file path 失效 → 冒出 2 个"新"告警。
  重建基线吸收。**教训：移动声明位置会让基线的 file path 失效**，
  这是 stale 基线问题的另一个面目。
- 构建故障归因错误（迭代 21/24/41 都误判过）：`mergeStandardDebugAndroidTestAssets`
  反复报"另一个程序正在使用此文件"，本轮一度改构建配置又回滚。最终证据：
  两个相关文件都能被独占打开（未锁）、`--rerun-tasks`/`--stop`/删 intermediates
  均无效，而 ps 显示一个跑了 4 小时、cpu=14408s 的**陈旧 daemon**；
  `Stop-Process` 杀掉后立刻成功。**遇到它先查 `Get-Process java` 的 start time
  与 cpu，杀掉长时间运行的 daemon 再试，而不是改构建配置。**

**依赖治理第 3 批**：AGP 9.1.0→9.1.1（patch）、appcompat/media 1.7.1→1.8.0、
material-views 1.13.0→1.14.0。升级前均用 `Invoke-WebRequest` 核实版本存在。
另确认 `runtime-saveable` 的硬编码版本无法去掉——compose-bom（2026.03.00 与
2026.12.00）的 POM 都不管理该 artifact。

**累计**：lint 基线 **437 → 37**（-91.5%）；单测 **105 → 179**（+74）；
提交 **91 → 108**。

---

| 迭代 | 内容 | 收益 |
|---|---|---|
| 43 | `utils/FormatUtils.kt` 新建 | 合并 7 处 `formatFileSize` + 6 处 `formatDuration` + 7 处 `formatResolution`；**修掉原实现的竖屏分辨率误判** |
| 44-46 | 调用点迁移 | 11 处改为委托，7 处差异化实现有意保留（风格是 UI 设计，已逐处注明理由）；`FINE` 补 144p 档 |
| 47 | 播放状态域纯逻辑 | `calculateSavePosition` / `isMarkedWatched` 抽出 + 14 单测（固定"偏好关闭保留旧值""距结尾 1 秒算看完""看过永不回退"等边界） |
| 48 | 依赖治理第 2 批 | reorderable 3.1.0 / immutable-collections 0.5.2 / serialization-json 1.13.0；升级前先联网核实版本存在 |

**单测 105 → 161**（+56，全部 JVM 单测，无 androidTest 依赖）。

**#38 PlayerActivity 拆分的最终结论**：五个域中三个已抽出（Intent/URI 解析、
MPV 资源同步、HTTP Header），两个经评估**不整域外移**（MPV Event Observers
引用 22 个 Activity 字段、系统 UI flags 强耦合 window）——但改为按
"抽纯逻辑 + 补单测"的方式持续推进：本轮新增 `resolveFilePathForHistory`、
`isM3uUri`、`calculateSavePosition`、`isMarkedWatched`、`FormatUtils` 三个
函数共 6 个可测单元，PlayerActivity 行数下降且测试覆盖率上升。
| 6. 依赖类 30 条 | 待做（与 #37 联动） |
| 7. Compose 语义类 32 条 | 待做 |

**两批已清理（共 31 处，minSdk=35 后 O/N/Q/R/S/TIRAMISU 均恒真）：**

`UpdateFeature.getDeviceArchitecture`、`PermissionUtils`（6 处）、`MediaPlaybackService`（3）、`CopyPasteOps`（3）、`MPVPipHelper`（2）、`VideoScanUtils`、`SubtitleExportStore`、`PermissionDeniedState`、`MediaInfoActivity`、`ThumbnailRepository`、`Theme`、`AiSubtitleDialog`、`AiSubtitleService`、`DecoderPreferencesScreen`、`FrameNavigationSheet`、`PlaylistSheet`（2）、`PlayerViewModel`、`PlayerActivity`（2）、`AndroidManifest.tools:targetApi`、`@RequiresApi(P)` ×13。

**清理方式**：多为 `if (SDK_INT >= X) { A } else { B }`，改法是**保留 then、删 else 与判断**。清理中发现并修正三处真实缺陷：
- `PermissionUtils.handleStoragePermission` 有 `if (SDK_INT >= R) {...} else if (SDK_INT >= R && ...)` 的不可达分支（复制粘贴痕迹）
- `MediaPlaybackService` 两处 `stopForeground` 的 else 删除时连带吃掉紧随的 `} catch`（已恢复）
- `FrameNavigationSheet`/`PlayerViewModel`/`PlaylistSheet` 删 else 后 then 体需整体减 2 空格缩进，否则触发 `SuspiciousIndentation`

**剩余 ObsoleteSdkInt（1 处，已知无法按 lint 建议化解）：**

| 文件 | 位置 | 内容 |
|---|---|---|
| `AndroidManifest.xml` | `res/mipmap-anydpi-v26/` | lint 建议合并到 `mipmap-anydpi` |

⚠️ **这条 lint 建议已实测不可行（重要教训）**：按建议把 `mipmap-anydpi-v26` 改名为 `mipmap-anydpi` 后，AAPT2 直接报
`resource mipmap/ic_launcher not found`（manifest 的 `android:icon` 与 `R.mipmap.ic_launcher` 双双失效），构建中断。
已用 `git mv` 回滚并验证构建恢复。

结论：**自适应图标（`<adaptive-icon>`）文件夹的 `-v26` 限定符不能仅凭 minSdk>=26 就删除**——
lint 的 "unnecessary version qualifier" 提示对含 `<adaptive-icon>` 的 mipmap 目录不适用。
该条留在基线中，共 1 处。

---

**`DefaultLocale` 清理（#43 第 3 步）：不是全部改成 `Locale.US`，而是先分类。**

lint 的 `DefaultLocale` 把两类情况混在一起报告，一刀切全改会引入真实的 bug 或破坏本地化。

**（a）真实 bug：文件名/存储键生成用 `Locale.getDefault()`** —— 已修 4 处，全部改为 `Locale.US`：

| 文件 | 原代码 | 后果 |
|---|---|---|
| `preferences/SettingsManager.kt` | `SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())`（×3：备份文件名、XML 导出日期属性、`getDefaultExportFilename`） | 波斯/阿拉伯/印度等 locale 用本地数字（`۱۲۳`/`١٢٣`）格式化日期 → 生成**非 ASCII 文件名**，SAF `createFile` 与后续按路径查找/分享失败；XML 属性也可能因此无法被导入方原样解析 |
| `ui/player/PlayerViewModel.kt` | 同上（截图文件名 `mpv_snapshot_...png`） | 同上 |
| `controls/.../FrameNavigationSheet.kt` | 同上（截图文件名，含用户模板） | 同上 |

**（b）有意本地化：用户可见展示，保留 `Locale.getDefault()`** —— 不改，改了才是 bug：

| 类别 | 例子 |
|---|---|
| 用户可见日期（含月份名，本就该本地化） | `FolderCard`/`VideoCard`/`AddToPlaylistDialog`/`NetworkVideoCard` 的 `SimpleDateFormat("MMM dd, yyyy", ...)` |
| 时长/文件大小展示 | `MediaFileRepository`/`VideoScanUtils` 的 `%d:%02d:%02d`、`%.1f %s` |
| 大小写/排序（遵循当前 locale） | `AudioOps`/`SubtitleOps`/`FolderViewScanner`/`TreeViewScanner`/`VideoScanUtils` 的 `lowercase(Locale.getDefault())`、`sortedBy` |
| 已正确的显式 `Locale.US` | `AiSubtitleTranscriber`/`SubtitleTranslationManager` 的 SRT/ASS 时间戳（SRT 规范要求 ASCII 数字）、`FrameNavigationSheet` 的播放时长、`DebugOverlay` 的 fps/缩放倍率 |

**判断准则**：写进**文件名 / 存储键 / 协议格式**（SRT、XSPF、MediaStore 属性）的 → 必须 `Locale.US`；
显示给用户看的 → 保持 `Locale.getDefault()`。

**（c）纯展示但未声明 locale**：`String.format("%.2f", ...)` 等（UI 标签、缩放倍率）不再一一补 locale——
它们只在 Composables 里格式化，随 UI 语言走是可接受的，且补齐会牵涉 20+ 处且无用户可见收益；如后续发现某处会写入文件再单独处理。

---

---

### #38 拆分进度

| 域 | 状态 |
|---|---|
| Intent/URI/文件名解析（原 1418–1600） | ✅ 迭代 9b → `PlayerUtils.kt` 8 个顶层函数 |
| MPV 资源同步 config/fonts（原 1115–1240） | ✅ 迭代 9b → `MpvAssetSyncer.kt` |
| HTTP Header 构造（原 1250–1320） | ✅ 迭代 12 → `HttpHeaderBuilder.kt` + 10 单测 |
| viewBinding / View constraintlayout | ✅ 迭代 13 移除（真机回归通过） |
| 系统 UI / Window flags（897–970） | **经评估不拆**：强耦合 Activity 的 `window`/`windowInsetsController`/`pipHelper`，抽出只增参数传递噪音而无收益 |
| 播放状态保存/恢复（2277–2563） | 待拆。引用 5 类偏好 + `playbackStateRepository` + 6x `mpv`/`player` + 6x `viewModel`；已用 `playbackStateHandoffScope` 收敛落库路径 |
| MPV Event Observers（1373–2317，944 行） | **经评估不拆**：实测引用 **22 个 Activity 字段**（`mpv` 71 次、`fileName` 33 次、`viewModel` 20 次、`subtitlesPreferences` 21 次、`intent` 22 次…），横跨播放状态/字幕/音轨/网络/UI。这不是"可抽出的域"，而是 Activity 的主逻辑本体——硬抽只会造出需要传 22 个参数的助手类，比现状更糟。若要继续缩减行数，唯一有效方向是**按功能切成多个 Fragment/子屏幕**或把 `handleFileLoaded` 等大方法内部再分块，而非整域外移 |
| 播放列表管理（3046–3599） | 待拆。`playlist` 58 次、`playlistIndex` 26 次，同样是高耦合域 |

累计 **3776 → 3613 行**。

---

### #40 体积决策材料（release APK 实测 116.66MB）

| 分类 | 大小 | 占比 |
|---|---|---|
| `lib/arm64-v8a/*.so`（25 个） | **94.10 MB** | 80.7% |
| `assets/*`（106 个） | **15.78 MB** | 13.5% |
| `classes*.dex` | 11.16 MB | 9.6% |
| `res/`（618 个） | 0.47 MB | 0.4% |
| META-INF | 0.07 MB | — |

**原生库 Top10：**

| 大小 | 库 | 用途 |
|---|---|---|
| 20.68 MB | `libonnxruntime.so` | AI 字幕（ASR 语言识别 / 翻译） |
| 15.60 MB | `libtranslate_jni.so` | GGUF 神经翻译 |
| 11.60 MB | `libavcodec.so` | 播放解码 |
| 11.53 MB | `libmpv.so` | 播放器核心 |
| 7.60 MB | `libmediainfo.so` | 音轨/字幕探测 |
| 4.49 MB | `libsherpa-onnx-jni.so` | 本地 ASR 引擎 |
| 4.20 MB | `libsherpa-onnx-c-api.so` | 本地 ASR 引擎 |
| 4.07 MB | `libavfilter.so` | 滤镜 |
| 3.35 MB | `libllama.so` | GGUF 翻译推理 |
| 2.75 MB | `libavformat.so` | 解封装 |

**assets Top3：** `subfont.ttf` **14.02 MB**、`silero_vad.onnx` 0.61MB、`tflite_langid.tflite.jpg` 0.30MB

**关键实证**：`subfont.ttf` 在源码中零引用，但 **`Utils.copyAssets`（mpv-android AAR）每次冷启动都会把它与 `cacert.pem` 一起拷进 filesDir**，作为 libass 字幕渲染的回退字体——功能必需、不可删；副作用是每次冷启动 14MB 写入，可优化为"首次渲染字幕时再拷"。

**决策建议（需拍板）**：
1. **AI 库按需分发**：onnxruntime(20.7) + translate_jni(15.6) + sherpa(8.7) + llama(3.4) = **48.4MB**，仅"AI 字幕/翻译"在用。迁 Play Asset Delivery 可把基础包降到 ~68MB。
2. 代价：首次开启 AI 功能要等下载；无网场景不可用；需处理下载失败与版本兼容。
3. 替代（成本低得多）：**基础 APK + 模型/引擎按需下载**（在线模型本就是下载模式，扩展到 so）——不必拆分原生库。

---

### #30 R8/资源收窄的最终结论（2026-12-09 补记，静态分析已完成）

**结论：R8 已开启全量混淆与资源收缩，进一步"手工收窄"已无空间。**

三项前期结论（均以 `-whyareyoukeeping` R8 诊断输出为据，不再重复论证）：

1. **`-dontobfuscate` 已移除**（迭代 20 区间），R8 全量混淆生效——这也是 lint 基线里 `ObsoleteSdkInt`/`UnusedResources` 之外体积项的主要来源之一。
2. **BouncyCastle / SMBJ 无法手工收窄**：前者被 JCE Provider 的反射注册 + 内部交叉引用保住；后者被 `SmbConfig.Builder` / `SMBSessionBuilder.BuilderContext` 等内部成员引用保住。二者都是"看似全包 keep 实为必须"——现场验证方式是删一条 keep 观察哪个用例挂，而非凭包名猜。
3. **其余 keep 规则均服务于 JNI 边界**（`is.xyz.mpv.**`、`net.mediaarea.mediainfo.lib.**`、sherpa-onnx、`LlamaNative`、mpv repository ai 包）——这些类的实例由 native 层反射构造，混淆后字段名/方法名改变会导致 native 侧找不到符号，属硬约束。

**建议的后续动作（均需真机/产品决策，暂缓）**：
- 真机验证已通过（混淆 release 包 0 fatal / 0 crash，2026-12-09 第四次验收）→ **#30 可标记为完成**。
- 若要继续压体积，唯一有量级收益的方向是 #40 决策 1/3（AI 库 48.4MB 按需分发），属产品取舍而非技术优化。

---

### #41 启动性能决策材料

**现状**：`App.onCreate` 已有 `FastThumbnails.initialize`（主线程必需）、媒体扫描限频 6 小时一次、缓存维护异步化。

**未做**：Baseline Profile / macrobenchmark（AGP 9 已有 `art-profile` 任务，需加 `profileinstaller` + `:macrobenchmark` 模块采集）；全盘扫描改 MediaStore `ContentObserver` + WorkManager。

**建议**：先做 Baseline Profile（收益直接、风险低）；全盘扫描改造排后（限频方案已缓解主问题）。

---

### #42 SAF 迁移决策材料

**现状**：`AndroidManifest` 声明 `MANAGE_EXTERNAL_STORAGE`；浏览走自研 `FolderViewScanner`/`TreeViewScanner` + FSAF（依赖已就位）。

**风险**：Play 商店对该权限有用途声明要求；不迁移可能影响上架。

**代价**：SAF 只暴露用户授权的目录，无法"浏览整个存储"，需重设计浏览入口（影响现有 UX，产品需确认）。

---

### #8 cleartext 收敛决策材料

**现状**：`network_security_config.xml` 全局 `cleartextTrafficPermitted="true"` + 信任用户 CA——为 SMB/FTP/WebDAV 保留的功能通道（WebDAV 默认 http + Basic 认证）。

**风险**：同网中间人可 MITM 在线 API（Wyzie 字幕搜索 / 在线 ASR / 更新检查）；这些请求不带认证 cookie，但**响应内容可被篡改**（如替换字幕下载地址）。

**收敛方案**（已写在配置注释）：`base-config` 默认禁 cleartext → 对 NAS 局域网域名单独 `domain-config` 放行 → 仅在用户显式开启时信任用户 CA → WebDAV 默认切 HTTPS。

**需产品确认**：用户 NAS 大量存在自签名证书 + 明文 http；过度收紧会导致"原本能连的 NAS 连不上"。建议保留"用户可临时允许"的逃生门。

---

## 设备验收记录（真机：HONOR PNM-AN20 / Android 17 / API 37，2026-12-07 两次 + 2026-12-08 + 2026-12-09）

> **adb 测试前置条件（重要经验）**：`am start` 以 shell 身份拉起播放器时，应用尚未被授予
> `READ_MEDIA_VIDEO` 运行时权限，MediaStore 访问抛 `SecurityException: has no access`，
> content:// 解析链全部失败 → 文件不加载。需先
> `adb shell pm grant com.viceren.tplayer.debug android.permission.READ_MEDIA_VIDEO`
> （通知还需 `POST_NOTIFICATIONS`）。早期若干轮"服务不启动"的误判即源于此。

### 2026-12-09 第四次验收（迭代 24-26：混淆 release / CredentialCrypto / #44）

| 验证项 | 方法 | 结果 |
|---|---|---|
| **混淆 release 包（#30）** | `assembleStandardRelease` → apksigner 用 debug.keystore 重签 → 安装 → adb VIEW intent | ✅ **0 fatal / 0 crash**；播放链路、JNI 回调、kotlinx.serialization 恢复（音轨/字幕偏好/最近播放）全部正常；`handleFileLoaded` 执行、Service connected |
| **序列化路径** | 启动 MainActivity（设置页读取路径） | ✅ 0 SerializationException / 0 crash |
| **CredentialCrypto（#2）** | `connectedStandardDebugAndroidTest` | ✅ **11/11 通过**——首轮 8 个失败全部源于 **setUp 断言缺陷**（`isKeyAvailable()` 语义是"密钥已存在"，干净设备上恒 false），修正为"可用性探测"后全过。KeyStore AES/GCM 往返、IV 随机、AEAD 防篡改、Unicode/长口令均真机确认 |
| **#44 根因修复** | 播放并统计 backfill 触发次数 | ❌ **backfill 仍触发 1 次**。迭代 15 的死锁修复是**有效的防御性改动但不是真正根因**——真机证据：文件加载请求 727ms 后 backfill 命中首个轮询，说明 FILE_LOADED 事件确实**迟到/丢失**，而非被 isExiting 拦截。**根因仍未定位**，兜底机制继续有效 |

**#44 根因已定位（2026-12-09，仪器化实测）**

**这不是"事件丢失"，而是"延迟 vs 阈值"的临界竞争。**

仪器化打点（`MPVView.surfaceCreated` / `addObserver` / `playFile` / `FILE_LOADED` 到达 / 兜底命中）后真机实测 5 次：

| 阶段 | 时间戳（相对 playFile 请求） |
|---|---|
| `addObserver:after` | −20ms |
| `playFile:request` | 0ms |
| `surfaceCreated:after`（super 发出 loadfile） | +160ms |
| `FILE_LOADED arrived`（thread=Thread-11，isExiting=false） | **+349 ~ +371ms** |

原兜底首轮延迟 **400ms** → 与实测延迟只差 **8–14%**。系统稍有余量抖动（首启缩略图扫描、GC、冷缓存）就越过 400ms，兜底抢先 `handledLoadEpoch = epoch`，真实事件到达后被世代守卫丢弃。功能上无害（兜底做同样的事），但产生误导性告警。

**修复**：首轮延迟 400 → **1000ms**（实测延迟的约 2.8 倍），让正常路径永远先赢；真慢加载（网络流）仍在 1s / 3s / 7s 兜底。

**真机回归：8 次连播，`backfill=0`（修复前稳定 1 次），`handleFileLoaded` 每次正常执行 1 次。**

**迭代 15 的 isExiting 守卫修复保留**：它修的是一个真实存在的不可达分支缺陷（自锁死），只是不是 backfill 的成因。两者是不同问题。

### 2026-12-08 第三次验收（迭代 6b-8）

| 验证项 | 方法 | 结果 |
|---|---|---|
| Room 迁移测试 v5→v9 / **v9→v10（新索引）** / DAO 读写 | `connectedStandardDebugAndroidTest` | ✅ 3/3 通过 |
| 播放全链路（含 #44 兜底、B5/B6 1Hz、退出清理） | adb VIEW intent + logcat | ✅ `fatal_count: 0`、服务随进程退出无残留 |
| MPV 原生 abort 崩溃修复（迭代 6b） | 同上 | ✅ `refCount` 日志正常，无 SIGABRT |
| **#37c 偏好数据零迁移** | 旧版 APK 写偏好 → 覆盖装新版 → `run-as cat` 对比 XML | ✅ 内容**逐字一致**（`default_video_aspect=Fit`、`default_custom_aspect_ratio=-1.0`）；冷启动 0 fatal / 0 crash |
| #34 SMB 会话池 | 同上 | ⏸ 无 NAS 环境，池未触发（日志 0 条）；seek 行为需 NAS 回归 |

### 通过项（2026-12-07）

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
