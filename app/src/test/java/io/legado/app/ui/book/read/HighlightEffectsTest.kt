package io.legado.app.ui.book.read

import org.junit.Assert.*
import org.junit.Test

class HighlightEffectsTest {
    private val off = HighlightStyle(0, 1, HighlightGradient.CUSTOM, listOf(0, 1, 2))
    private val tint = off.copy(mode = 2, custom = listOf(-1, 0, 3, 4))

    @Test fun oldTextStylesKeepTheirAppearance() {
        assertEquals(tint, decodeRule(tint.encode(), 2, 0..5))
        assertNull(decodeRule(tint.encode(), 2, 0..5).effects)
        assertEquals(tint.encode(), tint.encodeRule())
        assertFalse(off.enabled)
        assertTrue(tint.enabled)
    }

    @Test fun independentEffectsCanActivateMatchingWithoutChangingText() {
        val line = off.copy(effects = HighlightEffects(lineOn = true))
        val fill = off.copy(effects = HighlightEffects(fill = tint))
        assertTrue(line.enabled)
        assertTrue(fill.enabled)
        assertEquals(0, fill.mode)
        assertFalse(off.copy(effects = HighlightEffects(fill = tint, opacity = 0)).enabled)
        assertFalse(off.copy(effects = HighlightEffects(lineOn = true, line = UnderlineStyle(opacity = 0))).enabled)
    }

    @Test fun allLinePatternsRoundTripWithIndependentGradients() {
        LinePattern.entries.drop(1).forEach { pattern ->
            val line = UnderlineStyle(pattern, LineColor.GRADIENT, 4, 36, 5, false, tint)
            val style = tint.copy(effects = HighlightEffects(true, line, tint.copy(gradient = HighlightGradient.AURORA), 42, 12))
            assertEquals(style, decodeRule(style.encodeRule(), 2, 0..5))
        }
    }

    @Test fun invalidDataFallsBackAndMatchingCannotUseFullWidth() {
        assertEquals(tint, decodeRule(tint.encode() + "~broken", 2, 0..5))
        val e = HighlightEffects(true, UnderlineStyle(full = true), tint, 300, -1)
        val restored = decodeRule(off.copy(effects = e).encodeRule(), 2, 0..5).effects!!
        assertFalse(restored.line.full)
        assertEquals(100, restored.opacity)
        assertEquals(0, restored.radius)
    }

    @Test fun matchedRunsSplitAtGapsAdjacentMatchesAndLineBreaks() {
        fun split(vararg ids: Int): List<IntRange> = buildList {
            visitMatches(ids.size, { ids[it] }) { first, last -> add(first..last) }
        }
        assertEquals(listOf(1..2, 4..4, 5..6), split(-1, 0, 0, -1, 0, 1, 1))
        assertEquals(listOf(0..0), split(1, -1))
        assertTrue(split(-1, -1).isEmpty())
    }

    @Test fun contrastUsesBlendedGradientAtTheGlyph() {
        val stops = intArrayOf(-0x1000000, -1, -0x1000000)
        assertEquals(-1, sampleStops(stops, .5f))
        val bg = mixRgb(-1, sampleStops(stops, 0f), .85f)
        val luma = HighlightContrast.luminance(bg)
        val color = HighlightContrast.protect(-0x1000000, luma, 4.5)
        assertTrue(HighlightContrast.ratio(HighlightContrast.luminance(color), luma) >= 4.5)
    }
}
