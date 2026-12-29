package io.legado.app.ui.main

import io.legado.app.help.storage.MozhouPreferences
import io.legado.app.ui.book.searchContent.SearchResult
import org.junit.Assert.*
import org.junit.Test

class ReadingRegressionTest {
    @Test fun repeatedMatchesUseTheirOwnOffsets() {
        val hit = SearchResult(resultText = "墨舟靠岸，墨舟启航", query = "墨舟")
        assertEquals(0, hit.matchOffset())
        assertEquals(5, hit.copy(queryIndexInResult = 5).matchOffset())
    }

    @Test fun invalidOffsetsFallBackSafely() {
        val hit = SearchResult(resultText = "在墨舟", query = "墨舟", queryIndexInResult = 99)
        assertEquals(1, hit.matchOffset())
        assertEquals(-1, hit.copy(query = "书架").matchOffset())
    }

    @Test fun restoreRespectsReaderControlsAndPerArticleKeys() {
        val id = recordKey("source", "link")
        for ((key, value) in mapOf("size" to 32, "spacing" to 4, "expire" to 30,
            "font" to 2, "paper" to 0, "index$id" to 30, "offset$id" to 123)) {
            assertTrue(key, MozhouPreferences.validRssSetting(key, value))
        }
        for ((key, value) in mapOf("font" to 3, "paper" to -1, "expire" to 1,
            "size" to 0, "spacing" to 98, "index$id" to -1, "index" to 5, "unknown" to 1)) {
            assertFalse(key, MozhouPreferences.validRssSetting(key, value))
        }
    }
}
