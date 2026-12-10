import com.android.build.api.variant.FilterConfiguration
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose.compiler)
  alias(libs.plugins.kotlinx.serialization)
  alias(libs.plugins.ksp)
  alias(libs.plugins.room)
}

android {
  namespace = "com.viceren.tplayer"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.viceren.tplayer"
    // 仅适配 Android 15/16/17（API 35/36/37）
    minSdk = 35
    targetSdk = 37
    versionCode = 129
    versionName = "1.2.9"

    // Android 15+ 原生支持矢量图，无需 AppCompat 兼容方案
    vectorDrawables {
      useSupportLibrary = false
    }

    buildConfigField("String", "GIT_SHA", "\"${getCommitSha()}\"")
    buildConfigField("int", "GIT_COUNT", getCommitCount())
  }

  flavorDimensions += "distribution"

  productFlavors {
    create("standard") {
      dimension = "distribution"
      buildConfigField("boolean", "ENABLE_UPDATE_FEATURE", "true")
    }
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }

  splits {
    abi {
      isEnable = true
      reset()
      // 仅产出 arm64-v8a 单一架构包，不再生成内容重复的 universal 包
      include("arm64-v8a")
      isUniversalApk = false
    }
  }

  buildTypes {
    named("release") {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
      ndk {
        // "symbol_table"：只把 .symtab 收进 APK（约几百 KB），不塞 .debug_info
        // / .debug_line（那会让 release 包大出数 MB）。
        // 原先的 "none" 意味着自研 JNI（libtplayer_llm.so / sherpa-onnx-jni /
        // llama.cpp）线上崩溃只有裸地址、无法还原调用栈（#12）。
        debugSymbolLevel = "symbol_table"
      }
    }

    create("preview") {
      initWith(getByName("release"))
      signingConfig = null
      applicationIdSuffix = ".preview"
      versionNameSuffix = "-${getCommitCount()}"
    }

    named("debug") {
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-${getCommitCount()}"
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    // #14：viewBinding 已移除。原唯一使用者 player_layout.xml 只是
    // "MPVView + ComposeView 两个填满尺寸的兄弟节点"，PlayerActivity 改为
    // 代码构建等价视图树，无需 inflate/绑定。
    buildConfig = true
  }

  testOptions {
    unitTests {
      // #32：让 JVM 单测中的 android.jar 方法返回默认值（null/0/false）而不是抛
      // "Method not mocked"。HTTP repository 的 search() 路径只用到 Log.e /
      // Uri.encode 这类无副作用的 stub 方法；不引入 Robolectric 的成本即可
      // 让 MockWebServer 契约测试跑在纯 JVM 上。
      isReturnDefaultValues = true
    }
  }

  lint {
    // 既有 Compose 资源读取等错误先纳入基线，后续只阻断新增 lint 错误
    baseline = file("lint-baseline.xml")
  }

  // 注（#41）：AGP 的 baselineProfile {} DSL 需 androidx.baselineprofile
  // **Gradle 插件**才可用（不是 AGP 内置）。当前只做"零插件"的一半：
  // profileinstaller 依赖 + 手工 baseline-prof.txt（AGP 会自动打包并在
  // release 合成 baseline.prof）。自动采集需引入 :baselineprofile 模块，
  // 属新 Gradle 模块的基建改动，留待独立迭代（见计划文档 #41 决策材料）。

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
      excludes += "META-INF/DEPENDENCIES"
      excludes += "META-INF/LICENSE*"
      excludes += "META-INF/NOTICE*"
      excludes += "META-INF/*.kotlin_module"
      excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
    jniLibs {
      // 原生库不压缩、安装时不释放，直接 mmap 加载，降低安装体积并加快启动
      useLegacyPackaging = false
    }
  }

  // Room 迁移测试（#32）：Room 插件导出的 schema 目录是「包名.首字母小写类名」
  // （com.viceren.tplayer.database.mpvExDatabase），而 MigrationTestHelper 在
  // androidTest assets 里按「com.viceren.tplayer.database.MpvExDatabase/<n>.json」
  // 查找。此任务把每个 schema 子目录复制到构建目录，目录名末段首字母复原为大写。
  val stageRoomSchemasForAndroidTest by tasks.registering(Sync::class) {
    File(projectDir, "schemas").listFiles()
      ?.filter { it.isDirectory }
      ?.forEach { dir ->
        val fixed = dir.name.substringBeforeLast('.') + "." +
          dir.name.substringAfterLast('.').replaceFirstChar { it.uppercaseChar() }
        from(dir) { into(fixed) }
      }
    // 注意：目标必须是**源码树**里的 androidTest/assets（已 gitignore），
    // 而不是 build/ 下的目录。曾把 build/androidTest-room-schemas 同时注册为
    // androidTest sourceSet 的 assets 目录，导致 Sync 写入与
    // mergeStandardDebugAndroidTestAssets 的处理在同一路径上竞争，
    // Windows 下报"另一个程序正在使用此文件"（偶发→改依赖后稳定复现）。
    into(File(projectDir, "src/androidTest/assets"))
  }

  sourceSets {
    named("androidTest") {
      // src/androidTest/assets 本来就是该 sourceSet 的默认 assets 目录，
      // 无需（也不能）再注册 build 目录。
    }
  }

  // 保证 schema 目录在 androidTest 资源合并前就绪
  tasks.matching { it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets") }
    .configureEach { dependsOn(stageRoomSchemasForAndroidTest) }

  // #70：禁用 Room 插件自带的 schema 自动复制任务。
  // Room Gradle Plugin 会生成 copyRoomSchemasToAndroidTestAssetsStandardDebugAndroidTest，
  // 把 app/schemas 原样（**小写目录名** com.viceren.tplayer.database.mpvExDatabase）
  // 复制到 build/generated/assets。它与上面的 stageRoomSchemasForAndroidTest
  // （输出**大写** MpExDatabase，MigrationTestHelper 要的名字）并存，
  // mergeStandardDebugAndroidTestAssets 同时读到两个目录，最终 APK 打的是小写
  // → 设备测试报 "Cannot find the schema file ... Missing file:
  //   com.viceren.tplayer.database.MpvExDatabase/5.json"（2026-12-11 实证）。
  // 数据库类本身是 com.viceren.tplayer.database.MpvExDatabase（大写 M），
  // 故测试要求的名字是对的，是 Room 插件的导出目录名用了小写约定。
  // 禁用它后由 stageRoomSchemasForAndroidTest 单一来源提供大写版本。
  tasks.matching { it.name.startsWith("copyRoomSchemasToAndroidTestAssets") }
    .configureEach { enabled = false }

  // Gradle 9 隐式依赖校验：lint 的 androidTest 模型/分析任务读取
  // androidTest sourceSet 的 assets（即 src/androidTest/assets，含暂存的
  // Room schema）。staging 任务写入该源码树目录，必须显式声明依赖，
  // 否则同一次构建里同时跑 lint 与 androidTest 会因"输出被无依赖任务
  // 使用"校验失败。（该问题在迭代 2 引入时未暴露：当时 lint 与
  // androidTest 总是分开执行。）
  tasks.matching {
    (it.name.startsWith("generate") && it.name.endsWith("AndroidTestLintModel")) ||
      (it.name.startsWith("lintAnalyze") && it.name.endsWith("AndroidTest"))
  }.configureEach { dependsOn(stageRoomSchemasForAndroidTest) }

  // #12：分离自研 JNI 的完整调试符号（.so.dbg）供崩溃平台上传。
  // 线上 release 只带 .symtab（见 ndk.debugSymbolLevel），llama.cpp /
  // sherpa-onnx / libtplayer_llm 的原生崩溃栈需要 .so.dbg 才能还原符号。
  // llvm-objcopy 由 NDK toolchain 提供；缺失时任务自动跳过。
  val exportNativeSymbols by tasks.registering(Exec::class) {
    group = "build"
    description = "Separate .so.dbg debug symbols for crash reporting"
    val outDir = layout.buildDirectory.dir("native-symbols")
    outputs.dir(outDir)
    // 项目自编译的 JNI 库（第三方库不带源码，其 .symtab 已随 release 分发）
    val libs = listOf(
      File(projectDir, "src/main/jniLibs/arm64-v8a/libtplayer_llm.so"),
    )
    inputs.files(libs)
    // NDK 路径：优先 local.properties 的 sdk.dir，其次 ANDROID_HOME / ANDROID_SDK_ROOT；
    // 工具按当前 host 平台探测。
    val sdkDirProp = rootProject.layout.projectDirectory.file("local.properties").asFile
      .takeIf { it.exists() }
      ?.readLines()
      ?.firstOrNull { it.startsWith("sdk.dir=") }
      ?.substringAfter("sdk.dir=")
      ?.trim()
    val androidSdkRoot = sdkDirProp
      ?: System.getenv("ANDROID_HOME")
      ?: System.getenv("ANDROID_SDK_ROOT")
      ?: ""
    val hostTag = if (System.getProperty("os.name").startsWith("Windows", true)) "windows-x86_64" else "linux-x86_64"
    val objcopy = File(androidSdkRoot, "ndk")
      .walk()
      .maxDepth(1)
      .filter { it.isDirectory }
      .flatMap { ndkHome -> sequenceOf(File(ndkHome, "toolchains/llvm/prebuilt/$hostTag/bin/llvm-objcopy.exe"), File(ndkHome, "toolchains/llvm/prebuilt/$hostTag/bin/llvm-objcopy")) }
      .firstOrNull { it.exists() }
    onlyIf { objcopy != null && libs.all { it.exists() } }
    workingDir(outDir.get().asFile)
    commandLine = buildList {
      add(objcopy!!.absolutePath)
      add("--only-keep-debug")
      libs.forEach { lib ->
        add(lib.absolutePath)
        add("${lib.nameWithoutExtension}.so.dbg")
      }
    }
  }

  @Suppress("UnstableApiUsage")
  androidResources {
    generateLocaleConfig = true
  }
}

