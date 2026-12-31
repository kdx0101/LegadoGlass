package io.legado.app.ui.main

import io.legado.app.data.entities.BookSourcePart
import io.legado.app.ui.book.search.SearchSourceRange
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSourceUsageTest {
    private val a = BookSourcePart(bookSourceUrl = "a", bookSourceName = "同名")
    private val b = BookSourcePart(bookSourceUrl = "b", bookSourceName = "同名")
    private val c = BookSourcePart(bookSourceUrl = "c", bookSourceName = "C")

    @Test fun onlyExplicitEligibleSourceSearchIsRemembered() {
        val sources = listOf(a, b, c)
        val previous = listOf("c", "b")
        assertEquals(listOf("b", "c"), SearchSourceUsage.record(previous, SearchSourceRange.source("b"), sources))
        assertEquals(previous, SearchSourceUsage.record(previous, SearchSourceRange.ALL, sources))
        assertEquals(previous, SearchSourceUsage.record(previous, SearchSourceRange.group("小说"), sources))
        assertEquals(previous, SearchSourceUsage.record(previous, SearchSourceRange.source("missing"), sources))
        assertEquals(SearchSourceUsage.RECENT_LIMIT, SearchSourceUsage.record(
            (1..20).map { it.toString() }, SearchSourceRange.source("a"), sources).size)
    }

    @Test fun favoritesAndRecentsAreUniqueAndLimitedToAvailableSources() {
        val sections = SearchSourceUsage.sections(listOf(a, b, c),
            setOf("b", "missing"), listOf("b", "a", "a", "missing"))
        assertEquals(listOf(b), sections.favorites)
        assertEquals(listOf(a), sections.recents)
        assertEquals(listOf(c), sections.others)
        val afterDisable = SearchSourceUsage.sections(listOf(a, c), setOf("b"), listOf("b", "a"))
        assertEquals(emptyList<BookSourcePart>(), afterDisable.favorites)
        assertEquals(listOf(a), afterDisable.recents)
        assertEquals(listOf(c), afterDisable.others)
    }
}
