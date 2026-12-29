package io.legado.app

import io.legado.app.ui.book.search.SearchProgress
import io.legado.app.ui.book.search.SearchRunStatus
import org.junit.Assert.*
import org.junit.Test

class SearchProgressTest {
    @Test
    fun countsOnlyCompletedSourcesAndClampsFraction() {
        val active = SearchProgress(total = 4, completed = 3, failed = 1, status = SearchRunStatus.SEARCHING)
        assertTrue(active.isRunning)
        assertEquals(.75f, active.fraction, .001f)
        assertEquals(0f, SearchProgress().fraction, .001f)
        assertEquals(1f, active.copy(completed = 5).fraction, .001f)
    }

    @Test
    fun resultsMustMatchTheSubmittedQueryAndSourceSnapshot() {
        val active = SearchProgress(query = "小说", sourceUrls = setOf("source-a"), status = SearchRunStatus.STOPPED)
        assertTrue(active.matches("小说", setOf("source-a")))
        assertFalse(active.matches("小说", setOf("source-b")))
        assertFalse(active.matches("其他小说", setOf("source-a")))
        assertFalse(active.isRunning)
        assertFalse(active.copy(status = SearchRunStatus.IDLE).matches("小说", setOf("source-a")))
    }
}
