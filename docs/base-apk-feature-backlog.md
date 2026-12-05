# NeoPlayer 1.8.4 功能与待移植清单

> 分析对象：`dump/base.apk` 及 `split_config.zh.apk`、`split_config.arm64_v8a.apk`、`split_config.xxhdpi.apk`  
> 分析日期：2026-12-05  
> 目标项目：TPlayer（`com.viceren.tplayer`，arm64-v8a）  
> 用途：后续功能移植 backlog，重点拆解**可设置项、默认值、入口与依赖**。

---

## 0. 结论与阅读说明

### 0.1 版本与校验

| 项目 | 值 |
|---|---|
| 应用名 / 包名 | NeoPlayer / `live.alist.mpv.gp` |
| versionName / versionCode | `1.8.4-playstore` / `1095` |
| minSdk / targetSdk / compileSdk | 32 / 36 / 37 |
| base.apk 大小 | 40,644,864 bytes |
| base.apk SHA-256 | `85DCF6BA20E41DBF72A99E439558BA90B4D5DD039EC55AE1DBF4605A2A206244` |
| 中文资源包 | `split_config.zh.apk`，含 zh-rCN / zh-rHK / zh-rTW |
| ABI 包 | `split_config.arm64_v8a.apk`（98.7 MB） |
| 加固/发行痕迹 | `com.pairip.application.Application`、Play Billing / AD_ID / Install Referrer |

本次使用 aapt2 重新导出 Manifest、资源表和中文文案，并用 JADX 重新反编译 base 源码。JADX 结束时有 598 个类反编译错误，因此：

- **资源名称、文案、Manifest 组件**：可信度高。
- **下文列出的 preference key 与字面默认值**：来自设置状态类，可信度高。
- **枚举默认值**：只写枚举类/常量名，不强行还原显示值。
- **仅发现文案、未定位实现**：明确标记“待核”，不能视为已确认可用。
- **TPlayer 现状**：以当前 `app/src/main` 代码、偏好 key 和资源名为依据；“已有”不代表与 NeoPlayer 行为完全一致。

### 0.2 状态标记

| 标记 | 含义 |
|---|---|
| ✅ 已有 | TPlayer 中存在对应 key/界面/实现，仍可能有细节差异 |
| 🟡 部分 | 有基础能力，但缺设置项、子功能或完整链路 |
| ❌ 缺失 | 当前未找到对应实现 |
| ❓ 待核 | 资源中存在，但静态分析尚未确认入口或真实行为 |
| 🧪 未实测 | 代码/构建已通过，但尚无真机验证 |

### 0.3 建议优先级

1. **P0：补齐现有播放/设置闭环**——文件夹过滤、音轨自动加载、截图、跳过片头尾、状态栏、控件细化、备份。
2. **P1：高价值观影能力**——下载中心、弹幕、DLNA/PIP/悬浮窗、书签/AB 循环/片段导出、HDR/MEMC、私密文件夹。
3. **P2：在线媒体与 AI**——Jellyfin/Emby/Plex/fnOS、AI 在线识别/翻译/实时字幕、WebDAV 云备份。
4. **P3：大型独立模块**——OpenList 本地服务、完整音乐播放器与 16 款桌面组件、Lua/JS 脚本。
5. **不建议移植**：Play Billing/PRO/广告/隐私合规相关实现，除非明确需要商业化。

---

## 1. 功能全景

| 大类 | NeoPlayer 功能 | TPlayer 现状 |
|---|---|---|
| 本地媒体 | 文件夹/列表/网格、白黑名单、极短/极小文件过滤、隐藏目录、私密目录、播放历史/进度、书签、播放列表、统计 | 🟡 已有基础浏览、历史、播放列表；缺完整过滤/私密空间/书签 |
| 播放器内核 | MPV + Native/Exo 引擎选择、硬解、gpu-next、Vulkan、YUV420P、去色带、DV Profile 7、表面直出、隧道模式、AAC 优先 | 🟡 MPV 与多数基础解码项已有；Native 引擎、DV、隧道、表面直出缺失 |
| 播放控制 | 手势、精确 seek、倍速、长按倍速、章节、比例/缩放/平移、帧步进、AB 循环、片头尾跳过、自动连播、锁屏、PIP、悬浮窗 | 🟡 基础手势/比例/章节已有；AB、跳过、悬浮窗、片段导出等缺失 |
| 视频增强 | 亮度/对比度/饱和度/ gamma/hue/sharpness、预设、Anime4K、HDR 转 SDR、SDR 转 HDR、HDR-toys、环境光、MEMC/FRC/Vulkan Motion | 🟡 基础滤镜、去色带、Anime4K 部分已有；HDR/环境光/MEMC 缺失 |
| 音频 | 多音轨、外挂音轨、语言优先、声道、音量增强/标准化、音高校正、蓝牙防抖、源码直通、均衡器、ReplayGain | 🟡 基础音轨与音量/音调已有；直通、蓝牙、均衡器、ReplayGain 缺失 |
| 字幕 | 在线搜索、下载、样式、延迟/速度、ASS 覆盖、外挂自动加载、双字幕、翻译、AI 生成、实时字幕、缓存 | 🟡 在线搜索/样式/基础 AI 生成已有；双字幕、翻译、实时字幕、ML Kit 语言包缺失 |
| 弹幕 | 弹弹 Play 匹配/搜索、手动输入、本地弹幕、显示区域/速度/透明度/字号、屏蔽词、自定义 Danmu 服务器 | ❌ 缺失 |
| 网络文件 | SMB、FTP、WebDAV、自动连接、自签名证书、UA、收藏、排序、缩略图、复制/移动/删除/重命名、冲突策略、传输进度 | 🟡 三协议与代理播放已有；收藏、文件管理、自动连接、细项设置不完整 |
| 媒体服务器 | Jellyfin、Emby、Plex（OAuth/PIN/Token）、飞牛 fnOS、绿联影视、聚合搜索、服务器收藏/海报叠加 | ❌ 缺失 |
| 下载 | HTTP/HLS/M3U8、多线程 Range、切片并发、队列、暂停/继续、Wi-Fi 限制、代理、请求头、智能剪贴板、字幕联动、媒体扫描、低空间保护 | ❌ 缺失 |
| 投屏 | DLNA DMC 投送、DMR 接收、设备控制、本地文件投送、接收服务 | ❌ 缺失 |
| OpenList | 内置服务、5244 端口、Web 管理、存储/用户管理、管理员密码、开机自启、WebDAV 网关 | ❌ 缺失 |
| 备份 | 设置 XML 导入导出、WebDAV 备份恢复、播放进度/收藏/账号同步（PRO 文案） | 🟡 本地导入导出已有；WebDAV 云端恢复缺失 |
| 音乐 | 本地音乐库、专辑/艺术家/流派/文件夹、歌词/封面、歌单、回放增益、桌面歌词、锁屏、通知、16 款 Widget、快捷方式 | ❌ 缺失 |
| 个性化 | Material You、暗色/纯黑、桌面壁纸背景、UI/控件缩放、面板透明度、导航模式/位置/顺序、首页 Tab、控件布局编辑器、动画速度、液态玻璃 | 🟡 主题与控件布局基础已有；壁纸、缩放、导航细节、氛围状态栏、动画等缺失 |
| 高级 | mpv.conf/input.conf、配置目录、Lua/JS、日志导出、缓存清理、更新检查、崩溃页、统计、WebDAV 备份 | 🟡 配置编辑/日志/更新/部分缓存已有；脚本、云备份、完整清理缺失 |
| 其他 | 应用 Widget、TV 横幅/Leanback、快捷方式、通知样式、儿童/私密保护、PRO/广告 | 🟡 TV/基础通知已有；Widget、快捷方式、商业化缺失 |

---

## 2. 设置项详细清单

> 下表“默认值”中的枚举名保留反编译符号；“—”表示未确认或无默认字面量。  
> “状态”按 key/功能在 TPlayer 中是否存在判断。

### 2.1 播放器与播放行为

对应资源：`pref_player_*`，共 114 条；当前同名资源 35 条。

