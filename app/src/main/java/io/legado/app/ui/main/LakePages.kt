package io.legado.app.ui.main

import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefString
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.help.config.ReadBookConfig
import androidx.compose.ui.graphics.graphicsLayer
import io.legado.app.constant.PreferKey
import androidx.compose.foundation.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.SearchKeyword
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.book.search.SearchViewModel
import io.legado.app.ui.book.search.SearchProgress
import io.legado.app.ui.book.search.SearchRunStatus
import io.legado.app.ui.book.search.SearchSourceRange
import io.legado.app.ui.book.search.SearchMatch
import io.legado.app.utils.getPrefString
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook

@Composable
internal fun PageFrame(title: String, back: (() -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) =
    PageFrame(title, back, headerAction = null, body = body)

@Composable
internal fun PageFrame(title: String, back: (() -> Unit)?, headerAction: (@Composable () -> Unit)?,
                       body: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LakeArt(Modifier.fillMaxWidth().height(204.dp))
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(17.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (back != null) {
                    Bubble(R.drawable.ic_arrow_back,"返回",back)
                    Spacer(Modifier.width(12.dp))
                }
                if (headerAction == null) LakeTitle(title)
                else {
                    Box(Modifier.weight(1f)) { LakeTitle(title) }
                    Spacer(Modifier.width(8.dp))
                    headerAction()
                }
            }
            Spacer(Modifier.height(23.dp))
            body()
        }
    }
}

@Composable
internal fun SearchRow(name: String, author: String, cover: String?, origin: String,
                      note: String, keyword: String = "", action: () -> Unit) {
    GlassPane(Modifier.fillMaxWidth().padding(vertical = 5.dp), 20.dp, dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().inkClick(action = action).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Jacket(name,author,cover,origin,Modifier.width(50.dp))
            Column(Modifier.weight(1f).padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(searchLabel(name, keyword), color = Ink, fontSize = 16.sp,fontWeight = FontWeight.Bold,
                    maxLines = 2,lineHeight = 23.sp,overflow = TextOverflow.Ellipsis)
                Text(searchLabel(author, keyword),color = Ink.copy(.74f), fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                Text(note,color = Jade,fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(22.dp),tint = Jade)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchHistoryPanel(
    history: List<SearchKeyword>,
    onSearch: (String) -> Unit,
    onDelete: (SearchKeyword) -> Unit,
    onClear: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val eink = AppConfig.isEInkMode
    val tint = if (eink) Paper else Jade.copy(if (isSystemInDarkTheme()) .16f else .12f)
    GlassPane(Modifier.fillMaxWidth(), 22.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_history), null, Modifier.size(18.dp), tint = Jade)
                Text("最近搜索", Modifier.weight(1f).padding(start = 7.dp).semantics { heading() },
                    color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClear, Modifier.heightIn(min = 48.dp)) {
                    Text("清空", color = Jade, fontSize = 14.sp)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                (if (expanded) history else history.take(12)).forEach { entry ->
                    val word = entry.word
                    key(word) {
                        Box {
                            Spacer(Modifier.matchParentSize().padding(vertical = 5.dp)
                                .background(tint, CircleShape)
                                .then(if (eink) Modifier.border(1.dp, Ink, CircleShape) else Modifier))
                            Row(Modifier.widthIn(max = 240.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f, fill = false).widthIn(min = 48.dp)
                                    .heightIn(min = 48.dp).clip(CircleShape).inkClick { onSearch(word) }
                                    .padding(start = 14.dp), contentAlignment = Alignment.CenterStart) {
                                    Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }
                                IconButton({ onDelete(entry) }, Modifier.size(48.dp)) {
                                    Icon(painterResource(R.drawable.ic_baseline_close), "删除搜索记录 $word",
                                        Modifier.size(15.dp), tint = if (eink) Ink else Ink.copy(.66f))
                                }
                            }
                        }
                    }
                }
            }
            if (history.size > 12) TextButton({ expanded = !expanded }, Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (expanded) "收起" else "全部历史 · ${history.size}", color = Jade)
            }
        }
    }
}

