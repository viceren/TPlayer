package com.viceren.tplayer.ui.player.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.preferences.AppearancePreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import org.koin.compose.koinInject

/**
 * 播放器 UI 样式（对齐 NeoPlayer M3E / Liquid Glass）。
 *
 * 由 [rememberPlayerUiStyle] 从偏好读取，用于统一控制：
 * 控件缩放、面板透明度、液态玻璃、动画风格与速度。
 */
data class PlayerUiStyle(
  val controlsScale: Float = 1f,
  val panelAlpha: Float = 0.85f,
  val liquidGlass: Boolean = true,
  val animStyle: AppearancePreferences.ControlsAnimStyle = AppearancePreferences.ControlsAnimStyle.Cinematic,
  val animSpeed: Float = 1f,
) {
  /** 按缩放比例换算控件尺寸 */
  fun scaled(dp: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    dp * controlsScale.coerceIn(0.7f, 1.5f)
}

val LocalPlayerUiStyle = staticCompositionLocalOf { PlayerUiStyle() }

@Composable
fun rememberPlayerUiStyle(): PlayerUiStyle {
  val prefs = koinInject<AppearancePreferences>()
  val scale by prefs.playerControlsScale.collectAsState()
  val alpha by prefs.playerPanelAlpha.collectAsState()
  val glass by prefs.liquidGlassEnabled.collectAsState()
  val anim by prefs.controlsAnimStyle.collectAsState()
  val speed by prefs.animationSpeed.collectAsState()
  val preset by prefs.m3eStylePreset.collectAsState()
  // M3E 预设影响面板厚重感：极简更轻、均衡居中、表现力更强
  val presetFactor = when (preset) {
    AppearancePreferences.M3eStylePreset.Minimalist -> 0.88f
    AppearancePreferences.M3eStylePreset.Balanced -> 1.0f
    AppearancePreferences.M3eStylePreset.Expressive -> 1.12f
  }
  return PlayerUiStyle(
    controlsScale = scale,
    panelAlpha = (alpha * presetFactor).coerceIn(0f, 1f),
    liquidGlass = glass,
    animStyle = anim,
    animSpeed = speed,
  )
}

/**
 * 液态玻璃控件背景。
 *
 * 开启玻璃效果时使用上下两段渐变 + 顶部高光描边，模拟 NeoPlayer 的磨砂玻璃质感；
 * 关闭时退化为单一半透明底色。
 */
fun Modifier.playerGlass(
  style: PlayerUiStyle,
  shape: Shape = CircleShape,
  baseColor: Color = Color.Black,
  alphaMultiplier: Float = 1f,
): Modifier {
  val a = (style.panelAlpha * alphaMultiplier).coerceIn(0f, 1f)
  return this
    .clip(shape)
    .then(
      if (style.liquidGlass) {
        Modifier
          .background(
            Brush.verticalGradient(
              listOf(
                baseColor.copy(alpha = (a + 0.10f).coerceAtMost(0.96f)),
                baseColor.copy(alpha = (a - 0.16f).coerceAtLeast(0.05f)),
              ),
            ),
            shape,
          )
          .border(0.8.dp, Color.White.copy(alpha = 0.16f), shape)
      } else {
        Modifier.background(baseColor.copy(alpha = a), shape)
      },
    )
}

/** 液态玻璃面板（用于底部控制栏、浮层面板等更大面积的容器） */
@Composable
fun Modifier.playerGlassPanel(
  style: PlayerUiStyle,
  shape: Shape,
): Modifier {
  val surface = MaterialTheme.colorScheme.surfaceContainer
  return this.playerGlass(style = style, shape = shape, baseColor = surface, alphaMultiplier = 0.92f)
}