| 设置项 / 文案 | preference key | 类型 | 默认值 | 状态 |
|---|---|---|---|---|
| 播放方向 | `player_orientation` | enum | `zgb.Video`（跟随视频） | ✅ |
| 退出播放时关闭 | `close_after_eof` | bool | `true` | ✅ |
| 自动播放下一个视频 | `autoplay_next_video` | bool | `true` | ✅ |
| 播放列表模式 | `playlist_mode` | bool | `true` | ✅ |
| 自动连播（屏幕解锁后） | `autoplay_after_screen_unlock` | bool | `false` | ❌ |
| 退出播放需确认 | `confirm_exit_playback` | bool | `false` | ❌ |
| 记住播放位置 | `save_position` | bool | `true` | ✅ |
| 精确 seek | `use_precise_seeking` | bool | `false` | ✅ |
| 默认播放速度 | `default_speed` | float | `1.0` | ✅ |
| 长按倍速 | `hold_for_multiple_speed` | float | `2.0` | ✅ |
| 显示动态倍速浮层 | `show_dynamic_speed_overlay` | bool | `true` | ✅ |
| 显示多次倍速更新提示 | `show_multiple_speed_player_update` | bool | `true` | ❌ |
| 倍速提示自动消失 | `speed_hint_auto_dismiss` | bool | `true` | ❌ |
| 自定义倍速列表 | `default_speed_presets` | string/json | 当前项目已有 | 🟡 需核对范围与排序 |
| 默认亮度 | `default_brightness` | float | `-1.0`（跟随系统） | ✅ |
| 记住亮度 | `remember_brightness` | bool | `false` | ✅ |
| 默认视频比例 | `default_video_aspect` | enum | `g0gVar` | ✅ |
| 上次视频比例 | `last_video_aspect` | enum | — | ❌ |
| 默认视频缩放 | `default_video_zoom` | float | `0.0` | ✅ |
| 自定义比例列表 | `custom_aspect_ratios` | json | 当前项目已有 | 🟡 |
| 上次自定义比例 | `last_custom_aspect_ratio` | float | `-1.0` | ❌ |
| 平移与缩放 | `pan_and_zoom_enabled` | bool | `false` | ✅ |
| 循环模式 | `repeat_mode` | enum | `fuc.f22726a` | ✅ |
| 随机播放 | `shuffle_enabled` | bool | `false` | ✅ |
| 自定义跳过时长 | `custom_skip_duration` | int | `90` 秒 | ✅ |
| 跳过片头时长 | `skip_intro_duration_seconds` | int | `0` | ❌ |
| 跳过片尾时长 | `skip_outro_duration_seconds` | int | `0` | ❌ |
| 按文件夹记忆片头片尾 | `skip_intro_outro_by_folder` | bool | `false` | ❌ |
| 滑动切换剧集 | `swipe_to_change_episode` | bool | `false` | ❌ |
| 后台播放 | `automatic_background_playback` | bool | `false` | ✅ |
| 导航离开自动 PIP | `auto_pip_on_navigation` | bool | `false` | ✅ |
| PIP 窗口模式 | `pip_window_mode` | enum | `f4b.System` | ❌ |
| 暂停时保持屏幕常亮 | `keep_screen_on_when_paused` | bool | `false` | ✅ |
| 显示加载圈 | `show_loading_circle` | bool | `true` | ✅ |
| 显示系统状态栏 | `show_system_status_bar` | bool | `false` | ✅ |
| 显示系统导航栏 | `show_system_navigation_bar` | bool | `false` | ✅ |
| 刘海区域绘制 | `draw_over_cutout` | bool | `true` | ❌ |
| 安全区域窗口 | `safe_area_window` | bool | `false` | ❌ |
| 截图包含字幕 | `include_subtitles_in_snapshot` | bool | `false` | ✅（key 已有，需核实现） |
| 截图格式 | `screenshot_format` | enum | `x9d.f85321e` | ❌ |
| 截图质量 | `screenshot_quality` | int | `100` | ❌ |
| PNG 压缩等级 | `screenshot_png_compression` | int | `7` | ❌ |
| WebP 无损 | `screenshot_webp_lossless` | bool | `true` | ❌ |
| 截图文件名模板 | `screenshot_template` | string | `mpv_snapshot_%Y%m%d_%H%M%S` | ❌ |
| 启用播放缓存 | `enable_cache` | bool | `false` | ❌ |
| 缓存大小 | `cache_size` | string | `300`（单位需核 UI） | ❌ |
| 缓存时长 | `cache_duration` | string | `300`（单位需核 UI） | ❌ |
| 退出时清缓存 | `clear_cache_on_exit` | bool | `false` | ❌ |
| 显示常驻状态条 | `show_persistent_status_bar` | bool | `false` | ❌ |
| 状态条左/中/右槽位 | `persistent_status_slot_left/center/right` | enum | `x2b.*` | ❌ |
| 显示电量图标 | `persistent_status_show_battery_icon` | bool | `true` | ❌ |
| 显示完成时间 | `persistent_status_show_finish_time` | bool | `false` | ❌ |
| 显示倍速标签 | `persistent_status_show_speed_tag` | bool | `true` | ❌ |
| 状态条位置 | `persistent_status_position` | enum | `w2b.f81477a` | ❌ |
| 水平/垂直内边距 | `persistent_status_horizontal_padding` / `persistent_status_vertical_padding` | int | `20` / `0` | ❌ |
| 视频打开动画 | `video_open_animation` | enum | `d3g.Default` | ❌ |
| 减少动态效果 | `reduce_motion` | bool | `true` | ✅ |

### 2.2 手势与进度条

对应资源：`pref_gesture_*`，共 31 条；当前同名资源 21 条。

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 亮度手势 | `gestures_brightness` | `true` | ✅ |
| 音量/亮度手势总开关 | `volume_brightness` | `true` | ✅ |
| 横向滑动 seek | `horizontal_swipe_to_seek` | `true` | ✅ |
| 横向滑动灵敏度 | `horizontal_swipe_sensitivity` | `0.05` | ✅ |
| 捏合缩放 | `pinch_to_zoom_gesture` | `true` | ✅ |
| 面板内允许手势 | `allow_gestures_in_panels` | `false` | ✅ |
| 双击 seek 时长 | `double_tap_to_seek_duration` | `10` 秒 | ✅ |
| 双击区域宽度 | `double_tap_seek_area_width` | `35`（百分比） | ✅ |
| 显示双击椭圆动画 | `show_double_tap_ovals` | `true` | ✅ |
| 单击用于中心区域 | `use_single_tap_for_center` | `false` | ✅ |
| 点缩略图选择 | `tap_thumbnail_to_select` | `false` | ✅ |
| 左侧双击动作 | `left_double_tap_gesture` | `rydVar` | ✅ |
| 右侧拖动动作 | `right_drag_gesture` | `rydVar` | ✅ |
| 中央拖动动作 | `center_drag_gesture` | `rydVar2` | ✅ |
| 播放/暂停手势 | `media_play_gesture` | `rydVar2` | ✅ |
| 上一个手势 | `meda_previous_gesture`（原版拼写） | `rydVar` | ✅ |
| 下一个手势 | `media_next_gesture` | `rydVar` | ✅ |
| 上下滑调整字幕位置 | `center_vertical_subtitle_position_gesture` | `true` | ❌ |
| 滑动时显示进度条 | `show_seekbar_on_swipe` | `false` | ❌ |
| seek 时显示时间 | `show_seek_time_while_seeking` | `true` | ✅ |
| 显示横向 seek 时间 | `show_horizontal_seek_time` | `true` | ❌ |
| 时间显示反向（剩余时长） | `invert_duration` | `false` | ✅ |
| 竖向滑条宽度 | `vertical_sliders_width` | `15` | ❌ |

### 2.3 解码、渲染与视频增强