internal fun searchRank(term: String, name: String, author: String) = when {
    name.equals(term, true) -> 0
    author.equals(term, true) -> 1
    name.startsWith(term, true) -> 2
    name.contains(term, true) -> 3
    else -> 4
}

@Composable
internal fun ShelfSearch(host: MainActivity, vm: SearchViewModel, books: List<Book>, seed: String,
    initialRange: String = SearchSourceRange.ALL, close: () -> Unit) {
    var query by rememberSaveable { mutableStateOf(seed) }
    var submitted by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable(query.trim()) { mutableIntStateOf(0) }
    val shelfKeys = remember(books) { books.map { it.name to it.author }.toSet() }
    val shelfByTitle = remember(books) { books.associateBy { it.name to it.author } }
    val sourceUsage = remember(host) { SearchSourceUsageStore(host) }
    // Use the same validated, transactional quick-add path as the Discovery page.
    // The ViewModel belongs to the activity, not a lazy result row or the search overlay.
    val shelfActions: DiscoveryModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val progress by vm.searchProgress.collectAsStateWithLifecycle()
    var pickerExpanded by remember { mutableStateOf(false) }
    var selectedRange by rememberSaveable(initialRange) { mutableStateOf(initialRange) }
    val sources by remember { appDb.bookSourceDao.flowNovelSources() }.collectAsStateWithLifecycle(emptyList())
    val selectedSources = SearchSourceRange.resolve(selectedRange, sources)
    val selectedSourceUrls = selectedSources.map { it.bookSourceUrl }.toSet()
    var match by rememberSaveable {
        mutableStateOf(SearchMatch.restore(host.getPrefString(SearchMatch.PREF), host.getPrefBoolean(PreferKey.precisionSearch)))
    }
    val placeholder = when (match) {
        SearchMatch.TITLE -> "输入书名"
        SearchMatch.AUTHOR -> "输入作者名"
        SearchMatch.EXACT -> "完整书名或作者全名"
        else -> "书名或作者"
    }
    fun chooseMatch(next: SearchMatch) {
        match = next
        host.putPrefString(SearchMatch.PREF, next.name)
    }
    var filters by rememberSaveable { mutableStateOf(SearchFilters()) }
    var showFilters by remember { mutableStateOf(false) }
    val shelfMatches = remember(books,query,match) {
        val keyword = query.trim()
        if (keyword.isEmpty()) emptyList() else
            books.filter { match.matches(keyword, it.name, it.author) }
                .sortedBy { searchRank(keyword, it.name, it.author) }
    }
    val local = remember(shelfMatches, filters) { filters.local(shelfMatches) }
    val searched = submitted.isNotEmpty() && query.trim() == submitted &&
        selectedSourceUrls.isNotEmpty() && progress.matches(submitted, selectedSourceUrls)
    val onlineMatches = remember(searched, progress.results, submitted, match) {
        if (searched) progress.results.filter { match.matches(submitted, it.name, it.author, online = true) }
            else emptyList()
    }
    val remote = remember(onlineMatches, filters, shelfKeys, submitted) {
        val results = filters.online(onlineMatches, shelfKeys)
        if (filters.order == ResultOrder.DEFAULT) results.sortedWith(
            compareBy<SearchBook> { searchRank(submitted, it.name, it.author) }
                .thenByDescending { it.origins.size }
        ) else results
    }
    val busy = searched && progress.isRunning
    var confirmClear by remember { mutableStateOf(false) }
    val showSearchHistory = remember(host) { host.getPrefBoolean(PreferKey.showSearchHistory, true) }
    val history = if (showSearchHistory) {
        remember { appDb.searchKeywordDao.flowByTime() }
            .collectAsStateWithLifecycle(emptyList()).value
    } else emptyList()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var seedPending by rememberSaveable(seed) { mutableStateOf(seed.isNotBlank()) }
    fun submit(keyword: String = query) {
        seedPending = false
        focus.clearFocus()
        section = 0
        val term = keyword.trim()
        submitted = term
        if (term.isNotEmpty()) {
            vm.saveSearchKey(term)
            if (selectedSourceUrls.isNotEmpty()) {
                sourceUsage.record(selectedRange, sources)
                vm.search(term, selectedSourceUrls)
            } else {
                vm.stop()
            }
        }
    }
    fun changeQuery(value: String) {
        query = value
        if (submitted.isNotEmpty() && value.trim() != submitted) {
            vm.stop()
            submitted = ""
        }
    }
    val requester = remember { FocusRequester() }
    BackHandler(onBack = close)
    if (showFilters) SearchFilterSheet(filters, close = { showFilters = false }) {
        filters = it
        if (it.shelf == OnShelf.NO && section == 1) section = 0
        showFilters = false
    }
    DisposableEffect(vm) { onDispose { vm.stop() } }
    LaunchedEffect(Unit) { if (seed.isBlank()) requester.requestFocus() }
    LaunchedEffect(seedPending, sources) {
        if (seedPending && sources.isNotEmpty()) submit()
    }
    // A book source can be disabled while the search overlay is open. Do not show
    // old results as if they belonged to the newly selected group.
    LaunchedEffect(selectedSourceUrls, submitted, progress.sourceUrls) {
        val active = vm.searchProgress.value
        if (submitted.isNotEmpty() && active.query == submitted &&
            active.sourceUrls != null && active.sourceUrls != selectedSourceUrls) {
            vm.stop()
            submitted = ""
        }
    }
    if (showSearchHistory && confirmClear) InkConfirm("清空搜索历史？", "将删除全部搜索记录。", "清空",
        { confirmClear = false }) {
        vm.clearHistory()
        confirmClear = false
    }
    // Keep the host page out of the search surface, including below the IME and short result lists.
    Box(Modifier.fillMaxSize().background(Paper)
        .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null, onClickLabel = "关闭搜索", onClick = close)) {
        LakeArt(Modifier.fillMaxWidth().height(240.dp).alpha(if (isSystemInDarkTheme()) .32f else .25f))
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
        .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
        GlassPane(Modifier.weight(1f).height(46.dp),23.dp,dark = isSystemInDarkTheme(), surface = GlassSurface.CONTROL) {
            Row(Modifier.fillMaxSize().padding(start = 15.dp,end = 6.dp),verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search),null,Modifier.size(20.dp),tint = Ink)
                BasicTextField(query, ::changeQuery,Modifier.weight(1f).padding(horizontal = 10.dp).focusRequester(requester),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                    singleLine = true, cursorBrush = SolidColor(Jade),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    decorationBox = { field ->
                        if (query.isEmpty()) Text(placeholder, color = Ink.copy(.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        field()
                    })
                if (query.isNotEmpty()) IconButton({
                    vm.stop()
                    seedPending = false
                    query = ""
                    submitted = ""
                }) { Icon(painterResource(R.drawable.ic_baseline_close),"清空搜索框",tint = Ink) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Bubble(R.drawable.ic_baseline_close,"关闭搜索",close)
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                SearchSourcePicker(
                    sources, selectedRange, pickerExpanded, sourceUsage,
                    onExpand = {
                        focus.clearFocus()
                        keyboard?.hide()
                        pickerExpanded = !pickerExpanded
                    },
                    onDismiss = { pickerExpanded = false },
                    onSelect = { range ->
                        if (selectedRange != range) {
                            vm.stop()
                            submitted = ""
                            selectedRange = range
                            section = 0
                        }
                        pickerExpanded = false
                    },
                    onManage = {
                        vm.stop()
                        submitted = ""
                        pickerExpanded = false
                        focus.clearFocus()
                        host.sourceManagerVisible = true
                    }
                )
            }
            Box(Modifier.widthIn(max = with(LocalDensity.current) { 68.dp + 56.sp.toDp() })) {
                SearchMatchPicker(match, onExpand = {
                    pickerExpanded = false
                    focus.clearFocus()
                    keyboard?.hide()
                }, select = ::chooseMatch)
            }
            SearchFilterButton(filters.count) {
                pickerExpanded = false
                focus.clearFocus()
                keyboard?.hide()
                showFilters = true
            }
        }
        Spacer(Modifier.height(10.dp))
        if (query.isBlank()) {
            if (history.isNotEmpty()) {
                SearchHistoryPanel(
                    history = history,
                    onSearch = { word -> query = word; submit(word) },
                    onDelete = vm::deleteHistory,
                    onClear = {
                        focus.clearFocus()
                        keyboard?.hide()
                        confirmClear = true
                    }
                )
            } else {
                val hint = if (selectedSources.isEmpty() && selectedRange != SearchSourceRange.ALL)
                    "当前指定范围没有可用书源，请切换搜索范围或管理书源"
                    else if (selectedSources.isEmpty()) "可搜索本地书架，启用书源后也能在线查找"
                    else "${match.hint}，搜索范围为书架和 ${selectedSources.size} 个在线书源"
                InkStatus(hint, action = if (selectedSources.isEmpty()) "管理书源" else null,
                    onAction = { focus.clearFocus(); keyboard?.hide(); host.sourceManagerVisible = true })
            }
            return@Column
        }
        GlassPane(Modifier.fillMaxWidth().weight(1f,fill = false),24.dp,dark = isSystemInDarkTheme()) {
        Column(Modifier.background(Paper.copy(.94f)).padding(horizontal = 16.dp,vertical = 8.dp)) {
        SearchStatusBar(
            progress = progress.takeIf { searched },
            hasSources = sources.isNotEmpty(),
            hasSelectedSources = selectedSources.isNotEmpty(),
            onSearch = { submit() },
            onStop = vm::stop,
            onRetryFailed = { vm.search("", retryFailed = true) },
            onManage = {
                focus.clearFocus()
                keyboard?.hide()
                host.sourceManagerVisible = true
            }
        )
        if (searched) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).selectableGroup()
                .background(Jade.copy(.09f), CircleShape).padding(3.dp)) {
                listOf("全部", "书架 ${local.size}", "在线 ${remote.size}").forEachIndexed { index, title ->
                    val active = section == index
                    Text(title, Modifier.weight(1f).clip(CircleShape)
                        .background(if (active) Jade else Color.Transparent)
                        .selectable(active, role = Role.Tab) { section = index }.padding(vertical = 9.dp),
                        textAlign = TextAlign.Center, color = if (active) Paper else Ink,
                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val resultScroll = remember(query.trim(), section, submitted, match, filters) { LazyListState() }
        LazyColumn(state = resultScroll, contentPadding = PaddingValues(bottom = 12.dp)) {
            if (filters.shelf == OnShelf.NO && (!searched || section == 1)) item {
                InkStatus(if (!searched && selectedSources.isNotEmpty()) "点击搜索查找未加入书架的书籍" else "已筛选未加入书架的书籍",
                    action = "取消书架限制", onAction = { filters = filters.copy(shelf = OnShelf.ALL) })
            } else if ((!searched || section == 1) && local.isEmpty() && shelfMatches.isNotEmpty()) item {
                InkStatus("书架中没有符合筛选条件的书籍", action = "重置筛选", onAction = { filters = SearchFilters() })
            } else if (selectedSources.isNotEmpty() && local.isEmpty() && query.trim() != submitted) item {
                Text("书架暂无匹配，点击搜索查找在线书籍", Modifier.padding(vertical = 14.dp), color = Ink.copy(.7f), fontSize = 14.sp)
            }
            if (!searched || section != 2) {
                if (searched && section == 1 && shelfMatches.isEmpty() && filters.shelf != OnShelf.NO) item {
                    InkStatus("书架中没有匹配的书籍")
                }
                if (local.isNotEmpty()) item { Text("我的书架 · ${local.size}",color = Jade, fontSize = 14.sp,fontWeight = FontWeight.Medium) }
                items(local,key = { "local:"+it.bookUrl }) { book ->
                    SearchRow(book.name,book.author,book.getDisplayCover(),book.origin,book.durChapterTitle?.takeIf { it.isNotBlank() }?.let { "续读 · $it" } ?: "开始阅读",query.trim()) {
                        host.startActivityForBook(book)
                    }
                }
            }
            if (sources.isEmpty()) item {
                Text("当前仅搜索本地书架。添加书源后可在线搜索。",Modifier.padding(vertical = 16.dp),color = Ink.copy(.7f))
            } else if (selectedSources.isEmpty()) item {
                Text("当前选择没有可用书源，请切换搜索范围。", Modifier.padding(vertical = 16.dp), color = Ink.copy(.7f))
            } else if (searched && section != 1) {
                // Progress and the full-search/retry actions remain visible in the status bar.
                // Keep only result-specific empty/error details and filter actions in the list.
                if (!busy || remote.isNotEmpty()) item {
                    Text(when {
                        progress.status == SearchRunStatus.FAILED -> progress.error ?: "搜索失败，请重试"
                        progress.status == SearchRunStatus.STOPPED -> if (remote.isEmpty()) "暂无在线结果" else "已保留 ${remote.size} 个在线结果"
                        busy -> "在线结果"
                        remote.isEmpty() && onlineMatches.isNotEmpty() -> "已加载的在线结果中没有符合筛选条件的书籍"
                        remote.isEmpty() && progress.results.isNotEmpty() -> "已加载的结果中没有符合「${match.label}」的书籍"
                        remote.isEmpty() -> "暂无在线结果，试试其他书名或作者"
                        else -> "在线结果"
                    }, Modifier.padding(vertical = 10.dp), color = Jade, fontSize = 14.sp)
                }
                if (!busy && remote.isEmpty()) {
                    if (onlineMatches.isNotEmpty()) item {
                        TextButton({ filters = SearchFilters() }) { Text("重置筛选", color = Jade) }
                    } else if (progress.results.isNotEmpty() && match != SearchMatch.SMART) item {
                        TextButton({ chooseMatch(SearchMatch.SMART) }) { Text("查看全部相关结果", color = Jade) }
                    }
                }
                itemsIndexed(remote) { index, result ->
                    val existing = shelfByTitle[result.name to result.author]
                    val adding = shelfActions.pending[result.bookUrl] == true
                    fun openDetail(trial: Boolean = false) {
                        keyboard?.hide()
                        focus.clearFocus()
                        host.startActivity<BookInfoActivity> {
                            putExtra("name", result.name)
                            putExtra("author", result.author)
                            putExtra("bookUrl", result.bookUrl)
                            putExtra("discoveryTrial", trial)
                        }
                    }
                    DiscoveryBook(result, null, index == 0, index == remote.lastIndex,
                        existing != null, result.origins.size, keyword = submitted,
                        actions = {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically) {
                                TextButton({
                                    if (existing != null) {
                                        focus.clearFocus()
                                        keyboard?.hide()
                                        host.startActivityForBook(existing)
                                    } else openDetail(true)
                                }) { Text(if (existing != null) "阅读" else "试读", color = Jade) }
                                if (existing == null) TextButton({
                                    focus.clearFocus()
                                    keyboard?.hide()
                                    shelfActions.add(result)
                                }, enabled = !adding) {
                                    Text(if (adding) "加入中…" else if (shelfActions.pending[result.bookUrl] == false)
                                        "重新加入" else "加入书架",
                                        color = Jade.copy(if (adding) .5f else 1f))
                                }
                            }
                        }) { openDetail() }
                }
                if (progress.hasMore && !busy) item {
                    TextButton({ vm.search("") }, Modifier.fillMaxWidth()) { Text("加载更多", color = Jade) }
                }
            }
        }
        }
        }
    }
}

