# 构建策略

> 2026-12-10 由项目所有者决定：**APK 一律由 GitHub Actions 构建并下载，
> 不在本地构建 APK。** 本文档记录该决定、原因与分工边界。

---

## 1. 分工：CI 做什么，本地做什么

| 任务 | 位置 | 理由 |
|---|---|---|
| `assembleStandardDebug` / `assembleStandardRelease` | **CI** | 见 §2 原因 |
| 真机安装的 APK | **CI 产物下载** | 见 §3 下载方式 |
| `testStandardDebugUnitTest`（单测） | 本地 + CI 各跑 | 本地约 1–2 分钟，反馈快 |
| `lintStandardDebug` / `lintVitalStandardRelease` | 本地 + CI 各跑 | 同上；release 侧 lint 本地约 4–7 分钟，赶时间可只跑 debug |
| `compileStandardDebugKotlin` | 本地 | 秒级，改完立刻验证编译 |
| `connectedStandardDebugAndroidTest` | 本地 | 需设备在手边，CI runner 无设备 |

**一条经验法则**：改动只涉及 Kotlin 源码时，本地跑
`compileStandardDebugKotlin` 即可；涉及构建脚本 / 依赖 / 资源时，
直接推 CI 看结果，别在本地反复试。

---

## 2. 为什么本地不构建 APK

具体故障记录（2026-12-10 一天内复现 6 次以上）：

### 2.1 AGP worker 并发写导致文件锁

```
> Task :app:mergeStandardDebugAndroidTestAssets FAILED
Caused by: java.nio.file.FileSystemException:
  ...\mergeStandardDebugAndroidTestAssets\com.viceren.tplayer.database.MpvExDatabase\5.json:
  另一个程序正在使用此文件
```

特征与应对（按有效性排序）：

1. **杀陈旧 Gradle daemon**（最有效）：`Get-Process java | Stop-Process -Force`
   —— 曾有个 cpu=23945s、运行 9 小时的 daemon 持有资源，杀掉后立刻成功。
   **先做这一步，不要改构建配置**（此前有三次误改为构建配置，均无效）。
2. `--rerun-tasks`：可能反而提高冲突概率（worker 全量重跑）。
3. 删除 `app/build/intermediates/assets/standardDebugAndroidTest` 后再构建。

### 2.2 构建时长

单个 `assembleStandardRelease` 本地 6–19 分钟（R8 fullMode + 资源裁剪）。
期间本地编辑与构建互相争抢，且 Windows 文件索引/杀毒软件会额外造成锁。

### 2.3 增量状态陈旧

曾出现 APK 内 schema 目录名仍是旧的小写 `mpvExDatabase`，而
`MigrationTestHelper` 要的是大写 `MpvExDatabase` → 设备测试报
`Cannot find the schema file in the assets folder`。
强制删 intermediates + 重打包才恢复。这类问题在 CI 的干净工作区里不存在。

---

## 3. 凭证与推送规则（**强制**）

> 2026-12-10 项目所有者明确要求，违反本条等同越权操作：

### 3.0 推送必须得到明确指令

**本地提交推送到 GitHub 之前，必须得到所有者的明确指令**
（例如"现在推送""push 到 github"）。不得因为"改了代码""要触发 CI"
"积压了很多提交"等理由擅自 `git push`。

原因：push 是不可逆的远端操作，会影响 Actions 配额、仓库历史、
以及他人可见的状态。

**当前状态**：本地提交尚未推送，需所有者明确指令后才执行。

### 3.1 只保留最新 + 只保留一天

按所有者 2026-12-10 两条要求：

**（a）只保留最新**：每次构建的 APK 覆盖上一次，不累积历史版本。三重保证：

1. artifact 名固定为 `tplayer-debug`（不含 commit SHA）。`upload-artifact@v4`
   对同名 artifact 是**覆盖**语义，旧文件被直接替换
2. `retention-days: 1` 作为第二道保险
3. `concurrency` + `cancel-in-progress: true` 取消进行中的旧构建

**（b）保留一天**（省 Actions 存储配额）：

`retention-days: 1` —— artifact **存在一天后自动删除**。

> ⚠️ **副作用**：超过 24 小时未下载，artifact 就没了。届时不能从
> Actions 页面下载，需要重新触发一次构建：
> Actions → "Build APK (downloadable)" → Run workflow（`workflow_dispatch`）。
>
> 同理，想对比两个版本的 APK 必须在覆盖/过期前自行下载留存。

