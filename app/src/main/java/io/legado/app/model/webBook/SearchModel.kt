package io.legado.app.model.webBook

import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.PreferKey
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.data.entities.SearchBook
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.search.SearchAttempt
import io.legado.app.ui.book.search.SearchScope
import io.legado.app.ui.book.search.keepsSearchPagination
import io.legado.app.ui.book.search.searchAttemptBatches
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.mapParallel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import splitties.init.appCtx
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext
import kotlin.math.min

class SearchModel(private val scope: CoroutineScope, private val callBack: CallBack) {
    val threadCount = AppConfig.threadCount
    private var searchPool: ExecutorCoroutineDispatcher? = null
    private var mSearchId = 0L
    private var searchPage = 1
    private var searchKey: String = ""
    private var precision = false
    private var bookSourceParts = emptyList<BookSourcePart>()
    private var searchBooks = arrayListOf<SearchBook>()
    private var globalSearch = false
    private var searchJob: Job? = null
    private var workingState = MutableStateFlow(true)


    private fun initSearchPool() {
        searchPool?.close()
        searchPool = Executors
            .newFixedThreadPool(min(threadCount, AppConst.MAX_THREAD)).asCoroutineDispatcher()
    }

    /** The view model serializes commands, and each old worker is joined before state is reused. */
    suspend fun search(searchId: Long, key: String, sourceUrls: Set<String>?, runId: Long, retry: Set<SearchAttempt> = emptySet(), keepMore: Boolean = false) {
        searchJob?.cancelAndJoin()
        searchJob = null
        if (retry.isNotEmpty()) {
            check(searchId == mSearchId && key == searchKey)
            startSearch(runId, retry, keepMore)
            return
        }
        if (searchId != mSearchId) {
            if (key.isEmpty()) return
            searchKey = key
            globalSearch = sourceUrls != null
            // Global search filters the complete result set locally, including retries and later pages.
            precision = sourceUrls == null && appCtx.getPrefBoolean(PreferKey.precisionSearch)
            searchPool?.close()
            searchPool = null
            searchBooks = arrayListOf()
            // The Compose global search supplies an explicit enabled-source snapshot.
            // An empty or stale selection must never silently expand to all sources.
            bookSourceParts = if (sourceUrls == null) {
                callBack.getSearchScope().getBookSourceParts()
            } else {
                appDb.bookSourceDao.allEnabledPart.filter { it.bookSourceUrl in sourceUrls }
            }
            if (bookSourceParts.isEmpty()) {
                callBack.onSearchCancel(runId, NoStackTraceException("启用书源为空"))
                return
            }
            mSearchId = searchId
            searchPage = 1
            initSearchPool()
        } else {
            searchPage++
        }
        startSearch(runId)
    }

    private fun startSearch(runId: Long, retry: Set<SearchAttempt> = emptySet(), keepMore: Boolean = false) {
        val parts = bookSourceParts.associateBy { it.bookSourceUrl }
        val batches = searchAttemptBatches(parts.keys, searchPage, retry)
        val total = batches.values.sumOf { it.size }
        var completed = 0
        var hasMore = keepMore
        var aborted = false
        searchJob = scope.launch(searchPool!!) {
            callBack.onSearchStart(runId, total)
            // Run one page at a time so retrying several pages never searches the same
            // stateful source in parallel; requests to different sources stay parallel.
            for ((page, requests) in batches) {
                flow {
                    for (attempt in requests) {
                        workingState.first { it }
                        emit(attempt)
                    }
                }.mapParallel(threadCount) { attempt ->
                    attempt to try {
                        val source = parts[attempt.sourceUrl]?.getBookSource()?.takeIf { it.bookSourceType !in 1..2 }
                            ?: throw NoStackTraceException("书源不可用")
                        withTimeout(30000L) {
                            WebBook.searchBookAwait(
                                source, searchKey, page,
                                filter = { name, author ->
                                    !precision || name.contains(searchKey) ||
                                            author.contains(searchKey)
                                })
                        }
                    } catch (error: Exception) {
                        currentCoroutineContext().ensureActive()
                        null
                    }
                }.onEach { (attempt, items) ->
                    if (items != null) {
                        for (book in items) book.releaseHtmlData()
                        // A recovered older page does not revive an exhausted pagination frontier.
                        hasMore = keepsSearchPagination(hasMore, searchPage, attempt, items.isNotEmpty())
                        appDb.searchBookDao.insert(*items.toTypedArray())
                        // Global search needs each source's metadata until after filtering.
                        if (globalSearch) searchBooks.addAll(items) else mergeItems(items, precision)
                    }
                    completed++
                    currentCoroutineContext().ensureActive()
                    val snapshot = if (globalSearch) searchBooks.toList() else searchBooks.map { book ->
                        book.copy().also { it.origins.addAll(book.origins) }
                    }
                    callBack.onSearchUpdate(runId, completed, attempt, items == null, snapshot)
                }.catch { error ->
                    currentCoroutineContext().ensureActive()
                    AppLog.put("书源搜索出错\n${error.localizedMessage}", error)
                    aborted = true
                    callBack.onSearchCancel(runId, error)
                }.collect()
                if (aborted) break
            }
            currentCoroutineContext().ensureActive()
            if (!aborted && completed == total) {
                callBack.onSearchFinish(runId, searchBooks.isEmpty(), hasMore)
            }
        }
    }

