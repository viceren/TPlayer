package com.viceren.tplayer.domain.ai

/**
 * 离线字幕后处理（移植自 Muum Player transcription/c.java 的过滤与切分策略）。
 *
 * 纯函数、无 Android 依赖，便于单元测试：
 * - 文本归一化：剔除控制码、去掉 <|...|> 事件标签、删除 CJK 间空白、折叠空白
 * - 幻觉复读检测：whisper 式 24 字符块重复 6 次判定为幻觉并丢弃
 * - token 级切分：有 token 时间戳时按标点边界修剪字幕段（前置 120ms / 后置保持 600ms），
 *   无时间戳时退回整段均分
 */

/** 单条识别结果：文本 + token 级时间戳 + 事件标签（Muum NativeSegment 对应物） */
data class RecognitionResult(
    val text: String,
    val tokens: List<String> = emptyList(),
    /** token 相对识别窗口起点的秒级时间戳，与 tokens 等长 */
    val timestamps: List<Float> = emptyList(),
    /** SenseVoice 事件标签（如 <|Speech|>）；空表示普通文本结果 */
    val event: String = "",
)

internal object SubtitlePostProcess {

    /** 单条语音最长 4 小时（与 Muum 一致，防御异常时间戳） */
    const val MAX_UTTERANCE_MS = 14_400_000L

    /** token 标点边界的前置余量（ms）：字幕略微早于语音出现 */
    const val TOKEN_PRE_ROLL_MS = 120L

    /** token 标点边界的后置保持（ms）：说完后多显示一会 */
    const val TOKEN_HOLD_MS = 600L

    /** 修剪后字幕段的最短时长（ms） */
    const val TOKEN_MIN_CUE_MS = 250L

    /** 幻觉复读检测：unit 个字符的块重复 minRepeats 次即判定为幻觉 */
    const val REPEAT_UNIT = 24
    const val REPEAT_MIN = 6

    /** CJK 字符区间（汉字/假名/全角）：两个 CJK 字符之间的空白应删除 */
    private val CJK_REGEX = Regex(
        "[\\u3005\\u3007\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF" +
            "\\u3040-\\u309F\\u30A0-\\u30FF\\u31F0-\\u31FF\\uFF66-\\uFF9F]",
    )

    /** CJK 之间的空白匹配（运行时由 CJK_REGEX 构造） */
    private val CJK_SPACE_REGEX = Regex(
        "(?<=$CJK_REGEX)\\s+(?=$CJK_REGEX)",
    )

    /** 句读标点边界：token 含这些字符时作为切分点 */
    private val PUNCT_CHARS = charArrayOf(
        '。', '，', '！', '？', '；', '、', '…',
        '.', ',', '!', '?', ';', ':',
    )

    /** 控制码正则：剔除 C0/C1 控制符（\t \n \r 保留，由空白折叠统一处理） */
    private val CONTROL_REGEX = Regex("[\\u0000-\\u0008\\u000B-\\u001F\\u007F]")

    /** <|zh|><|NEUTRAL|> 等模型事件标签 */
    private val TAG_REGEX = Regex("<\\|.*?\\|>")