下载命令（固定名，拿到的即当前最新一次）：

```bash
gh run download --repo viceren/TPlayer --name tplayer-debug
```

### 3.2 获取 APK

```bash
# GitHub CLI（固定名，拿到的一定是最新一次构建）
gh run download --repo viceren/TPlayer --name tplayer-debug

# 网页：Actions → 最新一次 run → Artifacts → tplayer-debug
```

debug APK **自带 debug 签名**，可直接安装：

```bash
adb install -r app-standard-arm64-v8a-debug.apk
```

> `paths-ignore` 已排除 `**.md` / `docs/**`：只改文档的 push 不触发构建。
> 也可 Actions → "Build APK (downloadable)" → Run workflow 手动触发。

---

### 3.3 release 包（混淆 + 资源裁剪）

走 `release.yml` / `pre-release.yml` / `auto-release.yml`，产物经
`.github/actions/sign-apk` 签名（keystore 由 repo secrets 提供，
**不要提交 keystore**）。release 包名含 `-unsigned-` 的是未签名中间产物。

---

## 4. 真机验证流程（标准操作，2026-12-10 起）

> 项目所有者决定：**APK 由 CI 构建 → 下载 → 装机 → 真机验证，以后都这么做。**
> 不在本地构建 APK 用于真机（本地签名与 CI 不同，覆盖安装会
> `INSTALL_FAILED_UPDATE_INCOMPATIBLE`）。

### 4.1 标准步骤

```bash
# 1. 等 CI 跑完（push 自动触发 build-apk.yml），用固定名下载最新 APK
gh run download --repo viceren/TPlayer --name tplayer-debug

# 2. 装机（先卸旧版，避免签名不匹配）
adb uninstall com.viceren.tplayer.debug
adb install -r app-standard-arm64-v8a-debug.apk

# 3. 授权（每次重装后都要给）
adb shell pm grant com.viceren.tplayer.debug android.permission.READ_MEDIA_VIDEO
adb shell pm grant com.viceren.tplayer.debug android.permission.POST_NOTIFICATIONS
adb shell appops set com.viceren.tplayer.debug MANAGE_EXTERNAL_STORAGE allow   # 关键！

# 4. 启动
adb shell am start -n com.viceren.tplayer.debug/com.viceren.tplayer.MainActivity

# 5. 清日志后操作，再查崩溃
adb logcat -c
adb shell input swipe 540 1600 540 600 400     # 触摸滚动，触发手势路径
adb logcat -d | grep -E "FATAL EXCEPTION|NoSuchMethodError"

# 6. UI 文本检查（验证格式化/本地化是否正确）
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml
```

**必须真的触摸/滚动**——纯 `am start` 只走到首屏绘制，触发不了
手势路径。本次 `ScrollableNode.onPointerEvent` 的崩溃就只有在触摸后才出现。

权限要点：漏掉 `MANAGE_EXTERNAL_STORAGE`（step 3 的 appops）时应用会停在
"需要存储访问权限"页，看不到文件列表，容易被误判为"启动失败"。

### 4.2 本地为何测不出（本流程存在的理由）

本地能做的验证（单测 240、lint、编译、release 构建全过）与真机的差距：

| | 本地 | 真机 |
|---|---|---|
| 编译期 API 兼容 | ✅ | ✅ |
| **运行时依赖版本混装** | ❌ 测不出 | ✅ 一启动就崩 |
| **签名/装机** | ❌ 测不出 | ✅ |
| **格式化字符串实际显示** | ❌ 测不出 | ✅ 能看到 `1.0 GB` |
| 手势路径（触摸事件） | ❌ 测不出 | ✅ |

**结论：依赖一致性属于"编译期不报、运行时才炸"的问题。**
本次 compose foundation(alpha06)/ui(rc01) 混装即是典型：240 个单测
+ lint + release 构建全绿，装机 3 秒后崩溃。

### 4.3 已验证的检查点

每次真机验证至少覆盖：

- [ ] 主界面启动无崩溃
- [ ] **触摸滚动**后无崩溃（触发手势路径）
- [ ] 文件大小显示（`1.0 GB` 等 FormatUtils 格式）
- [ ] 播放器启动播放无崩溃
- [ ] `adb logcat -d` 无 `FATAL EXCEPTION` / `NoSuchMethodError`

