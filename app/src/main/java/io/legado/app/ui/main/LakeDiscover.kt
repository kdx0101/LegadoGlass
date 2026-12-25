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
import android.widget.Toast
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
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.help.source.clearExploreKindsCache
import com.script.rhino.runScriptWithContext
import io.legado.app.utils.GSON
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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

    private fun saveSelection() {
        val id = selected?.id ?: return
        val title = kinds.getOrNull(category)?.title ?: return
        prefs.edit().putString("source",id).putString("category:$id",title).apply()
    }

    val sources = appDb.bookSourceDao.flowAll().map { list ->
        list.filter { it.enabled }.map {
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
            Toast.makeText(getApplication<Application>(), message, Toast.LENGTH_SHORT).show()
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
            if (filter != null && found.none { it.title == filter.first.title && it.default == filter.second }) {
                Toast.makeText(getApplication<Application>(),"书源未确认筛选结果，请检查当前选项",Toast.LENGTH_SHORT).show()
            }
            entries = found
            kinds = found.filterNot { it.url.isNullOrBlank() }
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
        val link = kinds[category].url ?: return
        val next = page
        val result = withContext(Dispatchers.IO) {
            val rule = requireNotNull(appDb.bookSourceDao.getBookSource(source.id))
            val items = WebBook.exploreBookAwait(rule, link, next).filter { it.bookUrl.isNotBlank() }
            ensureActive()
            if (items.isNotEmpty()) appDb.searchBookDao.insert(*items.toTypedArray())
            items
        }
        val combined = (books + result).distinctBy { it.bookUrl }
        end = combined.size == books.size
        books = combined
        page++
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LakeDiscover(host: MainActivity, searching: Boolean, closeSearch: () -> Unit, manage: () -> Unit) {
    val model: DiscoveryModel = viewModel()
    val sources by model.sources.collectAsStateWithLifecycle()
    var actionId by remember { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var sourceSheet by remember { mutableStateOf(false) }
    var kindSheet by remember { mutableStateOf(false) }
    val source = model.selected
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
                Bubble(R.drawable.ic_swap_horiz,if (model.directory) "切换到书单" else "切换到书源") {
                    model.showDirectory(!model.directory)
                }
            }
            if (model.directory && sources.isNotEmpty()) {
                SourceDirectory(model,sources,manage) { actionId = it.id }
            } else if (source == null) {
                GlassPane(Modifier.padding(16.dp).fillMaxWidth(),24.dp,dark = dark) {
                    Column(Modifier.padding(18.dp)) {
                        Text(if (sources.isEmpty()) "暂无已启用书源" else "暂无已开启发现的书源",color = Ink)
                        sources.take(5).forEach {
                            Text(it.name + if(it.hasRules) " · 发现已关闭" else " · 无发现规则",
                                Modifier.padding(top = 9.dp),color = Ink.copy(.75f))
                        }
                        TextButton(manage) { Text("管理书源") }
                    }
                }
            } else {
                GlassPane(Modifier.padding(horizontal = 15.dp).fillMaxWidth(),23.dp,dark = dark) {
                    Row(Modifier.fillMaxWidth().combinedClickable(
                        onLongClick = { actionId = source.id },onLongClickLabel = "书源操作",
                        onClick = { sourceSheet = true }
                    ).heightIn(min = 46.dp).padding(horizontal = 16.dp,vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(source.name,Modifier.weight(1f),color = Ink,fontSize = 15.sp,
                            maxLines = 2,overflow = TextOverflow.Ellipsis)
                        Icon(painterResource(R.drawable.ic_arrow_drop_down),"切换书源",Modifier.size(22.dp),tint = Ink)
                    }
                }
                val tabs = rememberLazyListState()
                // Keep the source's original indices for the directory, filters and requests.
                val tabOrder = remember(model.kinds) {
                    val preferred = listOf("推荐榜","新书榜","完本榜","追更榜")
                    model.kinds.indices.sortedBy { index ->
                        preferred.indexOf(model.kinds[index].title.trim()).takeIf { it >= 0 } ?: preferred.size
                    }
                }
                LaunchedEffect(model.category,tabOrder) {
                    val at = tabOrder.indexOf(model.category)
                    if (at >= 0) tabs.scrollToItem(if (at < 4) 0 else at - 1)
                }
                if (model.kinds.isNotEmpty()) GlassPane(Modifier.padding(start = 15.dp,end = 15.dp,top = 10.dp)
                    .fillMaxWidth().heightIn(min = 49.dp),25.dp,dark = dark) {
                    Row(Modifier.fillMaxWidth().padding(start = 5.dp),verticalAlignment = Alignment.CenterVertically) {
                        BoxWithConstraints(Modifier.weight(1f)) {
                            val width = maxWidth / minOf(4,model.kinds.size)
                            LazyRow(Modifier.fillMaxWidth(),state = tabs) {
                                items(tabOrder) { i ->
                                    val kind = model.kinds[i]
                                    val active = i == model.category
                                    val fill by androidx.compose.animation.animateColorAsState(
                                        if (active) Jade.copy(.16f) else androidx.compose.ui.graphics.Color.Transparent,
                                        label = "rank")
                                    Text(kind.title,Modifier.widthIn(min = width).clip(RoundedCornerShape(19.dp))
                                        .background(fill).clickable { model.switchTo(i) }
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
                val list = rememberLazyListState()
                val ranked = model.kinds.getOrNull(model.category)?.title?.contains("榜") == true
                LaunchedEffect(source.id,model.category) { list.scrollToItem(0) }
                LazyColumn(Modifier.fillMaxSize().shelfFade(0.dp,bottom,paper),state = list,
                    contentPadding = PaddingValues(start = 14.dp,end = 14.dp,top = 12.dp,bottom = bottom + 110.dp)) {
                    itemsIndexed(model.books,key = { _, b -> b.bookUrl }) { index,b ->
                        DiscoveryBook(b,if (ranked) index + 1 else null,index == 0,index == model.books.lastIndex) {
                            host.startActivity<BookInfoActivity> {
                                putExtra("discoveryKind",b.kind)
                                putExtra("name",b.name)
                                putExtra("author",b.author)
                                putExtra("bookUrl",b.bookUrl)
                            }
                        }
                    }
                    item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 20.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                            when {
                                model.busy -> CircularProgressIndicator(Modifier.size(26.dp),color = Jade)
                                model.error != null -> {
                                    Text(model.error.orEmpty(),color = Ink)
                                    TextButton(model::more) { Text("重试") }
                                }
                                model.end -> Text(if(model.books.isEmpty()) "这个分类暂无书籍" else "已显示全部",color = Ink)
                                else -> TextButton(model::more) { Text("加载更多") }
                            }
                        }
                    }
                }
            }
        }
    }
    sources.firstOrNull { it.id == actionId }?.let { target ->
        SourceActions(target, onDismiss = { actionId = null }) { action ->
            actionId = null
            fun hint(text: String) = Toast.makeText(host,text,Toast.LENGTH_SHORT).show()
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
    if (sourceSheet || kindSheet || searching) {
        var query by rememberSaveable { mutableStateOf("") }
        val visible = sources.filter { it.name.contains(query.trim(),ignoreCase = true) }
        fun dismiss() {
            sourceSheet = false
            kindSheet = false
            if (searching) closeSearch()
        }
        InkSheet({ dismiss() }) {
            Row(Modifier.padding(horizontal = 20.dp),verticalAlignment = Alignment.CenterVertically) {
                Text(if(kindSheet) "全部分类" else if (searching) "搜索书源" else "切换书源", Modifier.weight(1f),color = Ink,
                    fontWeight = FontWeight.Bold,fontSize = 20.sp)
                if (!kindSheet) TextButton({ dismiss(); manage() }) { Text("管理书源") }
            }
            if (searching) SourceSearchField(query) { query = it }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp),contentPadding = PaddingValues(bottom = 18.dp)) {
                if (kindSheet) itemsIndexed(model.kinds) { i, kind ->
                    DiscoveryItem(kind.title,model.category == i,true) { model.switchTo(i); dismiss() }
                } else {
                    if (visible.isEmpty()) item {
                        Text(if (sources.isEmpty()) "暂无已启用书源" else "未找到匹配的书源",
                            Modifier.padding(22.dp),color = Ink.copy(.72f))
                    }
                    items(visible,key = {it.id}) { row ->
                        val note = when { !row.hasRules -> " · 无发现规则"; !row.enabled -> " · 发现已关闭"; else -> "" }
                        DiscoveryItem(row.name+note,row.id == source?.id,row.available,
                            onLongClick = { dismiss(); actionId = row.id }) { model.choose(row); dismiss() }
                    }
                    if (!searching && source != null) item {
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
                            manage: () -> Unit, actions: (DiscoverySource) -> Unit) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    val selected = model.selected
    var picker by remember(selected,model.entries) { mutableStateOf<ExploreKind?>(null) }
    val rows = remember(model.entries) { directoryRows(model.entries) }
    val dark = isSystemInDarkTheme()
    fun List<ExploreKind>.isFilter() = all { it.type == "select" && it.chars?.isJsonArray == true }
    val filters = rows.takeWhile { it.isFilter() }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(),contentPadding = PaddingValues(15.dp,12.dp,15.dp,110.dp),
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
        item { TextButton(manage,Modifier.fillMaxWidth()) { Text("管理书源",color = Jade) } }
    }
    picker?.let { field ->
        InkSheet({ picker = null }) {
            Text(field.title,Modifier.padding(horizontal = 22.dp),color = Ink,fontWeight = FontWeight.Bold,fontSize = 19.sp)
            LazyColumn(Modifier.heightIn(max = 420.dp),contentPadding = PaddingValues(vertical = 14.dp)) {
                items(field.chars!!.asJsonArray.filter { it.isJsonPrimitive }.map { it.asString }) { option ->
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
private fun SourceSearchField(query: String, onQuery: (String) -> Unit) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus() }
    GlassPane(Modifier.padding(horizontal = 14.dp).fillMaxWidth(),26.dp,dark = isSystemInDarkTheme()) {
        BasicTextField(query,onQuery,Modifier.fillMaxWidth().focusRequester(requester),singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = Ink,fontSize = 16.sp),cursorBrush = SolidColor(Jade),
            decorationBox = { field ->
                Row(Modifier.heightIn(min = 50.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_search),null,Modifier.size(21.dp),tint = Ink)
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        if (query.isEmpty()) Text("输入书源名称",color = Ink.copy(.6f))
                        field()
                    }
                    if (query.isNotEmpty()) TextButton({ onQuery("") }) { Text("清除",color = Jade) }
                }
            })
    }
}
