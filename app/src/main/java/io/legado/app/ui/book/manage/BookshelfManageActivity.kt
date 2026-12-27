package io.legado.app.ui.book.manage

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SearchView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import io.legado.app.R
import io.legado.app.base.VMBaseActivity
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.data.entities.BookSource
import io.legado.app.databinding.ActivityArrangeBookBinding
import io.legado.app.ui.main.ManualShelfOrder
import io.legado.app.ui.main.ShelfPins
import io.legado.app.ui.main.ShelfEntry
import io.legado.app.ui.main.RECENT_GROUP
import io.legado.app.ui.main.UPDATED_GROUP
import io.legado.app.ui.main.inGroup
import io.legado.app.ui.main.smartNames
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.utils.startService
import io.legado.app.constant.IntentAction
import io.legado.app.service.ExportBookService
import io.legado.app.model.CacheBook
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isWebFile
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.simulatedTotalChapterNum
import io.legado.app.help.book.contains
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig
import io.legado.app.lib.dialogs.alert
import io.legado.app.lib.theme.primaryColor
import io.legado.app.lib.theme.primaryTextColor
import io.legado.app.ui.book.group.GroupSelectDialog
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.widget.SelectActionBar
import io.legado.app.ui.widget.dialog.WaitDialog
import io.legado.app.ui.widget.recycler.DragSelectTouchHelper
import io.legado.app.ui.widget.recycler.ItemTouchCallback
import io.legado.app.ui.main.inkRows
import io.legado.app.utils.applyTint
import io.legado.app.utils.cnCompare
import io.legado.app.utils.dpToPx
import io.legado.app.utils.setEdgeEffectColor
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.startActivity
import io.legado.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 书架管理
 */
