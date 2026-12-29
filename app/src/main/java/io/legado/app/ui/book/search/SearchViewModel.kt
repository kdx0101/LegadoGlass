package io.legado.app.ui.book.search

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import io.legado.app.base.BaseViewModel
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.SearchKeyword
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.config.AppConfig
import io.legado.app.model.webBook.SearchModel
import io.legado.app.utils.ConflateLiveData
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.mapLatest
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(application: Application) : BaseViewModel(application) {
    val handler = Handler(Looper.getMainLooper())
    val bookshelf: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val upAdapterLiveData = MutableLiveData<String>()
    var searchBookLiveData = ConflateLiveData<List<SearchBook>>(1000)
    val searchScope: SearchScope = SearchScope(AppConfig.searchScope)
    var searchFinishLiveData = MutableLiveData<Boolean>()
    var isSearchLiveData = MutableLiveData<Boolean>()
    var searchKey: String = ""
    @Volatile var hasMore = true
    private var searchID = 0L
    private val commandLock = Any()
    private val commandMutex = Mutex()
    private var runId = 0L
    // Null preserves the original search-scope behavior; a non-null set is session-local.
    private var activeSourceUrls: Set<String>? = null
    private val mutableProgress = MutableStateFlow(SearchProgress())
    internal val searchProgress = mutableProgress.asStateFlow()

    // Hold the command lock while checking the token and publishing; queued callbacks
    // from a canceled search or a previous scope must never replace the current screen.
    private fun forActiveRun(id: Long, block: (SearchProgress) -> Unit) {
        synchronized(commandLock) {
            if (runId == id) block(mutableProgress.value)
        }
    }

    private val searchModel = SearchModel(viewModelScope, object : SearchModel.CallBack {

        override fun getSearchScope(): SearchScope = searchScope

        override fun onSearchStart(runId: Long, total: Int) = forActiveRun(runId) { state ->
            mutableProgress.value = state.copy(total = total)
        }

        override fun onSearchUpdate(
            runId: Long, completed: Int, failed: Set<String>, searchBooks: List<SearchBook>
        ) = forActiveRun(runId) { state ->
            mutableProgress.value = state.copy(completed = completed, failed = failed.size, failedUrls = failed, results = searchBooks)
            searchBookLiveData.postValue(searchBooks)
        }

        override fun onSearchFinish(runId: Long, isEmpty: Boolean, hasMore: Boolean) =
            forActiveRun(runId) { state ->
                val allFailed = state.total > 0 && state.failed == state.total && state.results.isEmpty()
                this@SearchViewModel.hasMore = hasMore && !allFailed
                mutableProgress.value = state.copy(
                    status = if (allFailed) SearchRunStatus.FAILED else SearchRunStatus.FINISHED,
                    hasMore = this@SearchViewModel.hasMore,
                    error = if (allFailed) "所有书源均搜索失败，请检查书源或网络" else null
                )
                isSearchLiveData.postValue(false)
                if (!allFailed) searchFinishLiveData.postValue(isEmpty)
            }

        override fun onSearchCancel(runId: Long, exception: Throwable?) = forActiveRun(runId) { state ->
            hasMore = false
            mutableProgress.value = state.copy(
                status = if (exception == null) SearchRunStatus.STOPPED else SearchRunStatus.FAILED,
                hasMore = false,
                error = exception?.localizedMessage?.takeIf { it.isNotBlank() }
            )
            isSearchLiveData.postValue(false)
            if (state.sourceUrls == null) exception?.let { context.toastOnUi(it.localizedMessage) }
        }

    })

    init {
        execute {
            appDb.bookDao.flowAll().mapLatest { books ->
                val keys = arrayListOf<String>()
                books.filterNot { it.isNotShelf }
                    .forEach {
                        keys.add("${it.name}-${it.author}")
                        keys.add(it.name)
                        keys.add(it.bookUrl)
                    }
                keys
            }.catch {
                AppLog.put("搜索界面获取书籍列表失败\n${it.localizedMessage}", it)
            }.collect {
                bookshelf.clear()
                bookshelf.addAll(it)
                upAdapterLiveData.postValue("isInBookshelf")
            }
        }.onError {
            AppLog.put("加载书架数据失败", it)
        }
    }

    fun isInBookShelf(book: SearchBook): Boolean {
        val name = book.name
        val author = book.author
        val bookUrl = book.bookUrl
        val key = if (author.isNotBlank()) "$name-$author" else name
        return bookshelf.contains(key) || bookshelf.contains(bookUrl)
    }

    /**
     * 开始搜索
     */
    fun search(key: String, sourceUrls: Set<String>? = null, retryFailed: Boolean = false) {
        val requestedSourceUrls = sourceUrls?.toSet()
        val command = synchronized(commandLock) {
            val previous = mutableProgress.value
            // An empty keyword is pagination only. Do not start a second worker while
            // the current page runs, or load stale pages after stopping or a scope change.
            val firstPage = key.isNotEmpty()
            if (retryFailed && (firstPage || previous.failedUrls.isEmpty() || previous.isRunning ||
                    previous.status == SearchRunStatus.STOPPED || previous.query != searchKey)) return
            if (!firstPage && !retryFailed && (searchKey.isEmpty() ||
                    previous.status != SearchRunStatus.FINISHED || !previous.hasMore)) return
            val id = ++runId
            if (firstPage) {
                searchID = id
                searchBookLiveData.postValue(emptyList())
                searchKey = key
                activeSourceUrls = requestedSourceUrls
            }
            hasMore = true
            mutableProgress.value = if (firstPage) SearchProgress(
                query = searchKey,
                sourceUrls = activeSourceUrls,
                status = SearchRunStatus.SEARCHING,
                page = 1,
                total = activeSourceUrls?.size ?: 0
            ) else previous.copy(
                status = SearchRunStatus.SEARCHING, page = if (retryFailed) previous.page else previous.page + 1,
                failedUrls = emptySet(),
                completed = 0, failed = 0, hasMore = false, error = null
            )
            isSearchLiveData.postValue(true)
            SearchCommand(id, searchID, searchKey, activeSourceUrls,
                if (retryFailed) previous.failedUrls else emptySet(), retryFailed && previous.hasMore)
        }
        viewModelScope.launch(Dispatchers.IO) {
            commandMutex.withLock {
                if (synchronized(commandLock) { command.runId != runId }) return@withLock
                try {
                    searchModel.search(command.searchId, command.query, command.sourceUrls, command.runId, command.retry, command.keepMore)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    forActiveRun(command.runId) { state ->
                        hasMore = false
                        mutableProgress.value = state.copy(
                            status = SearchRunStatus.FAILED, hasMore = false,
                            error = error.localizedMessage
                        )
                        isSearchLiveData.postValue(false)
                        if (state.sourceUrls == null) context.toastOnUi(error.localizedMessage)
                    }
                }
            }
        }
    }

    private data class SearchCommand(
        val runId: Long, val searchId: Long, val query: String, val sourceUrls: Set<String>?,
        val retry: Set<String>, val keepMore: Boolean
    )

    /**
     * 停止搜索。保留已找到的结果，同时立即忽略当前 worker 的后续回调。
     */
    fun stop() {
        val id = synchronized(commandLock) {
            val nextRun = ++runId
            hasMore = false
            val current = mutableProgress.value
            mutableProgress.value = current.copy(
                status = if (current.status == SearchRunStatus.SEARCHING) SearchRunStatus.STOPPED else current.status,
                hasMore = false
            )
            isSearchLiveData.postValue(false)
            nextRun
        }
        viewModelScope.launch(Dispatchers.IO) {
            commandMutex.withLock {
                if (synchronized(commandLock) { id == runId }) searchModel.cancelSearch()
            }
        }
    }

    fun pause() {
        searchModel.pause()
    }

    fun resume() {
        searchModel.resume()
    }

    /**
     * 保存搜索关键字
     */
    fun saveSearchKey(key: String) {
        execute {
            appDb.searchKeywordDao.get(key)?.let {
                it.usage += 1
                it.lastUseTime = System.currentTimeMillis()
                appDb.searchKeywordDao.update(it)
            } ?: appDb.searchKeywordDao.insert(SearchKeyword(key, 1))
        }
    }

    /**
     * 清楚搜索关键字
     */
    fun clearHistory() {
        execute {
            appDb.searchKeywordDao.deleteAll()
        }
    }

    fun deleteHistory(searchKeyword: SearchKeyword) {
        execute {
            appDb.searchKeywordDao.delete(searchKeyword)
        }
    }

    override fun onCleared() {
        super.onCleared()
        searchModel.close()
    }

}
