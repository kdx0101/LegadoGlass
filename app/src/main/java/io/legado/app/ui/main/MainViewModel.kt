package io.legado.app.ui.main

import android.app.Application
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.RecyclerView.RecycledViewPool
import io.legado.app.base.BaseViewModel
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.BookType
import io.legado.app.constant.EventBus
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookSource
import io.legado.app.help.AppWebDav
import io.legado.app.help.DefaultData
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.addType
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.isWebFile
import io.legado.app.help.book.isUpError
import io.legado.app.help.book.removeType
import io.legado.app.help.book.sync
import io.legado.app.help.config.AppConfig
import io.legado.app.model.CacheBook
import io.legado.app.model.ReadBook
import io.legado.app.model.webBook.WebBook
import io.legado.app.service.CacheBookService
import io.legado.app.utils.onEachParallel
import io.legado.app.utils.postEvent
import io.legado.app.help.book.visibleOnNovelShelf
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.LinkedList
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.min

class MainViewModel(application: Application) : BaseViewModel(application) {
    private var threadCount = AppConfig.threadCount
    private var poolSize = min(threadCount, AppConst.MAX_THREAD)
    private var upTocPool = Executors.newFixedThreadPool(poolSize).asCoroutineDispatcher()
    private val waitUpTocBooks = LinkedList<String>()
    private val onUpTocBooks = ConcurrentHashMap.newKeySet<String>()
    val onUpBooksLiveData = MutableLiveData<Int>()
    private var upTocJob: Job? = null
    private var cacheBookJob: Job? = null
    val booksListRecycledViewPool = RecycledViewPool().apply {
        setMaxRecycledViews(0, 30)
    }
    val booksGridRecycledViewPool = RecycledViewPool().apply {
        setMaxRecycledViews(0, 100)
    }

    init {
        deleteNotShelfBook()
    }

    override fun onCleared() {
        super.onCleared()
        upTocPool.close()
    }

    fun upPool() {
        threadCount = AppConfig.threadCount
        if (upTocJob?.isActive == true || cacheBookJob?.isActive == true) {
            return
        }
        val newPoolSize = min(threadCount, AppConst.MAX_THREAD)
        if (poolSize == newPoolSize) {
            return
        }
        poolSize = newPoolSize
        upTocPool.close()
        upTocPool = Executors.newFixedThreadPool(poolSize).asCoroutineDispatcher()
    }

    fun isUpdate(bookUrl: String): Boolean {
        return onUpTocBooks.contains(bookUrl)
    }

    fun upAllBookToc() {
        execute {
            addToWaitUp(appDb.bookDao.hasUpdateBooks)
        }
    }

    fun upToc(books: List<Book>) {
        execute(context = upTocPool) {
            books.filter {
                !it.isLocal && it.canUpdate
            }.let {
                addToWaitUp(it)
            }
        }
    }

    @Synchronized
    private fun addToWaitUp(books: List<Book>) {
        books.filter { it.visibleOnNovelShelf }.forEach { book ->
            if (!waitUpTocBooks.contains(book.bookUrl) && !onUpTocBooks.contains(book.bookUrl)) {
                waitUpTocBooks.add(book.bookUrl)
            }
        }
        if (upTocJob == null) {
            startUpTocJob()
        }
    }

    private fun startUpTocJob() {
        upPool()
        postUpBooksLiveData()
        upTocJob = viewModelScope.launch(upTocPool) {
            flow {
                while (true) {
                    emit(waitUpTocBooks.poll() ?: break)
                }
            }.onEachParallel(threadCount) {
                onUpTocBooks.add(it)
                postEvent(EventBus.UP_BOOKSHELF, it)
                updateToc(it)
            }.onEach {
                onUpTocBooks.remove(it)
                postEvent(EventBus.UP_BOOKSHELF, it)
                postUpBooksLiveData()
            }.onCompletion {
                upTocJob = null
                if (waitUpTocBooks.isNotEmpty()) {
                    startUpTocJob()
                }
                if (it == null && cacheBookJob == null && !CacheBookService.isRun) {
                    //所有目录更新完再开始缓存章节
                    cacheBook()
                }
            }.catch {
                AppLog.put("更新目录出错\n${it.localizedMessage}", it)
            }.collect()
        }
    }