对应资源：`pref_decoder_*` 38 条、`pref_anime4k_*` 13 条；另有 `vm3` 中大量真实键。

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 播放内核（MPV/Native 等） | `playback_engine` | `y7b.MPV` | ❌ |
| Native 解码模式 | `native_decode_mode` | `km3.Auto` | ❌ |
| 尝试硬件解码 | `try_hw_dec` | `true` | ✅ |
| MPV 配置方案 | `mpv_profile` | `fast` | ✅ |
| 使用 gpu-next | `gpu_next` | `false` | ✅ |
| 使用 Vulkan | `use_vulkan` | `false` | ✅ |
| YUV420P 像素格式 | `use_yuv420p` | `false` | ✅ |
| 去色带模式 | `debanding` | `il3.None` | ✅ |
| 迭代次数 | `deband_iterations` | `1` | ✅ |
| 范围 | `deband_range` | `16` | ✅ |
| 阈值 | `deband_threshold` | `48` | ✅ |
| 颗粒 | `deband_grain` | `32` | ✅ |
| DV Profile 7 策略 | `demuxer_dovi_profile7` | `ib4.Auto` | ❌ |
| Native DV 输出策略 | `native_dovi_policy` | `ka4.AssumeUnsupported` | ❌ |
| Surface 零拷贝直出 | `mpv_surface_direct` | `false` | ❌ |
| 隧道模式 | `native_tunneling` | `false` | ❌ |
| AAC 音轨优先 | `native_prefer_aac` | `false` | ❌ |
| 设备编解码能力页 | 无独立 key，只读诊断 | — | ❌ |
| 亮度 | `filter_brightness` | `0` | ✅ |
| 对比度 | `filter_contrast` | `0` | ✅ |
| 饱和度 | `filter_saturation` | `0` | ✅ |
| Gamma | `filter_gamma` | `0` | ✅ |
| 色相 | `filter_hue` | `0` | ✅ |
| 锐度 | `filter_sharpness` | `0` | ✅ |
| 用户滤镜预设 | `user_filter_presets` | 枚举/JSON | 🟡 有预设卡，存储结构需核对 |
| 启用 Anime4K | `enable_anime4k` | `false` | ✅ |
| Anime4K 模式 | `anime4k_mode` | `OFF` | ✅ |
| Anime4K 质量 | `anime4k_quality` | `default_quality` | ✅ |
| 去模糊 | `anime4k_deblur` | `false` | ❌ |
| 去色/变暗相关 | `anime4k_darken` | `false` | ❌ |
| 细线增强 | `anime4k_thin` | `false` | ❌ |
| 4K 下仍启用 | `anime4k_in_4k` | `false` | ❌ |
| SDR 提升到 HDR | `boost_sdr_to_hdr` | `true` | ❌ |
| HDR 屏幕输出 | `hdr_screen_output` | `false` | ❌ |
| HDR 屏幕模式 | `hdr_screen_mode` | `cd6.OFF` | ❌ |
| 上次 HDR 模式 | `hdr_last_selected_mode` | `cd6Var` | ❌ |
| 插帧总开关 | `frc_enabled` | `false` | ❌ |
| 插帧引擎 | `memc_engine_mode` | `z99.VULKAN_KERNEL` | ❌ |
| 目标帧率模式 | `frc_target_fps_mode` | `rz5.SOURCE_2_5X` | ❌ |
| 质量等级 | `frc_quality_level` | `5` | ❌ |
| 自动参数 | `frc_auto_options` | `true` | ❌ |
| 动漫优化 | `frc_anime_optimization` | `false` | ❌ |
| 伪影遮罩 | `frc_artifact_mask` | `uy5.WEAKEST` | ❌ |
| Vulkan Motion 目标 FPS | `vulkan_motion_target_fps` | `60` | ❌ |
| Vulkan Motion 目标模式 | `vulkan_motion_target_mode` | `aag.AUTO` | ❌ |
| 跟随显示器刷新率 | `vulkan_motion_switch_display_rate` | `true` | ❌ |
| 插值模式 | `interpolation_mode` | `s57.f67332a` | ❌ |

**移植注意**：DV、隧道、Surface 直出、FRC 都强依赖设备与原生库；应先做能力检测和灰度开关，不能只移植 UI。

### 2.4 音频

对应资源：`pref_audio_*` 25 条；当前同名资源 14 条。

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 首选音轨语言 | `audio_preferred_languages` | 当前项目已有 | ✅ |
| 默认音轨延迟 | `audio_delay_default` | `0` ms | ✅ |
| 音高校正 | `audio_pitch_correction` | `true` | ✅ |
| 声道 | `audio_channels` | `uk0.f75436d` | ✅ |
| 音量增强上限 | `audio_volume_boost_cap` | `30`（%） | ✅ |
| 音量标准化 | `audio_volume_normalization` | `false` | ✅（需核实是否真正挂接 lavfi） |
| 自动加载匹配外挂音轨 | `audio_autoload_matching_enabled` | `false` | ❌ |
| 加载目录全部音轨 | `audio_autoload_all_in_directory` | `false` | ❌ |
| 加载外挂音轨后自动切换 | `audio_auto_select_external` | `false` | ❌ |
| 蓝牙防卡顿 | `audio_bluetooth_antistutter` | `true` | ❌ |
| 蓝牙音频延迟 | `audio_delay_bluetooth` | `0` ms | ❌ |
| 源码直通 | `audio_passthrough` | `false` | ❌ |
| 视频均衡器开关 | `video_equalizer_enabled` | `false` | ❌ |
| 均衡器频段 | `video_equalizer_levels` | `x0g.f84431b` | ❌ |
| 均衡器用户预设 | `video_equalizer_user_presets` | `lu4.f44963a` | ❌ |

资源中可见的均衡器预设：平直、低音增强、影院、清晰人声、对白、耳机、夜间、体育；支持保存/删除自定义预设。

音乐模块另有独立 ReplayGain 设置（SharedPreferences 名 `Setting`）：

- `replay_gain_enabled`
- `replay_gain_mode`：track / album
- `replay_gain_preamp`
- `replay_gain_missing_gain`
- `replay_gain_peak_protection`

这些键由 `MusicService` 监听；仅在移植音乐模块时需要。

### 2.5 字幕与在线字幕

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 自动加载字幕 | `sub_autoload_enabled` | `true` | ✅ |
| 自动启用字幕 | `sub_auto_enable` | `true` | ❌ |
| 加载目录全部字幕 | `sub_autoload_all_in_directory` | `false` | ❌ |
| 首选字幕语言 | `sub_preferred_languages` | 当前项目已有 | ✅ |
| 字幕字号 | `sub_font_size` | `45` | ✅ |
| 字幕缩放 | `sub_scale` | `1.0` | ✅ |
| 随窗口缩放 | `sub_scale_by_window` | `true` | ✅ |
| 粗体 / 斜体 | `sub_bold` / `sub_italic` | `false` / `false` | ✅ |
| 边框大小 | `sub_border_size` | `3` | ✅ |
| 阴影偏移 | `sub_shadow_offset` | `0` | ✅ |
| 边框样式 | `sub_border_style` | `hue.OutlineAndShadow` | ✅ |
| 对齐方式 | `sub_justify` | `tseVar` | ✅ |
| 主字幕位置 | `sub_pos` | `100` | ✅ |
| 第二字幕位置 | `secondary_sub_pos` | `10` | ❌ |
| 默认延迟 | `sub_default_delay` | `0` | ✅ |
| 默认速度 | `sub_default_speed` | `1.0` | ✅ |
| 覆盖 ASS 样式 | `sub_override_ass` | `false` | ✅ |
| 字幕绘制于视频而非氛围区 | `sub_blend_with_video` | `true` | ❌ |
| 默认在线字幕格式 | `srt` 这个可疑 key（反编译状态类） | `ass` | 🟡 建议新实现用明确 key，不照抄 |
| 字幕字体/保存/选择目录 | `sub_fonts_folder` / `sub_save_folder` / `sub_picker_path` | 当前项目已有 | ✅ |
| OpenSubtitles API Key | `opensubtitles_api_key` | 原版内置公共 key，**不要直接沿用** | ❌ |
| OpenSubtitles UA | `opensubtitles_user_agent` | `NextPlayer v0.11.1` | ❌ |
| SubDL API Key | `subdl_api_key` | 原版内置 key，**应改为用户自己的 key** | ✅（TPlayer 也已有同名键） |
| Wyzie 格式/编码/来源/听障 | `wyzie_*` | 当前项目已有 | ✅ |
| AI 生成模型/格式（TPlayer 自有键） | `ai_subtitle_model` / `ai_subtitle_format` | `sense-voice` / `srt` | 🧪 已有，未真机验证 |

**注意**：原版反编译中出现的第三方 API key 属于他人凭据，移植时应改为用户配置或自己的服务端代理，不应复制进公开仓库。

### 2.6 文件夹、媒体库与首页导航

文件夹设置（`it5`）：

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 包含隐藏文件夹 | `include_hidden_folders` | `false` | ❌ |
| 包含 `.nomedia` 文件夹 | `include_nomedia_folders` | `false` | ❌ |
| 启用白名单 | `use_whitelist` | `false` | ❌ |
| 白名单目录集合 | 未在本次提取中确认键名 | — | ❌ |
| 黑名单目录集合 | `blacklisted_folders` | 当前项目已有 | 🟡 需补完整管理页 |
| 短视频时长过滤 | `scan_min_duration_seconds` | `0` | ❌ |
| 小文件体积过滤 | 对应 `pref_folders_min_size_*`，键名待核 | — | ❌ |
| 已展示 Play 扫描提示 | `has_shown_playstore_scan_notice` | `false` | ❌ |

