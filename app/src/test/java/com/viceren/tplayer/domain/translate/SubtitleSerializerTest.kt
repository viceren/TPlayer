package com.viceren.tplayer.domain.translate

import com.viceren.tplayer.domain.ai.SubtitleCue
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleSerializerTest {
    private val cues = listOf(SubtitleCue(1_250L, 2_500L, "你好\n世界"))

    @Test
    fun `srt uses comma milliseconds and sequence`() {
        val text = SubtitleSerializer.serialize(cues, "srt")
        assertTrue(text.startsWith("1\n00:00:01,250 --> 00:00:02,500"))
        assertTrue(text.contains("你好\n世界"))
    }

    @Test
    fun `vtt includes header and dot milliseconds`() {
        val text = SubtitleSerializer.serialize(cues, "vtt")
        assertTrue(text.startsWith("WEBVTT"))
        assertTrue(text.contains("00:00:01.250 --> 00:00:02.500"))
    }

    @Test
    fun `ass preserves supplied header and writes dialogue`() {
        val header = "[Script Info]\nScriptType: v4.00+\n[V4+ Styles]\n"
        val text = SubtitleSerializer.serialize(cues, "ass", header)
        assertTrue(text.startsWith(header))
        assertTrue(text.contains("[Events]"))
        assertTrue(text.contains("Dialogue: 0,0:00:01.25,0:00:02.50"))
    }
}