    internal data class ShelfRefresh(val running: Boolean = false, val message: String = "",
        val failed: Set<String> = emptySet(), val updated: Set<String> = emptySet())
    private val refreshState = MutableStateFlow(ShelfRefresh())
    internal val shelfRefresh = refreshState.asStateFlow()
    private val lastReport = MutableStateFlow(ShelfRefresh())
    internal val shelfReport = lastReport.asStateFlow()
    private var manualCheck: Job? = null

    internal fun refreshOngoing(entries: List<ShelfEntry>, includeUnknown: Boolean = false) {
        checkSelection(entries.filter { it.ongoing || (includeUnknown && !it.completed) }.map { it.book })
    }

    internal fun cancelShelfCheck() {
        manualCheck?.cancel()
        val stopped = ShelfRefresh(message = "已停止检查，已完成的更新已保留")
        lastReport.value = stopped
        refreshState.value = ShelfRefresh()
    }

    internal fun checkSelection(books: List<Book>) {
        if (refreshState.value.running) return
        val urls = books.filter { it.visibleOnNovelShelf && !it.isLocal && !it.isWebFile && it.canUpdate }.map { it.bookUrl }.distinct()
        manualCheck?.cancel()
        manualCheck = viewModelScope.launch {
            val failures = linkedSetOf<String>()
            val changed = linkedSetOf<String>()
            var added = 0
            var updated = 0
            var failed = 0
            var completed = 0
            refreshState.value = ShelfRefresh(true, "检查更新  0 / ${urls.size}")
            try {
                // Workers resume on Main. Only the network and database work runs on IO.
                coroutineScope {
                    val pending = urls.iterator()
                    repeat(minOf(3, urls.size)) {
                        launch {
                            while (pending.hasNext()) {
                                ensureActive()
                                val url = pending.next()
                                val delta = checkOne(url)
                                ensureActive()
                                if (delta == null) {
                                    failures.add(url)
                                    failed++
                                } else if (delta > 0) {
                                    changed.add(url)
                                    updated++
                                    added += delta
                                }
                                completed++
                                refreshState.value = ShelfRefresh(true, "检查更新  $completed / ${urls.size}")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                AppLog.put("检查更新中断", e)
                refreshState.value = ShelfRefresh(message = "检查中断，请重试")
                delay(3200)
                refreshState.value = ShelfRefresh()
                return@launch
            }
            val result = when {
                urls.isEmpty() -> "暂无可检查的书籍"
                failed == urls.size -> "${urls.size} 本检查失败，请稍后重试"
                updated > 0 -> "已检查 ${urls.size} 本 · $updated 本更新 · 新增 $added 章"
                else -> "已检查 ${urls.size - failed} 本 · 暂无更新"
            }
            val partial = if (failed in 1 until urls.size) "\n$failed 本失败" else ""
            lastReport.value = ShelfRefresh(message = result + partial, failed = failures, updated = changed)
            refreshState.value = lastReport.value
            delay(3200)
            refreshState.value = ShelfRefresh()
        }
    }

    private suspend fun checkOne(url: String): Int? {
        val result = try {
            withTimeoutOrNull(45_000L) { withContext(Dispatchers.IO) { updateToc(url, manual = true) } }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            AppLog.put("检查连载失败", e)
            null
        }
        if (result == null) withContext(Dispatchers.IO) {
            appDb.runInTransaction {
                appDb.bookDao.getBook(url)?.takeIf { it.canUpdate && !it.isNotShelf && !it.isUpError }?.let {
                    it.addType(BookType.updateError)
                    appDb.bookDao.update(it)
                }
            }
        }
        return result
    }

    internal fun editShelfBook(url: String, edit: (Book) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            appDb.runInTransaction {
                appDb.bookDao.getBook(url)?.let { book ->
                    edit(book)
                    appDb.bookDao.update(book)
                }
            }
        }
    }

    // Serialize concurrent manual and automatic checks per title.
    private val tocLocks = Array(32) { Mutex() }
    private suspend fun updateToc(bookUrl: String, manual: Boolean = false): Int? =
        tocLocks[bookUrl.hashCode() and 31].withLock { loadToc(bookUrl, manual) }

    private suspend fun loadToc(bookUrl: String, manual: Boolean): Int? {
        val book = appDb.bookDao.getBook(bookUrl) ?: return null
        if (manual && (book.isNotShelf || !book.canUpdate || book.isLocal)) return null
        val source = appDb.bookSourceDao.getBookSource(book.origin)
        if (source == null) {
            if (!book.isUpError) {
                book.addType(BookType.updateError)
                appDb.bookDao.update(book)
            }
            return null
        }
        return kotlin.runCatching {
            val oldBook = book.copy()
            if (book.tocUrl.isBlank()) {
                WebBook.getBookInfoAwait(source, book)
            } else {
                val prepared = WebBook.runPreUpdateJs(source, book)
                if (manual) prepared.getOrThrow()
            }
            val toc = WebBook.getChapterListAwait(source, book).getOrThrow()
            check(acceptDirectory(toc.size, oldBook.totalChapterNum)) {
                "目录为空或章节减少，已保留原目录"
            }
            currentCoroutineContext().ensureActive()
            appDb.runInTransaction {
                val current = checkNotNull(appDb.bookDao.getBook(bookUrl))
                check(!current.isNotShelf && current.origin == oldBook.origin)
                book.sync(oldBook)
                check(acceptDirectory(toc.size, current.totalChapterNum))
                if (toc.size == current.totalChapterNum) {
                    book.lastCheckCount = current.lastCheckCount
                    book.latestChapterTime = current.latestChapterTime
                }
                book.canUpdate = current.canUpdate
                book.customCoverUrl = current.customCoverUrl
                book.group = current.group
                book.order = current.order
                book.removeType(BookType.updateError)
                if (book.bookUrl == bookUrl) appDb.bookDao.update(book)
                else appDb.bookDao.replace(oldBook, book)
                appDb.bookChapterDao.delByBook(bookUrl)
                appDb.bookChapterDao.insert(*toc.toTypedArray())
            }
            if (book.bookUrl != bookUrl) BookHelp.updateCacheFolder(oldBook, book)
            ReadBook.onChapterListUpdated(book)
            if (!manual) addDownload(source, book)
            if (oldBook.totalChapterNum == 0) 0 else (toc.size - oldBook.totalChapterNum).coerceAtLeast(0)
        }.onFailure {
            currentCoroutineContext().ensureActive()
            AppLog.put("${book.name} 更新目录失败\n${it.localizedMessage}", it)
            //这里可能因为时间太长书籍信息已经更改,所以重新获取
            appDb.bookDao.getBook(book.bookUrl)?.let { book ->
                book.addType(BookType.updateError)
                appDb.bookDao.update(book)
            }
        }.getOrNull()
    }

    fun postUpBooksLiveData(reset: Boolean = false) {
        if (AppConfig.showWaitUpCount) {
            onUpBooksLiveData.postValue(waitUpTocBooks.size + onUpTocBooks.size)
        } else if (reset) {
            onUpBooksLiveData.postValue(0)
        }
    }

    @Synchronized
    private fun addDownload(source: BookSource, book: Book) {
        if (AppConfig.preDownloadNum == 0) return
        val endIndex = min(
            book.totalChapterNum - 1,
            book.durChapterIndex.plus(AppConfig.preDownloadNum)
        )
        val cacheBook = CacheBook.getOrCreate(source, book)
        cacheBook.addDownload(book.durChapterIndex, endIndex)
    }

    /**
     * 缓存书籍
     */
    private fun cacheBook() {
        if (AppConfig.preDownloadNum == 0) return
        cacheBookJob?.cancel()
        cacheBookJob = viewModelScope.launch(upTocPool) {
            launch {
                while (isActive && CacheBook.isRun) {
                    //有目录更新是不缓存,优先更新目录,现在更多网站限制并发
                    CacheBook.setWorkingState(waitUpTocBooks.isEmpty() && onUpTocBooks.isEmpty())
                    delay(1000)
                }
            }
            CacheBook.startProcessJob(upTocPool)
        }
    }

    fun postLoad() {
        execute {
            if (appDb.httpTTSDao.count == 0) {
                DefaultData.httpTTS.let {
                    appDb.httpTTSDao.insert(*it.toTypedArray())
                }
            }
        }
    }

    fun restoreWebDav(name: String) {
        execute {
            AppWebDav.restoreWebDav(name)
        }
    }

    private fun deleteNotShelfBook() {
        execute {
            appDb.bookDao.deleteNotShelfBook()
        }
    }

}