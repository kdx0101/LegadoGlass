package io.legado.app.service

/**
 * A local speech lease is required even if a novel's system audio focus is ignored.
 * Ownership lasts until the actual engine is stopped. A duplicate acquisition by
 * the same engine is allowed; a stale release cannot clear another engine's lease.
 */
internal class SpeechPlaybackGate {
    private var owner: Any? = null

    @Synchronized fun tryAcquire(token: Any): Boolean {
        if (owner != null && owner !== token) return false
        owner = token
        return true
    }

    @Synchronized fun isOwner(token: Any): Boolean = owner === token

    @Synchronized fun release(token: Any) {
        if (owner === token) owner = null
    }
}

internal object SpeechPlayback {
    val gate = SpeechPlaybackGate()
}

internal class ChapterSleepTimer {
    @Volatile var remaining = 0
        private set

    @Synchronized fun set(count: Int) {
        remaining = count.coerceIn(0, 3)
    }

    /** Only actual chapter completion can consume a chapter or trigger sleep. */
    @Synchronized fun advance(completed: Boolean): Boolean {
        if (!completed || remaining == 0) return false
        remaining--
        return remaining == 0
    }
}

/** Reject stale/duplicate callbacks, but allow forward queue positions after skipped text. */
internal fun queuedUtteranceIndex(id: String?, prefix: String, current: Int, size: Int): Int? {
    if (id == null || !id.startsWith(prefix) || current !in 0 until size) return null
    return id.substring(prefix.length).toIntOrNull()?.takeIf { it in current until size }
}
