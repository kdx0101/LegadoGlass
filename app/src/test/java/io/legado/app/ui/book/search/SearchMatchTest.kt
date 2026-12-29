package io.legado.app.ui.book.search

import org.junit.Assert.*
import org.junit.Test

class SearchMatchTest {
    @Test fun smartKeepsOnlyOnlineRecommendations() {
        assertFalse(SearchMatch.SMART.matches("三体", "球状闪电", "刘慈欣"))
        assertTrue(SearchMatch.SMART.matches("三体", "球状闪电", "刘慈欣", online = true))
        assertFalse(SearchMatch.CONTAINS.matches("三体", "球状闪电", "刘慈欣", online = true))
    }

    @Test fun exactRequiresOneCompleteField() {
        assertTrue(SearchMatch.EXACT.matches("  三体 ", "三体", "刘慈欣"))
        assertTrue(SearchMatch.EXACT.matches("ink", "书名", "INK "))
        assertFalse(SearchMatch.EXACT.matches("三体", "三体续集", "作者"))
        assertTrue(SearchMatch.CONTAINS.matches("三体", "三体续集", "作者"))
    }

    @Test fun fieldFiltersApplyToLocalAndOnline() {
        for (online in listOf(true, false)) {
            assertFalse(SearchMatch.AUTHOR.matches("三体", "三体", "刘慈欣", online))
            assertTrue(SearchMatch.AUTHOR.matches("刘", "三体", "刘慈欣", online))
            assertTrue(SearchMatch.TITLE.matches("三", "三体", "刘慈欣", online))
            assertFalse(SearchMatch.TITLE.matches("刘", "三体", "刘慈欣", online))
            SearchMatch.entries.forEach { assertFalse(it.matches(" ", "书", "作者", online)) }
        }
    }

    @Test fun rememberedChoiceOverridesLegacyPreference() {
        assertEquals(SearchMatch.CONTAINS, SearchMatch.restore(null, true))
        assertEquals(SearchMatch.SMART, SearchMatch.restore("old", false))
        assertEquals(SearchMatch.AUTHOR, SearchMatch.restore("AUTHOR", true))
    }
}
