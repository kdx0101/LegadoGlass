package io.legado.app.ui.main

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.SearchBook
import org.junit.Assert.*
import org.junit.Test

class SearchFiltersTest {
    private fun item(id: String, words: String? = null, title: String = "三体") =
        SearchBook(bookUrl = id, origin = "source-$id", name = title, author = "刘慈欣", wordCount = words)

    @Test fun wordBoundariesAndUnknown() {
        val books = listOf("299,999字", "30万字", "100.00万", "3,000,000", "暂无").mapIndexed { i, w ->
            item("$i", w, "$i")
        }
        WordRange.entries.drop(1).forEachIndexed { index, range ->
            assertEquals(listOf(books[index]), SearchFilters(length = range).online(books, emptySet()))
        }
        assertEquals(1_230_000L, searchWords("总字数：123万字"))
        assertNull(searchWords("第300章"))
    }

    @Test fun filterBeforeMergeAndKeepOriginalSources() {
        val a = item("a")
        val b = item("b").apply { kind = "科幻,完本"; coverUrl = "cover" }
        val all = listOf(a, b, b)
        assertEquals(2, SearchFilters().online(all, emptySet()).single().origins.size)
        assertEquals(1, a.origins.size)
        assertEquals(listOf(b), SearchFilters(serial = SerialState.DONE, coverOnly = true).online(all, emptySet()))
        assertEquals(listOf(a), SearchFilters(serial = SerialState.UNKNOWN).online(all, emptySet()))
        assertEquals(listOf(a, b), SearchFilters(merge = false).online(all, emptySet()))
    }

    @Test fun sortAndShelfMatchByAuthorAsWellAsTitle() {
        val a = item("a").apply { author = "另一位" }
        val b = item("b", "10万")
        val c = item("c", "120万")
        val all = listOf(a, b, c)
        val keys = setOf("三体" to "刘慈欣")
        assertEquals(listOf(a), SearchFilters(shelf = OnShelf.NO).online(all, keys))
        assertEquals(listOf(b), SearchFilters(shelf = OnShelf.YES).online(all, keys))
        assertEquals(listOf(b, a), SearchFilters(order = ResultOrder.SOURCES).online(all, keys))
        assertEquals(listOf(c, b, a), SearchFilters(order = ResultOrder.WORDS, merge = false).online(all, keys))
    }

    @Test fun shelfHonorsCustomCoverAndStatus() {
        val book = Book(bookUrl = "local", customCoverUrl = "cover", intro = "作品状态：连载中")
        val filters = SearchFilters(serial = SerialState.ONGOING, coverOnly = true)
        assertEquals(2, filters.count)
        assertEquals(listOf(book), filters.local(listOf(book)))
        assertTrue(filters.copy(shelf = OnShelf.NO).local(listOf(book)).isEmpty())
        assertEquals(0, SearchFilters().count)
    }
}
