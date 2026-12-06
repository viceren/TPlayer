package com.viceren.tplayer.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AiSubtitleCacheKeyTest {
    private val base = arrayOf(
        "content://media/1", "sense-voice", "auto", "true", "zh",
        "ML_KIT", "srt", "OriginalFirst", "Local", "", "",
    )

    private fun key(vararg overrides: Pair<Int, String>): String {
        val args = base.copyOf()
        overrides.forEach { (index, value) -> args[index] = value }
        return AiSubtitleCacheKey.createFromValues(*args)
    }

    @Test
    fun `same settings produce stable key`() {
        assertEquals(key(), key())
    }

    @Test
    fun `translation engine format and bilingual order participate in key`() {
        assertNotEquals(key(), key(5 to "GOOGLE"))
        assertNotEquals(key(), key(6 to "ass"))
        assertNotEquals(key(), key(7 to "TranslationFirst"))
    }

    @Test
    fun `online asr endpoint and model participate in key`() {
        assertNotEquals(key(), key(8 to "Online"))
        assertNotEquals(key(), key(9 to "https://example.com/v1"))
        assertNotEquals(key(), key(10 to "whisper-large-v3"))
    }

    @Test
    fun `target language and model participate in key`() {
        assertNotEquals(key(), key(1 to "parakeet"))
        assertNotEquals(key(), key(4 to "en"))
    }
}
