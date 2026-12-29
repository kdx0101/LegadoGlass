package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import android.app.Application
import io.legado.app.utils.toastOnUi
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.window.Dialog
import io.legado.app.help.source.SourceHelp
import io.legado.app.ui.book.search.SearchActivity
import io.legado.app.ui.book.search.SearchScope
import io.legado.app.ui.book.source.edit.BookSourceEditActivity
import io.legado.app.ui.login.SourceLoginActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.isWebFile
import io.legado.app.help.book.removeType
import io.legado.app.constant.BookType
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.help.source.clearExploreKindsCache
import com.script.rhino.runScriptWithContext
import io.legado.app.utils.GSON
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import io.legado.app.help.source.exploreKinds
import io.legado.app.model.webBook.WebBook
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.utils.startActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class DiscoverySource(val id: String, val name: String, val revision: Long,
    val hasRules: Boolean, val enabled: Boolean, val hasLogin: Boolean) {
    val available get() = hasRules && enabled
}

internal class DiscoveryModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("lake_discovery", 0)
    var grid by mutableStateOf(prefs.getBoolean("grid",false))
        private set
    var favorites by mutableStateOf(emptySet<String>())
        private set
    val pending = mutableStateMapOf<String,Boolean>()

    fun toggleLayout() {
        grid = !grid
        prefs.edit().putBoolean("grid",grid).apply()
    }

    fun favorite(title: String) {
        val id = selected?.id ?: return
        favorites = if (title in favorites) favorites - title else favorites + title
        prefs.edit().putStringSet("favorites:$id",favorites).apply()
        getApplication<Application>().toastOnUi(if (title in favorites) "已置顶分类" else "已取消置顶")
    }

    fun add(row: SearchBook) {
        if (pending[row.bookUrl] == true) return
        pending[row.bookUrl] = true
        viewModelScope.launch {
            try {
                withTimeout(45000L) {
                    withContext(Dispatchers.IO) {
                        val source = requireNotNull(appDb.bookSourceDao.getBookSource(row.origin))
                        val candidate = row.toBook()
                        val book = if (candidate.tocUrl.isBlank()) WebBook.getBookInfoAwait(source,candidate,false) else candidate
                        check(!book.isWebFile)
                        val chapters = WebBook.getChapterListAwait(source,book).getOrThrow()
                        check(chapters.isNotEmpty())
                        ensureActive()
                        appDb.runInTransaction {
                            val dao = appDb.bookDao
                            val existing = dao.getBook(book.bookUrl) ?: dao.getBook(book.name,book.author)
                            if (existing != null && !existing.isNotShelf) return@runInTransaction
                            if (existing != null) {
                                existing.removeType(BookType.notShelf)
                                dao.update(existing)
                            } else {
                                book.removeType(BookType.notShelf)
                                book.order = dao.minOrder - 1
                                dao.insert(book)
                                appDb.bookChapterDao.insert(*chapters.toTypedArray())
                            }
                        }
                    }
                }
                pending.remove(row.bookUrl)
                getApplication<Application>().toastOnUi("已加入书架")
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                pending[row.bookUrl] = false
                getApplication<Application>().toastOnUi("未能加入书架，请重试或在详情页处理")
            }
        }
    }

    var directory by mutableStateOf(prefs.getBoolean("directory",false))
        private set
    var entries by mutableStateOf<List<ExploreKind>>(emptyList())
        private set

    fun showDirectory(value: Boolean) {
        directory = value
        prefs.edit().putBoolean("directory",value).apply()
        if (!value && books.isEmpty() && !busy && kinds.isNotEmpty()) request { fetch() }
    }

    val preferredSource get() = selected?.id ?: prefs.getString("source",null)

    private val recentCategories = mutableStateMapOf<String, List<String>>()
    fun recentKinds(): List<Int> = recentCategories[selected?.id].orEmpty()
        .mapNotNull { title -> kinds.indexOfFirst { it.title == title }.takeIf { it >= 0 && it != category } }

    private fun saveSelection() {
        val id = selected?.id ?: return
        val title = kinds.getOrNull(category)?.title ?: return
        recentCategories[id] = (listOf(title) + recentCategories[id].orEmpty()).distinct().take(6)
        prefs.edit().putString("source",id).putString("category:$id",title).apply()
    }

    val sources = appDb.bookSourceDao.flowNovelSources().map { list ->
        list.map {
            DiscoverySource(it.bookSourceUrl,it.bookSourceName,it.lastUpdateTime,it.hasExploreUrl,it.enabledExplore,it.hasLoginUrl)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var selected by mutableStateOf<DiscoverySource?>(null)
        private set
    var kinds by mutableStateOf<List<ExploreKind>>(emptyList())
        private set
    var category by mutableIntStateOf(0)
        private set
    var books by mutableStateOf(emptyList<SearchBook>(), neverEqualPolicy())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var end by mutableStateOf(false)
        private set
    private var page = 1
    private var job: Job? = null

    fun updateSource(source: DiscoverySource, delete: Boolean) {
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val dao = appDb.bookSourceDao
                    val row = dao.getBookSourcePart(source.id) ?: return@withContext "书源不存在"
                    if (delete) {
                        SourceHelp.deleteBookSource(source.id)
                        prefs.edit().remove("category:${source.id}").apply()
                        "已删除书源"
                    } else if (sources.value.firstOrNull()?.id == source.id) {
                        "该书源已在顶部"
                    } else {
                        dao.upOrder(row.bookSourceUrl, dao.minOrder - 1)
                        "已置顶"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "书源操作失败，请重试"
            }
            getApplication<Application>().toastOnUi(message)
        }
    }

    private fun request(block: suspend () -> Unit) {
        job?.cancel()
        error = null
        busy = true
        job = viewModelScope.launch {
            try {
                withTimeout(30000) { block() }
            } catch (e: TimeoutCancellationException) {
                if (isActive) error = "加载超时，请重试"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) error = when (e) {
                    is java.io.IOException -> "暂时无法连接书源，请检查网络后重试"
                    else -> "书源未能返回有效内容，可切换分类或检查书源规则"
                }
            } finally {
                if (isActive) busy = false
            }
        }
    }

    fun choose(source: DiscoverySource?, refresh: Boolean = false, filter: Pair<ExploreKind,String>? = null) {
        if (source == selected && !refresh) return
        job?.cancel()
        val previous = source?.let { prefs.getString("category:${it.id}",null) }
        val values = entries.filter { it.type == "select" }.associate { it.title to it.default }.toMutableMap()
        selected = source
        favorites = prefs.getStringSet("favorites:${source?.id}",emptySet()).orEmpty().toSet()
        entries = emptyList()
        kinds = emptyList()
        books = emptyList()
        category = 0
        busy = false
        error = null
        end = false
        page = 1
        if (source == null || !source.available) return
        request {
            val found = withContext(Dispatchers.IO) {
                val rules = requireNotNull(appDb.bookSourceDao.getBookSource(source.id))
                filter?.let { (field,value) ->
                    values[field.title] = value
                    val js = requireNotNull(field.action)
                    // A source may save the selection and then throw a notification.
                    // Always reload its actual state before reporting a failed selection.
                    try {
                        runScriptWithContext {
                            rules.evalJS("var infoMap = ${GSON.toJson(values)};\n$js") { put("result",value) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        ensureActive()
                    }
                }
                if (refresh) rules.clearExploreKindsCache()
                rules.exploreKinds().filterNot { it.title.startsWith("ERROR:") }
            }
            currentCoroutineContext().ensureActive()
            if (selected != source) return@request
            if (filter != null && found.none { it.title == filter.first.title && it.default == filter.second }) {
                getApplication<Application>().toastOnUi("书源未确认筛选结果，请检查当前选项")
            }
            entries = found.filterNot { mediaCategory(it.title) }
            kinds = entries.filterNot { it.url.isNullOrBlank() }
            if (kinds.isEmpty()) {
                error = "暂无可用分类，请检查书源的发现规则"
                return@request
            }
            category = kinds.indexOfFirst { it.title == previous }.takeIf { it >= 0 }
                ?: kinds.indexOfFirst { it.title.contains("推荐") }.takeIf { it >= 0 }
                ?: kinds.indexOfFirst { !it.title.contains("登录") && !it.title.contains("个人中心") }.coerceAtLeast(0)
            saveSelection()
            if (!directory) fetch()
        }
    }

    fun switchTo(index: Int) {
        if (index !in kinds.indices || index == category) return
        category = index
        saveSelection()
        page = 1
        books = emptyList()
        end = false
        request { fetch() }
    }

    fun more() {
        if (busy) return
        if (kinds.isEmpty()) choose(selected, true) else request { fetch() }
    }

    private suspend fun fetch() {
        val source = selected ?: return
        val kind = kinds.getOrNull(category) ?: return
        val link = kind.url ?: return
        val next = page
        val result = withContext(Dispatchers.IO) {
            val rule = requireNotNull(appDb.bookSourceDao.getBookSource(source.id))
            val items = WebBook.exploreBookAwait(rule, link, next).filter { it.bookUrl.isNotBlank() }
            ensureActive()
            if (items.isNotEmpty()) appDb.searchBookDao.insert(*items.toTypedArray())
            items
        }
        currentCoroutineContext().ensureActive()
        if (selected != source || kinds.getOrNull(category) !== kind || page != next) return
        val combined = (books + result).distinctBy { it.bookUrl }
        end = combined.size == books.size || discoveryService(kind.title)
        books = combined
        page++
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LakeDiscover(host: MainActivity, shelf: List<Book>, search: (String) -> Unit) {
    val saved = remember(shelf) { shelf.map { it.name to it.author }.toSet() }
    var chosen by remember { mutableStateOf<SearchBook?>(null) }
    fun details(b: SearchBook, trial: Boolean = false) {
        host.startActivity<BookInfoActivity> {
            putExtra("discoveryKind",b.kind)
            putExtra("name",b.name)
            putExtra("author",b.author)
            putExtra("bookUrl",b.bookUrl)
            putExtra("discoveryTrial",trial)
        }
    }
    var importing by rememberSaveable { mutableStateOf(false) }
    if (importing) SourceImportSheet(host.sourceImports) { importing = false }
    val model: DiscoveryModel = viewModel()
    chosen?.let { b ->
        InkSheet({ chosen = null }) {
            SheetTitle(b.name,b.author)
            SettingRow("立即试读",R.drawable.ic_lake_open_book) { chosen = null; details(b,true) }
            if ((b.name to b.author) !in saved) SettingRow("加入书架",R.drawable.ic_add) { chosen = null; model.add(b) }
            SettingRow("书籍详情",R.drawable.ic_toc) { chosen = null; details(b) }
            SettingRow("搜索同名书籍",R.drawable.ic_search) { chosen = null; search(b.name) }
            SettingRow("分享书籍") {
                chosen = null
                val url = android.net.Uri.parse(b.bookUrl)
                val link = if (url.scheme in listOf("http","https") && url.userInfo == null && url.query == null && !b.bookUrl.contains(",")) "\n${b.bookUrl}" else ""
                host.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT,"《${b.name}》 ${b.author}$link")
                },"分享书籍"))
            }
        }
    }
    val sources by model.sources.collectAsStateWithLifecycle()
    var actionId by remember { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var sourceSheet by remember { mutableStateOf(false) }
    var kindSheet by remember { mutableStateOf(false) }
    val source = model.selected
    // Lazy layouts may still compose the previous items after a source is disabled.
    val kinds = model.kinds
    var browsing by remember(model.selected?.id,model.category,model.grid) { mutableStateOf(false) }
    LaunchedEffect(kinds) { if (kinds.isEmpty()) kindSheet = false }
    val dark = isSystemInDarkTheme()
    LaunchedEffect(sources) {
        model.choose(sources.find { it.id == model.preferredSource && it.available }
            ?: sources.firstOrNull { it.available })
    }
    Box(Modifier.fillMaxSize()) {
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val paper = if (dark) Paper else GridPaper
        Spacer(Modifier.matchParentSize().background(paper))
        LakeArt(Modifier.fillMaxWidth().height(224.dp),grid = true)
        Column(Modifier.statusBarsPadding().fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp,end = 16.dp,top = 13.dp,bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LakeTitle("发现")
                Spacer(Modifier.width(15.dp))
                if (model.directory) {
                    Text("全部",Modifier.weight(1f).clickable { sourceSheet = true }.padding(vertical = 12.dp),
                        color = Ink,fontSize = 15.sp)
                } else Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(9.dp))
                if (!model.directory) {
                    Bubble(if (model.grid) R.drawable.ic_shelf_list else R.drawable.ic_shelf_grid,
                        if (model.grid) "切换列表" else "切换三列封面") { model.toggleLayout() }
                    Spacer(Modifier.width(8.dp))
                }
                Bubble(R.drawable.ic_swap_horiz,if (model.directory) "切换到书单" else "切换到书源") {
                    model.showDirectory(!model.directory)
                }
                Spacer(Modifier.width(9.dp))
                Bubble(R.drawable.ic_ink_source_layers, "书源管理", "导入书源", { importing = true }) {
                    host.sourceManagerVisible = true
                }
            }
            if (model.directory && sources.isNotEmpty()) {
                SourceDirectory(model,sources) { actionId = it.id }
            } else if (source == null) {
                GlassPane(Modifier.padding(16.dp).fillMaxWidth(),24.dp,dark = dark) {
                    Column(Modifier.padding(18.dp)) {
                        Text(if (sources.isEmpty()) "暂无已启用书源" else "暂无已开启发现的书源",color = Ink)
                        Text("点右上角叠纸管理书源，长按可直接导入", color = Ink.copy(.7f), fontSize = 13.sp)
                        Row {
                            TextButton({ importing = true }) { Text("导入书源", color = Jade) }
                            TextButton({ host.sourceManagerVisible = true }) { Text("管理书源", color = Jade) }
                        }
                        sources.take(5).forEach {
                            Text(it.name + if(it.hasRules) " · 发现已关闭" else " · 无发现规则",
                                Modifier.padding(top = 9.dp),color = Ink.copy(.75f))
                        }
                    }
                }
            } else {
                GlassPane(Modifier.padding(horizontal = 15.dp).fillMaxWidth(),23.dp,dark = dark) {
                    Row(Modifier.fillMaxWidth().combinedClickable(
                        onLongClick = { actionId = source.id },onLongClickLabel = "书源操作",
                        onClick = { sourceSheet = true }
                    ).heightIn(min = 48.dp).padding(horizontal = 14.dp,vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val subtitle = remember(model.entries) {
                            val fields = model.entries.filter { it.type == "select" }
                            listOf("平台","频道","模式").mapNotNull { key ->
                                fields.firstOrNull { it.title.contains(key) }?.default?.takeIf { it.isNotBlank() }
                            }.distinct().joinToString(" · ")
                        }
                        Column(Modifier.weight(1f)) {
                            Text(source.name,color = Ink,fontSize = 15.sp,fontWeight = FontWeight.Medium,
                                maxLines = 2,overflow = TextOverflow.Ellipsis)
                            if (!browsing && subtitle.isNotEmpty()) Text(subtitle, Modifier.background(Jade.copy(.09f), RoundedCornerShape(14.dp)).padding(horizontal = 8.dp, vertical = 2.dp), color = Jade,fontSize = 12.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        }
                        Icon(painterResource(R.drawable.ic_arrow_drop_down),"切换书源",Modifier.size(22.dp),tint = Ink)
                    }
                }
                val tabs = rememberLazyListState()
                // Keep the source's original indices for the directory, filters and requests.
                val tabOrder = remember(kinds,model.favorites) {
                    discoveryTabs(kinds, model.favorites)
                }
                LaunchedEffect(model.category,tabOrder) {
                    val at = tabOrder.indexOfFirst { it.index == model.category }
                    if (at >= 0) tabs.scrollToItem(at)
                }
                if (kinds.isNotEmpty()) GlassPane(Modifier.padding(start = 15.dp,end = 15.dp,top = 10.dp)
                    .fillMaxWidth().heightIn(min = 49.dp),25.dp,dark = dark) {
                    Row(Modifier.fillMaxWidth().padding(start = 5.dp),verticalAlignment = Alignment.CenterVertically) {
                        BoxWithConstraints(Modifier.weight(1f)) {
                            val width = maxWidth / kinds.size.coerceIn(1, 4)
                            LazyRow(Modifier.fillMaxWidth(),state = tabs) {
                                items(tabOrder) { (i, kind) ->
                                    val active = i == model.category
                                    val fill by androidx.compose.animation.animateColorAsState(
                                        if (active) Jade.copy(.16f) else androidx.compose.ui.graphics.Color.Transparent,
                                        label = "rank")
                                    Text(if (kind.title in model.favorites) "☆ ${kind.title}" else kind.title,Modifier.widthIn(min = width).clip(RoundedCornerShape(19.dp))
                                        .background(fill).combinedClickable(onLongClick = { if (model.kinds === kinds) model.favorite(kind.title) },onClick = { if (model.kinds === kinds) model.switchTo(i) })
                                        .padding(horizontal = 8.dp,vertical = 10.dp),
                                        textAlign = TextAlign.Center,fontSize = 15.sp,color = if(active) Jade else Ink,
                                        fontWeight = if(active) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                        VerticalDivider(Modifier.height(18.dp),color = Ink.copy(.13f))
                        IconButton({ kindSheet = true }) {
                            Icon(painterResource(R.drawable.ic_toc),"全部分类",Modifier.size(22.dp),tint = Ink)
                        }
                    }
                }
                val categoryState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                categoryState.SaveableStateProvider("${source.id}:${model.category}:${model.grid}") {
                    DiscoveryResults(model,saved,bottom,paper,{ browsing = it },{ details(it) },{ chosen = it })
                }
            }
        }
    }
    sources.firstOrNull { it.id == actionId }?.let { target ->
        SourceActions(target, onDismiss = { actionId = null }) { action ->
            actionId = null
            fun hint(text: String) = host.toastOnUi(text)
            when (action) {
                SourceAction.Pin -> model.updateSource(target, delete = false)
                SourceAction.Edit -> host.startActivity<BookSourceEditActivity> {
                    putExtra("sourceUrl",target.id)
                }
                SourceAction.Search -> host.startActivity<SearchActivity> {
                    putExtra("searchScope",SearchScope("${target.name.replace(":", "")}::${target.id}").toString())
                }
                SourceAction.Login -> if (target.hasLogin) {
                    host.startActivity<SourceLoginActivity> {
                        putExtra("type","bookSource")
                        putExtra("key",target.id)
                    }
                } else hint("该书源未配置登录入口")
                SourceAction.Refresh -> if (target.available) model.choose(target,true)
                    else hint("请先为该书源开启发现并配置规则")
                SourceAction.Delete -> deleteId = target.id
            }
        }
    }
    sources.firstOrNull { it.id == deleteId }?.let { target ->
        InkConfirm("删除书源？","将删除「${target.name}」及其配置，此操作无法撤销。","删除",
            close = { deleteId = null }) {
            deleteId = null
            model.updateSource(target,delete = true)
        }
    }
    if (sourceSheet || kindSheet) {
        var query by rememberSaveable { mutableStateOf("") }
        val visible = sources.filter { it.name.contains(query.trim(),ignoreCase = true) }
        fun dismiss() {
            sourceSheet = false
            kindSheet = false
        }
        InkSheet({ dismiss() }) {
            Row(Modifier.padding(horizontal = 20.dp),verticalAlignment = Alignment.CenterVertically) {
                Text(if(kindSheet) "全部分类" else "切换书源", Modifier.weight(1f),color = Ink,
                    fontWeight = FontWeight.Bold,fontSize = 20.sp)
            }
            if (!kindSheet) SourceSearchField(query) { query = it }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp),contentPadding = PaddingValues(bottom = 18.dp)) {
                if (kindSheet) {
                    item { Text("长按分类可置顶或取消置顶",Modifier.padding(horizontal = 22.dp),color = Ink.copy(.6f),fontSize = 13.sp) }
                    val recent = model.recentKinds()
                    if (recent.isNotEmpty()) item {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("最近", color = Ink.copy(.7f), fontSize = 13.sp)
                            recent.forEach { index ->
                                TextButton({ if (model.kinds === kinds) model.switchTo(index); dismiss() }) {
                                    Text(kinds[index].title, color = Jade)
                                }
                            }
                        }
                    }
                    val grouped = kinds.indices.groupBy { i ->
                        val name = kinds[i].title
                        when {
                            name in model.favorites -> "常用分类"
                            discoveryService(name) -> "个人服务"
                            name.contains("榜") -> "排行榜"
                            else -> "书籍分类"
                        }
                    }
                    listOf("常用分类","排行榜","书籍分类","个人服务").forEach { label ->
                        grouped[label]?.let { indices ->
                            item { Text(label,Modifier.padding(start = 20.dp,top = 15.dp),color = Jade,fontWeight = FontWeight.Bold) }
                            items(indices.chunked(3)) { row ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp,vertical = 4.dp),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    row.forEach { i ->
                                        val name = kinds[i].title
                                        Text(name,Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                            .background(Jade.copy(if (model.category == i) .2f else .07f))
                                            .combinedClickable(onLongClick = { if (model.kinds === kinds) model.favorite(name) },onClick = { if (model.kinds === kinds) model.switchTo(i); dismiss() })
                                            .padding(horizontal = 4.dp,vertical = 13.dp),fontSize = 14.sp,textAlign = TextAlign.Center,
                                            color = if (model.category == i) Jade else Ink)
                                    }
                                    repeat(3-row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                } else {
                    if (visible.isEmpty()) item {
                        InkStatus(if (sources.isEmpty()) "暂无已启用书源" else "未找到匹配的书源")
                    }
                    items(visible,key = {it.id}) { row ->
                        val note = when { !row.hasRules -> " · 无发现规则"; !row.enabled -> " · 发现已关闭"; else -> "" }
                        DiscoveryItem(row.name+note,row.id == source?.id,row.available,
                            onLongClick = { dismiss(); actionId = row.id }) { model.choose(row); dismiss() }
                    }
                    if (source != null && query.isBlank()) item {
                        TextButton({ model.choose(source,true); dismiss() },Modifier.fillMaxWidth()) { Text("刷新当前书源") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryItem(label: String, active: Boolean, enabled: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(
        onLongClick = onLongClick, onLongClickLabel = if (onLongClick != null) "书源操作" else null,
        onClick = { if (enabled) onClick() else onLongClick?.invoke() })
        .padding(horizontal = 22.dp,vertical = 15.dp)) {
        Text(label,Modifier.weight(1f),color = if(active) Jade else Ink.copy(if(enabled) 1f else .6f))
        if(active) Text("✓",color = Jade)
    }
}

private enum class SourceAction(val label: String, val icon: Int) {
    Pin("置顶", R.drawable.ic_arrow_down),
    Edit("编辑", R.drawable.ic_edit),
    Search("搜索", R.drawable.ic_search),
    Login("登录", R.drawable.ic_lock_outline),
    Refresh("刷新", R.drawable.ic_refresh_black_24dp),
    Delete("删除", R.drawable.ic_outline_delete)
}

@Composable
private fun SourceActions(source: DiscoverySource, onDismiss: () -> Unit, onSelect: (SourceAction) -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        InkPanel(isSystemInDarkTheme(),Modifier.widthIn(max = 310.dp).fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)) {
                Text(source.name,Modifier.padding(horizontal = 22.dp,vertical = 14.dp),
                    color = Ink,fontSize = 16.sp,fontWeight = FontWeight.SemiBold)
                val divider = Ink.copy(alpha = .1f)
                HorizontalDivider(color = divider)
                for (action in SourceAction.entries) {
                    val destructive = action == SourceAction.Delete
                    if (destructive) HorizontalDivider(color = divider)
                    val color = if (destructive) MaterialTheme.colorScheme.error else Ink
                    Row(Modifier.fillMaxWidth().clickable { onSelect(action) }
                        .heightIn(min = 50.dp).padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(action.icon),null,Modifier.size(21.dp)
                            .rotate(if (action == SourceAction.Pin) 180f else 0f),tint = color)
                        Spacer(Modifier.width(16.dp))
                        Text(action.label,color = color,fontSize = 16.sp)
                    }
                }
            }
        }
    }
}


private fun directoryRows(entries: List<ExploreKind>): List<List<ExploreKind>> {
    val rows = mutableListOf<MutableList<ExploreKind>>()
    var used = 0f
    for (entry in entries) {
        val style = entry.style()
        val width = style.layout_flexBasisPercent.takeIf { it > 0f }
            ?: if (entry.url.isNullOrBlank()) 1f else .33f
        if (rows.isEmpty() || style.layout_wrapBefore || used + width > 1.001f ||
            (rows.last().size >= 3 && width >= .25f)) {
            rows.add(mutableListOf())
            used = 0f
        }
        rows.last().add(entry)
        used += width
    }
    return rows
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceDirectory(model: DiscoveryModel, sources: List<DiscoverySource>,
                            actions: (DiscoverySource) -> Unit) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    val selected = model.selected
    var picker by remember(selected,model.entries) { mutableStateOf<ExploreKind?>(null) }
    val rows = remember(model.entries) { directoryRows(model.entries) }
    val dark = isSystemInDarkTheme()
    fun List<ExploreKind>.isFilter() = all { it.type == "select" && it.chars?.isJsonArray == true }
    val filters = rows.takeWhile { it.isFilter() }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(),contentPadding = PaddingValues(15.dp,12.dp,15.dp,(PRIMARY_DOCK_OCCUPIED + 18).dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        sources.forEach { row ->
            val opened = row == selected && !collapsed
            item(key = row.id) {
                GlassPane(Modifier.fillMaxWidth(), 24.dp, dark = dark) {
                Row(Modifier.fillMaxWidth().background(Jade.copy(if (opened) .12f else .02f))
                    .combinedClickable(onLongClick = { actions(row) },onLongClickLabel = "书源操作",
                        onClick = {
                            if (!row.available) actions(row)
                            else {
                                collapsed = opened
                                model.choose(row)
                            }
                        }).padding(horizontal = 15.dp,vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(row.name,Modifier.weight(1f),fontSize = 16.sp,fontWeight = FontWeight.Medium,
                        color = if (opened) Jade else Ink)
                    Icon(painterResource(if (row.available) R.drawable.ic_arrow_down else R.drawable.ic_more),
                        if (opened) "收起" else if (row.available) "展开" else "书源操作",
                        Modifier.size(22.dp).rotate(if (opened || !row.available) 0f else -90f),tint = Ink)
                }
                }
            }
            if (opened) {
                if (model.entries.isEmpty()) item {
                    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth(),color = Jade)
                    else TextButton({ model.choose(row,true) }) { Text("重新加载分类",color = Jade) }
                }
                if (filters.isNotEmpty()) item {
                    GlassPane(Modifier.fillMaxWidth(), 23.dp, dark = dark) {
                        Column(Modifier.padding(horizontal = 15.dp, vertical = 5.dp)) {
                            filters.forEachIndexed { index, fields ->
                                if (index > 0) HorizontalDivider(color = Jade.copy(.12f))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    fields.forEachIndexed { column, field ->
                                        if (column > 0) VerticalDivider(Modifier.height(24.dp), color = Jade.copy(.14f))
                                        Row(Modifier.weight(field.style().layout_flexBasisPercent.takeIf { it > 0f } ?: 1f)
                                            .clickable { picker = field }.heightIn(min = 52.dp)
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(field.title, color = Ink.copy(.62f), fontSize = 12.sp)
                                                Text(field.default.orEmpty(), color = Ink, fontSize = 14.sp,
                                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            }
                                            Icon(painterResource(R.drawable.ic_arrow_down), "选择" + field.title,
                                                Modifier.size(16.dp), tint = Jade)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                items(rows.drop(filters.size)) { group ->
                    val section = group.singleOrNull()?.takeIf { it.type != "select" && it.url.isNullOrBlank() }
                    if (section != null) {
                        val name = section.title.trim { !it.isLetterOrDigit() && it !in "【】[]（）()" }
                        Row(Modifier.fillMaxWidth().padding(start = 5.dp,top = 9.dp,bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.size(3.dp,16.dp).background(Jade,RoundedCornerShape(2.dp)))
                            Text(name.ifEmpty { section.title },Modifier.padding(start = 9.dp),color = Ink,
                                fontSize = 16.sp,fontWeight = FontWeight.SemiBold)
                        }
                        return@items
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        for (entry in group) {
                            val select = entry.type == "select" && entry.chars?.isJsonArray == true
                            val active = entry == model.kinds.getOrNull(model.category)
                            val link = !entry.url.isNullOrBlank()
                            Row(Modifier.weight(entry.style().layout_flexBasisPercent.takeIf { it > 0f } ?: 1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) Jade else if (dark) Ink.copy(.07f) else androidx.compose.ui.graphics.Color.White.copy(.79f))
                                .border(1.dp, Jade.copy(if (active) .28f else .10f), RoundedCornerShape(16.dp))
                                .clickable(enabled = select || link) {
                                    if (select) picker = entry
                                    else {
                                        model.switchTo(model.kinds.indexOf(entry))
                                        model.showDirectory(false)
                                    }
                                }.heightIn(min = 46.dp).padding(horizontal = 8.dp,vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(if (select) entry.title + " " + entry.default.orEmpty() else entry.title,
                                    Modifier.weight(1f),color = if (active) Paper else Ink,fontSize = 14.sp,
                                    textAlign = TextAlign.Center,lineHeight = 19.sp)
                                if (select) Icon(painterResource(R.drawable.ic_arrow_down),"选择",
                                    Modifier.size(15.dp),tint = Ink.copy(.55f))
                            }
                        }
                    }
                }
            }
        }
    }
    picker?.let { field ->
        InkSheet({ picker = null }) {
            Text(field.title,Modifier.padding(horizontal = 22.dp),color = Ink,fontWeight = FontWeight.Bold,fontSize = 19.sp)
            LazyColumn(Modifier.heightIn(max = 420.dp),contentPadding = PaddingValues(vertical = 14.dp)) {
                items(field.chars!!.asJsonArray.filter { it.isJsonPrimitive }.map { it.asString }.filterNot(::mediaCategory)) { option ->
                    DiscoveryItem(option,option == field.default,true) {
                        picker = null
                        if (option != field.default) model.choose(selected,true,field to option)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SourceSearchField(query: String, hint: String = "输入书源名称", onQuery: (String) -> Unit) {
    GlassPane(Modifier.padding(horizontal = 14.dp).fillMaxWidth(),26.dp,dark = isSystemInDarkTheme()) {
        BasicTextField(query,onQuery,Modifier.fillMaxWidth(),singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = Ink,fontSize = 16.sp),cursorBrush = SolidColor(Jade),
            decorationBox = { field ->
                Row(Modifier.heightIn(min = 50.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_search),null,Modifier.size(21.dp),tint = Ink)
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        if (query.isEmpty()) Text(hint,color = Ink.copy(.6f))
                        field()
                    }
                    if (query.isNotEmpty()) TextButton({ onQuery("") }) { Text("清除",color = Jade) }
                }
            })
    }
}

internal fun discoveryTabs(kinds: List<ExploreKind>, favorites: Set<String>): List<IndexedValue<ExploreKind>> {
    val preferred = listOf("推荐榜", "新书榜", "完本榜", "追更榜")
    return kinds.withIndex().sortedBy { (_, kind) ->
        val title = kind.title
        when {
            title in favorites -> -1
            discoveryService(title) -> preferred.size + 2
            else -> preferred.indexOf(title.trim()).takeIf { it >= 0 } ?: preferred.size
        }
    }
}

private fun discoveryService(title: String) =
    listOf("个人中心","登录","历史阅读","书架","签到","账户","设置").any { title.contains(it) }

@Composable
private fun DiscoveryResults(model: DiscoveryModel, saved: Set<Pair<String,String>>, bottom: Dp,
    paper: androidx.compose.ui.graphics.Color, onBrowse: (Boolean) -> Unit, open: (SearchBook) -> Unit, hold: (SearchBook) -> Unit) {
    key(model.selected?.id, model.category, model.grid) {
        val list = rememberLazyListState()
        val browse by rememberUpdatedState(onBrowse)
        LaunchedEffect(list) { snapshotFlow { list.firstVisibleItemIndex > 1 }.collect { browse(it) } }
        val data = model.books
        val grid = model.grid
        val ranked = model.kinds.getOrNull(model.category)?.title?.contains("榜") == true
        @Composable fun Add(b: SearchBook) {
            val exists = (b.name to b.author) in saved
            val state = model.pending[b.bookUrl]
            IconButton(onClick = { if (exists) open(b) else model.add(b) }, enabled = state != true) {
                if (state == true) InkRipple(Modifier.size(18.dp))
                else Icon(painterResource(when {
                    exists -> R.drawable.ic_check
                    state == false -> R.drawable.ic_refresh_black_24dp
                    else -> R.drawable.ic_add
                }), if (exists) "已在书架，查看详情" else if (state == false) "重新加入" else "加入书架",
                    Modifier.size(19.dp), tint = Jade)
            }
        }
        LaunchedEffect(list,data.size,model.busy,model.error,model.end) {
            if (data.isNotEmpty() && !model.busy && model.error == null && !model.end) {
                val rows = if (grid) (data.size + 2) / 3 else data.size
                snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                    .first { it >= (rows - 2).coerceAtLeast(0) }
                if (!model.busy && model.error == null && !model.end) model.more()
            }
        }
        LazyColumn(Modifier.fillMaxSize().shelfFade(0.dp,bottom,paper), state = list,
            contentPadding = PaddingValues(start = 14.dp,end = 14.dp,top = 12.dp,bottom = bottom + (PRIMARY_DOCK_OCCUPIED + 18).dp)) {
            if (grid) itemsIndexed(data.chunked(3)) { index,row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp),horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEachIndexed { i,b ->
                        Column(Modifier.weight(1f).combinedClickable(onClick = { open(b) },onLongClick = { hold(b) })) {
                            Jacket(b.name,b.author,b.coverUrl,b.origin,Modifier.fillMaxWidth(),.76f)
                            Text((if (ranked) "${index*3+i+1} · " else "") + b.name,Modifier.padding(top = 7.dp),
                                color = Ink,fontSize = 14.sp,lineHeight = 19.sp,minLines = 2,maxLines = 2,overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(b.author,Modifier.weight(1f),color = Ink.copy(.64f),fontSize = 12.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                                Add(b)
                            }
                        }
                    }
                    repeat(3-row.size) { Spacer(Modifier.weight(1f)) }
                }
            } else itemsIndexed(data,key = { _,b -> b.bookUrl }) { i,b ->
                DiscoveryBook(b,if (ranked) i+1 else null,i == 0,i == data.lastIndex,
                    hold = { hold(b) },trailing = { Add(b) }) { open(b) }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 20.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        model.busy -> InkRipple()
                        model.error != null -> InkStatus(model.error.orEmpty(),action = "重试",showLandscape = false,onAction = model::more)
                        model.end && data.isEmpty() -> InkStatus("这个分类暂无书籍")
                        model.end -> Text("已显示全部",color = Ink.copy(.65f))
                        else -> TextButton(model::more) { Text("加载更多") }
                    }
                }
            }
        }
    }
}

private fun mediaCategory(label: String) =
    listOf("漫画", "有声书", "有声小说", "短剧", "听书", "广播剧").any { it in label } ||
        label.trim() in setOf("有声", "音频", "动漫", "视频")
