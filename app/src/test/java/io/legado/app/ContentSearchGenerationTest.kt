package io.legado.app

import io.legado.app.ui.book.searchContent.ContentSearchGeneration
import org.junit.Assert.*
import org.junit.Test

class ContentSearchGenerationTest {
    @Test
    fun aRestartedQueryCannotAcceptOldQueuedResults() {
        val generation = ContentSearchGeneration()
        assertFalse(generation.hasBegun)
        assertFalse(generation.accepts(0L))
        val old = generation.begin()
        val current = generation.begin()
        assertNotEquals(old, current)
        assertTrue(generation.hasBegun)
        assertFalse(generation.accepts(old))
        assertTrue(generation.accepts(current))
    }

    @Test
    fun stoppingInvalidatesResultsAndCompletionEvenBeforeASubsequentSearch() {
        val generation = ContentSearchGeneration()
        val stopped = generation.begin()
        generation.invalidate()
        assertFalse(generation.accepts(stopped))
        val subsequent = generation.begin()
        assertFalse(generation.accepts(stopped))
        assertTrue(generation.accepts(subsequent))
        generation.invalidate()
        assertFalse(generation.accepts(subsequent))
    }
}