androidComponents {
  val abiCodes = mapOf(
    "arm64-v8a" to 2
  )

  onVariants { variant ->
    variant.outputs.forEach { output ->
      val abi = output.filters
        .find { it.filterType == FilterConfiguration.FilterType.ABI }
        ?.identifier

      output.versionCode.set(
        (output.versionCode.orNull ?: 0) * 10 + (abiCodes[abi] ?: 0)
      )
    }
  }
}

kotlin {
  compilerOptions {
    freeCompilerArgs.addAll(
      "-Xwhen-guards",
      "-Xcontext-parameters",
      "-Xannotation-default-target=param-property",
      "-opt-in=com.google.accompanist.permissions.ExperimentalPermissionsApi",
      "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
    )
    jvmTarget.set(JvmTarget.JVM_17)
  }
}

composeCompiler {
  includeSourceInformation = true
}

room {
  schemaDirectory("$projectDir/schemas")
}

dependencies {
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.material3.android)
  // 见 libs.versions.toml 里 androidx-compose-foundation 的注释：
  // 消除 material3-alpha15 造成的 foundation(alpha06)/ui(rc01) 混装，
  // 否则真机一进主界面就 NoSuchMethodError 崩溃。
  implementation(libs.androidx.compose.foundation)
  implementation(libs.androidx.compose.animation)
  implementation(libs.material.views)
  implementation(libs.androidx.compose.material)
  implementation(libs.androidx.ui.tooling.preview)
  debugImplementation(libs.androidx.ui.tooling)
  implementation(libs.bundles.compose.navigation3)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.compose.constraintlayout)
  // #37 依赖治理：已移除 androidx.preference:preference-ktx（该库已归档）。
  // 全工程只用了 PreferenceManager.getDefaultSharedPreferences 一处，已由
  // preferences/preference/DefaultSharedPreferences.kt 等价替代
  // （文件名 <packageName>_preferences + MODE_PRIVATE 完全一致，用户偏好
  // 数据零迁移；原先 essence 的 androidx.preference preference XML 资源也
  // 不再与 R.string 定义冲突）。
  // #14：移除 View 版 constraintlayout。原唯一用途是 player_layout.xml 的
  // 根节点与 AI 字幕面板的 LayoutParams；PlayerActivity 已改为
  // FrameLayout + ViewGroup.LayoutParams，功能等价。
  // （注意：Compose 版 constraintlayout-compose 仍在用，见上一行，不要误删。）
  implementation(libs.androidx.material3.icons.extended)
  implementation(libs.androidx.compose.animation.graphics)
  implementation(libs.mediasession)
  implementation(libs.androidx.documentfile)
  implementation(libs.saveable)
  // #43：显式声明 core-ktx（此前靠传递依赖隐式引入）。
  // 提供 Uri.parse→toUri、prefs.edit()→prefs.edit{}、Color.parseColor→toColorInt
  // 三个 KTX 扩展，同时消除 UseKtx lint 噪声。
  implementation(libs.androidx.core.ktx)
  // #41 启动性能：Baseline Profile 安装器。AGP release 构建会自动把
  // app/src/main/baseline-prof.txt（或 androidx.startup 生成的 profile）
  // 合成为 baseline.prof 打进 APK；本库在首启时将其安装到 ART。
  implementation(libs.profileinstaller)

  implementation(platform(libs.koin.bom))
  implementation(libs.bundles.koin)

  implementation(libs.seeker)
  implementation(libs.compose.prefs)

  implementation(libs.accompanist.permissions)
  implementation(libs.mediarouter)
  // 媒体会话由 libs.mediasession 提供

  // 字幕翻译：ML Kit 离线翻译（59 种语言，需按需下载语言包）
  implementation(libs.mlkit.translate)
  // ML Kit 翻译在“自动检测源语言”时先识别语种，避免把日语等误当成英语
  implementation(libs.mlkit.language.id)
  // 本地大模型翻译（GGUF / llama.cpp）使用自编译 NDK 库，见 app/src/main/jniLibs/arm64-v8a

  implementation(libs.room.runtime)
  ksp(libs.room.compiler)
  implementation(libs.room.ktx)

  implementation(libs.kotlinx.immutable.collections)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.okhttp)

  implementation(libs.truetype.parser)
  implementation(libs.fsaf)
  implementation(libs.mediainfo.lib)
  implementation(files("libs/mpv-android-lib-v0.0.1.aar"))

  // Network protocol libraries
  implementation(libs.smbj)
  implementation(libs.commons.net)
  implementation(libs.sardine.android) {
    exclude(group = "xpp3", module = "xpp3")
  }
  implementation(libs.nanohttpd)
  implementation(libs.lazycolumnscrollbar)
  implementation(libs.reorderable)

  testImplementation(libs.junit)
  // #32：repository 层 HTTP 测试基建。MockWebServer 用本地 Socket 起真实 HTTP
  // 服务，可断言请求的 path/query/header 与响应解析、错误分支。
  // 用 okhttp 同版本，避免测试与生产客户端行为不一致。
  testImplementation("com.squareup.okhttp3:mockwebserver:${libs.versions.okhttp.get()}")
  testImplementation(libs.kotlinx.coroutines.test)
  // #32：为只在"保存文件"路径才用到 Context/Preferences 的 HTTP repository
  // 提供桩件，使 search() 这类纯网络契约可在 JVM 单测中验证
  testImplementation(libs.mockito.kotlin)
  // JVM 单测里 android.jar 的 org.json.JSONObject 是 stub（抛 not-mocked）。
  // OnlineAsrClient 解析响应体要用 JSONObject，补一个真实实现到测试类路径。
  testImplementation(libs.org.json)

  // Room 迁移测试（#32）：MigrationTestHelper + AndroidJUnit4
  androidTestImplementation(libs.room.testing)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
}

/* ---------------- Git helpers ---------------- */

fun getCommitCount(): String =
  runCommand("git rev-list --count HEAD") ?: "0"

fun getCommitSha(): String =
  runCommand("git rev-parse --short HEAD") ?: "unknown"

fun runCommand(command: String): String? =
  try {
    val parts = command.split(' ')
    val process = ProcessBuilder(parts)
      .redirectErrorStream(true)
      .start()

    val output = process.inputStream
      .bufferedReader()
      .readText()
      .trim()

    process.waitFor()
    output.ifEmpty { null }
  } catch (e: Exception) {
    null
  }
