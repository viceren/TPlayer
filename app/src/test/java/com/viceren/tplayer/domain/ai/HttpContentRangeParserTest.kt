package com.viceren.tplayer.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpContentRangeParserTest {
    @Test
    fun `parses offset and total size`() {
        val range = HttpContentRangeParser.parse("bytes 1048576-2097151/655542604")
        assertEquals(1_048_576L, range?.start)
        assertEquals(655_542_604L, range?.total)
    }

    @Test
    fun `unknown total is allowed`() {
        val range = HttpContentRangeParser.parse("bytes 100-199/*")
        assertEquals(100L, range?.start)
        assertNull(range?.total)
    }

    @Test
    fun `rejects missing or malformed values`() {
        assertNull(HttpContentRangeParser.parse(null))
        assertNull(HttpContentRangeParser.parse(""))
        assertNull(HttpContentRangeParser.parse("bytes */100"))
        assertNull(HttpContentRangeParser.parse("items 0-99/100"))
        assertNull(HttpContentRangeParser.parse("bytes 0-99"))
    }
}