/** One persistent status/action area; the source selector already shows the source count. */
@Composable
private fun SearchStatusBar(
    progress: SearchProgress?,
    hasSources: Boolean,
    hasSelectedSources: Boolean,
    onSearch: () -> Unit,
    onStop: () -> Unit,
    onRetryFailed: () -> Unit,
    onManage: () -> Unit
) {
    val busy = progress?.isRunning == true
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (progress != null) {
                val summary = when (progress.status) {
                    SearchRunStatus.SEARCHING -> if (progress.retrying) "正在重试" else if (progress.page == 1) "正在搜索" else "加载第 ${progress.page} 页"
                    SearchRunStatus.STOPPED -> "已停止"
                    SearchRunStatus.FAILED -> "搜索失败"
                    else -> if (progress.retrying) "重试完成" else if (progress.page > 1) "第 ${progress.page} 页完成" else "搜索完成"
                }
                val unit = if (progress.retrying) "次请求" else "个书源"
                Text(if (progress.total > 0) "$summary · ${progress.completed}/${progress.total} $unit" else summary,
                    Modifier.weight(1f), color = Jade, fontSize = 12.sp, lineHeight = 17.sp)
            } else if (!hasSources) {
                TextButton(onManage) { Text("添加书源", color = Jade) }
                Spacer(Modifier.weight(1f))
            } else {
                Text(if (hasSelectedSources) "可搜索在线书籍" else "当前范围无可用书源",
                    Modifier.weight(1f), color = Ink.copy(.72f), fontSize = 13.sp, lineHeight = 17.sp)
            }
            TextButton(if (busy) onStop else onSearch,
                Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
                Text(if (busy) "停止" else if (progress != null) "重搜" else "搜索",
                    Modifier.background(Jade, CircleShape).padding(horizontal = 17.dp, vertical = 7.dp),
                    color = Paper, maxLines = 1)
            }
        }
        if (progress != null && busy) {
            val bar = Modifier.fillMaxWidth().padding(bottom = 4.dp).height(3.dp).clip(CircleShape)
            when {
                progress.total > 0 -> LinearProgressIndicator(progress = { progress.fraction },
                    modifier = bar, color = Jade, trackColor = Jade.copy(.12f))
                InkAppearance.motionEnabled -> LinearProgressIndicator(bar, color = Jade)
                else -> LinearProgressIndicator(progress = { 0f }, modifier = bar,
                    color = Jade, trackColor = Jade.copy(.12f))
            }
        }
        if (progress != null && progress.failed > 0) {
            val failure = "${progress.failed} 个书源 · ${progress.failedAttempts.size} 页未完成"
            val canRetry = !busy && progress.status != SearchRunStatus.STOPPED && progress.failedUrls.isNotEmpty()
            if (canRetry) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(failure, Modifier.weight(1f), color = Ink.copy(.72f), fontSize = 12.sp, lineHeight = 17.sp)
                    TextButton(onRetryFailed, Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("仅重试失败项", color = Jade, fontSize = 12.sp)
                    }
                }
            } else Text(failure, Modifier.padding(bottom = 5.dp),
                color = Ink.copy(.72f), fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
internal fun SettingRow(label: String, icon: Int? = null, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = InkGlass.settingHeight.dp).padding(horizontal = 20.dp,vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(painterResource(icon),null,Modifier.size(20.dp),tint = Jade)
            Spacer(Modifier.width(14.dp))
        }
        Text(label,Modifier.weight(1f),color = Ink,fontSize = 16.sp)
        Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(20.dp),tint = Ink.copy(.6f))
    }
}