媒体库/列表（`xd1`）：

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 媒体布局模式 | `media_layout_mode` | `my8.f48738a` | ✅ |
| 文件夹显示模式 | `folder_view_mode` | `rs5.f66157a` | ✅ |
| 文件夹排序类型/方向 | `folder_sort_type` / `folder_sort_order` | `fs5.*` / `eaeVar` | ✅ |
| 视频排序类型/方向 | `video_sort_type` / `video_sort_order` | `c4g.*` / `eaeVar` | ✅ |
| 自动滚动到上次播放 | `auto_scroll_to_last_played` | `false` | ✅ |
| 已观看阈值 | `watched_threshold` | `95`% | ✅ |
| 视频网格列数（横/竖） | `video_grid_columns_landscape/portrait` | `4` / 需核 | ✅ |
| 文件夹网格列数（横/竖） | `folder_grid_columns_landscape/portrait` | `5` / 需核 | ✅ |
| 显示视频缩略图 | `show_video_thumbnails` | `true` | ✅ |
| 显示文件夹缩略图 | `show_folder_thumbnails` | `false` | ❌ |
| 显示网络缩略图 | `show_network_thumbnails` | `false` | ✅ |
| 显示进度条 | `show_progress_bar` | `true` | ✅ |
| 显示分辨率标签 | `show_resolution_chip` | `false` | ✅ |
| 分辨率中显示帧率 | `show_framerate_in_resolution` | `false` | ✅ |
| 显示大小标签 | `show_size_chip` | `true` | ✅ |
| 显示日期标签 | `show_date_chip` | `false` | ✅ |
| 显示字幕指示 | `show_subtitle_indicator` | `false` | ✅ |
| 显示文件夹路径 | `show_folder_path` | `true` | ✅ |
| 总时长/总大小/总视频数标签 | `show_total_duration_chip` / `show_total_size_chip` / `show_total_videos_chip` | `false` / `true` / `true` | ✅ |
| 未看旧视频标记 | `show_unplayed_old_video_label` | `true` | ✅ |
| 旧视频天数 | `unplayed_old_video_days` | `7` | ✅ |
| 缩略图生成模式 | `thumbnail_mode` | `zaf.f92169a` | ❌ |
| 网络连接布局 | `network_connection_layout_mode` | `r9` | ❌ |
| 网络网格列数（横） | `network_grid_columns_landscape` | `4` | ❌ |
| 网络条目排序/文件夹优先 | `network_item_order` / `network_videos_first` | `o9aVar` / `false` | ❌ |
| 网络流历史可见 | `network_stream_history_visible` | `true` | ❌ |

首页导航（`lm8`）：

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 默认 Tab | `default_tab` | `sm8Var` | ❌ |
| 底部导航顺序 | `bottom_nav_order` | 空（默认） | ❌ |
| 导航栏仅图标 | `nav_rail_icon_only` | `false` | ❌ |
| 显示文件夹 Tab | `show_folders_tab` | `true` | ❌ |
| 显示媒体库 Tab | `show_library_tab` | `true` | ❌ |
| 显示音乐 Tab | `show_music_tab` | `true` | ❌（依赖音乐模块） |
| 显示网络 Tab | `show_network_tab` | `true` | ❌ |
| 显示播放列表 Tab | `show_playlist_tab` | `false` | ❌ |
| 显示个人中心 Tab | `show_profile_tab` | `true` | ❌ |
| 显示最近播放 Tab | `show_recent_tab` | `false` | ❌ |

个人中心另有：`profile_display_name`、`profile_image_path`、`profile_shelf_playlist_expanded`、`profile_shelf_recent_expanded`。

### 2.7 外观、主题与控件布局

对应资源：`pref_appearance_*` 116 条；当前同名资源 24 条。

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 深色模式 | `dark_mode` | `ed3.Dark` | ✅ |
| 应用主题 | `app_theme` | `y90.Dynamic` | ✅ |
| AMOLED 纯黑 | `amoled_mode` | `false` | ✅ |
| 应用 UI 缩放 | `app_ui_scale` | `1.0` | ❌ |
| 播放器控件缩放 | `player_controls_scale` | `1.0` | ❌ |
| 播放器面板透明度 | `player_panel_alpha` | `0.85` | ❌ |
| 隐藏按钮背景 | `hide_player_buttons_background` | `true` | ✅ |
| 进度条样式 | `seekbar_style` | `hhd.Wavy` | ✅ |
| 导航风格 | `navigation_style` | `n2a.f49151a` | ❌ |
| 导航位置模式 | `navigation_position_mode` | `g2a.Auto` | ❌ |
| 应用导航样式 | `app_nav_style` | `n1aVar` | ❌ |
| 导航动画样式 | `nav_anim_style` | `n1aVar` | ❌ |
| 控件动画样式 | `controls_anim_style` | `eu2.Cinematic` | ❌ |
| 动画速度 | `animation_speed` | `1.0` | ❌ |
| 液态玻璃 | `liquid_glass_enabled` | `true` | ❌ |
| M3E 样式预设 | `m3e_style_preset` | `zj8.Minimalist` | ❌ |
| M3E 卡片透明度 | `m3e_card_alpha` | `0` | ❌ |
| M3E 圆角 / 内圆角 | `m3e_corner_radius` / `m3e_inner_corner_radius` | `0` / `0` | ❌ |
| M3E 项目间距 | `m3e_item_spacing` | `0` | ❌ |
| M3E 连续分隔线 | `m3e_seamless_divider` | `true` | ❌ |
| 自定义壁纸 | `custom_wallpaper_*` | 见下 | ❌ |
| 壁纸透明度 | `custom_wallpaper_alpha` | `1.0` | ❌ |
| 壁纸模糊 | `custom_wallpaper_blur` | `0.0` | ❌ |
| 壁纸缩放 | `custom_wallpaper_zoom` | `1.0` | ❌ |
| 壁纸缩放模式 | `custom_wallpaper_scale_mode` | `gcg.f24421a` | ❌ |
| 壁纸偏移 X/Y | `custom_wallpaper_offset_x/y` | `0.0` | ❌ |
| 壁纸取色 | `custom_wallpaper_use_colors` | `false` | ❌ |
| 壁纸自动更换 | `custom_wallpaper_auto_refresh` | `false` | ❌ |
| 名称不限行数 | `unlimited_name_lines` | `false` | ✅ |
| 左上按钮 | `top_left_controls` | `BACK_ARROW,VIDEO_TITLE` | ✅ |
| 右上按钮 | `top_right_controls` | 章节、剧集、解码、投送、HDR、音轨、字幕、书签、氛围、更多 | ✅（键已有，按钮集合需补） |
| 左下按钮 | `bottom_left_controls` | 后台、锁定、旋转、速度、弹幕、循环、随机、AB | ✅（键已有，部分动作缺失） |
| 右下按钮 | `bottom_right_controls` | 帧导航、缩放、片段、插帧、均衡器、PIP、比例 | ✅（键已有，部分动作缺失） |
| 竖屏底部按钮 | `portrait_bottom_controls` | 剧集、旋转、解码、投送、HDR、音轨、均衡器、字幕、书签、章节、速度等 | ✅（键已有，部分动作缺失） |
| 横屏底部播放控件 | `bottom_play_controls_landscape` | `false` | ❌ |
| 自定义按钮 JSON | `custom_buttons_json` | `[]` | ❌ |

### 2.8 氛围模式（Ambient）

均为 `ambient_*`，当前未找到实现：