    /**
     * 文本归一化（Muum 同款）：
     * 1. 去掉 <|...|> 事件标签
     * 2. 去掉控制字符
     * 3. 删除 CJK 字符之间的空白（日文/中文不写空格）
     * 4. 折叠连续空白
     */
    fun normalizeText(raw: String): String {
        if (raw.isEmpty()) return ""
        var text = TAG_REGEX.replace(raw, " ")
        text = CONTROL_REGEX.replace(text, "")
        text = CJK_SPACE_REGEX.replace(text, "")
        return text.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * 幻觉复读检测（Muum whisper 路径的 repeat guard）：
     * 任意 [REPEAT_UNIT] 个字符的块连续重复 [REPEAT_MIN] 次以上判定为模型幻觉。
     */
    fun isHallucination(text: String): Boolean {
        if (text.length < REPEAT_UNIT * REPEAT_MIN) return false
        for (start in 0..(text.length - REPEAT_UNIT * REPEAT_MIN)) {
            val unit = text.substring(start, start + REPEAT_UNIT)
            var count = 1
            var pos = start + REPEAT_UNIT
            while (text.regionMatches(pos, unit, 0, REPEAT_UNIT)) {
                count++
                pos += REPEAT_UNIT
                if (count >= REPEAT_MIN) return true
            }
        }
        return false
    }

    /**
     * 把一条识别结果转换为字幕 cue。
     *
     * 对齐 Muum 的切分策略：
     * - 有 token 时间戳时按标点边界修剪：起点取首个标点 token 前 120ms，
     *   终点为最后标点 token 后 600ms（最短 250ms），修剪掉句首噪音与句尾静音；
     * - 无时间戳或没有标点边界时退回整段均分（按文本长度权重分配）。
     */
    fun buildCues(
        result: RecognitionResult,
        startMs: Long,
        endMs: Long,
    ): List<SubtitleCue> {
        val text = normalizeText(result.text)
        if (text.isEmpty()) return emptyList()
        if (endMs <= startMs) return emptyList()
        if (isHallucination(text)) return emptyList()

        val span = (endMs - startMs).coerceIn(1L, MAX_UTTERANCE_MS)
        val tokens = result.tokens
        val timestamps = result.timestamps

        val boundaryOffsets = if (tokens.isNotEmpty() && timestamps.size == tokens.size) {
            tokens.indices.mapNotNull { i ->
                val token = tokens[i]
                val ts = timestamps[i]
                if (token.any { it in PUNCT_CHARS } && ts >= 0f) {
                    ((ts * 1000f).toLong()).coerceIn(0L, span)
                } else {
                    null
                }
            }
        } else {
            emptyList()
        }

        if (boundaryOffsets.isEmpty()) {
            return buildCuesForText(text, startMs, startMs + span)
        }

        val firstBoundary = boundaryOffsets.first()
        val lastBoundary = boundaryOffsets.last()
        val cueStart = (startMs + firstBoundary - TOKEN_PRE_ROLL_MS).coerceIn(startMs, endMs)
        val cueEnd = (startMs + firstBoundary - TOKEN_PRE_ROLL_MS + TOKEN_MIN_CUE_MS)
            .coerceAtLeast(startMs + lastBoundary + TOKEN_HOLD_MS)
            .coerceAtMost(endMs)
        if (cueEnd <= cueStart) {
            return buildCuesForText(text, startMs, startMs + span)
        }
        return listOf(SubtitleCue(cueStart, cueEnd, text))
    }

    /**
     * 整段均分：无 token 时间戳时的回退策略（在线 ASR、无标点语音）。
     * 保持原实现的句读切分 + 按时长权重分配，确保可读的单行时长。
     */
    fun buildCuesForText(text: String, startMs: Long, endMs: Long): List<SubtitleCue> {
        val parts = splitSubtitleText(text)
        if (parts.isEmpty()) return emptyList()
        val totalMs = (endMs - startMs).coerceAtLeast(parts.size * 900L)
        val weights = parts.map { it.length.coerceAtLeast(1) }
        val totalWeight = weights.sum().toFloat()
        var cursor = startMs
        return parts.mapIndexed { index, part ->
            val duration = if (index == parts.lastIndex) {
                (startMs + totalMs - cursor).coerceAtLeast(800L)
            } else {
                (totalMs * weights[index] / totalWeight).toLong().coerceAtLeast(800L)
            }
            val cueEnd = (cursor + duration).coerceAtMost(startMs + totalMs + 1_500L)
            val cue = SubtitleCue(cursor, cueEnd, part)
            cursor = cueEnd
            cue
        }
    }

    /** 句读切分（保留标点），超长句按长度二次切开（中文 20 字 / 英文 42 字符） */
    fun splitSubtitleText(text: String): List<String> {
        val normalized = normalizeText(text)
        if (normalized.isEmpty()) return emptyList()
        val sentences = Regex("(?<=[。！？!?；;，,])").split(normalized)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        for (sentence in sentences) {
            val maxChars = if (sentence.any { it.code > 0x2E80 }) 20 else 42
            if (sentence.length <= maxChars) {
                result.add(sentence)
            } else {
                // 优先在空格处切，避免英文单词被截断；中文直接按字数切
                var remaining = sentence
                while (remaining.length > maxChars) {
                    var cut = maxChars
                    val space = remaining.lastIndexOf(' ', maxChars)
                    if (space > maxChars / 2) cut = space
                    result.add(remaining.substring(0, cut).trim())
                    remaining = remaining.substring(cut).trim()
                }
                if (remaining.isNotEmpty()) result.add(remaining)
            }
        }
        return result
    }
}