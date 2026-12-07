package com.viceren.tplayer.domain.ai

/**
 * AI 字幕生成的进度与状态推导（纯函数，无 Android 依赖，可 JVM 单测）。
 *
 * 从 [AiSubtitleService] 中抽出的判定逻辑：历史上这些计算直接写在协程里，
 * 只能连真机验证；这也是「ETA 虚胖一倍」「进度尺回跳」两次返工的根因。
 */
internal object AiSubtitleProgress {

  /** 单次翻译请求最多合并的字幕条数，用于摊薄大模型调用的固定开销 */
  const val MAX_TRANSLATE_CUES = 16

  /** 连续多少块零产出才判定「可能没有语音」 */
  const val NO_SPEECH_CHUNK_STREAK = 15

  /** 判定前至少已处理多少块，避免刚起步就误报 */
  const val NO_SPEECH_MIN_CHUNKS = 20

  /** 综合进度里原文与译文各占的权重 */
  const val ORIGINAL_WEIGHT = 0.5f
  const val TRANSLATION_WEIGHT = 0.5f

  /** 转写与译文并行时的综合进度 */
  fun overallProgress(originalFraction: Float, translationFraction: Float, translate: Boolean): Float {
    if (!translate) return originalFraction
    return ORIGINAL_WEIGHT * originalFraction + TRANSLATION_WEIGHT * translationFraction
  }

  /**
   * 计算预计剩余时间。
   *
   * 以**原文转写进度**为基准：翻译在转写之后跟进，若把翻译进度算进去，
   * 翻译未启动时 ETA 会虚胖一倍（用户看到「剩余 9:23」却没有任何进展）。
   *
   * @param elapsedMs 已耗时
   * @param originalFraction 原文进度（0..1）
   * @return 剩余毫秒；进度过小（误差太大）返回 null 表示暂不显示
   */
  fun estimatedRemainingMs(elapsedMs: Long, originalFraction: Float): Long? {
    if (originalFraction < 0.02f) return null
    val remain = (elapsedMs / originalFraction * (1f - originalFraction)).toLong()
    return remain.coerceAtLeast(0L)
  }

  /**
 * 合并翻译批次：队列有积压时把多批凑成一批，直到达到 [MAX_TRANSLATE_CUES] 条。
 *
 * 按**整批**并入，单批越过上限时整体收下而不从中间截断——截断会破坏时间轴，
 * 比多发几条更糟。
 */
  fun <T> mergePending(
    first: List<T>,
    maxCues: Int = MAX_TRANSLATE_CUES,
    drain: () -> List<T>,
  ): List<T> {
    val merged = first.toMutableList()
    // drain 返回空表示队列已排空；用前后长度差判断，避免 first 为空时死循环
    while (merged.size < maxCues) {
      val before = merged.size
      merged += drain()
      if (merged.size == before) break
    }
    return merged
  }

  /** 连续零产出的块数是否已经达到预警阈值 */
  fun shouldWarnNoSpeech(chunkStreak: Int, chunksSeen: Int): Boolean =
    chunkStreak >= NO_SPEECH_CHUNK_STREAK && chunksSeen >= NO_SPEECH_MIN_CHUNKS
}