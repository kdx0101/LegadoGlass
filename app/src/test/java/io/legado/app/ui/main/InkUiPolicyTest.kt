package io.legado.app.ui.main

import io.legado.app.ui.book.read.HighlightGradient
import io.legado.app.ui.book.read.HighlightStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class InkUiPolicyTest {
    @Test fun exactTitleAndAuthorPrecedePartialMatches() {
        val candidates = listOf("夜" to "星河行", "梦里星河" to "", "星河传" to "", "月" to "星河", "星河" to "")
        assertEquals(listOf(4, 3, 2, 1, 0), candidates.map { searchRank("星河", it.first, it.second) })
        assertEquals(0, searchRank("Ink", "INK", ""))
    }

    @Test fun presetPreservesMixedColorStopsAcrossModes() {
        val style = HighlightStyle(2, 4, HighlightGradient.CUSTOM, listOf(2, 0xff34abcd.toInt(), 5, 0))
        assertEquals(style, HighlightStyle.decode(style.encode(), 2, 0..5))
    }
}
