package io.legado.app.ui.book.read

import org.junit.Assert.*
import org.junit.Test

class ReaderPaletteTest {
    @Test fun recentColorsAreUniqueOpaqueAndBounded() {
        val previous = (1..8).map { 0xff000000.toInt() or it }
        val picked = mergeRecentInkColors(previous, 5)
        assertEquals(8, picked.size)
        assertEquals(0xff000005.toInt(), picked.first())
        assertEquals(picked.size, picked.distinct().size)
        val newest = mergeRecentInkColors(picked, 0x00112233)
        assertEquals(0xff112233.toInt(), newest.first())
        assertEquals(8, newest.size)
        assertFalse(newest.contains(previous.last()))
    }

    @Test fun editingBodyPreservesIndependentTitleAndInheritedDecoration() {
        val palette = intArrayOf(0xff117777.toInt(), 0xff223388.toInt())
        val body = HighlightStyle(1, 0xff202020.toInt(), HighlightGradient.CUSTOM, listOf(0, 1))
        val title = body.copy(solid = 0xff123456.toInt())
        val decoration = body.copy(mode = 0)
        val scheme = LetteringScheme(listOf(body, title, decoration), true)
        val edited = scheme.copy(slots = listOf(body.copy(solid = 0xff666666.toInt()), title, decoration))
        val decoded = LetteringScheme.decode(edited.encode(), edited.colors(0, palette).first(), palette)
        assertEquals(0xff666666.toInt(), decoded.colors(0, palette).single())
        assertEquals(0xff123456.toInt(), decoded.colors(1, palette).single())
        assertEquals(decoded.colors(1, palette).single(), decoded.colors(2, palette).single())
    }
}