class BookshelfManageActivity :
    VMBaseActivity<ActivityArrangeBookBinding, BookshelfManageViewModel>(),
    PopupMenu.OnMenuItemClickListener,
    SelectActionBar.CallBack,
    BookAdapter.CallBack,
    SourcePickerDialog.Callback,
    GroupSelectDialog.CallBack {

    override val binding by viewBinding(ActivityArrangeBookBinding::inflate)
    override val viewModel by viewModels<BookshelfManageViewModel>()
    override val groupList: ArrayList<BookGroup> = arrayListOf()
    private val groupRequestCode = 22
    private val addToGroupRequestCode = 34
    private val adapter by lazy { BookAdapter(this, this) }
    private val itemTouchCallback by lazy { ItemTouchCallback(adapter) }
    private var booksFlowJob: Job? = null
    private var menu: Menu? = null
    private val searchView: SearchView by lazy {
        binding.titleBar.findViewById(R.id.search_view)
    }
    private var books: List<Book>? = null
    private val waitDialog by lazy { WaitDialog(this) }
    private val cacheMode by lazy { intent.getBooleanExtra("cacheMode", false) }

    private val exportSelected = registerForActivityResult(HandleFileContract()) { result ->
        val uri = result.uri ?: return@registerForActivityResult
        val path = if (uri.scheme == "content") uri.toString() else uri.path ?: return@registerForActivityResult
        val type = if (AppConfig.exportType == 1) "epub" else "txt"
        viewModel.exportUrls.forEach { url ->
            startService<ExportBookService> {
                action = IntentAction.start
                putExtra("bookUrl",url)
                putExtra("exportType",type)
                putExtra("exportPath",path)
            }
        }
        viewModel.exportUrls = emptyList()
    }

    private fun downloadSelection() {
        val selected = adapter.selection.toList()
        val targets = selected.filter { !it.isLocal && !it.isAudio && !it.isWebFile && it.totalChapterNum > 0 }
        if (targets.isEmpty()) {
            alert("批量缓存","请选择已有目录的网络小说。") { okButton {} }
            return
        }
        val skipped = selected.size - targets.size
        alert("批量缓存","从当前章节缓存至最新章，共 ${targets.size} 本。" +
            if (skipped > 0) "跳过 ${skipped} 本不支持的书籍。" else "") {
            noButton()
            okButton {
                targets.forEach { book ->
                    CacheBook.start(this@BookshelfManageActivity,book,book.durChapterIndex.coerceIn(0,book.lastChapterIndex),book.lastChapterIndex)
                }
            }
        }
    }

    private fun markAllRead() {
        alert("全部标为已读？","将清除整个书架当前的未读数和更新提示，包括未选中和其他分组的书。保留阅读位置，新章节仍会提示。") {
            noButton()
            okButton {
                lifecycleScope.launch {
                    withContext(IO) {
                        val edit = getSharedPreferences("shelf_read_marks",0).edit().clear()
                        appDb.bookDao.all.filterNot { it.isNotShelf }.forEach {
                            edit.putInt(it.bookUrl,it.simulatedTotalChapterNum())
                        }
                        edit.putLong("revision",System.currentTimeMillis()).apply()
                    }
                    finish()
                }
            }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        io.legado.app.ui.main.inkPage(this, binding.root)
        viewModel.groupId = intent.getLongExtra("groupId", -1)
        lifecycleScope.launch {
            viewModel.groupName = withContext(IO) {
                if (viewModel.groupId == 0L) "未分组" else smartNames[viewModel.groupId] ?: appDb.bookGroupDao.getByID(viewModel.groupId)?.groupName
                    ?: getString(R.string.no_group)
            }
            upTitle()
        }
        initSearchView()
        initRecyclerView()
        initOtherView()
        initGroupData()
        upBookDataByGroupId()
    }

    override fun observeLiveBus() {
        viewModel.batchChangeSourceState.observe(this) {
            if (it) {
                waitDialog.setText(R.string.change_source_batch)
                waitDialog.show()
            } else {
                waitDialog.dismiss()
            }
        }
        viewModel.batchChangeSourceProcessLiveData.observe(this) {
            waitDialog.setText(it)
        }
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.bookshelf_manage, menu)
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        this.menu = menu
        menu.findItem(R.id.menu_open_book_info_by_click_title)?.isChecked =
            AppConfig.openBookInfoByClickTitle
        upMenu()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun selectAll(selectAll: Boolean) {
        adapter.selectAll(selectAll)
    }

    override fun revertSelection() {
        adapter.revertSelection()
    }

    override fun onClickSelectBarMainAction() {
        if (cacheMode) downloadSelection() else selectGroup(groupRequestCode, 0)
    }

    private fun upTitle() {
        searchView.queryHint = (if (cacheMode) "批量缓存" else "书籍管理") + " • " + viewModel.groupName
    }

    private fun initSearchView() {
        searchView.applyTint(primaryTextColor)
        searchView.isSubmitButtonEnabled = true
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                return false
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                upBookData()
                return false
            }

        })
    }

    private fun initRecyclerView() {
        binding.recyclerView.setEdgeEffectColor(primaryColor)
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.inkRows()
        binding.recyclerView.adapter = adapter
        itemTouchCallback.isCanDrag = AppConfig.bookshelfSort == 3
        val dragSelectTouchHelper: DragSelectTouchHelper =
            DragSelectTouchHelper(adapter.dragSelectCallback).setSlideArea(16, 50)
        dragSelectTouchHelper.attachToRecyclerView(binding.recyclerView)
        // When this page is opened, it is in selection mode
        dragSelectTouchHelper.activeSlideSelect()
        // Note: need judge selection first, so add ItemTouchHelper after it.
        ItemTouchHelper(itemTouchCallback).attachToRecyclerView(binding.recyclerView)
    }

    private fun initOtherView() {
        binding.selectActionBar.setMainActionText(if (cacheMode) "开始缓存" else getString(R.string.move_to_group))
        binding.selectActionBar.inflateMenu(R.menu.bookshelf_menage_sel)?.findItem(R.id.shelf_cache_selection)?.isVisible = !cacheMode
        binding.selectActionBar.setOnMenuItemClickListener(this)
        binding.selectActionBar.setCallBack(this)
        waitDialog.setOnCancelListener {
            viewModel.batchChangeSourceCoroutine?.cancel()
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun initGroupData() {
        lifecycleScope.launch {
            appDb.bookGroupDao.flowAll().catch {
                AppLog.put("书架管理界面获取分组数据失败\n${it.localizedMessage}", it)
            }.flowOn(IO).conflate().collect {
                groupList.clear()
                groupList.addAll(it)
                adapter.notifyDataSetChanged()
                upMenu()
            }
        }
    }

    private fun upBookDataByGroupId() {
        booksFlowJob?.cancel()
        booksFlowJob = lifecycleScope.launch {
            val bookSort = if (intent.getBooleanExtra("manualOrder",false) &&
                intent.getLongExtra("groupId",-1) == viewModel.groupId) 3 else AppConfig.getBookSortByGroupId(viewModel.groupId)
            val source = if (viewModel.groupId == 0L) {
                appDb.bookDao.flowByGroup(BookGroup.IdAll).combine(appDb.bookGroupDao.flowSelect()) { rows, groups ->
                    val mask = groups.fold(0L) { acc, group -> acc or group.groupId }
                    rows.filter { (it.group and mask) == 0L }
                }
            } else if (viewModel.groupId == RECENT_GROUP || viewModel.groupId == UPDATED_GROUP) {
                val marks = getSharedPreferences("shelf_read_marks",0)
                val last = getSharedPreferences("lake_shelf",0).getString(io.legado.app.ui.book.read.ReadBookActivity.LAST_READER_BOOK,null)
                appDb.bookDao.flowByGroup(BookGroup.IdAll).combine(appDb.readRecordDao.watchedTitles()) { rows, history ->
                    val titles = history.toSet()
                    rows.map { ShelfEntry(it,it.name in titles || it.bookUrl == last,marks.getInt(it.bookUrl,0)) }
                        .inGroup(viewModel.groupId,0L).map { it.book }
                }
            } else appDb.bookDao.flowByGroup(viewModel.groupId)
            source.map { list ->
                when (bookSort) {
                    1 -> list.sortedByDescending {
                        it.latestChapterTime
                    }

                    2 -> list.sortedWith { o1, o2 ->
                        o1.name.cnCompare(o2.name)
                    }

                    3 -> {
                        val positions = ManualShelfOrder.positions(viewModel.groupId)
                        list.sortedBy { it.order }.sortedBy { positions[it.bookUrl] ?: Int.MAX_VALUE }
                    }

                    4 -> list.sortedByDescending {
                        max(it.latestChapterTime, it.durChapterTime)
                    }

                    else -> list.sortedByDescending {
                        it.durChapterTime
                    }
                }
            }.catch {
                AppLog.put("书架管理界面获取书籍列表失败\n${it.localizedMessage}", it)
            }.flowOn(IO)
                .conflate().collect {
                    books = it
                    upBookData()
                    itemTouchCallback.isCanDrag = bookSort == 3
                }
        }
    }

    private fun upBookData() {
        books?.let { books ->
            val searchKey = searchView.query
            if (searchKey.isNullOrEmpty()) {
                adapter.setItems(books)
            } else {
                books.filter {
                    it.contains(searchKey.toString())
                }.let {
                    adapter.setItems(it)
                }
            }
        }
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.shelf_mark_read -> markAllRead()
            R.id.menu_open_book_info_by_click_title -> {
                AppConfig.openBookInfoByClickTitle = !item.isChecked
                adapter.notifyItemRangeChanged(0, adapter.itemCount)
            }

            else -> if (item.groupId == R.id.menu_group) {
                viewModel.groupName = item.title.toString()
                upTitle()
                viewModel.groupId =
                    groupList.firstOrNull { it.groupName == item.title.toString() }?.groupId ?: BookGroup.IdAll
                upBookDataByGroupId()
            }
        }
        return super.onCompatOptionsItemSelected(item)
    }

    override fun onMenuItemClick(item: MenuItem?): Boolean {
        when (item?.itemId) {
            R.id.shelf_pin -> ShelfPins.toggle(adapter.selection)
            R.id.shelf_read -> {
                val selection = adapter.selection.toList()
                alert("标为已读","清除所选 ${selection.size} 本的未读和更新提示，保留阅读位置。") {
                    noButton()
                    okButton { ShelfPins.mark(selection) }
                }
            }
            R.id.shelf_check -> {
                // Keep long source URLs out of the Binder result.
                getSharedPreferences("lake_shelf",0).edit()
                    .putStringSet("pending_check",adapter.selection.map { it.bookUrl }.toSet()).apply()
                setResult(RESULT_OK,android.content.Intent().putExtra("checkBooks",true))
                finish()
            }
            R.id.shelf_export -> {
                viewModel.exportUrls = adapter.selection.filter { !it.isAudio && !it.isWebFile }.map { it.bookUrl }
                if (viewModel.exportUrls.isEmpty()) alert("没有可导出的文字书籍") { okButton {} }
                else exportSelected.launch { title = "选择书籍导出目录" }
            }
            R.id.shelf_cache_selection -> downloadSelection()
            R.id.menu_del_selection -> alertDelSelection()
            R.id.menu_update_enable ->
                viewModel.upCanUpdate(adapter.selection, true)

            R.id.menu_update_disable ->
                viewModel.upCanUpdate(adapter.selection, false)

            R.id.menu_add_to_group -> selectGroup(addToGroupRequestCode, 0)
            R.id.menu_change_source -> showDialogFragment<SourcePickerDialog>()
            R.id.menu_clear_cache -> viewModel.clearCache(adapter.selection)
            R.id.menu_check_selected_interval -> adapter.checkSelectedInterval()
        }
        return false
    }

    private fun upMenu() {
        menu?.findItem(R.id.menu_book_group)?.subMenu?.let { subMenu ->
            subMenu.removeGroup(R.id.menu_group)
            groupList.forEach { bookGroup ->
                subMenu.add(R.id.menu_group, bookGroup.order, Menu.NONE, bookGroup.groupName)
            }
        }
    }

    private fun alertDelSelection() {
        alert(titleResource = R.string.draw, messageResource = R.string.sure_del) {
            val checkBox = CheckBox(this@BookshelfManageActivity).apply {
                setText(R.string.delete_book_file)
                isChecked = LocalConfig.deleteBookOriginal
            }
            val view = LinearLayout(this@BookshelfManageActivity).apply {
                setPadding(16.dpToPx(), 0, 16.dpToPx(), 0)
                addView(checkBox)
            }
            customView { view }
            okButton {
                LocalConfig.deleteBookOriginal = checkBox.isChecked
                viewModel.deleteBook(adapter.selection, checkBox.isChecked)
            }
            noButton()
        }
    }

    override fun selectGroup(requestCode: Int, groupId: Long) {
        showDialogFragment(
            GroupSelectDialog(groupId, requestCode)
        )
    }

    override fun upGroup(requestCode: Int, groupId: Long) {
        when (requestCode) {
            groupRequestCode -> adapter.selection.let { books ->
                val array = Array(books.size) {
                    books[it].copy(group = groupId)
                }
                viewModel.updateBook(*array)
            }

            adapter.groupRequestCode -> {
                adapter.actionItem?.let {
                    viewModel.updateBook(it.copy(group = groupId))
                }
            }

            addToGroupRequestCode -> adapter.selection.let { books ->
                val array = Array(books.size) { index ->
                    val book = books[index]
                    book.copy(group = book.group or groupId)
                }
                viewModel.updateBook(*array)
            }
        }
    }

    override fun upSelectCount() {
        binding.selectActionBar.upCountView(adapter.selection.size, adapter.getItems().size)
    }

    override fun updateBook(vararg book: Book) {
        val order = book.iterator()
        val changed = book.map { it.bookUrl }.toSet()
        val arranged = books.orEmpty().map { if (it.bookUrl in changed && order.hasNext()) order.next() else it }
        books = arranged
        ManualShelfOrder.save(viewModel.groupId,arranged)
    }

    override fun deleteBook(book: Book) {
        alert(titleResource = R.string.draw, messageResource = R.string.sure_del) {
            var checkBox: CheckBox? = null
            if (book.isLocal) {
                checkBox = CheckBox(this@BookshelfManageActivity).apply {
                    setText(R.string.delete_book_file)
                    isChecked = LocalConfig.deleteBookOriginal
                }
                val view = LinearLayout(this@BookshelfManageActivity).apply {
                    setPadding(16.dpToPx(), 0, 16.dpToPx(), 0)
                    addView(checkBox)
                }
                customView { view }
            }
            okButton {
                if (checkBox != null) {
                    LocalConfig.deleteBookOriginal = checkBox.isChecked
                }
                viewModel.deleteBook(listOf(book), LocalConfig.deleteBookOriginal)
            }
        }
    }

    override fun openBook(book: Book) {
        startActivity<BookInfoActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
        }
    }

    override fun sourceOnClick(source: BookSource) {
        viewModel.changeSource(adapter.selection, source)
        viewModel.batchChangeSourceState.value = true
    }

}
