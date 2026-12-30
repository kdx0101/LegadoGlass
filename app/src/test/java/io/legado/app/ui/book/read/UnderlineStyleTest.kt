package io.legado.app.ui.book.read

import org.junit.Assert.*
import org.junit.Test

class UnderlineStyleTest {
    @Test fun keepsLegacyLineAndDefaultsNewSelectionsToFadingInk() {
        val legacy = UnderlineStyle.read(null, true)
        assertEquals(LinePattern.SOLID, legacy.pattern)
        assertEquals(LineColor.TEXT, legacy.color)
        assertEquals(100, legacy.opacity)
        val fresh = UnderlineStyle.read(null, false)
        assertEquals(LinePattern.FADE, fresh.pattern)
        assertEquals(25, fresh.opacity)
        assertFalse(fresh.full)
    }

    @Test fun allPatternsAndColorSourcesSurviveDisableAndRestore() {
        for (pattern in LinePattern.entries.drop(1)) for (source in LineColor.entries) {
            val value = UnderlineStyle(pattern, source, 6, 0, 8, true,
                HighlightStyle(2, 4, HighlightGradient.CUSTOM, listOf(0, -1, 3, 4)))
            assertEquals(value, UnderlineStyle.read(value.encode(), true))
            assertEquals(value, UnderlineStyle.read(value.encode(), false))
        }
    }

    @Test fun invalidSavedValuesAreBounded() {
        val value = UnderlineStyle.read(UnderlineStyle(width = -1, opacity = 777, inset = -20).encode(), true)
        assertEquals(1, value.width)
        assertEquals(100, value.opacity)
        assertEquals(0, value.inset)
        assertEquals(LinePattern.SOLID, UnderlineStyle.read("broken", true).pattern)
    }

    @Test fun spreadRespectsBothColumnMargins() {
        assertEquals(22f, columnStart(true, 1001, 22), 0f)
        assertEquals(522f, columnStart(false, 1001, 22), 0f)
    }
}