| 设置项 | key | 默认值 |
|---|---|---|
| 总开关 | `ambient_enabled` | `false` |
| 省电模式 | `ambient_battery_saver` | `false` |
| 视觉模式 | `ambient_visual_mode` | `EnumC0068as.GLOW` |
| 不透明度 | `ambient_opacity` | `1.0` |
| 光晕强度 | `ambient_glow_intensity` | `1.4` |
| 饱和度提升 | `ambient_sat_boost` | `1.2` |
| 最大半径 | `ambient_max_radius` | `0.18` |
| 模糊采样 | `ambient_blur_samples` | `18` |
| 暗角强度 | `ambient_vignette_strength` | `0.5` |
| 色温 | `ambient_warmth` | `0.0` |
| 噪点/抖动 | `ambient_dither_noise` | `0.0` |
| 边框深度 | `ambient_bezel_depth` | `0.0` |
| 淡出曲线 | `ambient_fade_curve` | `1.5` |
| 延展强度 | `ambient_extend_strength` | `0.7` |
| 延展光晕混合 | `ambient_extend_glow_mix` | `0.2` |
| 延展细节保护 | `ambient_extend_detail_protection` | `0.6` |

### 2.9 下载中心与代理

对应 `yc4`，共 16 个已确认键；当前全部缺失。

| 设置项 | key | 默认值 |
|---|---|---|
| 下载位置（路径） | `download_location_path` | 空（应用私有目录） |
| 下载位置 SAF Tree URI | `download_location_tree_uri` | 空 |
| 仅 Wi-Fi 下载 | `download_on_wifi_only` | `true` |
| 最大并发任务 | `download_max_concurrent` | `1` |
| 普通直链分块线程 | `download_chunk_threads` | `2` |
| M3U8 切片并发 | `download_m3u8_threads` | `6` |
| 完成后同步媒体库 | `download_auto_media_scan` | `true` |
| 自动下载伴侣字幕 | `download_auto_companion_subtitle` | `true` |
| 剪贴板智能识别 | `download_smart_clipboard_detection` | `false` |
| 代理模式 | `download_proxy_mode` | `SYSTEM`（SYSTEM/DIRECT/CUSTOM） |
| 代理类型 | `download_proxy_type` | `HTTP` |
| 代理主机 | `download_proxy_host` | `127.0.0.1` |
| 代理端口 | `download_proxy_port` | `7890` |
| 代理认证开关 | `download_proxy_auth_enabled` | `false` |
| 代理用户名 | `download_proxy_username` | 空 |
| 代理密码 | `download_proxy_password` | 空 |

另有“剩余空间低于 500MB 自动暂停”文案，但未在本轮键值提取中确认对应 key。下载功能还包括：

- 新建 URL、自定义请求头（JSON / Key-Value）。
- 队列：排队、下载中、暂停、继续、取消、失败重试。
- 已完成：分享、打开、删除任务时可选同时删除文件。
- 通知显示进度和瞬时速度。
- HLS/M3U8、多 Range 分块、本地流代理（需进一步核对实现边界）。

### 2.10 网络连接与媒体服务器

#### SMB / FTP / WebDAV

连接编辑项（可能保存在 Room，而非 SharedPreferences）：

- 名称、协议、主机/IP、端口、路径。
- 用户名、密码、匿名/访客。
- 自动连接。
- HTTPS（WebDAV）、信任自签名证书。
- 自定义 User-Agent。
- 隐私加密保护（PIN/指纹）。
- 连接卡片/列表/网格、拖拽排序、连接状态。

网络浏览与文件管理：

- 视频/音频/字幕/图片/文档/其他过滤。
- 搜索、收藏、历史。
- 文件夹优先/视频优先/混排。
- 缩略图批量生成。
- 复制、移动、删除、重命名、新建文件夹。
- 同名冲突：保留两者 / 覆盖 / 跳过。
- 传输进度与后台继续。
- 网络流历史开关 `network_stream_history_visible=true`。

#### 媒体服务器

资源明确支持：

- Jellyfin
- Emby
- Plex
- 飞牛 fnOS
- 绿联影视（UGREEN）

Plex 额外支持：

- 浏览器 OAuth 授权、PIN 授权码。
- 账号关联服务器列表。
- 本地 LAN / 中继 Relay / 公网 Remote 节点标识。
- 自定义服务器地址。
- `X-Plex-Token` / 账号密码直连。

其他可见设置：

- Emby 海报叠加层开关（`interface_emby_poster_overlays_subtitle`：禁用 Emby 风格海报叠加）。
- PRO 文案宣称聚合搜索 Plex / Emby / Jellyfin / fnOS / OpenList / WebDAV / SMB，真实聚合范围需进一步核代码。

### 2.11 私密文件夹与应用隐私

`q4c` 已确认：

| 设置项 | key | 默认值 |
|---|---|---|
| PIN 哈希 | `private_folder_pin_hash` | 空 |
| 使用生物识别 | `private_folder_use_biometrics` | `false` |
| 已提示生物识别设置 | `private_folder_biometric_prompted` | `false` |
| 私密目录网格模式 | `private_folder_grid_mode` | `false` |
| 私密目录升序 | `private_folder_sort_asc` | `true` |

功能文案还包括 PIN 设置/修改、指纹解锁、隐藏入口、加密保护网络连接。它不是全局应用锁；是否加密文件本体需另行核实，不能仅凭“隐私保护”文案认定为加密保险库。

### 2.12 AI 字幕、翻译与在线 ASR

对应 `C0410dj`，共 64 个已确认键；TPlayer 当前仅有自有的 `ai_subtitle_model` / `ai_subtitle_format`。

#### 总开关与识别

| 设置项 | key | 默认值 |
|---|---|---|
| 启用 AI | `ai_enabled` | `false` |
| ASR 模式 | `ai_asr_mode` | `ei0.f18137a`（本地/在线枚举） |
| 语音服务商 | `ai_stt_provider` | `EnumC0134cl.GROQ` |
| 音频源语言 | `ai_stt_language` | 空（自动） |
| 离线识别模型 | `ai_selected_offline_model` | `sense-voice` |
| 生成字幕格式 | `ai_subtitle_generation_output_format` | `srt` |
| 实时字幕显示模式 | `ai_realtime_subtitle_display_mode` | `kjc.f40095a` |
| 双语顺序 | `ai_bilingual_order` | `c61.f9050a` |

语音服务商/模型键：

- `ai_stt_model_openai`
- `ai_stt_model_groq`
- `ai_stt_model_deepgram`，默认 `nova-2`
- `ai_stt_model_siliconflow`，默认 `FunAudioLLM/SenseVoiceSmall`
- `ai_stt_model_custom_asr`，默认 `whisper-1`
- `ai_stt_model_opencode`
- `ai_stt_model_openrouter`
- `ai_stt_model_together`
- `ai_stt_model_anthropic`

自定义 ASR：

| key | 默认值 |
|---|---|
| `ai_custom_asr_base_url` | `https://api.openai.com/v1/audio/transcriptions` |
| `ai_custom_asr_model` | `whisper-1` |
| `ai_custom_asr_api_key` | 空 |

#### 翻译

| 设置项 | key | 默认值 |
|---|---|---|
| 翻译引擎 | `ai_translation_engine` | `cjf.MLKIT_OFFLINE` |
| 自动翻译目标语言列表 | `ai_auto_translate_languages` | 空 |
| 内嵌字幕目标语言 | `ai_embedded_subtitle_target_language` | 空 |
| 内嵌字幕翻译端点 | `ai_embedded_subtitle_translation_endpoint` | `https://translate.googleapis.com/translate_a/single` |
| 自定义翻译 Base URL | `ai_custom_translation_base_url` | `https://api.openai.com/v1` |
| 自定义翻译模型 | `ai_custom_translation_model` | `gpt-4o-mini` |
| 自定义翻译 Key | `ai_custom_translation_api_key` | 空 |
| DeepL Base URL / Key | `ai_deepl_base_url` / `ai_deepl_api_key` | 空 |

资源中可见引擎：

- Google 免费多端点回退
- Bing 免密
- DeepL
- ML Kit 离线翻译（59 种语言、语言包下载/删除/搜索）
- OpenAI
- DeepSeek
- 智谱 GLM（文案默认 `glm-4-flash`）
- 通义千问 Qwen
- Groq
- SiliconFlow
- 自定义 OpenAI 兼容端点

#### 文本模型与供应商

`ai_provider` 默认 `EnumC0134cl.OPENCODE`；各供应商 key：

- `ai_openai_api_key`
- `ai_anthropic_api_key`
- `ai_groq_api_key`
- `ai_deepseek_api_key`
- `ai_glm_api_key`
- `ai_qwen_api_key`
- `ai_siliconflow_api_key`
- `ai_openrouter_api_key`
- `ai_opencode_api_key`
- `ai_together_api_key`

每个供应商还有：

- `ai_selected_model[_provider]`
- `ai_available_models[_provider]`（默认 `[]`）
- `ai_stt_model[_provider]`
- `ai_stt_available_models[_provider]`