### 4.4 首次完整执行记录（2026-12-11，迭代 71）

第一次按本文档从零走完整个流程，**全绿**：

| 检查点 | 结果 | 证据 |
|---|---|---|
| 下载 CI artifact | ✅ | `tplayer-debug` 78.55MB / 20.5s |
| 装机 | ✅ | `Success` |
| 启动 + 触摸滚动无崩溃 | ✅ | logcat 无 `NoSuchMethodError`（compose 混装修复得到确认） |
| 文件大小格式 | ✅ | UI 文本 `Camera` / `15 Videos` / **`1.0 GB`** |
| 播放器播放 | ✅ | logcat `playing=true` + 锁屏截图显示 `正在播放` 与媒体控制键 |
| Room 迁移 + CredentialCrypto | ✅ | **`OK (11 tests)`**（此前 3 个迁移测试一直失败，见 §5.4） |

**流程中踩到并已验证的三件事**：

1. **跑 instrumentation 前必须卸载**（§4 步骤 2 的重要性在此时才显出来）：
   设备上装着 CI 版而 Gradle 要装自己构建的版，签名不同 →
   `INSTALL_FAILED_UPDATE_INCOMPATIBLE`。若不先 `adb uninstall`，
   `connectedStandardDebugAndroidTest` 直接失败。
   注意 `adb uninstall` 可能报 `DELETE_FAILED_INTERNAL_ERROR`，
   但 Gradle 的安装仍可能成功（实测如此）——**不要看到 uninstall 失败就放弃**。

2. **设备会自动 Dozing，导致 `uiautomator dump` 拿到空树**：
   这不代表应用坏了。用 `adb shell input keyevent KEYCODE_WAKEUP` 唤醒，
   或用 `am start -W` 的 `Status: ok` + logcat 证据判断（本次播放状态
   就是从 logcat 的 `SeekBarViewModel: ... playing=true` 确认的）。

3. **`screencap` 截图是最终确认手段**：
   锁屏媒体控制清晰显示文件名 + `正在播放` + 控制键，
   这是"应用真的在播"最硬的证据，比任何 logcat 都直观。

---

## 5. 故障排查速查

三条 CI/构建问题的定位路径，按症状选：

| 症状 | 章节 |
|---|---|
| CI `failure` 且 jobs 为空 | §5.2 |
| 本地全绿但真机崩 | §5.3 |
| `auto-release.yml` 偶发立即失败 | §5.1 |

### 5.1 auto-release.yml 的偶发失败（结论：平台偶发，不猜测性修改）

**症状**：push 后 run 立即 `failure`，且 jobs = 0（job 从未启动）。

**已排除的原因**（全部有实证）：

| 怀疑 | 证据 |
|---|---|
| workflow 语法错 | js-yaml 验证 6 个 workflow 全合法；CI 跑的那个 commit 版本也合法 |
| workflow 被禁用 | `state=active` |
| 仓库配额用尽 | 仓库 public，GitHub 对公开仓库无限免费分钟 |
| GitHub 故障期 | status page 显示 12/07 那次 critical 已于 20:09 恢复（早于 12/10） |
| 并发组被占 | 历史 run 全部 completed，无 in_progress 卡死 |
| 我造成的 | **12/04 就发生过一次相同症状**（那时尚未参与项目） |

**统计**：auto-release 历史 41 次 run：37 成功、4 失败（12/04、12/05、12/10×2）。
其中仅 12/05 那次是真构建失败（`Build release APK` step），其余 3 次全是
"jobs = 0"的平台级未启动。

**结论与处置**：

这是 GitHub 侧偶发的 **job 启动失败**，无日志、无 job 记录、API 也查不到
（`/logs` 返回 404）。**我们没有可靠的代码级修复手段**，任何改动都是猜测——
本项目已有三次"猜测性改构建配置"最后证明无效的前科（见 §2.1）。

**处置：不修改 workflow，偶发失败时手动重跑**：

1. 打开 https://github.com/viceren/TPlayer/actions
2. 找到失败的 run → 右上 **Re-run jobs**
3. 或在代码无变动时，`workflow_dispatch` 手动触发

它**不影响** `build-apk.yml`（两者独立；build-apk 在同期全部成功）。

