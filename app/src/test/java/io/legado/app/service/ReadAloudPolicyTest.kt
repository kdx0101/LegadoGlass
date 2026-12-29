package io.legado.app.service

import org.junit.Assert.*
import org.junit.Test

class ReadAloudPolicyTest {
    @Test fun novelAndArticleCannotAcquireTogether() {
        val gate = SpeechPlaybackGate()
        val novel = Any()
        val article = Any()
        assertTrue(gate.tryAcquire(novel))
        assertTrue(gate.tryAcquire(novel))
        assertFalse(gate.tryAcquire(article))
        gate.release(novel)
        assertTrue(gate.tryAcquire(article))
        assertFalse(gate.tryAcquire(novel))
        gate.release(article)
        // No automatic handoff back to the novel.
        assertFalse(gate.isOwner(novel))
        assertTrue(gate.tryAcquire(novel))
    }

    @Test fun staleReleaseCannotFreeNewOwner() {
        val gate = SpeechPlaybackGate()
        val novel = Any()
        val article = Any()
        assertTrue(gate.tryAcquire(novel))
        gate.release(novel)
        assertTrue(gate.tryAcquire(article))
        gate.release(novel)
        assertTrue(gate.isOwner(article))
        assertFalse(gate.tryAcquire(novel))
    }

    @Test fun manualSkipsAndErrorsDoNotConsumeChapterTimer() {
        val timer = ChapterSleepTimer()
        timer.set(3)
        assertFalse(timer.advance(completed = false))
        assertEquals(3, timer.remaining)
        assertFalse(timer.advance(completed = true))
        assertEquals(2, timer.remaining)
        assertFalse(timer.advance(completed = false))
        assertFalse(timer.advance(completed = true))
        assertEquals(1, timer.remaining)
        assertTrue(timer.advance(completed = true))
        assertEquals(0, timer.remaining)
        assertFalse(timer.advance(completed = true))
    }

    @Test fun queuedSpeechCanSkipInitialPunctuationSuffixButRejectsStaleCallbacks() {
        assertEquals(2, queuedUtteranceIndex("mozhou7:2", "mozhou7:", 1, 4))
        assertEquals(2, queuedUtteranceIndex("mozhou7:2", "mozhou7:", 2, 4))
        assertNull(queuedUtteranceIndex("mozhou7:1", "mozhou7:", 2, 4))
        assertNull(queuedUtteranceIndex("mozhou6:2", "mozhou7:", 1, 4))
        assertNull(queuedUtteranceIndex("mozhou7:4", "mozhou7:", 1, 4))
    }

    @Test fun oneChapterTimerStopsOnNaturalCompletionOnly() {
        val timer = ChapterSleepTimer()
        timer.set(1)
        assertFalse(timer.advance(completed = false))
        assertTrue(timer.advance(completed = true))
        timer.set(-1)
        assertEquals(0, timer.remaining)
        assertFalse(timer.advance(completed = true))
    }
}
