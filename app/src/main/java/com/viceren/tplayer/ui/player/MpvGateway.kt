package com.viceren.tplayer.ui.player

import androidx.compose.runtime.staticCompositionLocalOf
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode

/**
 * MPV 绑定层的统一入口。
 *
 * 历史问题：[MPVLib] 是 AAR 暴露的单例，全工程 29 个文件、573 处直接引用它，
 * 导致播放器逻辑无法在 JVM 上测试（只能连真机），也无法在单元测试里替换实现。
 *
 * 现在所有对 MPV 的访问都必须经过本接口；[MpvGatewayImpl] 是唯一的真实实现，
 * 由 Koin 注入，单元测试可替换为内存假实现。
 */
interface MpvGateway {
  // ---------- 属性读取 ----------
  fun getPropertyInt(property: String): Int?
  fun getPropertyDouble(property: String): Double?
  fun getPropertyBoolean(property: String): Boolean?
  fun getPropertyFloat(property: String): Float?
  fun getPropertyLong(property: String): Long?
  fun getPropertyString(property: String): String?
  fun getPropertyNode(property: String): MPVNode?

  // ---------- 属性写入 ----------
  fun setPropertyInt(property: String, value: Int)
  fun setPropertyDouble(property: String, value: Double)
  fun setPropertyBoolean(property: String, value: Boolean)
  fun setPropertyFloat(property: String, value: Float)
  fun setPropertyLong(property: String, value: Long)
  fun setPropertyString(property: String, value: String)
  fun setPropertyNode(property: String, value: MPVNode)

  // ---------- 命令与选项 ----------
  fun command(vararg args: String)
  fun setOptionString(option: String, value: String): Int

  // ---------- 属性观察（Compose collectAsState 的数据源） ----------
  fun propInt(): MPVLib.Property<Int>
  fun propDouble(): MPVLib.Property<Double>
  fun propBoolean(): MPVLib.Property<Boolean>
  fun propFloat(): MPVLib.Property<Float>
  fun propString(): MPVLib.Property<String>
  fun propNode(): MPVLib.Property<MPVNode>

  // ---------- 事件 ----------
  fun addObserver(observer: MPVLib.EventObserver)
  fun removeObserver(observer: MPVLib.EventObserver)

  // ---------- 生命周期 ----------
  fun create(context: android.content.Context)
  fun init()
  fun destroy()
  fun grabThumbnail(height: Int): android.graphics.Bitmap?

  // ---------- observeProperty 的格式常量（AAR 嵌套对象） ----------
  fun formatFlag(): Int
  fun formatDouble(): Int
  fun formatInt64(): Int
  fun formatString(): Int

  /** 注册属性观察；格式常量取 [formatFlag] 等 */
  fun observeProperty(property: String, format: Int)
}

/**
 * Compose 层获取 [MpvGateway] 的入口。
 *
 * 在播放器根组合处提供一次，所有子组件用 `LocalMpvGateway.current` 读取，
 * 避免每个 @Composable 都写一遍 `koinInject()`。
 */
val LocalMpvGateway = staticCompositionLocalOf<MpvGateway> {
  error("LocalMpvGateway 未提供：请在播放器根组合处 CompositionLocalProvider(LocalMpvGateway provides ...)")
}

/** 默认实现：原样转发给 MPV AAR 单例，不改变任何时序与语义。 */
class MpvGatewayImpl : MpvGateway {
  override fun getPropertyInt(property: String): Int? = MPVLib.getPropertyInt(property)
  override fun getPropertyDouble(property: String): Double? = MPVLib.getPropertyDouble(property)
  override fun getPropertyBoolean(property: String): Boolean? = MPVLib.getPropertyBoolean(property)
  override fun getPropertyFloat(property: String): Float? = MPVLib.getPropertyFloat(property)
  override fun getPropertyLong(property: String): Long? = MPVLib.getPropertyLong(property)
  override fun getPropertyString(property: String): String? = MPVLib.getPropertyString(property)
  override fun getPropertyNode(property: String): MPVNode? = MPVLib.getPropertyNode(property)

  override fun setPropertyInt(property: String, value: Int) = MPVLib.setPropertyInt(property, value)
  override fun setPropertyDouble(property: String, value: Double) = MPVLib.setPropertyDouble(property, value)
  override fun setPropertyBoolean(property: String, value: Boolean) = MPVLib.setPropertyBoolean(property, value)
  override fun setPropertyFloat(property: String, value: Float) = MPVLib.setPropertyFloat(property, value)
  override fun setPropertyLong(property: String, value: Long) = MPVLib.setPropertyLong(property, value)
  override fun setPropertyString(property: String, value: String) = MPVLib.setPropertyString(property, value)
  override fun setPropertyNode(property: String, value: MPVNode) = MPVLib.setPropertyNode(property, value)

  override fun command(vararg args: String) = MPVLib.command(*args)
  override fun setOptionString(option: String, value: String): Int = MPVLib.setOptionString(option, value)

