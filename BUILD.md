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

## 4. 本地常用命令速查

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

---

## 5. 故障排查速查

| 现象 | 处理 |
|---|---|
| `另一个程序正在使用此文件` | 杀 java daemon → 删 intermediates → 重试（§2.1） |
| `Cannot find the schema file in the assets folder` | 删 `app/src/androidTest/assets` 与 `intermediates/assets/standardDebugAndroidTest`，重跑 `stageRoomSchemasForAndroidTest` |
| `Could not find <group>:<artifact>:<version>` | 版本号是猜的。先用 `Invoke-WebRequest` 查 maven-metadata.xml 确认存在 |
| 构建慢到无法忍受 | 推到 CI 跑，本地只留 `compileStandardDebugKotlin` |
| Room 迁移测试失败但 schema 在 `app/schemas` | `./gradlew stageRoomSchemasForAndroidTest` 重新 staging |

### 5.1 CI 失败排查（2026-12-10 实测经验）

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
本次实测：该命令本地全部通过（24 分钟），而 CI 同一 SHA 失败
→ 判定为 CI 环境问题（最可能是 free runner 的内存/并发限制：
两个 workflow 同时启动 + R8 fullMode 内存密集）。