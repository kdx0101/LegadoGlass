package io.legado.app

import io.legado.app.ui.book.read.LetteringScheme
import io.legado.app.ui.book.read.HighlightRanges
import org.junit.Assert.*
import io.legado.app.ui.book.read.HighlightGradient
import io.legado.app.ui.book.read.HighlightStyle
import org.junit.Test
import io.legado.app.ui.book.read.parseInkHex
import io.legado.app.ui.book.read.hexRgb

class HighlightRangesTest {
    @Test fun letteringLegacyAndInheritance() {
        val palette = intArrayOf(-1, -2, -3, -4, -5, -6)
        val old = LetteringScheme.decode(null, -9, palette)
        for (i in 0..2) assertArrayEquals(intArrayOf(-9), old.colors(i, palette))
        val body = old.slots.first().copy(mode = 2, custom = listOf(0, -11, 1, 2))
        val scheme = LetteringScheme(listOf(body, old.slots[1], old.slots[2]), false)
        val loaded = LetteringScheme.decode(scheme.encode(), -1, palette)
        assertEquals(scheme, loaded)
        assertArrayEquals(intArrayOf(-1, -11, -2, -3), loaded.colors(2, palette))
        val title = body.copy(mode = 1, solid = -37)
        val separate = LetteringScheme(listOf(body, title, old.slots[2]), true)
        assertArrayEquals(intArrayOf(-37), separate.colors(2, palette))
        val custom = LetteringScheme(listOf(body, title, body.copy(custom = listOf(2, 4, 5))), true)
        assertArrayEquals(intArrayOf(-3, -5, -6), custom.colors(2, palette))
        assertArrayEquals(intArrayOf(-9), LetteringScheme.decode("1|bad", -9, palette).colors(0, palette))
    }

    @Test fun customMatchesRespectBuiltInsAndSingleCharacters() {
        val text = "“去墨舟吧”【信】《海》山山"
        val rules = HighlightRanges.parse("墨舟\n《…》\n山\n山")
        assertEquals(3, rules.size)
        val spans = HighlightRanges.find(text, rules)
        assertEquals(listOf("“去", "墨舟", "吧”", "【信】", "《海》", "山", "山"),
            spans.map { text.substring(it.first, it.last + 1) })
        assertEquals(listOf(0, 2, 0, 1, 2, 2, 2), spans.map { it.rule })
        assertTrue(spans.last().fraction(spans.last().first).isFinite())
        assertTrue(HighlightRanges.find("《未闭合", rules).isEmpty())
    }

    @Test fun customPriorityAndEmptyRules() {
        val text = "【墨舟】"
        val matches = HighlightRanges.find(text, HighlightRanges.parse("【…】\n墨舟"))
        assertEquals(2, matches.single().rule)
        assertEquals(1, HighlightRanges.find(text, HighlightRanges.parse("  ")).single().rule)
    }

    @Test fun gradientStopsAndCustomEndpoints() {
        val palette = IntArray(6) { 0xff000000.toInt() or (it * 0x202020) }
        for (preset in HighlightGradient.entries) {
            val stops = if (preset == HighlightGradient.CUSTOM) listOf(0, 4) else preset.stops
            stops.forEachIndexed { i, stop ->
                assertEquals(if (stop < 0) stop else palette[stop], preset.sample(palette, i.toFloat() / stops.lastIndex, listOf(0, 4)))
            }
        }
        assertEquals(0xff303030.toInt(), HighlightGradient.CANDY.sample(palette, .5f, listOf(0, 4)))
    }

    @Test fun customStopOrderAndRestore() {
        val old = HighlightStyle.decode(null, 1202, 0..5)
        assertEquals(HighlightGradient.CANDY, old.gradient)
        assertEquals(listOf(0, 2), old.custom)
        val custom = old.copy(gradient = HighlightGradient.CUSTOM, custom = listOf(0, 4, 3, 2, 1, 0, 2))
        assertEquals(custom, HighlightStyle.decode(custom.encode(), 0, 0..5))
        val palette = IntArray(6) { 0xff000000.toInt() or (it * 0x202020) }
        custom.custom.forEachIndexed { i, stop ->
            assertEquals(palette[stop], custom.gradient.sample(palette, i / 6f, custom.custom))
        }
        assertEquals(old, HighlightStyle.decode("2,1,0,4", 1202, 0..5))
        assertEquals(old, HighlightStyle.decode("2,1,0,4,9", 1202, 0..5))
    }

    @Test fun literalColorsAndQuickSwatches() {
        val teal = parseInkHex("#008a79")!!
        assertEquals("008A79", teal.hexRgb())
        assertEquals(-1, parseInkHex("FFFFFF"))
        assertNull(parseInkHex("FFFF"))
        assertNull(parseInkHex("FZ0000"))
        val style = HighlightStyle(2, teal, HighlightGradient.CUSTOM, listOf(-1, 0, teal))
        assertEquals(style, HighlightStyle.decode(style.encode(), 0, 0..5))
        val palette = intArrayOf(0xff000000.toInt())
        assertEquals(-1, style.gradient.sample(palette, 0f, style.custom))
        assertEquals(palette[0], style.gradient.sample(palette, .5f, style.custom))
        assertEquals(teal, style.gradient.sample(palette, 1f, style.custom))
    }

    @Test fun multipleAndNested() {
        val text = "旁白：“你好『朋友』。”她说：「好。」【任务】\"ok\""
        val spans = HighlightRanges.find(text)
        assertEquals(listOf("“你好『朋友』。”", "「好。」", "【任务】", "\"ok\""),
            spans.map { text.substring(it.first, it.last + 1) })
        assertEquals(listOf(0, 0, 1, 0), spans.map { it.rule })
    }

    @Test fun ignoresMissingDelimiters() {
        assertTrue(HighlightRanges.find("标题”“缺少结尾【测试").isEmpty())
        assertTrue(HighlightRanges.find("“”【】").isEmpty())
    }

    @Test fun gradientUsesParagraphOffsets() {
        val range = HighlightRanges.find("🌊“abcdefg”").single()
        assertEquals(2, range.first)
        assertEquals(0f, range.fraction(2))
        assertEquals(.5f, range.fraction(6))
        assertEquals(1f, range.fraction(10))
    }
}