@Composable
internal fun LakeSettings(host: MainActivity, open: (String) -> Unit) {
    var themeMode by remember { mutableStateOf(AppConfig.themeMode) }
    var animation by remember { mutableIntStateOf(ReadBookConfig.pageAnim) }
    var recording by remember { mutableStateOf(AppConfig.enableReadRecord) }
    val sources by remember { appDb.bookSourceDao.enabledNovelCount() }.collectAsStateWithLifecycle(null)
    val backup = backupStatus(host)
    var revision by remember { mutableIntStateOf(0) }
    var usage by remember { mutableStateOf(cachedStorage()) }
    var refreshCache by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        revision++
        themeMode = AppConfig.themeMode
        recording = AppConfig.enableReadRecord
        animation = ReadBookConfig.pageAnim
        onPauseOrDispose {}
    }
    LaunchedEffect(revision) {
        if (revision == 0) return@LaunchedEffect
        try {
            usage = measureStorage(host, refreshCache)
            refreshCache = false
        } catch (_: java.io.IOException) { usage = null }
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val paper = if (isSystemInDarkTheme()) Paper else GridPaper
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize().background(paper).shelfFade(top, bottom, paper), contentAlignment = Alignment.TopCenter) {
        LakeArt(Modifier.fillMaxWidth().height(top + 175.dp).graphicsLayer {
            alpha = if (list.firstVisibleItemIndex == 0)
                (1f - list.firstVisibleItemScrollOffset / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f) else 0f
        }, grid = true)
        LazyColumn(Modifier.widthIn(max = 580.dp).fillMaxSize(), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 12.dp,
                bottom = bottom + (PRIMARY_DOCK_OCCUPIED + 20).dp)) {
            item("footprint") {
                ReadingCard(recording, open = { open("readingFootprint") }, enable = {
                    AppConfig.enableReadRecord = true
                    recording = true
                })
            }
            item("shortcuts") {
                PersonalShortcuts(usage?.offlineBooks, open) {
                    refreshCache = true
                    host.startActivity<io.legado.app.ui.book.cache.CacheActivity>()
                }
            }
            item("preferences") {
                ProfileGroup("阅读偏好") {
                    SettingsLink("阅读默认值", R.drawable.ic_lake_open_book,
                        listOf("覆盖翻页", "滑动翻页", "仿真翻页", "滚动阅读", "无动画").getOrNull(animation)) { open("readingSettings") }
                    SettingsLine()
                    SettingsLink("外观设置", R.drawable.ic_image,
                        themeLabels.getOrNull(themeMode?.toIntOrNull() ?: 0)) { open("appearance") }
                    SettingsLine()
                    SettingsLink("书源管理", R.drawable.ic_cfg_source, sources?.let { "已启用 $it 个" }) {
                        host.sourceManagerVisible = true
                    }
                }
            }
            item("data") {
                ProfileGroup("数据管理") {
                    SettingsLink("备份与同步", R.drawable.ic_outline_cloud_24, backup.summary) { open("backup") }
                    SettingsLine()
                    SettingsLink("存储与缓存", R.drawable.ic_folder_outline,
                        usage?.let { android.text.format.Formatter.formatShortFileSize(host, it.total) }) { open("storage") }
                }
            }
            item("app") {
                ProfileGroup("应用设置") {
                    SettingsLink("通用设置", R.drawable.ic_settings) { open("general") }
                    SettingsLine()
                    SettingsLink("高级设置", R.drawable.ic_more, "规则、网络与日志") { open("advancedSettings") }
                    SettingsLine()
                    val status = host.updates.downloadStatus
                    val newer = host.updates.release != null && status == null
                    SettingsLink("版本与更新", R.drawable.ic_update,
                        status ?: if (newer) "有新版本" else io.legado.app.BuildConfig.VERSION_NAME.removeSuffix("debug").trimEnd('-', '.'),
                        badge = newer) { open("versionUpdate") }
                    SettingsLine()
                    SettingsLink("关于墨舟", R.drawable.mozhou_sail) { open("about") }
                }
            }
            item("tagline") {
                Text(host.getString(R.string.ink_launch_tagline), Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    textAlign = TextAlign.Center, color = Jade.copy(.8f), fontFamily = FontFamily.Serif,
                    fontSize = 13.sp, letterSpacing = 1.5.sp)
            }
        }
    }
}

