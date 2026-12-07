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
        debugSymbolLevel = "none"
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
    viewBinding = true
    buildConfig = true
  }

  lint {
    // 既有 Compose 资源读取等错误先纳入基线，后续只阻断新增 lint 错误
    baseline = file("lint-baseline.xml")
  }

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
    into(layout.buildDirectory.dir("androidTest-room-schemas"))
  }

  sourceSets {
    named("androidTest") {
      assets.directories.add(
        layout.buildDirectory.dir("androidTest-room-schemas").get().asFile.absolutePath,
      )
    }
  }

  // 保证 schema 目录在 androidTest 资源合并前就绪
  tasks.matching { it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets") }
    .configureEach { dependsOn(stageRoomSchemasForAndroidTest) }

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
  implementation("com.google.android.material:material:1.13.0")
  implementation(libs.androidx.compose.material)
  implementation(libs.androidx.ui.tooling.preview)
  debugImplementation(libs.androidx.ui.tooling)
  implementation(libs.bundles.compose.navigation3)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.compose.constraintlayout)
  implementation("androidx.preference:preference-ktx:1.2.1")
  implementation("androidx.constraintlayout:constraintlayout:2.2.0")
  implementation(libs.androidx.material3.icons.extended)
  implementation(libs.androidx.compose.animation.graphics)
  implementation(libs.mediasession)
  implementation(libs.androidx.documentfile)
  implementation(libs.saveable)

  implementation(platform(libs.koin.bom))
  implementation(libs.bundles.koin)

  implementation(libs.seeker)
  implementation(libs.compose.prefs)

  implementation(libs.accompanist.permissions)
  implementation("androidx.mediarouter:mediarouter:1.6.0")
  // 媒体会话由 libs.mediasession 提供

  // 字幕翻译：ML Kit 离线翻译（59 种语言，需按需下载语言包）
  implementation("com.google.mlkit:translate:17.0.3")
  // ML Kit 翻译在“自动检测源语言”时先识别语种，避免把日语等误当成英语
  implementation("com.google.mlkit:language-id:17.0.6")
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

  testImplementation("junit:junit:4.13.2")

  // Room 迁移测试（#32）：MigrationTestHelper + AndroidJUnit4
  androidTestImplementation("androidx.room:room-testing:2.8.4")
  androidTestImplementation("androidx.test.ext:junit:1.2.1")
  androidTestImplementation("androidx.test:runner:1.6.2")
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
