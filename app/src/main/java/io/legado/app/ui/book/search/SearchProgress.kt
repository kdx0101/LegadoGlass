package io.legado.app.ui.book.search

import io.legado.app.data.entities.SearchBook

internal enum class SearchRunStatus { IDLE, SEARCHING, FINISHED, STOPPED, FAILED }

/** One immutable UI snapshot, so results and source progress always belong to the same page/run. */
internal data class SearchProgress(
    val query: String = "",
    val sourceUrls: Set<String>? = null,
    val status: SearchRunStatus = SearchRunStatus.IDLE,
    val page: Int = 1,
    val total: Int = 0,
    val completed: Int = 0,
    val failed: Int = 0,
    val failedUrls: Set<String> = emptySet(),
    val hasMore: Boolean = false,
    val error: String? = null,
    val results: List<SearchBook> = emptyList()
) {
    val isRunning: Boolean get() = status == SearchRunStatus.SEARCHING
    val fraction: Float get() = if (total > 0) (completed.toFloat() / total).coerceIn(0f, 1f) else 0f

    fun matches(keyword: String, urls: Set<String>): Boolean =
        query == keyword && sourceUrls == urls && status != SearchRunStatus.IDLE
}