  override fun propInt(): MPVLib.Property<Int> = MPVLib.propInt
  override fun propDouble(): MPVLib.Property<Double> = MPVLib.propDouble
  override fun propBoolean(): MPVLib.Property<Boolean> = MPVLib.propBoolean
  override fun propFloat(): MPVLib.Property<Float> = MPVLib.propFloat
  override fun propString(): MPVLib.Property<String> = MPVLib.propString
  override fun propNode(): MPVLib.Property<MPVNode> = MPVLib.propNode

  override fun addObserver(observer: MPVLib.EventObserver) = MPVLib.addObserver(observer)
  override fun removeObserver(observer: MPVLib.EventObserver) = MPVLib.removeObserver(observer)

  override fun create(context: android.content.Context) = MPVLib.create(context)
  override fun init() = MPVLib.init()
  override fun destroy() = MPVLib.destroy()
  override fun grabThumbnail(height: Int): android.graphics.Bitmap? = MPVLib.grabThumbnail(height)

  override fun formatFlag(): Int = MPVLib.MpvFormat.MPV_FORMAT_FLAG
  override fun formatDouble(): Int = MPVLib.MpvFormat.MPV_FORMAT_DOUBLE
  override fun formatInt64(): Int = MPVLib.MpvFormat.MPV_FORMAT_INT64
  override fun formatString(): Int = MPVLib.MpvFormat.MPV_FORMAT_STRING
  override fun observeProperty(property: String, format: Int) = MPVLib.observeProperty(property, format)
}

/**
 * 测试与预览用假实现：属性走内存 Map，命令记录到 [issuedCommands]，不触碰 native 层。
 *
 * 注意：属性观察（propInt 等）返回的 [MPVLib.Property] 与 native 事件流绑定，无法在 JVM 上
 * 模拟，会抛出明确异常。因此单测目标是已抽出的纯逻辑（如 [AiSubtitleProgress]），
 * 而不是持有观察流的 ViewModel 本身。
 */
class FakeMpvGateway : MpvGateway {
  private val strings = mutableMapOf<String, String>()
  private val ints = mutableMapOf<String, Int>()
  private val doubles = mutableMapOf<String, Double>()
  private val booleans = mutableMapOf<String, Boolean>()
  private val commands = mutableListOf<List<String>>()

  override fun getPropertyInt(property: String): Int? = ints[property]
  override fun getPropertyDouble(property: String): Double? = doubles[property]
  override fun getPropertyBoolean(property: String): Boolean? = booleans[property]
  override fun getPropertyFloat(property: String): Float? = doubles[property]?.toFloat()
  override fun getPropertyLong(property: String): Long? = ints[property]?.toLong()
  override fun getPropertyString(property: String): String? = strings[property]
  override fun getPropertyNode(property: String): MPVNode? = null

  override fun setPropertyInt(property: String, value: Int) { ints[property] = value }
  override fun setPropertyDouble(property: String, value: Double) { doubles[property] = value }
  override fun setPropertyBoolean(property: String, value: Boolean) { booleans[property] = value }
  override fun setPropertyFloat(property: String, value: Float) { doubles[property] = value.toDouble() }
  override fun setPropertyLong(property: String, value: Long) { ints[property] = value.toInt() }
  override fun setPropertyString(property: String, value: String) { strings[property] = value }
  override fun setPropertyNode(property: String, value: MPVNode) = Unit

  override fun command(vararg args: String) { commands += args.toList() }
  override fun setOptionString(option: String, value: String): Int = 0

  override fun propInt(): MPVLib.Property<Int> = observationUnsupported()
  override fun propDouble(): MPVLib.Property<Double> = observationUnsupported()
  override fun propBoolean(): MPVLib.Property<Boolean> = observationUnsupported()
  override fun propFloat(): MPVLib.Property<Float> = observationUnsupported()
  override fun propString(): MPVLib.Property<String> = observationUnsupported()
  override fun propNode(): MPVLib.Property<MPVNode> = observationUnsupported()

  override fun addObserver(observer: MPVLib.EventObserver) = Unit
  override fun removeObserver(observer: MPVLib.EventObserver) = Unit

  override fun create(context: android.content.Context) = Unit
  override fun init() = Unit
  override fun destroy() = Unit
  override fun grabThumbnail(height: Int): android.graphics.Bitmap? = null

  override fun formatFlag(): Int = 1
  override fun formatDouble(): Int = 3
  override fun formatInt64(): Int = 4
  override fun formatString(): Int = 0

  override fun observeProperty(property: String, format: Int) = Unit

  /** 测试辅助：已发出的命令序列 */
  val issuedCommands: List<List<String>> get() = commands.toList()

  /** 测试辅助：读取当前字符串属性，缺省回退 */
  fun stringOf(property: String, default: String = ""): String = strings[property] ?: default

  private fun observationUnsupported(): Nothing = throw UnsupportedOperationException(
    "FakeMpvGateway 不支持属性观察（propInt 等与 native 事件流绑定）；请测试抽出的纯逻辑，如 AiSubtitleProgress",
  )
}