**这条的经验价值**：区分"我能修的"与"我只能记录的"。把三类症状写清
（§5.1：failure+jobs 空 = 语法错；§5.2：编译全过但运行时崩 = 依赖混装；
§5.3：语法对但 jobs 仍空 = 平台偶发），下次遇到同类症状不必从零查 40 分钟。

| 现象 | 处理 |
|---|---|
| `另一个程序正在使用此文件` | 杀 java daemon → 删 intermediates → 重试（§2.1） |
| `Cannot find the schema file in the assets folder` | **已根治（2026-12-11，见 §5.4）**。此前靠删 intermediates 临时缓解，但会反复 |
| `Could not find <group>:<artifact>:<version>` | 版本号是猜的。先用 `Invoke-WebRequest` 查 maven-metadata.xml 确认存在 |
| 构建慢到无法忍受 | 推到 CI 跑，本地只留 `compileStandardDebugKotlin` |

### 5.2 CI 失败排查（2026-12-10 实测经验）

**先判断症状类别**——这决定排查方向，避免在错误的方向上花 20 分钟：

| 症状 | 含义 | 方向 |
|---|---|---|
| run `failure` 且 **jobs 列表为空** | workflow 文件语法错误，job 从未启动 | 验证 YAML，别查构建日志 |
| run `failure` 且有失败 step | 真构建失败 | 看该 step 日志 |
| run `cancelled` | 被 `concurrency/cancel-in-progress` 取消 | 正常现象 |

**匿名拿不到 logs**（`/actions/runs/{id}/logs` 返回 403，`/jobs` 返回空）。
可用信息：`GET /repos/{owner}/{repo}/actions/runs`（公开仓库可匿名），
能看到每个 run 的 status/conclusion/head_sha/时间。

**YAML 裸冒号陷阱（本次实例）**：
`- name: Sanity: unit tests` 的值含第二个`: `，被当作嵌套 mapping，
报 `bad indentation of a mapping entry`。修复：值加双引号。
**凡 name 值里出现冒号都加引号。**

**验证 workflow 的可靠方式**（不依赖 CI）：
```bash
# 一次性安装解析器
npm install js-yaml --prefix /tmp/yamlcheck
node -e "const y=require('/tmp/yamlcheck/node_modules/js-yaml'),f=require('fs');
 y.load(f.readFileSync('.github/workflows/build-apk.yml','utf8')) && console.log('YAML OK')"
```
本次 6 个 workflow 里只有 `build-apk.yml` 有这个问题，其余全部合法。

**本地复现 CI 命令**（区分"代码问题"与"环境问题"）：
```bash
# 删 build 目录模拟 CI 干净工作区，再跑 CI 的同一条命令
rm -rf app/build build
./gradlew testStandardDebugUnitTest lintStandardDebug lintVitalStandardRelease assembleStandardRelease
```

### 5.3 依赖混装（"编译全过但真机炸"）——本次最贵的教训

**症状**：本地单测/lint/编译/release 构建全绿，装机后 3 秒崩溃：

```
java.lang.NoSuchMethodError: No virtual method getPan()I in class
androidx/compose/ui/input/pointer/PointerEventType$Companion
	  at androidx.compose.foundation.gestures.ScrollableNode.onPointerEvent
```

**诊断三步**（本次实测路径）：

1. **从 APK 读真实版本**（不要信依赖树的第一印象）：
   ```powershell
   Add-Type -AssemblyName System.IO.Compression.FileSystem
   $z = [System.IO.Compression.ZipFile]::OpenRead($apk)
   $z.Entries | Where-Object { $_.FullName -like 'META-INF/*.version' } | ForEach-Object {
     $s = New-Object System.IO.StreamReader($_.Open()); "$($_.FullName) = $($s.ReadToEnd().Trim())"; $s.Close()
   }
   ```
   → 发现 `foundation=1.11.0-alpha06` 而 `ui=1.11.0-rc01`（混装）

2. **查谁提升了版本**：
   ```bash
   ./gradlew :app:dependencies --configuration standardDebugRuntimeClasspath > deps.txt
   # 搜 "foundation:1.11.0-alpha06"，看点号 (c) = constraint
   ```
   → 发现是 `material3:1.5.0-alpha15`（显式钉的 alpha 版）
   自身元数据不同步：pom 要 foundation alpha06，constraint 要 ui rc01

