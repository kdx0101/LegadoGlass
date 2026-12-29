package io.legado.app.ui.book.searchContent

import io.legado.app.ui.main.inkRows
import io.legado.app.ui.main.frost
import io.legado.app.ui.main.InkPalette
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.EditText
import androidx.activity.viewModels
import androidx.appcompat.widget.SearchView
import androidx.core.view.allViews
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.base.VMBaseActivity
import io.legado.app.constant.AppLog
import io.legado.app.constant.EventBus
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.databinding.ActivitySearchContentBinding
import io.legado.app.help.IntentData
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.isLocal
import io.legado.app.lib.theme.primaryTextColor
import io.legado.app.ui.widget.recycler.UpLinearLayoutManager
import io.legado.app.utils.applyNavigationBarMargin
import io.legado.app.utils.applyTint
import io.legado.app.utils.observeEvent
import io.legado.app.utils.postEvent
import io.legado.app.utils.showSoftInput
import io.legado.app.utils.viewbindingdelegate.viewBinding
import io.legado.app.utils.visible
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class SearchContentActivity :
    VMBaseActivity<ActivitySearchContentBinding, SearchContentViewModel>(),
    SearchContentAdapter.Callback {

    override val binding by viewBinding(ActivitySearchContentBinding::inflate)
    override val viewModel by viewModels<SearchContentViewModel>()
    private val adapter by lazy { SearchContentAdapter(this, this) }
    private val mLayoutManager by lazy { UpLinearLayoutManager(this) }
    private val searchView: SearchView by lazy {
        binding.titleBar.findViewById(R.id.search_view)
    }
    private var durChapterIndex = 0
    private var searchJob: Job? = null
    private val searchGeneration = ContentSearchGeneration()
    private var initJob: Job? = null

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        io.legado.app.ui.main.inkPage(this, binding.root)
        binding.llSearchBaseInfo.frost(26, io.legado.app.help.config.AppConfig.isNightTheme)
        binding.llSearchBaseInfo.applyNavigationBarMargin(withInitialMargin = true)
        binding.tvCurrentSearchInfo.setTextColor(InkPalette.accent)
        binding.fbStop.setColorFilter(InkPalette.accent)
        binding.ivSearchContentTop.setColorFilter(InkPalette.text)
        binding.ivSearchContentBottom.setColorFilter(InkPalette.text)
        val searchResultList = IntentData.get<List<SearchResult>>("searchResultList")
        val position = intent.getIntExtra("searchResultIndex", 0)
        val noSearchResult = searchResultList == null
        initSearchView(noSearchResult)
        initRecyclerView()
        initView()
        val bookUrl = intent.getStringExtra("bookUrl") ?: return
        initJob = lifecycleScope.launch {
            try {
                viewModel.initBook(bookUrl)
                viewModel.book?.let { book ->
                    val cached = withContext(IO) { BookHelp.getChapterFiles(book) }
                    viewModel.cacheChapterNames.addAll(cached)
                    durChapterIndex = book.durChapterIndex
                }
                // A user may submit a query before asynchronous book initialization completes.
                // Never replace that new query/results with the initial intent's snapshot.
                if (!searchGeneration.hasBegun) {
                    initSearchResultList(searchResultList, position)
                    initBook(noSearchResult)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.put("加载全文搜索数据失败\n${e.localizedMessage}", e)
            }
        }
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.content_search, menu)
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean {
        menu.findItem(R.id.menu_enable_replace)?.isChecked = viewModel.replaceEnabled
        return super.onMenuOpened(featureId, menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_enable_replace -> {
                viewModel.replaceEnabled = !viewModel.replaceEnabled
                item.isChecked = viewModel.replaceEnabled
            }
        }
        return super.onCompatOptionsItemSelected(item)
    }

    private fun initSearchResultList(list: List<SearchResult>?, position: Int) {
        list ?: return
        viewModel.searchResultList.clear()
        viewModel.searchResultList.addAll(list)
        viewModel.searchResultCounts = list.size
        adapter.setItems(list)
        binding.recyclerView.scrollToPosition(position)
    }

    private fun initSearchView(requestFocus: Boolean) {
        searchView.applyTint(primaryTextColor)
        searchView.isSubmitButtonEnabled = true
        searchView.queryHint = "搜索本书正文"
        if (requestFocus) searchView.isIconified = false
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String): Boolean {
                startContentSearch(query.trim())
                searchView.clearFocus()
                return false
            }

            override fun onQueryTextChange(newText: String): Boolean {
                return false
            }
        })
    }

    private fun initRecyclerView() {
        binding.recyclerView.layoutManager = mLayoutManager
        binding.recyclerView.inkRows()
        binding.recyclerView.adapter = adapter
    }

    private fun initView() {
        binding.ivSearchContentTop.setOnClickListener {
            mLayoutManager.scrollToPositionWithOffset(0, 0)
        }
        binding.ivSearchContentBottom.setOnClickListener {
            if (adapter.itemCount > 0) {
                mLayoutManager.scrollToPositionWithOffset(adapter.itemCount - 1, 0)
            }
        }
        binding.tvCurrentSearchInfo.setOnClickListener {
            searchView.allViews.forEach { view ->
                if (view is EditText) {
                    view.showSoftInput()
                    return@setOnClickListener
                }
            }
        }
        binding.fbStop.setOnClickListener {
            cancelSearch()
            binding.fbStop.visibility = android.view.View.GONE
            binding.refreshProgressBar.isAutoLoading = false
            binding.tvCurrentSearchInfo.text = "已停止 · ${viewModel.searchResultCounts} 处"
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initBook(submit: Boolean = true) {
        binding.tvCurrentSearchInfo.text =
            this.getString(R.string.search_content_size) + ": ${viewModel.searchResultCounts}"
        viewModel.book?.let {
            intent.getStringExtra("searchWord")?.let { searchWord ->
                searchView.setQuery(searchWord, submit)
            }
        }
    }

    override fun observeLiveBus() {
        observeEvent<Pair<Book, BookChapter>>(EventBus.SAVE_CONTENT) { (book, chapter) ->
            viewModel.book?.bookUrl?.let { bookUrl ->
                if (book.bookUrl == bookUrl) {
                    viewModel.cacheChapterNames.add(chapter.getFileName())
                    adapter.notifyItemRangeChanged(0, adapter.itemCount, true)
                }
            }
        }
    }

    private fun cancelSearch() {
        searchGeneration.invalidate()
        searchJob?.cancel()
        searchJob = null
    }

    @SuppressLint("SetTextI18n")
    fun startContentSearch(query: String) {
        // All result accumulation and UI delivery belong to a single activity/main-thread run.
        if (query.isBlank()) return
        val token = searchGeneration.begin()
        searchJob?.cancel()
        adapter.clearItems()
        binding.tvCurrentSearchInfo.text = if (isLocalBook) "正在搜索全文" else "正在搜索已缓存章节"
        viewModel.searchResultList.clear()
        viewModel.searchResultCounts = 0
        viewModel.lastQuery = query
        val useReplace = viewModel.replaceEnabled
        binding.refreshProgressBar.isAutoLoading = true
        binding.fbStop.visible()
        searchJob = lifecycleScope.launch {
            try {
                initJob?.join()
                ensureActive()
                if (!searchGeneration.accepts(token)) return@launch
                check(viewModel.book != null) { "书籍尚未加载" }
                binding.tvCurrentSearchInfo.text = if (isLocalBook) "正在搜索全文" else "正在搜索已缓存章节"
                val chapters = withContext(IO) { appDb.bookChapterDao.getChapterList(viewModel.bookUrl) }
                for (bookChapter in chapters) {
                    ensureActive()
                    if (!searchGeneration.accepts(token)) return@launch
                    if (!isLocalBook && !viewModel.cacheChapterNames.contains(bookChapter.getFileName())) continue

                    // Only the actual chapter parser runs on IO. No worker can mutate the
                    // shared result list, result count, adapter, or status label.
                    val results = withContext(IO) { viewModel.searchChapter(query, bookChapter, useReplace) }
                    ensureActive()
                    if (!searchGeneration.accepts(token)) return@launch
                    if (results.isNotEmpty()) {
                        viewModel.searchResultList.addAll(results)
                        viewModel.searchResultCounts = viewModel.searchResultList.size
                        binding.tvCurrentSearchInfo.text =
                            getString(R.string.search_content_size) + ": ${viewModel.searchResultCounts}"
                        adapter.addItems(results)
                    }
                }
                ensureActive()
                if (searchGeneration.accepts(token) && viewModel.searchResultCounts == 0) {
                    adapter.addItem(SearchResult(resultText = getString(R.string.search_content_empty)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.put("全文搜索出错\n${e.localizedMessage}", e)
                if (isActive && searchGeneration.accepts(token)) {
                    binding.tvCurrentSearchInfo.text = "搜索失败 · ${viewModel.searchResultCounts} 处"
                }
            } finally {
                if (isActive && searchGeneration.accepts(token)) {
                    binding.fbStop.visibility = android.view.View.GONE
                    binding.refreshProgressBar.isAutoLoading = false
                }
            }
        }
    }

    private val isLocalBook: Boolean
        get() = viewModel.book?.isLocal == true

    override fun openSearchResult(searchResult: SearchResult, index: Int) {
        cancelSearch()
        val results = viewModel.searchResultList.toList()
        postEvent(EventBus.SEARCH_RESULT, results)
        val searchData = Intent()
        val key = System.currentTimeMillis()
        IntentData.put("searchResult$key", searchResult)
        IntentData.put("searchResultList$key", results)
        searchData.putExtra("key", key)
        searchData.putExtra("index", index)
        setResult(RESULT_OK, searchData)
        finish()
    }

    override fun onDestroy() {
        cancelSearch()
        super.onDestroy()
    }

    override fun durChapterIndex(): Int {
        return durChapterIndex
    }

}