#### AI 维护与诊断

- 模型下载进度、删除、重试、存储状态。
- 清除实时字幕与临时音频分块缓存，不删除导出字幕。
- ASR/翻译连通性测试。
- Logcat Tag：`AiSubs`。
- 实时字幕：播放过程中生成；显示原文 / 译文 / 双语，译文在上或原文在上。

**TPlayer 移植边界建议**：先把现有本地“整片生成”做稳定，再增加在线 ASR、翻译和实时流式字幕。实时字幕不是简单复用 30 秒离线分块，需要低延迟窗口、任务调度和字幕覆盖层。

### 2.13 OpenList

当前完全缺失。已确认设置/功能：

| 项目 | key/默认值或说明 |
|---|---|
| 服务开关 | `enable_openlist_service=false` |
| 启动 App 自动开启 | `pref_openlist_autostart_switch`，键名待核 |
| 本地地址 | `http://127.0.0.1:5244` |
| WebDAV 地址 | `http://127.0.0.1:5244/dav` |
| 默认管理员 | `admin` / 初始密码 `123456`，首次使用必须提示修改 |
| 修改管理员密码 | 对话框 + 非空校验 |
| 存储管理 | 添加/管理阿里云盘、百度网盘、115、OneDrive、WebDAV 等 |
| 用户管理 | 配置 WebDAV 读写权限 |
| 服务状态 | 运行中/已停止 |
| 文档/GitHub | 外链入口 |
| 后台服务 | `AlistService`，`foregroundServiceType=specialUse|dataSync`，WakeLock |

移植成本高：需要对应原生二进制/ABI、Web 资源、服务生命周期、端口冲突和权限合规，建议独立里程碑。

### 2.14 高级、备份、日志与脚本

| 设置项 | key | 默认值 | 状态 |
|---|---|---|---|
| 详细日志 | `verbose_logging` | `false` | ✅ |
| 最近播放 | `enable_recently_played` | `true` | ✅ |
| 统计页 | `enabled_stats_page` | `0` | ✅ |
| 自动播放最后视频 | `auto_start_last_played` | `false` | ❌ |
| DLNA 接收 | `enable_cast_receiver` | `false` | ❌ |
| Lua/JS 脚本 | `enable_lua_scripts` | `false` | ❌ |
| OpenList 服务 | `enable_openlist_service` | `false` | ❌ |
| 通知样式 | `notification_style` | `mha.Media` | ❌ |
| WebDAV 备份路径 | `webdav_backup_path` | `/NeoPlayer_Backup` | ❌ |
| 导出设置 XML | `SettingsManager` 相关 | — | ✅ |
| 导入设置 XML | 同上 | — | ✅ |
| WebDAV 备份/恢复 | 服务器、账号、密码、路径、测试连接、覆盖确认 | — | ❌ |
| 编辑 `mpv.conf` | `mpv.conf` | — | ✅ |
| 编辑 `input.conf` | `input.conf` | — | ✅ |
| 配置存储位置 | `mpv_conf_storage_location_uri` | — | ✅ |
| 清除配置缓存 | — | — | ❌ |
| 清除字体缓存 | — | — | ❌ |
| 清除图片缓存 | `image_caching_enabled=true`；`image_memory_cache_mb=120`（32–512） | — | 🟡 有图片加载，清理/设置不全 |
| 清除缩略图缓存 | — | — | ❌ |
| 清除播放历史 | — | — | 🟡 可能可逐条删除，缺统一入口 |
| 导出/复制日志 | — | — | ❌ |
| 高级搜索筛选 | 资源存在，规则待核 | — | ❓ |
| 管理 Lua 脚本 | 从配置目录加载；需先选目录并开启 | — | ❓ 执行器实现未确认 |

WebDAV 备份界面字段：服务器地址、账户、密码、备份路径、测试连接、立即备份、从 WebDAV 还原。恢复会覆盖当前全部设置，需要二次确认和重启提示。

### 2.15 音乐、通知、桌面组件

音乐模块是独立的 APlayer 血统实现，包含：

- 本地音频 MediaStore 扫描、音频过滤、文件夹/专辑/艺术家/流派。
- 歌单：我喜欢、最近添加、随机播放快捷方式。
- 歌词：本地歌词、QQ 歌词响应模型、歌词排序、桌面歌词及锁定/解锁。
- 封面：专辑/艺术家封面、自动下载开关 `auto_download_album_artist_cover`。
- 回放增益、音乐缓存策略（停用/固定配额/智能自动）。
- 锁屏：NeoPlayer 锁屏 / 系统锁屏；`lockScreen` 取值 0/1/2，2 时在部分系统不显示封面。
- 通知：`notify_only_when_playing`、`notify_classic`。
- 播放：`list_loop`、`speed`、`play_at_breakpoint`、`audio_focus`、`audio_focus_tip`、`auto_play_headset_plug`。
- 个人中心迷你播放条开关。
- MediaSession tag：`APlayer`；服务：`MusicService`。

16 款桌面 Widget：

1. Big
2. Medium
3. Small
4. Tiny
5. Compact
6. MD3
7. Card
8. Text
9. Circle
10. Classic
11. Retro Big
12. Retro Small
13. Dial
14. Poster
15. Vinyl
16. Immersive / Immersive Mini

其他入口：

- 桌面快捷方式：随机、我喜欢、最近添加。
- `AppShortcutActivity` 中转启动 `MusicService`。
- `MediaButtonReceiver`、`ExitReceiver`、耳机插拔、音频焦点、锁屏/亮屏广播。
- 桌面歌词锁定/解锁通知动作。

**未确认项**：Last.fm 仅有数据模型，未找到调用方；均衡器有大量资源字符串，但未定位到独立实现类，不能据此认定音乐均衡器已完整可用。

### 2.16 DLNA / 投屏

- DMC：搜索设备、投送本地文件、播放/暂停/seek/音量等控制。
- DMR：`DlnaReceiverService` 注册名为 `NeoPlayer MediaRenderer` 的渲染器。
- 接收开关：`enable_cast_receiver=false`。
- 接收设备 UUID 存储：SharedPreferences `neoplayer_dlna_receiver_prefs`，键 `dlna_udn`。
- 需要 Wi-Fi/组播锁；当前 TPlayer 未找到对应实现。

### 2.17 片段、书签、截图与其他播放器面板

| 功能 | 资源/实现证据 | 状态 |
|---|---|---|
| 视频书签 | 添加、重命名、删除、同时间点去重、空状态 | ❌ |
| 章节列表面板 | 章节数、起始时间、音轨/字幕替代标题 | ✅ 基础章节已有 |
| AB 循环 | 控件默认集合包含 `AB_LOOP` | ❌ |
| 片段导出 | `ClipExportService`、`clip` 模块、dataSync 前台服务 | ❌ |
| 帧导航 | `FrameNavigationSheet` | ✅ |
| 视频缩放 | `VideoZoomSheet` | ✅ |
| 比例选择 | `AspectRatioSheet` | ✅ |
| 截图 | 快照设置和 `include_subtitles_in_snapshot` | 🟡 需核实际保存/分享链路 |
| 视频调节 | `VideoSettingsPanel`、滤镜预设 | ✅ |
| 设备/编解码信息 | `MediaInfoActivity`、codec info | ✅ 基础 MediaInfo 已有 |
| VR/360 | `Mpv360Controller`、`vr360_projection_*`、相机/闪光灯权限 | ❌ |
| 悬浮窗播放 | `FloatingPlayerService`、`SYSTEM_ALERT_WINDOW` | ❌ |
| 播放统计 | `enabled_stats_page`、统计资源 | 🟡 当前有统计页开关，功能范围待核 |
| 在线视频/直链 | “播放链接”、NetworkStreamingProvider | 🟡 有入口，协议/历史/下载联动不足 |
| M3U 播放列表 | M3U 导入与播放列表 | ✅ |

---

## 3. 已确认 preference key 总索引

以下来源为反编译设置状态类，共提取约 **369 个唯一 key**（含少量内部状态或误识别项，例如 `en`、`srt`、`Video`）；其中 **125 个**能在 TPlayer 当前代码中找到同名读取。枚举值为反编译符号，迁移时应在 TPlayer 中定义自己的枚举，不必混淆照搬。

### 3.1 AI（64）

