package io.legado.app.ui.book.search

import io.legado.app.data.entities.SearchBook

/** A failed source is retried at the exact page that failed, not the current global page. */
data class SearchAttempt(val sourceUrl: String, val page: Int)

/** Keep requests for different sources parallel, but finish each page before starting the next. */
internal fun searchAttemptBatches(sourceUrls: Set<String>, currentPage: Int, retry: Set<SearchAttempt>) =
    (if (retry.isEmpty()) sourceUrls.map { SearchAttempt(it, currentPage) } else retry.toList())
        .groupBy { it.page }.toSortedMap()

internal fun keepsSearchPagination(hasMore: Boolean, currentPage: Int, attempt: SearchAttempt, foundBooks: Boolean): Boolean =
    hasMore || (attempt.page == currentPage && foundBooks)

internal enum class SearchRunStatus { IDLE, SEARCHING, FINISHED, STOPPED, FAILED }

/** One immutable UI snapshot, so results and source progress always belong to the same page/run. */
internal data class SearchProgress(
    val query: String = "",
    val sourceUrls: Set<String>? = null,
    val status: SearchRunStatus = SearchRunStatus.IDLE,
    val page: Int = 1,
    val total: Int = 0,
    val completed: Int = 0,
    val failedAttempts: Set<SearchAttempt> = emptySet(),
    val runFailed: Int = 0,
    val retrying: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val results: List<SearchBook> = emptyList()
) {
    val failedUrls: Set<String> get() = failedAttempts.map { it.sourceUrl }.toSet()
    val failed: Int get() = failedUrls.size
    val isRunning: Boolean get() = status == SearchRunStatus.SEARCHING
    val fraction: Float get() = if (total > 0) (completed.toFloat() / total).coerceIn(0f, 1f) else 0f

    fun beginContinuation(retry: Boolean): SearchProgress = copy(
        status = SearchRunStatus.SEARCHING,
        page = if (retry) page else page + 1,
        total = 0, completed = 0, runFailed = 0, retrying = retry,
        hasMore = false, error = null
    )

    fun recordAttempt(attempt: SearchAttempt, unsuccessful: Boolean, completed: Int, books: List<SearchBook>) = copy(
        completed = completed,
        failedAttempts = if (unsuccessful) failedAttempts + attempt else failedAttempts - attempt,
        runFailed = runFailed + (if (unsuccessful) 1 else 0),
        results = books
    )

    fun matches(keyword: String, urls: Set<String>): Boolean =
        query == keyword && sourceUrls == urls && status != SearchRunStatus.IDLE
}