private val LocalProfile = staticCompositionLocalOf { false }

@Composable
private fun ProfileGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalProfile provides true) { SettingsGroup(title, content) }
}

@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val profile = LocalProfile.current
    Text(title,Modifier.padding(start = 7.dp, bottom = 9.dp).semantics { heading() },
        color = if (profile) Ink.copy(.68f) else Jade, fontFamily = FontFamily.Serif,
        fontWeight = if (profile) FontWeight.Medium else FontWeight.Bold,
        fontSize = if (profile) 14.sp else 16.sp, lineHeight = if (profile) 19.sp else 24.sp)
    GlassPane(Modifier.fillMaxWidth(),(23 * InkThemes.current.radius / 100).dp,dark = isSystemInDarkTheme()) {
        Column(Modifier.fillMaxWidth(),content = content)
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
internal fun SettingsLine() {
    val profile = LocalProfile.current
    HorizontalDivider(Modifier.padding(start = if (profile) 52.dp else 68.dp,end = 16.dp),
        thickness = if (profile) .5.dp else .7.dp,color = Ink.copy(if (profile) .08f else .10f))
}

@Composable
internal fun SettingsIcon(icon: Int? = null) {
    val color = Jade
    Box(Modifier.size(36.dp).background(color.copy(.055f),RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center) {
        if (icon != null) Icon(painterResource(icon),null,Modifier.size(22.dp),tint = color)
        else Canvas(Modifier.size(17.dp)) {
            drawCircle(color,style = Stroke(1.6.dp.toPx()))
            drawArc(color,-90f,180f,useCenter = true)
        }
    }
}

@Composable
internal fun SettingsLink(label: String, icon: Int, detail: String? = null, badge: Boolean = false, action: () -> Unit) {
    val profile = LocalProfile.current
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button,onClick = action)
        .heightIn(min = InkGlass.settingHeight.dp).padding(horizontal = 16.dp,vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (profile) Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.requiredSize(if (icon == R.drawable.mozhou_sail) 40.dp else 21.dp), tint = Jade)
        } else SettingsIcon(icon)
        BoxWithConstraints(Modifier.weight(1f).padding(start = 12.dp, end = 6.dp)) {
            val detailWidth = maxWidth * .56f
            val stack = detail != null && (maxWidth < 235.dp * LocalDensity.current.fontScale ||
                (profile && detail.length > 12) || '\n' in detail)
            val detailStyle = if (badge) Modifier.background(Jade.copy(.12f), CircleShape)
                .padding(horizontal = 9.dp, vertical = 3.dp) else Modifier
            if (stack) Column {
                Text(label, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(detail.orEmpty(), detailStyle, color = if (badge) Jade else Ink.copy(.68f),
                    fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                if (detail != null) Text(detail, Modifier.widthIn(max = detailWidth).then(detailStyle),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (badge) Jade else Ink.copy(.68f), fontSize = 13.sp)
            }
        }
        Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(if (profile) 16.dp else 18.dp),
            tint = Ink.copy(if (profile) .42f else .55f))
    }
}

