package io.legado.app

import io.legado.app.ui.book.search.SearchAttempt
import io.legado.app.ui.book.search.SearchProgress
import io.legado.app.ui.book.search.keepsSearchPagination
import io.legado.app.ui.book.search.searchAttemptBatches
import io.legado.app.ui.book.search.SearchRunStatus
import org.junit.Assert.*
import org.junit.Test

class SearchProgressTest {
    @Test
    fun countsOnlyCompletedSourcesAndClampsFraction() {
        val active = SearchProgress(total = 4, completed = 3, status = SearchRunStatus.SEARCHING)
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

    @Test
    fun failedPagesSurvivePaginationAndOnlyExactSuccessClearsThem() {
        val a1 = SearchAttempt("a", 1)
        val a2 = SearchAttempt("a", 2)
        val b2 = SearchAttempt("b", 2)
        val first = SearchProgress(query = "小说", total = 2)
            .recordAttempt(a1, true, 1, emptyList())
        val second = first.beginContinuation(retry = false)
            .recordAttempt(a2, true, 1, emptyList())
            .recordAttempt(b2, true, 2, emptyList())

        assertEquals(2, second.page)
        assertEquals(setOf(a1, a2, b2), second.failedAttempts)
        assertEquals(2, second.failed)
        assertEquals(2, second.runFailed)
        val retry = second.beginContinuation(retry = true)
        assertEquals(2, retry.page)
        assertEquals(0, retry.completed)
        assertEquals(0, retry.runFailed)
        assertEquals(second.failedAttempts, retry.failedAttempts)
        val recovered = retry.recordAttempt(a2, false, 1, emptyList())
            .recordAttempt(a1, true, 2, emptyList())
            .recordAttempt(b2, false, 3, emptyList())
        assertEquals(setOf(a1), recovered.failedAttempts)
        assertEquals(1, recovered.failed)
        assertEquals(1, recovered.runFailed)
        assertTrue(recovered.recordAttempt(a1, false, 4, emptyList()).failedAttempts.isEmpty())
        assertTrue(SearchProgress(query = "其他小说").failedAttempts.isEmpty())
    }

    @Test
    fun succeedingOnLaterPageDoesNotEraseAnEarlierFailedPage() {
        val first = SearchAttempt("a", 1)
        val later = SearchAttempt("a", 2)
        val nextPage = SearchProgress().recordAttempt(first, true, 1, emptyList())
            .beginContinuation(retry = false)
            .recordAttempt(later, false, 1, emptyList())
        assertEquals(setOf(first), nextPage.failedAttempts)
        assertEquals(0, nextPage.runFailed)
    }

    @Test
    fun retriesRequestOnlyExactFailedPagesInOrder() {
        val a1 = SearchAttempt("a", 1)
        val a2 = SearchAttempt("a", 2)
        val b2 = SearchAttempt("b", 2)
        val retry = searchAttemptBatches(setOf("a", "b", "c"), 3, setOf(b2, a2, a1))
        assertEquals(listOf(1, 2), retry.keys.toList())
        assertEquals(listOf(a1), retry[1])
        assertEquals(setOf(a2, b2), retry[2]?.toSet())
        assertEquals(mapOf(3 to listOf(SearchAttempt("a", 3), SearchAttempt("b", 3))),
            searchAttemptBatches(linkedSetOf("a", "b"), 3, emptySet()))
    }

    @Test
    fun retryingAnOlderPageDoesNotReviveExhaustedPagination() {
        assertFalse(keepsSearchPagination(false, 3, SearchAttempt("a", 1), true))
        assertFalse(keepsSearchPagination(false, 3, SearchAttempt("a", 3), false))
        assertTrue(keepsSearchPagination(false, 3, SearchAttempt("a", 3), true))
        assertTrue(keepsSearchPagination(true, 3, SearchAttempt("a", 1), false))
    }
}