    private suspend fun mergeItems(newDataS: List<SearchBook>, precision: Boolean) {
        if (newDataS.isNotEmpty()) {
            val copyData = ArrayList(searchBooks)
            val equalData = arrayListOf<SearchBook>()
            val containsData = arrayListOf<SearchBook>()
            val otherData = arrayListOf<SearchBook>()
            copyData.forEach {
                coroutineContext.ensureActive()
                if (it.name == searchKey || it.author == searchKey) {
                    equalData.add(it)
                } else if (it.name.contains(searchKey) || it.author.contains(searchKey)) {
                    containsData.add(it)
                } else {
                    otherData.add(it)
                }
            }
            newDataS.forEach { nBook ->
                coroutineContext.ensureActive()
                if (nBook.name == searchKey || nBook.author == searchKey) {
                    var hasSame = false
                    equalData.forEach { pBook ->
                        coroutineContext.ensureActive()
                        if (pBook.name == nBook.name && pBook.author == nBook.author) {
                            pBook.addOrigin(nBook.origin)
                            hasSame = true
                        }
                    }
                    if (!hasSame) {
                        equalData.add(nBook)
                    }
                } else if (nBook.name.contains(searchKey) || nBook.author.contains(searchKey)) {
                    var hasSame = false
                    containsData.forEach { pBook ->
                        coroutineContext.ensureActive()
                        if (pBook.name == nBook.name && pBook.author == nBook.author) {
                            pBook.addOrigin(nBook.origin)
                            hasSame = true
                        }
                    }
                    if (!hasSame) {
                        containsData.add(nBook)
                    }
                } else if (!precision) {
                    var hasSame = false
                    otherData.forEach { pBook ->
                        coroutineContext.ensureActive()
                        if (pBook.name == nBook.name && pBook.author == nBook.author) {
                            pBook.addOrigin(nBook.origin)
                            hasSame = true
                        }
                    }
                    if (!hasSame) {
                        otherData.add(nBook)
                    }
                }
            }
            coroutineContext.ensureActive()
            equalData.sortByDescending { it.origins.size }
            equalData.addAll(containsData.sortedByDescending { it.origins.size })
            if (!precision) {
                equalData.addAll(otherData)
            }
            coroutineContext.ensureActive()
            searchBooks = equalData
        }
    }

    fun pause() {
        workingState.value = false
    }

    fun resume() {
        workingState.value = true
    }

    suspend fun cancelSearch() {
        searchJob?.cancelAndJoin()
        close()
    }

    fun close() {
        searchJob?.cancel()
        searchJob = null
        searchPool?.close()
        searchPool = null
        mSearchId = 0L
    }

    interface CallBack {
        fun getSearchScope(): SearchScope
        fun onSearchStart(runId: Long, total: Int)
        fun onSearchUpdate(runId: Long, completed: Int, attempt: SearchAttempt, unsuccessful: Boolean, searchBooks: List<SearchBook>)
        fun onSearchFinish(runId: Long, isEmpty: Boolean, hasMore: Boolean)
        fun onSearchCancel(runId: Long, exception: Throwable? = null)
    }

}