private val themeLabels = listOf("跟随系统", "浅色", "深色", "墨水屏", "定时")

@Composable
internal fun ThemeSelector(host: MainActivity) {
    var mode by remember { mutableStateOf(AppConfig.themeMode) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 294.dp * LocalDensity.current.fontScale
        val rows = if (compact) listOf(0..2, 3..4) else listOf(themeLabels.indices)
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEach { indices ->
                Row(Modifier.fillMaxWidth().clip(CircleShape).background(Paper.copy(.94f))
                    .border(1.dp, Ink.copy(.10f), CircleShape).padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    indices.forEach { index ->
                        val selected = mode == index.toString()
                        val weight = when (index) {
                            0 -> 1.6f
                            3 -> 1.3f
                            else -> 1f
                        }
                        Box(Modifier.weight(weight).clip(CircleShape)
                            .background(if (selected) Jade else Color.Transparent)
                            .selectable(selected, role = Role.RadioButton) {
                                if (!selected) {
                                    host.window.decorView.inkTick()
                                    mode = index.toString()
                                    host.putPrefString(PreferKey.themeMode, mode)
                                    ThemeConfig.applyDayNight(host)
                                }
                            }.heightIn(min = 42.dp), contentAlignment = Alignment.Center) {
                            Text(themeLabels[index], color = if (selected) Paper else Ink.copy(.8f),
                                textAlign = TextAlign.Center, fontSize = 13.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}
