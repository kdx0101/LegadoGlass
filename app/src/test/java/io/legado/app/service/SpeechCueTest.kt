package io.legado.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechCueTest {
    @Test fun chinesePunctuationAndClosingQuotesPreserveOffsets() {
        val source = "甲说：“你好！世界？”\n  下一句。"
        val cues = SpeechCues.split(source)
        assertEquals(listOf("甲说：“你好！", "世界？”", "  下一句。"), cues.map { it.text })
        cues.forEach { assertEquals(it.text, source.substring(it.start, it.end)) }
        assertEquals(1, SpeechCues.at(cues, source.indexOf("世界")))
        assertEquals(2, SpeechCues.at(cues, source.indexOf('\n')))
    }

    @Test fun decimalsPageOffsetsAndTrailingWhitespace() {
        val source = "3.14 is pi. \n\nLast"
        val cues = SpeechCues.split(source, 100)
        assertEquals(listOf("3.14 is pi.", "Last"), cues.map { it.text })
        assertEquals(100, cues[0].start)
        assertEquals(100 + source.indexOf("Last"), cues[1].start)
        assertEquals(1, SpeechCues.at(cues, 112))
        assertEquals(1, SpeechCues.at(cues, 1000))
        assertTrue(SpeechCues.split("\n   \r").isEmpty())
    }
}
