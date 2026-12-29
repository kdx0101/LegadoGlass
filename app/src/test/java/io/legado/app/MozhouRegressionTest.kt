package io.legado.app

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.help.book.visibleOnNovelShelf
import io.legado.app.ui.book.read.HighlightCache
import io.legado.app.ui.book.read.HighlightRanges
import io.legado.app.ui.main.acceptDirectory
import org.junit.Assert.*
import org.junit.Test
import io.legado.app.model.DialogueContext
import io.legado.app.model.EdgeVoices
import io.legado.app.help.book.ambiguousTitles

class MozhouRegressionTest {
    @Test fun rejectPartialDirectories() {
        assertFalse(acceptDirectory(0, 0))
        assertFalse(acceptDirectory(98, 100))
        assertTrue(acceptDirectory(100, 100))
        assertTrue(acceptDirectory(101, 100))
    }

    @Test fun applySameShelfPolicy() {
        val book = Book(origin = "https://example.org")
        assertTrue(book.visibleOnNovelShelf)
        assertFalse(book.copy(type = BookType.audio).visibleOnNovelShelf)
        assertFalse(book.copy(type = BookType.image).visibleOnNovelShelf)
        assertFalse(book.copy(type = BookType.notShelf).visibleOnNovelShelf)
    }

    @Test fun changingRulesDoesNotReuseStaleHighlight() {
        val cache = HighlightCache()
        val text = "春风拂过湖面。"
        val rules = HighlightRanges.parse("湖面")
        assertTrue(cache.find(text, emptyList()).isEmpty())
        val result = cache.find(text, rules)
        assertEquals(4, result.single().first)
        assertSame(result, cache.find(text, rules))
        assertTrue(cache.find(text, emptyList()).isEmpty())
    }

    @Test fun nestedDialogueAcrossParagraphs() {
        val voices = EdgeVoices("Yunxi", "Xiaoxiao")
        val lines = listOf("他说：“请看「墨舟」", "这本书。”她点点头。")
        val starts = DialogueContext.starts(lines)
        assertEquals(listOf("", "”"), starts)
        val second = voices.parts(lines.last(), starts.last())
        assertEquals(listOf("Xiaoxiao", "Yunxi"), second.map { it.first })
        assertEquals(lines.last(), second.joinToString("") { it.second })
        assertEquals("", DialogueContext.scan(lines.last(), starts.last()))
    }

    @Test fun separateAuthorsButNotSources() {
        val book = Book(name = "同名", author = "甲")
        assertTrue(listOf(book, book.copy(bookUrl = "new")).ambiguousTitles().isEmpty())
        assertEquals(setOf("同名"), listOf(book, book.copy(author = "乙")).ambiguousTitles())
    }
}
