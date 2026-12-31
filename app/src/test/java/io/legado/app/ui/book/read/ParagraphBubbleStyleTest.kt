package io.legado.app.ui.book.read

import org.junit.Assert.*
import org.junit.Test

class ParagraphBubbleStyleTest {
    @Test fun stylesHaveStableIdsAndSafeDefault() {
        assertEquals(6, ParagraphBubbleStyle.entries.size)
        assertEquals(6, ParagraphBubbleStyle.entries.map { it.id }.distinct().size)
        ParagraphBubbleStyle.entries.forEach { assertEquals(it, ParagraphBubbleStyle.fromId(it.id)) }
        assertEquals(ParagraphBubbleStyle.JADE, ParagraphBubbleStyle.fromId(-1))
        assertEquals(ParagraphBubbleStyle.JADE, ParagraphBubbleStyle.fromId(1000))
    }
}