```text
ai_anthropic_api_key
ai_asr_mode
ai_auto_translate_languages
ai_available_models
ai_available_models_anthropic
ai_available_models_groq
ai_available_models_openai
ai_available_models_opencode
ai_available_models_openrouter
ai_available_models_together
ai_bilingual_order
ai_custom_asr_api_key
ai_custom_asr_base_url
ai_custom_asr_model
ai_custom_translation_api_key
ai_custom_translation_base_url
ai_custom_translation_model
ai_deepgram_api_key
ai_deepl_api_key
ai_deepl_base_url
ai_deepseek_api_key
ai_embedded_subtitle_target_language
ai_embedded_subtitle_translation_api_key
ai_embedded_subtitle_translation_endpoint
ai_enabled
ai_glm_api_key
ai_groq_api_key
ai_openai_api_key
ai_opencode_api_key
ai_openrouter_api_key
ai_provider
ai_qwen_api_key
ai_realtime_subtitle_display_mode
ai_selected_model
ai_selected_model_anthropic
ai_selected_model_groq
ai_selected_model_openai
ai_selected_model_opencode
ai_selected_model_openrouter
ai_selected_model_together
ai_selected_offline_model
ai_siliconflow_api_key
ai_stt_available_models
ai_stt_available_models_anthropic
ai_stt_available_models_groq
ai_stt_available_models_openai
ai_stt_available_models_opencode
ai_stt_available_models_openrouter
ai_stt_available_models_together
ai_stt_language
ai_stt_model
ai_stt_model_anthropic
ai_stt_model_custom_asr
ai_stt_model_deepgram
ai_stt_model_groq
ai_stt_model_openai
ai_stt_model_opencode
ai_stt_model_openrouter
ai_stt_model_siliconflow
ai_stt_model_together
ai_stt_provider
ai_subtitle_generation_output_format
ai_together_api_key
ai_translation_engine
```

### 3.2 高级与服务（C1467re，9）

```text
auto_start_last_played
enable_cast_receiver
enable_lua_scripts
enable_openlist_service
enable_recently_played
enabled_stats_page
notification_style
verbose_logging
webdav_backup_path
```

### 3.3 音频（bo0，15）

```text
audio_auto_select_external
audio_autoload_all_in_directory
audio_autoload_matching_enabled
audio_bluetooth_antistutter
audio_channels
audio_delay_bluetooth
audio_delay_default
audio_passthrough
audio_pitch_correction
audio_volume_boost_cap
audio_volume_normalization
automatic_background_playback
video_equalizer_enabled
video_equalizer_levels
video_equalizer_user_presets
```

### 3.4 文件夹扫描（it5，5）

```text
has_shown_playstore_scan_notice
include_hidden_folders
include_nomedia_folders
scan_min_duration_seconds
use_whitelist
```

### 3.5 字幕与在线服务（jue，24）

```text
en（疑似语言状态误识别，不要照搬）
opensubtitles_api_key
opensubtitles_user_agent
secondary_sub_pos
srt（可疑键名，需二次核）
sub_auto_enable
sub_autoload_all_in_directory
sub_autoload_enabled
sub_blend_with_video
sub_bold
sub_border_size
sub_border_style
sub_default_delay
sub_default_speed
sub_font_size
sub_italic
sub_justify
sub_override_ass
sub_pos
sub_scale
sub_scale_by_window
sub_shadow_offset
subdl_api_key
wyzie_hi
```

### 3.6 首页导航与个人中心（lm8 / t6c，14）

```text
bottom_nav_order
default_tab
nav_rail_icon_only
show_folders_tab
show_library_tab
show_music_tab
show_network_tab
show_playlist_tab
show_profile_tab
show_recent_tab
profile_display_name
profile_image_path
profile_shelf_playlist_expanded
profile_shelf_recent_expanded
```

### 3.7 私密文件夹（q4c，5）

```text
private_folder_biometric_prompted
private_folder_grid_mode
private_folder_pin_hash
private_folder_sort_asc
private_folder_use_biometrics
```

### 3.8 手势（q66，12）

```text
center_drag_gesture
center_vertical_subtitle_position_gesture
double_tap_seek_area_width
double_tap_to_seek_duration
left_double_tap_gesture
meda_previous_gesture（原版拼写）
media_next_gesture
media_play_gesture
right_drag_gesture
show_seekbar_on_swipe
tap_thumbnail_to_select
use_single_tap_for_center
```

### 3.9 播放器、氛围与截图（thb，93）

```text
allow_gestures_in_panels
ambient_battery_saver
ambient_bezel_depth
ambient_blur_samples
ambient_dither_noise
ambient_enabled
ambient_extend_detail_protection
ambient_extend_glow_mix
ambient_extend_strength
ambient_fade_curve
ambient_glow_intensity
ambient_max_radius
ambient_opacity
ambient_sat_boost
ambient_vignette_strength
ambient_visual_mode
ambient_warmth
animation_speed
app_nav_style
auto_pip_on_navigation
autoplay_after_screen_unlock
autoplay_next_video
cache_duration
cache_size
clear_cache_on_exit
close_after_eof
confirm_exit_playback
controls_anim_style
custom_buttons_json
custom_skip_duration
default_brightness
default_custom_aspect_ratio
default_speed
default_video_aspect
default_video_zoom
display_volume_as_percentage
display_volume_on_right
draw_over_cutout
enable_cache
gestures_brightness
hold_for_multiple_speed
horizontal_swipe_sensitivity
horizontal_swipe_to_seek
include_subtitles_in_snapshot
invert_duration
keep_screen_on_when_paused
last_custom_aspect_ratio
last_video_aspect
nav_anim_style
pan_and_zoom_enabled
persistent_status_horizontal_padding
persistent_status_position
persistent_status_show_battery_icon
persistent_status_show_finish_time
persistent_status_show_speed_tag
persistent_status_slot_center
persistent_status_slot_left
persistent_status_slot_right
persistent_status_vertical_padding
pinch_to_zoom_gesture
pip_window_mode
player_orientation
playlist_mode
playlist_view_mode_list
reduce_motion
remember_brightness
repeat_mode
safe_area_window
save_position
screenshot_format
screenshot_png_compression
screenshot_quality
screenshot_template
screenshot_webp_lossless
show_double_tap_ovals
show_dynamic_speed_overlay
show_horizontal_seek_time
show_loading_circle
show_multiple_speed_player_update
show_persistent_status_bar
show_seek_time_while_seeking
show_system_navigation_bar
show_system_status_bar
shuffle_enabled
skip_intro_duration_seconds
skip_intro_outro_by_folder
skip_outro_duration_seconds
speed_hint_auto_dismiss
swipe_to_change_episode
use_precise_seeking
vertical_sliders_width
video_open_animation
volume_brightness
```

### 3.10 外观、壁纸与按钮（va0 / if4，35）

```text
amoled_mode
app_theme
app_ui_scale
bottom_left_controls
bottom_play_controls_landscape
bottom_right_controls
custom_wallpaper_alpha
custom_wallpaper_auto_refresh
custom_wallpaper_blur
custom_wallpaper_offset_x
custom_wallpaper_offset_y
custom_wallpaper_scale_mode
custom_wallpaper_use_colors
custom_wallpaper_zoom
dark_mode
hide_player_buttons_background
liquid_glass_enabled
m3e_card_alpha
m3e_corner_radius
m3e_inner_corner_radius
m3e_item_spacing
m3e_seamless_divider
m3e_style_preset
navigation_position_mode
navigation_style
player_controls_scale
player_panel_alpha
portrait_bottom_controls
seekbar_style
show_network_thumbnails
show_unplayed_old_video_label
top_left_controls
top_right_controls
unlimited_name_lines
unplayed_old_video_days
```

### 3.11 解码、滤镜、HDR 与插帧（vm3，46）

```text
anime4k_darken
anime4k_deblur
anime4k_in_4k
anime4k_mode
anime4k_quality
anime4k_thin
boost_sdr_to_hdr
deband_grain
deband_iterations
deband_range
deband_threshold
debanding
demuxer_dovi_profile7
enable_anime4k
filter_brightness
filter_contrast
filter_gamma
filter_hue
filter_saturation
filter_sharpness
frc_anime_optimization
frc_artifact_mask
frc_auto_options
frc_enabled
frc_quality_level
frc_target_fps_mode
gpu_next
hdr_last_selected_mode
hdr_screen_mode
hdr_screen_output
interpolation_mode
memc_engine_mode
mpv_profile
mpv_surface_direct
native_decode_mode
native_dovi_policy
native_prefer_aac
native_tunneling
playback_engine
try_hw_dec
use_vulkan
use_yuv420p
user_filter_presets
vulkan_motion_switch_display_rate
vulkan_motion_target_fps
vulkan_motion_target_mode
```

