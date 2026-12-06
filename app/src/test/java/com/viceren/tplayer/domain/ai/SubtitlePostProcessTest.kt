package com.viceren.tplayer.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 离线字幕后处理单测（移植自 Muum Player 的策略）。
 */
class SubtitlePostProcessTest {

    @Test
    fun `normalizeText strips control tags and joins CJK spaces`() {
        val raw = "<|zh|><|NEUTRAL|>\u4f60\u597d \u4e16\u754c\uff0c\u8fd9\u662f \u4e00\u4e2a \u6d4b\u8bd5\u3002"
        // 你好 世界，这是 一个 测试。 → CJK 间空格删除
        assertEquals(
            "\u4f60\u597d\u4e16\u754c\uff0c\u8fd9\u662f\u4e00\u4e2a\u6d4b\u8bd5\u3002",
            SubtitlePostProcess.normalizeText(raw),
        )
    }

    @Test
    fun `normalizeText keeps latin spaces and collapses blanks`() {
        val raw = "hello   world\tok"
        assertEquals("hello world ok", SubtitlePostProcess.normalizeText(raw))
    }

    @Test
    fun `normalizeText removes control characters`() {
        // BEL('\u0007') 与 US('\u001F') 控制符应被剔除
        val raw = "ab\u0007cd\u001Fef"
        assertEquals("abcdef", SubtitlePostProcess.normalizeText(raw))
    }

    @Test
    fun `isHallucination detects repeated blocks`() {
        // 24 字符块重复 6 次以上的典型幻觉
        val block = "ABCDEFGHIJKLMNOPQRSTUVWX"
        assertTrue(SubtitlePostProcess.isHallucination(block.repeat(8)))
        assertFalse(SubtitlePostProcess.isHallucination("\u6b63\u5e38\u5b57\u5e55\u5185\u5bb9\uff0c\u6ca1\u6709\u95ee\u9898\u3002"))
    }

    @Test
    fun `buildCues falls back to even split without timestamps`() {
        val result = RecognitionResult(
            text = "\u4f60\u597d\u4e16\u754c\u3002\u4f60\u597d\u4e16\u754c\u3002",
            tokens = emptyList(),
            timestamps = emptyList(),
        )
        val cues = SubtitlePostProcess.buildCues(result, startMs = 0, endMs = 10_000)
        assertEquals(2, cues.size)
        assertTrue(cues.all { it.text.isNotBlank() })
        assertTrue(cues[0].startMs < cues[0].endMs)
        assertTrue(cues[1].startMs >= cues[0].startMs)
        assertTrue(cues.last().endMs <= 10_000)
    }

    @Test
    fun `buildCues trims at punctuation boundaries with token timestamps`() {
        val result = RecognitionResult(
            text = "\u4f60\u597d\u3002\u4e16\u754c\u3002",
            tokens = listOf("\u4f60", "\u597d", "\u3002", "\u4e16", "\u754c", "\u3002"),
            timestamps = listOf(0.1f, 0.3f, 1.5f, 2.0f, 2.2f, 4.0f),
        )
        val cues = SubtitlePostProcess.buildCues(result, startMs = 0, endMs = 5_000)
        assertEquals(1, cues.size)
        val cue = cues.single()
        // 首个标点 1500ms：起点 1500-120=1380
        assertEquals(1_380L, cue.startMs)
        // 最后标点 4000+600=4600，且不低于首个标点+250
        assertEquals(4_600L, cue.endMs)
        assertEquals("\u4f60\u597d\u3002\u4e16\u754c\u3002", cue.text)
    }

    @Test
    fun `buildCues rejects blank text`() {
        assertTrue(SubtitlePostProcess.buildCues(RecognitionResult("   "), 0, 5000).isEmpty())
        assertTrue(SubtitlePostProcess.buildCues(RecognitionResult(""), 0, 5000).isEmpty())
    }

    @Test
    fun `buildCues rejects invalid window`() {
        val r = RecognitionResult("\u4f60\u597d")
        assertTrue(SubtitlePostProcess.buildCues(r, 5000, 5000).isEmpty())
        assertTrue(SubtitlePostProcess.buildCues(r, 6000, 5000).isEmpty())
    }

    @Test
    fun `splitSubtitleText splits by sentence punctuation`() {
        val parts = SubtitlePostProcess.splitSubtitleText("\u4f60\u597d\u3002\u4e16\u754c\uff01")
        assertEquals(listOf("\u4f60\u597d\u3002", "\u4e16\u754c\uff01"), parts)
    }

    @Test
    fun `token timestamps without punctuation fall back to even split`() {
        val result = RecognitionResult(
            text = "\u6ca1\u6709\u6807\u70b9\u7684\u8bed\u97f3\u5185\u5bb9",
            tokens = listOf("\u6ca1", "\u6709", "\u6807", "\u70b9"),
            timestamps = listOf(0.1f, 0.2f, 0.3f, 0.4f),
        )
        val cues = SubtitlePostProcess.buildCues(result, 0, 2_000)
        // 无标点边界 → 整段一句，均分路径只产出一条覆盖整窗的 cue
        assertEquals(1, cues.size)
        assertTrue(cues.all { it.startMs < it.endMs })
    }
}