3. **对照 BOM 声明的版本**：
   ```bash
   curl -s https://dl.google.com/dl/android/maven2/androidx/compose/compose-bom/2026.03.00/compose-bom-2026.03.00.pom | grep -A2 'foundation"'
   ```
   → BOM 声明 1.10.5，说明 1.11.0 全是某个依赖自己拉进来的

**修复**：显式为冲突的组件声明统一版本（`libs.versions.toml` + `build.gradle.kts`），
把混装方抬到同一档次。修复后需重看依赖树确认**所有**路径都收敛。

**根因教训**：显式钉某个 alpha 版库（我们为 Expressive API 钉 material3
1.5.0-alpha15）时，**必须检查它的传递依赖是否与 BOM 冲突**——
alpha 版的依赖元数据可能自身不同步（Google 的 alpha bug，不是我们的错）。

---

### 5.4 Room schema 双源冲突（2026-12-11 根治，曾是"反复删 intermediates"的无底洞）

**症状**：设备测试报

```
java.io.FileNotFoundException: Cannot find the schema file in the assets folder.
  Missing file: com.viceren.tplayer.database.MpvExDatabase/5.json
```

且该症状**反复出现**：删 `intermediates`、杀 daemon、`--rerun-tasks`
各自能"治好"一次，然后又复发。此前三轮都按"增量状态陈旧"处理（缓解而非根治）。

**真正的根因（两个源竞争）**：

| 源 | 目录名 | 产出者 |
|---|---|---|
| `app/schemas` → `src/androidTest/assets` | `MpvExDatabase`（**大写**，正确） | 我们的 `stageRoomSchemasForAndroidTest` |
| → `build/generated/assets` | `mpvExDatabase`（**小写**） | **Room 插件自动的** `copyRoomSchemasToAndroidTestAssetsStandardDebugAndroidTest` |

数据库类是 `com.viceren.tplayer.database.MpvExDatabase`（**大写 M**），
`MigrationTestHelper` 按类名找 —— **测试要的名字是对的**，是 Room 插件的
导出目录名用了小写约定。两个源都被 `mergeStandardDebugAndroidTestAssets`
读，最终打进 APK 的那个不稳定 → 症状时好时坏。

**诊断手法（值得复用的）**：用通配符全盘搜目录名，看有几份：

```powershell
Get-ChildItem 'D:\A - TPlayer' -Recurse -Directory -Filter '*mpvExDatabase*' |
  Where-Object { $_.FullName -like '*\build\*' } | ForEach-Object { "$($_.FullName)" }
```

这次一下就看出 build 下有 3 份（generated/assets 小写、merge 大写、
compressed 小写），配合任务列表里陌生的 `copyRoomSchemasToAndroidTestAssets`
才定位到"Room 插件自己也复制了一份"。

**根治**（`build.gradle.kts`）：

```kotlin
tasks.matching { it.name.startsWith("copyRoomSchemasToAndroidTestAssets") }
  .configureEach { enabled = false }
```

让我们的 staging 成为唯一来源（输出测试需要的大写名）。

验证：`assembleStandardDebugAndroidTest` 后该任务显示 `SKIPPED`，
APK 内 6 个 schema 全为 `assets/com.viceren.tplayer.database.MpvExDatabase/<n>.json`，
且连续两次构建结果一致（可重复）。

> **教训**：症状反复+清理只能暂时缓解 = 有两个源在竞争，别继续跟
> "增量状态"搏斗，去搜"有几份同名产物"更快。

```bash
# 改完源码的快速验证（秒级）
./gradlew compileStandardDebugKotlin

# 提交前的常规检查
./gradlew testStandardDebugUnitTest lintStandardDebug

# 设备测试（需 adb 连接 + 已装 APK）
./gradlew connectedStandardDebugAndroidTest

# 维护 lint 基线（删除已修复问题的条目）
./gradlew updateLintBaseline
```

版本命名相关：

- `-PGIT_SHA=<sha> -PGIT_COUNT=<n>` 是本地构建时注入 BuildConfig 的参数；
  不传则为占位值。CI 由 workflow 传入真实值。
- AGP 9 **不生成** `testStandardReleaseUnitTest`：release 变体单测不可用，
  release 侧质量由 `lintVitalStandardRelease` 覆盖。
- `connectedAndroidTest` **不接受** `--tests` 过滤参数：一次跑全部。