### 3.12 媒体库与网络布局（xd1 / wba，29）

```text
auto_scroll_to_last_played
folder_grid_columns_landscape
folder_sort_order
folder_sort_type
folder_view_mode
media_layout_mode
network_connection_layout_mode
network_grid_columns_landscape
network_item_order
network_videos_first
network_stream_history_visible
show_date_chip
show_folder_path
show_folder_thumbnails
show_framerate_in_resolution
show_progress_bar
show_resolution_chip
show_size_chip
show_subtitle_indicator
show_total_duration_chip
show_total_size_chip
show_total_videos_chip
show_video_thumbnails
thumbnail_mode
video_grid_columns_landscape
video_sort_order
video_sort_type
watched_threshold
```

> 提取结果中的 `Video` 是默认值字段错位，不是有效 key，已剔除。竖屏列数等未被该正则覆盖的键仍需从现有 TPlayer/资源中补齐。

### 3.13 下载（yc4，16）

```text
download_auto_companion_subtitle
download_auto_media_scan
download_chunk_threads
download_location_path
download_location_tree_uri
download_m3u8_threads
download_max_concurrent
download_on_wifi_only
download_proxy_auth_enabled
download_proxy_host
download_proxy_mode
download_proxy_password
download_proxy_port
download_proxy_type
download_proxy_username
download_smart_clipboard_detection
```

### 3.14 迁移时的存储分类原则

- **用户设置**：进入 Preferences 与设置搜索。
- **播放状态**：进入数据库或独立状态存储，不应混入设置页。
- **敏感信息**：API Key、代理密码、WebDAV 密码、PIN 哈希等应加密存储，不能明文导出。

建议按模块建立 `PlayerPreferences`、`GesturePreferences`、`DecoderPreferences`、`AudioPreferences`、`SubtitlesPreferences`、`BrowserPreferences`、`AppearancePreferences`、`DownloadPreferences`、`AiPreferences`、`PrivateFolderPreferences`、`OpenListPreferences`、`MusicPreferences`，避免继续把所有键塞入少数大类。

---

## 4. 建议的移植批次与验收标准

### 批次 A：播放与设置补全（低风险、高收益）

- 文件夹隐藏目录、`.nomedia`、白名单、短视频/小文件过滤。
- 音轨/字幕自动加载与目录全量加载。
- 截图格式/质量/文件名模板。
- 片头尾跳过、按文件夹记忆、退出确认、解锁后连播。
- 手势细节、竖向滑条宽度、seek 时间显示。
- 首页 Tab 与默认 Tab。
- 缓存/图片/字体/缩略图/历史统一清理。
- 设置搜索与导入导出覆盖新增 key。

**验收**：每项设置在重启后保持；导入导出可还原；默认值与 NeoPlayer 一致或明确记录差异；不破坏已有 MPV 配置。

### 批次 B：观影闭环

- 视频书签、AB 循环、片段导出。
- 下载中心（先 HTTP 直链，再 HLS/M3U8）。
- DLNA 投送与接收。
- 悬浮窗与 PIP 模式。
- 私密文件夹 PIN/生物识别。
- WebDAV 云备份。

**验收**：后台任务可取消/恢复；网络切换与进程重建后状态一致；Android 14/15 前台服务类型与通知权限合规；私密数据不进入导出文件和日志。

### 批次 C：画质与弹幕

- 弹幕匹配、搜索、本地导入、样式和屏蔽。
- HDR-toys / SDR→HDR / DV 策略。
- MEMC/FRC/Vulkan Motion 能力检测。
- 氛围模式。
- 均衡器与蓝牙音频优化。

**验收**：按设备能力显示开关；不支持时给出原因；新增 shader/native 库只打包 arm64-v8a；温度、耗电、黑屏和音画同步需真机测试。

### 批次 D：在线媒体与 AI

- Jellyfin / Emby / Plex / fnOS / 绿联。
- AI 在线 ASR、多供应商 Key、翻译引擎、ML Kit 语言包。
- 实时字幕与双语覆盖层。
- 聚合搜索、播放进度同步。

**验收**：凭据加密；API Key 不进入日志和设置导出；离线/在线失败有明确提示；翻译可取消；实时字幕延迟与占用可观测。

### 批次 E：大型独立模块

- OpenList 本地服务与 WebUI。
- 完整音乐播放器、歌词、ReplayGain、锁屏、通知、16 款 Widget。
- Lua/JS 脚本加载与管理。
- 个人中心、壁纸、统计与社区化功能。

**验收**：独立模块可开关、可卸载数据、不影响视频主链路；后台服务符合 Google Play 与国内 ROM 的后台限制；第三方许可证和资源归属清晰。

---

## 5. 移植时的合规与安全注意

1. **不要复制原版内置 API Key**：`opensubtitles_api_key`、`subdl_api_key` 等应改为用户自有或服务端代理。
2. **不要复制 PRO/广告实现**：除非重新设计商业化；当前 TPlayer 为签名 nightly 自用/开源发布更合适。
3. **脚本执行需隔离**：Lua/JS 能读取配置目录甚至访问网络时，必须明确提示风险，默认关闭。
4. **私密目录不等于加密**：若要宣称“加密”，需真正实现文件加密或 Android Keystore 保护；仅 PIN 隐藏入口只能算访问锁。
5. **设置导出需脱敏**：API Key、代理密码、WebDAV 密码、PIN 哈希、服务器 Token 默认排除。
6. **第三方模型/ shader / so 需核对许可证与来源**：尤其是 Anime4K、HDR-toys、OpenList、DLNA、音乐模块。
7. **仅 arm64-v8a 可显著减小包体**：但 FRC、DV、OpenList 等仍需逐个确认 native 依赖，不能假设 arm64 库一定存在。
8. **Android 版本差异**：通知权限、前台服务类型、后台启动、PIP、锁屏、SAF、全存储访问和 DLNA 组播锁都需要分别验证。

---

## 6. 待进一步核实清单

以下项目在资源或 Manifest 中有明确线索，但本轮尚未完成实现级确认，创建对应移植任务前应二次分析：

- [ ] 小文件过滤、白名单、网络连接隐私锁的真实键名与存储位置。
- [ ] 高级搜索筛选的条件与语法。
- [ ] Lua/JS 执行器、脚本目录、启用的具体脚本列表。
- [ ] 均衡器实现主体及作用于 MPV 还是音乐服务。
- [ ] Last.fm 是否实际用于封面/艺人信息或已废弃。
- [ ] 播放统计页的指标、数据库表和导出能力。
- [ ] Plex/Emby/Jellyfin/fnOS/绿联的真实功能边界与聚合搜索范围。
- [ ] 截图保存目录、相册扫描和分享链路。
- [ ] 片段导出的编码参数、时长限制与进度通知。
- [ ] VR/360 支持的投影格式与入口。
- [ ] 更新检查端点、签名校验与安装流程。
- [ ] 崩溃页是否上报以及上报端点。
- [ ] PRO 功能范围、广告奖励和解锁状态存储。
- [ ] 音乐缓存配额算法与 16 款 Widget 的尺寸/更新策略。

---

## 7. 证据位置

本次分析使用的主要本地产物（不属于项目源码，不建议提交）：

- 原始 APK：`dump/base.apk`、`dump/split_config.zh.apk`
- 旧版完整反编译：`d:\tools\base_decoded\sources`、`d:\tools\base_decoded\resources`
- 重新反编译：`d:\tools\base_redump\sources`
- 资源表：`d:\tools\base_redump\resources.arsc.txt`
- 中文资源表：`d:\tools\base_redump\zh-resources.txt`
- 中英文字符串：`d:\tools\base_redump\strings_bilingual.tsv`
- 已确认偏好索引：`d:\tools\base_redump\all_pref_keys.tsv`
- 当前项目：`app/src/main/java/com/viceren/tplayer/preferences`、`ui/preferences`、`ui/player`、`ui/browser`

---

**维护建议**：每完成一个移植项，在对应表格把状态改为 ✅/🟡，并补上 TPlayer 的实际 key、入口和验证设备；不要只改文档状态而不记录真机验证结果。
