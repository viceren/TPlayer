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

## 3. 如何获取 CI 构建的 APK

### 3.1 自动构建（每次 push 到 main）

`.github/workflows/build-apk.yml`：构建 **debug** APK 并上传 artifact。

下载方式（任选）：

```bash
# GitHub CLI（推荐）
gh run download --repo viceren/TPlayer --name tplayer-debug-<SHORT_SHA>

# 或网页：Actions → 对应 run → Artifacts → tplayer-debug-<SHORT_SHA>
```

debug APK **自带 debug 签名**，可直接安装：

```bash
adb install -r tplayer-debug-<SHORT_SHA>.apk
# 或 cli 直接下到设备
adb install -r app-standard-arm64-v8a-debug.apk
```

> `paths-ignore` 已排除 `**.md` / `docs/**`：只改文档的 push 不触发构建。

### 3.2 手动触发

Actions → "Build APK (downloadable)" → Run workflow。
用于本地没改代码、但要重新出一个包含最新 main 的 APK。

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