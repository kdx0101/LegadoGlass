package io.legado.app.ui.book.searchContent

/** Main-thread only. A restarted identical keyword must receive a different token. */
internal class ContentSearchGeneration {
    private var generation = 0L
    private var active: Long? = null
    val hasBegun: Boolean get() = generation != 0L

    fun begin(): Long = (++generation).also { active = it }

    fun invalidate() {
        active = null
    }

    fun accepts(token: Long): Boolean = active == token
}
