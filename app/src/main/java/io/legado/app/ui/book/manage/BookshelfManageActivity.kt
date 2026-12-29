package io.legado.app.ui.book.manage

import io.legado.app.help.book.authoredTitle
import io.legado.app.help.book.ambiguousTitles

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.MenuItem
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.legado.app.ui.main.InkConfirm
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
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
import io.legado.app.help.book.visibleOnNovelShelf
import io.legado.app.help.book.simulatedTotalChapterNum
import io.legado.app.help.book.contains
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig
import io.legado.app.lib.dialogs.alert
import io.legado.app.lib.theme.primaryColor
import io.legado.app.ui.book.group.GroupSelectDialog
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.widget.dialog.WaitDialog
import io.legado.app.ui.widget.recycler.DragSelectTouchHelper
import androidx.activity.addCallback
import androidx.recyclerview.widget.RecyclerView
import android.view.MotionEvent
import io.legado.app.utils.dpToPx
import io.legado.app.ui.main.inkTick
import io.legado.app.ui.main.InkAppearance
import io.legado.app.utils.cnCompare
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
    BookAdapter.CallBack,
    SourcePickerDialog.Callback,
    GroupSelectDialog.CallBack {

    override val binding by viewBinding(ActivityArrangeBookBinding::inflate)
    override val viewModel by viewModels<BookshelfManageViewModel>()
    override val groupList: ArrayList<BookGroup> = arrayListOf()
    private val groupRequestCode = 22
    private val addToGroupRequestCode = 34
    private val adapter by lazy { BookAdapter(this, this) }
    private val slide by lazy { DragSelectTouchHelper(adapter.dragSelectCallback).setSlideArea(16, 54) }
    private val shelf by lazy { getSharedPreferences("lake_shelf", 0) }
    private val directSort by lazy { intent.getBooleanExtra("startSorting", false) }
    private var hadSelection = false
    private var sortingLoaded = false
    private var booksFlowJob: Job? = null
    private var pendingDelete by mutableStateOf<List<Book>>(emptyList())
    private var confirmation by mutableStateOf<ManageConfirmation?>(null)
    private var query by mutableStateOf("")
    private var selected by mutableIntStateOf(0)
    private var total by mutableIntStateOf(-1)
    private var currentGroup by mutableLongStateOf(BookGroup.IdAll)
    private var filters by mutableStateOf<List<Pair<Long, String>>>(emptyList())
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
        confirmation = ManageConfirmation("批量缓存", "从当前章节缓存至最新章，共 ${targets.size} 本。" +
            if (skipped > 0) "跳过 ${skipped} 本不支持的书籍。" else "", "开始缓存") {
            targets.forEach { book ->
                CacheBook.start(this, book, book.durChapterIndex.coerceIn(0, book.lastChapterIndex), book.lastChapterIndex)
            }
        }
    }

    private fun markAllRead() {
        confirmation = ManageConfirmation("全部标为已读？",
            "将清除整个书架的未读数和更新提示，包括未选中和其他分组的书。保留阅读位置，新章节仍会提示。", "全部标为已读") {
            lifecycleScope.launch {
                withContext(IO) {
                    val edit = getSharedPreferences("shelf_read_marks", 0).edit()
                    appDb.bookDao.all.filter { it.visibleOnNovelShelf }.forEach {
                        edit.putInt(it.bookUrl, it.simulatedTotalChapterNum())
                    }
                    edit.putLong("revision", System.currentTimeMillis()).apply()
                }
                finish()
            }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        io.legado.app.ui.main.inkPage(this, binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !AppConfig.isNightTheme
            isAppearanceLightNavigationBars = !AppConfig.isNightTheme
        }
        // Apply safe areas once for the header, RecyclerView and footer on all Android versions.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            root.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        currentGroup = intent.getLongExtra("groupId", BookGroup.IdAll)
        viewModel.groupId = currentGroup
        initPanels()
        initRecyclerView()
        if (cacheMode) startSelection()
        if (directSort) adapter.mode = ManageMode.Sort
        onBackPressedDispatcher.addCallback(this@BookshelfManageActivity) { leaveMode() }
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

    private fun initPanels() {
        binding.manageHeader.setContent {
            ManageHeader(cacheMode, total, currentGroup, filters, query, adapter.mode, selected,
                back = ::leaveMode,
                search = {
                    adapter.revealed = null
                    query = it
                    upBookData()
                    binding.recyclerView.scrollToPosition(0)
                },
                choose = { id ->
                    if (id != currentGroup) {
                        adapter.revealed = null
                        currentGroup = id
                        viewModel.groupId = id
                        adapter.selectAll(false)
                        adapter.setItems(emptyList())
                        books = null
                        total = -1
                        upBookDataByGroupId()
                    }
                },
                select = ::startSelection,
                sort = ::startSorting,
                done = ::saveOrder,
                markAll = ::markAllRead
            )
        }
        binding.manageEmpty.setContent {
            confirmation?.let { request ->
                InkConfirm(request.title, request.message, request.label, { confirmation = null }, false) {
                    confirmation = null
                    request.accept()
                }
            }
            if (pendingDelete.isNotEmpty()) {
                val targets = pendingDelete
                ManageDelete(targets, { pendingDelete = emptyList() }) { original ->
                    pendingDelete = emptyList()
                    if (targets.any { it.isLocal }) LocalConfig.deleteBookOriginal = original
                    viewModel.deleteBook(targets, original)
                }
            }
            if (total <= 0) ManageEmpty(total < 0, query.isNotBlank())
        }
        // Reuse the localized action labels and IDs without displaying a platform popup.
        val actions = PopupMenu(this, binding.manageFooter).apply {
            inflate(R.menu.bookshelf_menage_sel)
        }.menu
        val items = List(actions.size()) { actions.getItem(it) }
            .filterNot { cacheMode && it.itemId == R.id.shelf_cache_selection }
        binding.manageFooter.setContent {
            if (adapter.mode == ManageMode.Select) ManageFooter(cacheMode, selected, total, items,
                all = adapter::selectAll, invert = adapter::revertSelection,
                primary = {
                    if (cacheMode) downloadSelection() else selectGroup(groupRequestCode, 0)
                },
                action = { if (selected > 0) onMenuItemClick(it) }
            )
        }
    }

    private fun initRecyclerView() {
        binding.recyclerView.setEdgeEffectColor(primaryColor)
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
        slide.attachToRecyclerView(binding.recyclerView)
        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun isLongPressDragEnabled() = false
            override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit
            override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder) =
                adapter.move(from.bindingAdapterPosition, to.bindingAdapterPosition)

            override fun onSelectedChanged(holder: RecyclerView.ViewHolder?, state: Int) {
                super.onSelectedChanged(holder, state)
                if (state == ItemTouchHelper.ACTION_STATE_DRAG) holder?.itemView?.apply {
                    inkTick()
                    if (InkAppearance.motionEnabled && !AppConfig.isEInkMode) {
                        animate().scaleX(1.025f).scaleY(1.025f).setDuration(120).start()
                    }
                }
            }

            override fun clearView(rv: RecyclerView, holder: RecyclerView.ViewHolder) {
                super.clearView(rv, holder)
                holder.itemView.apply {
                    animate().cancel()
                    scaleX = 1f
                    scaleY = 1f
                }
            }
        })
        helper.attachToRecyclerView(binding.recyclerView)
        binding.recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                if (adapter.mode == ManageMode.Sort && event.actionMasked == MotionEvent.ACTION_DOWN &&
                    event.x >= rv.width - 68.dpToPx()) {
                    val row = rv.findChildViewUnder(event.x, event.y) ?: return false
                    helper.startDrag(rv.getChildViewHolder(row))
                }
                return false
            }
        })
    }

    override fun startSelection() {
        adapter.revealed = null
        adapter.mode = ManageMode.Select
        slide.activeSlideSelect()
    }

    private fun leaveMode() {
        when {
            adapter.revealed != null -> adapter.revealed = null
            cacheMode || directSort || adapter.mode == ManageMode.Browse -> finish()
            adapter.mode == ManageMode.Select -> {
                adapter.mode = ManageMode.Browse
                slide.inactiveSelect()
                adapter.selectAll(false)
            }
            else -> {
                adapter.mode = ManageMode.Browse
                sortingLoaded = false
                upBookData()
            }
        }
    }

    private fun startSorting() {
        adapter.revealed = null
        query = ""
        upBookData()
        sortingLoaded = !books.isNullOrEmpty()
        adapter.mode = ManageMode.Sort
        binding.recyclerView.scrollToPosition(0)
    }

    private fun saveOrder() {
        if (!sortingLoaded || adapter.mode != ManageMode.Sort) return
        val arranged = mergeShelfOrder(books.orEmpty(), adapter.getItems())
        shelf.edit().putInt("order_$currentGroup", 4).apply()
        ManualShelfOrder.save(currentGroup, arranged)
        if (directSort) finish() else {
            books = arranged
            leaveMode()
            upBookDataByGroupId()
        }
    }

    private fun initOtherView() {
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
                filters = (listOf(BookGroup.IdAll to "全部书籍") + smartNames.toList() +
                    (0L to "未分组") + it.filter { group -> group.groupId != BookGroup.IdAudio }
                        .map { group -> group.groupId to group.groupName }).distinctBy { row -> row.first }
            }
        }
    }

    private fun upBookDataByGroupId() {
        booksFlowJob?.cancel()
        booksFlowJob = lifecycleScope.launch {
            val bookSort = if (shelf.getInt("order_${viewModel.groupId}", -1) == 4) 3
                else AppConfig.getBookSortByGroupId(viewModel.groupId)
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
                    val novels = rows.filter { it.visibleOnNovelShelf }
                    val ambiguous = novels.ambiguousTitles()
                    novels.map { ShelfEntry(it, it.bookUrl == last || it.authoredTitle in titles ||
                        (it.name !in ambiguous && it.name in titles),marks.getInt(it.bookUrl,0)) }
                        .inGroup(viewModel.groupId,0L).map { it.book }
                }
            } else appDb.bookDao.flowByGroup(viewModel.groupId)
            source.map { sourceBooks ->
                val list = sourceBooks.filter { it.visibleOnNovelShelf }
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
                    if (adapter.mode != ManageMode.Sort || !sortingLoaded) {
                        upBookData()
                        sortingLoaded = adapter.mode == ManageMode.Sort && it.isNotEmpty()
                    }
                }
        }
    }

    private fun upBookData() {
        books?.let { rows ->
            val keyword = query.trim()
            adapter.setItems(if (keyword.isEmpty()) rows else rows.filter { it.contains(keyword) })
        }
    }

    override fun onMenuItemClick(item: MenuItem?): Boolean {
        when (item?.itemId) {
            R.id.shelf_pin -> ShelfPins.toggle(adapter.selection)
            R.id.shelf_read -> {
                val selection = adapter.selection.toList()
                confirmation = ManageConfirmation("标为已读",
                    "清除所选 ${selection.size} 本的未读和更新提示，保留阅读位置。", "标为已读") {
                    ShelfPins.mark(selection)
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
            R.id.menu_del_selection -> pendingDelete = adapter.selection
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
        selected = adapter.selectionCount
        total = adapter.itemCount
        if (selected > 0) hadSelection = true
        if (!cacheMode && hadSelection && selected == 0 && !adapter.sliding) {
            hadSelection = false
            binding.recyclerView.post {
                if (adapter.mode == ManageMode.Select && adapter.selectionCount == 0) leaveMode()
            }
        }
    }

    override fun deleteBook(book: Book) {
        pendingDelete = listOf(book)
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
