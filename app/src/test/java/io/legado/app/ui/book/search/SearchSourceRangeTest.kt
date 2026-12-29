package io.legado.app.ui.book.search

import io.legado.app.data.entities.BookSourcePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSourceRangeTest {
    private val a = BookSourcePart(bookSourceUrl = "https://a.example", bookSourceName = "同名", bookSourceGroup = "常用，小说")
    private val b = BookSourcePart(bookSourceUrl = "https://b.example", bookSourceName = "同名", bookSourceGroup = "小说; 其他")
    private val sources = listOf(a, b)

    @Test fun allUsesEnabledInput() {
        assertEquals(sources, SearchSourceRange.resolve(SearchSourceRange.ALL, sources))
    }

    @Test fun selectsByUrlNotName() {
        assertEquals(listOf(b), SearchSourceRange.resolve(SearchSourceRange.source(b.bookSourceUrl), sources))
    }

    @Test fun groupsRespectAllSupportedDelimitersAndTrim() {
        assertEquals(listOf(a, b), SearchSourceRange.resolve(SearchSourceRange.group("小说"), sources))
        assertEquals(listOf(b), SearchSourceRange.resolve(SearchSourceRange.group("其他"), sources))
        assertEquals(listOf("其他", "小说", "常用").sorted(), SearchSourceRange.groupNames(sources))
    }

    @Test fun chipLabelUsesEligibleScopeCount() {
        assertEquals("全部书源 · 2", SearchSourceRange.labelWithCount(SearchSourceRange.ALL, sources))
        assertEquals("全部书源 · 0", SearchSourceRange.labelWithCount(SearchSourceRange.ALL, emptyList()))
        assertEquals("小说 · 2", SearchSourceRange.labelWithCount(SearchSourceRange.group("小说"), sources))
        assertEquals("其他 · 1", SearchSourceRange.labelWithCount(SearchSourceRange.group("其他"), sources))
        assertEquals("已删除 · 0", SearchSourceRange.labelWithCount(SearchSourceRange.group("已删除"), sources))
        assertEquals("同名", SearchSourceRange.labelWithCount(SearchSourceRange.source(b.bookSourceUrl), sources))
        assertEquals("指定书源（不可用）", SearchSourceRange.labelWithCount(SearchSourceRange.source("missing"), sources))
    }

    @Test fun missingScopeNeverFallsBackToAll() {
        assertTrue(SearchSourceRange.resolve(SearchSourceRange.source("https://missing.example"), sources).isEmpty())
        assertTrue(SearchSourceRange.resolve(SearchSourceRange.group("已删除"), sources).isEmpty())
    }
}
