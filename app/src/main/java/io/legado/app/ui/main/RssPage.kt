package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource
import io.legado.app.data.entities.RssStar
import io.legado.app.constant.AppPattern
import io.legado.app.utils.splitNotBlank
import kotlinx.coroutines.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material3.pulltorefresh.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.data.dao.RssCount
import io.legado.app.help.source.sortUrls
import io.legado.app.help.source.removeSortCache
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// Room entities compare by primary key, even when names or read flags change.
private class RssSnapshot<T>(val rows: List<T>)

/** Lightweight header shared by the source grid, category lists and website reader. */
@Composable
internal fun SubscriptionFrame(title: String, back: () -> Unit, fullWidth: Boolean = false,
                               actions: @Composable RowScope.() -> Unit = {},
                               body: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Paper)) {
        LakeArt(Modifier.fillMaxWidth().height(204.dp))
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Bubble(R.drawable.ic_arrow_back, "返回", back)
                Text(title, Modifier.weight(1f), color = Ink, fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions()
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (fullWidth) 0.dp else 16.dp)) { body() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun SubscriptionPage(host: MainActivity, back: () -> Unit) {
    val dao = appDb.rssSourceDao
    val snapshot by remember { dao.flowAll().map { RssSnapshot(it) } }
        .collectAsStateWithLifecycle(null)
    val sources = snapshot?.rows.orEmpty()
    val counts by remember { appDb.rssArticleDao.counts() }.collectAsStateWithLifecycle(emptyList())
    val totals = remember(counts) { counts.associateBy { it.origin } }
    val stars by remember { appDb.rssStarDao.liveAll() }.collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    // 0: content source home; 1: favorites; 2: optional article summary.
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var summaryTab by rememberSaveable { mutableIntStateOf(0) }
    var sourceAction by remember { mutableStateOf<RssSource?>(null) }
    var editing by remember { mutableStateOf<RssSource?>(null) }
    var removing by remember { mutableStateOf<RssSource?>(null) }
    var origin by rememberSaveable { mutableStateOf<String?>(null) }
    var link by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val current = sources.find { it.sourceUrl == selected && it.enabled }
    LaunchedEffect(snapshot != null, selected, current?.sourceUrl) {
        if (snapshot != null && selected != null && current == null) selected = null
    }
    val openArticle: (RssArticle) -> Unit = { origin = it.origin; link = it.link }
    val states = rememberSaveableStateHolder()
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var tools by remember { mutableStateOf(false) }
    var homeMenu by remember { mutableStateOf(false) }
    val prefs = remember(host) { host.getSharedPreferences("rss_reader", 0) }
    var grid by remember { mutableStateOf(prefs.getBoolean("sourceGrid", true)) }
    LaunchedEffect(snapshot != null) {
        if (snapshot == null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            appDb.rssReadRecordDao.migrateUnambiguousLinks()
            val days = prefs.getInt("expire", 0)
            rssCacheCutoff(days, System.currentTimeMillis())?.let { appDb.rssArticleDao.trimRead(it) }
        }
    }
    if (homeMenu) InkSheet({ homeMenu = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("订阅", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            SettingsLink("订阅源管理", R.drawable.ic_bottom_rss_feed_e, "分组、编辑、启停及导出") {
                homeMenu = false; tools = true
            }
            SettingsLink(if (grid) "切换列表模式" else "切换网格模式",
                if (grid) R.drawable.ic_shelf_list else R.drawable.ic_shelf_grid) {
                grid = !grid
                prefs.edit().putBoolean("sourceGrid", grid).apply()
                homeMenu = false
            }
            SettingsLink("订阅收藏", R.drawable.ic_star_border) { homeMenu = false; tab = 1 }
        }
        InkSheetFooter { InkSheetPrimaryAction("完成", { homeMenu = false }, Modifier.fillMaxWidth()) }
    }
    if (tools) RssTools(sources, prefs, close = { tools = false }, done = { message = it },
        edit = { tools = false; editing = it },
        summary = { tools = false; tab = 2 })
    fun refresh() {
        if (working) return
        if (sources.none { it.enabled && !it.singleUrl }) { message = "暂无可刷新的订阅"; return }
        working = true
        scope.launch {
            try {
                val failed = refreshSubscriptions(sources)
                message = if (failed == 0) "订阅已更新" else "${failed} 个订阅更新失败，已保留缓存"
            } finally { working = false }
        }
    }
    BackHandler(current != null || tab != 0) { if (current != null) selected = null else tab = 0 }
    if (current != null) {
        states.SaveableStateProvider("feed:" + current.sourceUrl) {
            FeedPage(current, { selected = null }, openArticle, manage = { sourceAction = current })
        }
    } else SubscriptionFrame(when (tab) { 1 -> "订阅收藏"; 2 -> "文章汇总"; else -> "订阅" },
        if (tab == 0) back else ({ tab = 0 }), actions = {
            if (tab == 0) {
                Bubble(R.drawable.ic_star_border, "订阅收藏") { tab = 1 }
                Bubble(R.drawable.ic_add, "添加订阅源") { editing = RssSource() }
                Bubble(R.drawable.ic_more_vert, "更多订阅操作") { homeMenu = true }
            }
        }) {
        if (tab == 0) {
            states.SaveableStateProvider("sources") {
                var query by rememberSaveable { mutableStateOf("") }
                val state = rememberLazyListState()
                val gridState = rememberLazyGridState()
                SourceSearchField(query, "搜索订阅源") {
                    query = it
                    state.requestScrollToItem(0)
                    gridState.requestScrollToItem(0)
                }
                if (message.isNotEmpty()) Text(message, Modifier.padding(top = 8.dp), color = Jade, fontSize = 13.sp)
                SubscriptionList(sources, totals, state, gridState, grid, query.trim(),
                    edit = { editing = it }, manage = { sourceAction = it },
                    remove = { removing = it }, reorder = { order ->
                        scope.launch(Dispatchers.IO) {
                            appDb.runInTransaction { order.forEachIndexed { i, row -> dao.setOrder(row.sourceUrl, i) } }
                        }
                    }) { source ->
                    when {
                        !source.enabled -> sourceAction = source
                        source.singleUrl -> openArticle(RssArticle(origin = source.sourceUrl,
                            link = source.sourceUrl, title = source.sourceName))
                        else -> selected = source.sourceUrl
                    }
                }
            }
        } else if (tab == 1) {
            states.SaveableStateProvider("favorites") {
                SubscriptionFavorites(stars, openArticle)
            }
        } else {
            // Existing aggregated/unread reading remains optional, not the subscription homepage.
            PersonalTabs(listOf("全部文章", "未读文章"), summaryTab, { summaryTab = it }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            states.SaveableStateProvider("summary:$summaryTab") {
                var query by rememberSaveable { mutableStateOf("") }
                val state = rememberLazyListState()
                val gridState = rememberLazyGridState()
                val waterfallState = rememberLazyStaggeredGridState()
                val timeline by remember { appDb.rssArticleDao.timeline().map { RssSnapshot(it) } }
                    .collectAsStateWithLifecycle(RssSnapshot(emptyList()))
                val visible = timeline.rows.filter { (summaryTab == 0 || !it.read) && it.title.contains(query.trim(), true) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        SourceSearchField(query, "搜索文章标题") { query = it; state.requestScrollToItem(0) }
                    }
                    if (working) InkRipple() else Bubble(R.drawable.ic_refresh_black_24dp, "刷新全部") { refresh() }
                }
                if (message.isNotEmpty() && !working) Text(message, Modifier.padding(top = 8.dp), color = Jade, fontSize = 13.sp)
                val pull = rememberPullToRefreshState()
                Box(Modifier.fillMaxSize().pullToRefresh(isRefreshing = working, state = pull,
                    onRefresh = ::refresh)) {
                    ArticleList(visible, state, gridState, waterfallState, 0, openArticle, footer = {
                        if (visible.isEmpty() && !working) RssNotice(
                            if (query.isNotBlank()) "没有匹配的文章" else "暂时没有文章", "刷新全部", ::refresh)
                    }, showFooter = visible.isEmpty() && !working)
                    if (pull.distanceFraction > 0f && !working) InkRipple(Modifier.align(Alignment.TopCenter).size(28.dp),
                        pull.distanceFraction.coerceAtMost(1f))
                }
            }
        }
    }
    sourceAction?.let { source ->
        SubscriptionSourceActions(source, close = { sourceAction = null },
            onVariablesChanged = {
                if (selected == source.sourceUrl) selected = null
                states.removeState("feed:" + source.sourceUrl)
                sourceAction = null
            }, edit = { sourceAction = null; editing = source },
            remove = { sourceAction = null; removing = source },
            pin = {
                sourceAction = null
                scope.launch(Dispatchers.IO) {
                    appDb.runInTransaction {
                        val ordered = dao.all
                        (ordered.filter { it.sourceUrl == source.sourceUrl } +
                            ordered.filterNot { it.sourceUrl == source.sourceUrl }).forEachIndexed { index, item ->
                            dao.setOrder(item.sourceUrl, index)
                        }
                    }
                }
            }, toggle = {
                sourceAction = null
                scope.launch(Dispatchers.IO) { dao.enable(source.sourceUrl, !source.enabled) }
            })
    }
    editing?.let { source ->
        FeedEditor(host, source, close = { editing = null }, remove = { editing = null; removing = source })
    }
    removing?.let { source ->
        InkConfirm("删除订阅", "删除「${source.sourceName}」及其列表缓存？收藏的文章将保留。", "删除", { removing = null }) {
            removing = null
            scope.launch(Dispatchers.IO) {
                appDb.runInTransaction {
                    dao.delete(source.sourceUrl)
                    appDb.rssArticleDao.delete(source.sourceUrl)
                }
            }
        }
    }
    val from = origin
    val href = link
    if (from != null && href != null) {
        val article by produceState<RssArticle?>(null, from, href) {
            value = withContext(Dispatchers.IO) {
                appDb.rssStarDao.get(from, href)?.toRssArticle() ?: appDb.rssArticleDao.get(from, href)
                    ?: RssArticle(origin = from, link = href, title = dao.getByKey(from)?.sourceName ?: href)
            }
        }
        val source = sources.find { it.sourceUrl == from && it.enabled }
        val starred = stars.any { it.origin == from && it.link == href }
        article?.let { row ->
            // Match the original subscription reader: prioritize its HTML/web view,
            // keeping native water-ink reading available as an explicit alternative.
            var webMode by rememberSaveable(from, href) {
                mutableStateOf(subscriptionStartsInWeb(source, row))
            }
            Dialog(onDismissRequest = { link = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
                ArticlePage(host, row, source, starred, { link = null }, webMode, { webMode = it }) { copy ->
                    scope.launch(Dispatchers.IO) {
                        if (starred) appDb.rssStarDao.delete(from, href)
                        else appDb.rssStarDao.insert(copy.toStar())
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun SubscriptionList(sources: List<RssSource>, totals: Map<String, RssCount>,
                             state: LazyListState, gridState: LazyGridState, grid: Boolean, query: String,
                             edit: (RssSource) -> Unit, manage: (RssSource) -> Unit,
                             remove: (RssSource) -> Unit, reorder: (List<RssSource>) -> Unit,
                             open: (RssSource) -> Unit) {
    var group by rememberSaveable { mutableStateOf("") }
    val groups = sources.flatMap { subscriptionGroups(it) }.distinct().sorted()
    var order by remember(sources.map { it.sourceUrl }) { mutableStateOf(sources.map { it.sourceUrl }) }
    val indexByUrl = sources.associateBy { it.sourceUrl }
    val visible = order.mapNotNull(indexByUrl::get).filter {
        (group !in groups || group in subscriptionGroups(it)) &&
            (it.getDisplayNameGroup().contains(query, true) || it.sourceUrl.contains(query, true))
    }
    val latest by rememberUpdatedState(visible)
    Column {
        if (groups.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(top = 12.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf("") + groups).forEach { label ->
                val chosen = if (group in groups) group == label else label.isEmpty()
                Box(Modifier.clip(CircleShape).background(if (chosen) Jade else Jade.copy(.08f))
                    .clickable { group = label; state.requestScrollToItem(0); gridState.requestScrollToItem(0) }
                    .heightIn(min = 38.dp).padding(horizontal = 19.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label.ifBlank { "全部" }, color = if (chosen) Paper else Ink,
                        fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        if (grid) {
            LazyVerticalGrid(GridCells.Adaptive(70.dp), Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
                state = gridState, contentPadding = PaddingValues(vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    if (sources.isEmpty()) RssNotice("导入或添加内容源，开始浏览", "添加订阅源") { edit(RssSource()) }
                    else RssNotice("没有匹配的订阅源")
                }
                items(visible, key = { it.sourceUrl }) { source ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .combinedClickable(onClick = { open(source) },
                            onLongClickLabel = "管理订阅源", onLongClick = { manage(source) })
                        .padding(horizontal = 2.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(60.dp)) {
                            GlassPane(Modifier.fillMaxSize(), 18.dp, dark = isSystemInDarkTheme()) {
                                FeedImage(source.sourceIcon, Modifier.fillMaxSize().padding(9.dp))
                            }
                            if (!source.enabled) Box(Modifier.align(Alignment.BottomEnd)
                                .size(10.dp).background(Ink.copy(.6f), RoundedCornerShape(5.dp)))
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(source.sourceName.ifBlank { source.sourceUrl }, color = Ink.copy(if (source.enabled) 1f else .55f),
                            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                            lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        } else LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), state,
            contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(InkGlass.rowGap.dp)) {
            if (visible.isEmpty()) item {
                if (sources.isEmpty()) RssNotice("添加一个订阅，开始阅读", "添加订阅") { edit(RssSource()) }
                else RssNotice("没有匹配的订阅")
            }
            items(visible, key = { it.sourceUrl }) { source ->
                val info = totals[source.sourceUrl]
                val swipe = rememberSwipeToDismissBoxState(confirmValueChange = {
                    if (it == SwipeToDismissBoxValue.EndToStart) remove(source)
                    false
                })
                SwipeToDismissBox(swipe, enableDismissFromStartToEnd = false, backgroundContent = {
                    if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart)
                        Box(Modifier.fillMaxSize().padding(end = 16.dp), contentAlignment = Alignment.CenterEnd) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                }, modifier = Modifier.animateItem()) {
                    GlassPane(Modifier.fillMaxWidth(), InkGlass.rowRadius.dp) {
                        Row(Modifier.fillMaxWidth().combinedClickable(onClick = { open(source) },
                            onLongClickLabel = "管理订阅源", onLongClick = { manage(source) })
                            .padding(start = 13.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            FeedImage(source.sourceIcon, Modifier.size(34.dp))
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(source.sourceName.ifBlank { source.sourceUrl }, color = Ink, fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val date = info?.updated?.takeIf { it > 0 }?.let {
                                    android.text.format.DateUtils.getRelativeTimeSpanString(it).toString()
                                }
                                Text(listOfNotNull(source.sourceGroup?.takeIf { it.isNotBlank() },
                                    when {
                                        !source.enabled -> "已停用"
                                        source.singleUrl -> "单页"
                                        else -> date ?: "尚未刷新"
                                    }).joinToString(" · "), color = Ink.copy(.66f), fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (info != null && info.unread > 0) Text(info.unread.toString(),
                                Modifier.background(Jade.copy(.14f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 9.dp, vertical = 3.dp), color = Jade, fontSize = 13.sp)
                            if (visible.size > 1) Icon(painterResource(R.drawable.ic_baseline_sort_24), "拖动排序",
                                Modifier.size(46.dp).pointerInput(source.sourceUrl) {
                                    var travel = 0f
                                    detectVerticalDragGestures(onDragStart = { travel = 0f },
                                        onDragEnd = { reorder(order.mapNotNull(indexByUrl::get)) }, onDragCancel = { order = sources.map { it.sourceUrl } }) { change, dy ->
                                        change.consume()
                                        travel += dy
                                        val index = latest.indexOf(source)
                                        val step = if (travel > 0) 1 else -1
                                        val other = latest.getOrNull(index + step)
                                        val size = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == source.sourceUrl }?.size ?: 0
                                        if (other != null && size > 0 && kotlin.math.abs(travel) >= size * .65f) {
                                            order = order.toMutableList().apply {
                                                java.util.Collections.swap(this, indexOf(source.sourceUrl), indexOf(other.sourceUrl))
                                            }
                                            travel = 0f
                                        }
                                    }
                                }.padding(12.dp), tint = Ink.copy(.5f))
                            else IconButton({ manage(source) }) { Icon(painterResource(R.drawable.ic_more), "管理订阅", tint = Ink) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FeedImage(url: String?, modifier: Modifier, fit: Boolean = false) {
    val address = url?.let(::rssWebUrl)
    if (address == null) {
        Icon(painterResource(R.drawable.ic_bottom_rss_feed_e), null, modifier.padding(4.dp), tint = Jade)
    } else key(address) {
        var failed by remember { mutableStateOf(false) }
        var retry by remember { mutableIntStateOf(0) }
        if (failed) {
            Box(modifier.background(Jade.copy(.08f), RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "重新加载图片") { failed = false; retry++ },
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_refresh_black_24dp), "重新加载图片", tint = Jade)
            }
        } else key(retry) {
        AndroidView(factory = { context ->
            android.widget.ImageView(context).apply {
                adjustViewBounds = fit
                scaleType = if (fit) android.widget.ImageView.ScaleType.FIT_CENTER else android.widget.ImageView.ScaleType.CENTER_CROP
                com.bumptech.glide.Glide.with(this).load(address).override(if (fit) 1600 else 300)
                                        .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                        override fun onLoadFailed(e: com.bumptech.glide.load.engine.GlideException?, model: Any?,
                            target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>, first: Boolean): Boolean {
                            post { failed = true }
                            return false
                        }
                        override fun onResourceReady(resource: android.graphics.drawable.Drawable, model: Any,
                            target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
                            dataSource: com.bumptech.glide.load.DataSource, first: Boolean) = false
                    }).into(this)
            }
        }, modifier = modifier.clip(RoundedCornerShape(10.dp)))
        }
    }
}

@Composable
internal fun RssNotice(message: String, action: String? = null, click: () -> Unit = {}) {
    GlassPane(Modifier.fillMaxWidth(), InkGlass.rowRadius.dp, dark = isSystemInDarkTheme()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LakeArt(Modifier.fillMaxWidth().height(78.dp))
            Text(message, color = Ink.copy(.78f))
            if (action != null) TextButton(click) { Text(action, color = Jade) }
        }
    }
}

internal fun subscriptionGroups(source: RssSource): List<String> =
    source.sourceGroup.orEmpty().splitNotBlank(AppPattern.splitGroupRegex).map { it.trim() }
        .filter { it.isNotEmpty() }.distinct().ifEmpty { listOf("未分组") }

@Composable
private fun SubscriptionSourceActions(source: RssSource, close: () -> Unit, edit: () -> Unit,
                                      remove: () -> Unit, pin: () -> Unit, toggle: () -> Unit,
                                      onVariablesChanged: () -> Unit) {
    var variablePage by remember { mutableStateOf(false) }
    var variable by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(variablePage) {
        if (!variablePage) return@LaunchedEffect
        try {
            variable = withContext(Dispatchers.IO) { source.getVariable() }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            error = true
        }
    }
    InkSheet({ if (!saving) { if (variablePage) variablePage = false else close() } }) {
        if (variablePage) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("订阅源变量", color = Ink, fontSize = 21.sp)
                Text(source.variableComment.orEmpty().ifBlank { "由当前订阅规则读取，仅应用于此源。" },
                    color = Ink.copy(.65f), fontSize = 13.sp)
                variable?.let { value -> InkInput(value, "变量内容", lines = 5) { variable = it } } ?: InkRipple()
                if (error) Text("保存失败，请重试", color = MaterialTheme.colorScheme.error)
            }
            InkSheetFooter {
                InkSheetPrimaryAction("保存变量", {
                    val value = variable ?: return@InkSheetPrimaryAction
                    saving = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                source.setVariable(value.takeIf { it.isNotBlank() })
                                source.removeSortCache()
                            }
                            onVariablesChanged()
                        } catch (_: Exception) {
                            currentCoroutineContext().ensureActive()
                            error = true
                        } finally { saving = false }
                    }
                }, Modifier.fillMaxWidth(), enabled = !saving && variable != null)
            }
        } else {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(source.sourceName.ifBlank { source.sourceUrl }, color = Ink, fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subscriptionGroups(source).joinToString(" · "), color = Jade, fontSize = 13.sp)
                SettingsLink("编辑订阅源", R.drawable.ic_edit, "分类、规则、登录、调试") { edit() }
                SettingsLink("订阅源变量", R.drawable.ic_edit, "规则使用的自定义变量") { variablePage = true }
                SettingsLink("移到最前", R.drawable.ic_baseline_sort_24) { pin() }
                SettingsLink(if (source.enabled) "停用此源" else "启用此源", R.drawable.ic_bottom_rss_feed_e) { toggle() }
                TextButton(remove, Modifier.fillMaxWidth()) { Text("删除订阅源", color = MaterialTheme.colorScheme.error) }
            }
            InkSheetFooter { InkSheetPrimaryAction("完成", close, Modifier.fillMaxWidth()) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubscriptionFavorites(stars: List<RssStar>, open: (RssArticle) -> Unit) {
    var group by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<RssStar?>(null) }
    var newGroup by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf<RssStar?>(null) }
    val groups = stars.map { it.group }.distinct().sorted()
    val state = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val waterfallState = rememberLazyStaggeredGridState()
    val scope = rememberCoroutineScope()
    SourceSearchField(query, "搜索收藏") { query = it; state.requestScrollToItem(0) }
    if (groups.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
        (listOf("") + groups).forEach { label ->
            TextButton({ group = label; state.requestScrollToItem(0) }) {
                Text(label.ifBlank { "全部收藏" }, color = if (group == label) Jade else Ink.copy(.65f))
            }
        }
    }
    val visible = stars.filter { (group !in groups || it.group == group) && it.title.contains(query.trim(), true) }
    ArticleList(visible.map { it.toRssArticle() }, state, gridState, waterfallState, 0, open,
        manage = { article ->
            selected = visible.find { it.origin == article.origin && it.link == article.link }
            newGroup = selected?.group.orEmpty()
        }, footer = { RssNotice(if (stars.isEmpty()) "收藏的内容会显示在这里" else "没有匹配的收藏") },
        showFooter = visible.isEmpty())
    selected?.let { row ->
        InkSheet({ selected = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(row.title.ifBlank { row.link }, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 2)
                InkInput(newGroup, "收藏分组") { newGroup = it }
                if (groups.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    groups.forEach { value -> TextButton({ newGroup = value }) { Text(value, color = Jade) } }
                }
            }
            InkSheetFooter {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkSheetSecondaryAction("取消收藏", { selected = null; remove = row }, Modifier.weight(1f))
                    InkSheetPrimaryAction("保存分组", {
                        val target = newGroup.trim().ifBlank { "默认分组" }
                        selected = null
                        scope.launch(Dispatchers.IO) {
                            appDb.runInTransaction {
                                val dao = appDb.rssStarDao
                                dao.get(row.origin, row.link)?.let { dao.update(it.copy(group = target)) }
                            }
                        }
                    }, Modifier.weight(1f))
                }
            }
        }
    }
    remove?.let { row ->
        InkConfirm("取消收藏", "将此内容从收藏中移除？", "移除", { remove = null }) {
            remove = null
            scope.launch(Dispatchers.IO) { appDb.rssStarDao.delete(row.origin, row.link) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedPage(source: RssSource, back: () -> Unit, open: (RssArticle) -> Unit, manage: () -> Unit) {
    var categories by remember(source.sourceUrl, source.lastUpdateTime) {
        mutableStateOf<List<Pair<String, String>>>(emptyList())
    }
    var catalogRevision by remember { mutableIntStateOf(0) }
    val sortStates = rememberSaveableStateHolder()
    var layout by rememberSaveable(source.sourceUrl, source.articleStyle) {
        mutableIntStateOf(source.articleStyle.takeIf { it in 0..3 } ?: 0)
    }
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var refreshNumber by rememberSaveable { mutableIntStateOf(0) }
    var refreshTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val pager = rememberPagerState(pageCount = { categories.size.coerceAtLeast(1) })
    val tabs = rememberScrollState()
    fun categoryKey(pair: Pair<String, String>) = pair.first + "\n" + pair.second
    fun reloadActive() {
        val current = categories.getOrNull(pager.settledPage)
        if (current == null) catalogRevision++ else {
            refreshTarget = categoryKey(current)
            refreshNumber++
        }
    }
    LaunchedEffect(source.sourceUrl, source.lastUpdateTime, catalogRevision) {
        if (catalogRevision > 0) source.removeSortCache()
        categories = source.sortUrls().ifEmpty { listOf("" to source.sourceUrl) }.distinct()
    }
    if (menu) InkSheet({ menu = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("内容浏览", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text("内容布局", color = Ink.copy(.7f), fontSize = 13.sp)
            PersonalTabs(listOf("列表", "大图", "双列", "瀑布流"), layout, { value ->
                layout = value
                menu = false
                scope.launch(Dispatchers.IO) { appDb.rssSourceDao.setArticleStyle(source.sourceUrl, value) }
            }, Modifier.fillMaxWidth())
            SettingsLink("刷新分类", R.drawable.ic_refresh_black_24dp) {
                menu = false
                catalogRevision++
            }
            SettingsLink("管理此订阅源", R.drawable.ic_edit, "规则、变量、登录") { menu = false; manage() }
        }
        InkSheetFooter { InkSheetPrimaryAction("完成", { menu = false }, Modifier.fillMaxWidth()) }
    }
    SubscriptionFrame(source.sourceName.ifBlank { "订阅内容" }, back, actions = {
        Bubble(R.drawable.ic_refresh_black_24dp, "刷新当前分类") { reloadActive() }
        Bubble(R.drawable.ic_more_vert, "更多内容操作") { menu = true }
    }) {
        if (categories.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InkRipple() }
            return@SubscriptionFrame
        }
        if (categories.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(tabs),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                categories.forEachIndexed { index, category ->
                    val focus = remember(category) { BringIntoViewRequester() }
                    LaunchedEffect(pager.currentPage) {
                        if (pager.currentPage == index) focus.bringIntoView()
                    }
                    val selected = pager.currentPage == index
                    Column(Modifier.bringIntoViewRequester(focus).clickable {
                        scope.launch { pager.animateScrollToPage(index) }
                    }.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(category.first.ifBlank { "全部" },
                            color = if (selected) Jade else Ink,
                            fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.width(32.dp).height(3.dp).clip(CircleShape)
                            .background(if (selected) Jade else androidx.compose.ui.graphics.Color.Transparent))
                    }
                }
            }
            HorizontalDivider(color = Ink.copy(.09f))
        }
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(),
            key = { index -> categories.getOrNull(index)?.let(::categoryKey) ?: "empty:$index" }) { index ->
            val category = categories.getOrNull(index) ?: return@HorizontalPager
            val (sort, url) = category
            val key = categoryKey(category)
            sortStates.SaveableStateProvider(key) {
                CategoryFeed(source, sort, url, layout, pager.settledPage == index,
                    if (refreshTarget == key) refreshNumber else 0, open)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun CategoryFeed(source: RssSource, sort: String, url: String, layout: Int, active: Boolean,
                         refreshSignal: Int, open: (RssArticle) -> Unit) {
    val snapshot by remember(source.sourceUrl, sort) { appDb.rssArticleDao.flowByOriginSort(source.sourceUrl, sort)
        .map { RssSnapshot(it) } }.collectAsStateWithLifecycle(RssSnapshot(emptyList()))
    val articles = snapshot.rows
    val state = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val waterfallState = rememberLazyStaggeredGridState()
    var requestUrl by rememberSaveable { mutableStateOf(url) }
    var requestPage by rememberSaveable { mutableIntStateOf(1) }
    var revision by rememberSaveable { mutableIntStateOf(0) }
    var pending by rememberSaveable { mutableStateOf(true) }
    var next by rememberSaveable { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    var lastPage by rememberSaveable { mutableIntStateOf(1) }
    fun submit(address: String, page: Int) {
        if (loading || pending) return
        requestUrl = address
        requestPage = page
        error = false
        pending = true
        revision++
    }
    var handledRefresh by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(active, refreshSignal) {
        if (active && refreshSignal > 0 && handledRefresh != refreshSignal) {
            handledRefresh = refreshSignal
            submit(url, 1)
        }
    }
    LaunchedEffect(active, pending, revision, source.lastUpdateTime) {
        if (!active || !pending) return@LaunchedEffect
        loading = true
        error = false
        try {
            val task = FeedRequest(requestUrl, requestPage, revision)
            next = withContext(Dispatchers.IO) { refreshFeed(source, sort, task) }
            lastPage = task.page
            if (task.page == 1 && revision > 0) {
                // Inactive layout states have no measure pass yet; never suspend
                // waiting for an uncomposed grid or list.
                state.requestScrollToItem(0)
                gridState.requestScrollToItem(0)
                waterfallState.requestScrollToItem(0)
            }
            pending = false
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            error = true
            pending = false
        } finally { loading = false }
    }
    // Only a user scroll near the end may trigger another page; never eagerly
    // traverse all pages of an unvisited category or retry a failed request in a loop.
    val lastVisible = when (layout) {
        2 -> gridState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
        3 -> waterfallState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
        else -> state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
    }
    val scrolling = when (layout) {
        2 -> gridState.isScrollInProgress
        3 -> waterfallState.isScrollInProgress
        else -> state.isScrollInProgress
    }
    val more = next
    val nearEnd = articles.isNotEmpty() && lastVisible >= (articles.size - 3).coerceAtLeast(0)
    LaunchedEffect(active, scrolling, nearEnd, pending, error, more) {
        if (shouldLoadMoreSubscription(active, scrolling, nearEnd, pending || loading, error, more) && more != null)
            submit(more, lastPage + 1)
    }
    val refreshing = active && pending
    val pull = rememberPullToRefreshState()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().pullToRefresh(isRefreshing = refreshing, state = pull, enabled = active,
            onRefresh = { submit(url, 1) })) {
            ArticleList(articles, state, gridState, waterfallState, layout, open,
                footer = {
                    when {
                        error -> RssNotice(if (articles.isEmpty()) "加载失败，请检查网络、订阅地址或解析规则" else "加载失败，已保留已有内容",
                            "重试") { submit(requestUrl, requestPage) }
                        refreshing -> Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) { InkRipple() }
                        more != null -> TextButton({ submit(more, lastPage + 1) }, Modifier.fillMaxWidth()) {
                            Text("加载更多", color = Jade)
                        }
                        articles.isEmpty() -> RssNotice("暂时没有内容", "刷新") { submit(url, 1) }
                    }
                }, showFooter = error || refreshing || more != null || articles.isEmpty())
            if (pull.distanceFraction > 0f && !refreshing) InkRipple(Modifier.align(Alignment.TopCenter).size(28.dp),
                pull.distanceFraction.coerceAtMost(1f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArticleList(articles: List<RssArticle>, state: LazyListState, gridState: LazyGridState,
                        waterfallState: LazyStaggeredGridState, layout: Int, open: (RssArticle) -> Unit, manage: ((RssArticle) -> Unit)? = null,
                        footer: @Composable () -> Unit, showFooter: Boolean) {
    if (layout == 3) {
        LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(2), Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            state = waterfallState, contentPadding = PaddingValues(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalItemSpacing = 10.dp) {
            items(articles, key = { "${it.origin.length}:${it.origin}${it.link}" }) { article ->
                SubscriptionArticleCard(article, layout, open, manage)
            }
            if (showFooter) item(span = StaggeredGridItemSpan.FullLine) { footer() }
        }
    } else if (layout == 2) {
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            state = gridState, contentPadding = PaddingValues(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(articles, key = { "${it.origin.length}:${it.origin}${it.link}" }) { article ->
                SubscriptionArticleCard(article, layout, open, manage)
            }
            if (showFooter) item(span = { GridItemSpan(maxLineSpan) }) { footer() }
        }
    } else LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), state,
        contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(InkGlass.rowGap.dp)) {
        items(articles, key = { "${it.origin.length}:${it.origin}${it.link}" }) { article ->
            SubscriptionArticleCard(article, layout, open, manage)
        }
        if (showFooter) item { footer() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubscriptionArticleCard(article: RssArticle, layout: Int, open: (RssArticle) -> Unit,
                                    manage: ((RssArticle) -> Unit)?) {
    val click = Modifier.fillMaxWidth().combinedClickable(onClick = { open(article) },
        onLongClick = manage?.let { { it(article) } })
    GlassPane(Modifier.fillMaxWidth(), InkGlass.rowRadius.dp, dark = isSystemInDarkTheme()) {
        if (layout == 0) {
            Row(click.padding(horizontal = InkGlass.rowInset.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (!article.image.isNullOrBlank()) {
                    FeedImage(article.image, Modifier.size(56.dp))
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) { SubscriptionArticleLabels(article, 2) }
            }
        } else Column(click.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!article.image.isNullOrBlank())
                FeedImage(article.image, Modifier.fillMaxWidth().aspectRatio(when (layout) { 1 -> 1.85f; 3 -> .85f; else -> 1.25f }))
            SubscriptionArticleLabels(article, if (layout == 1 || layout == 3) 3 else 2)
        }
    }
}

@Composable
private fun SubscriptionArticleLabels(article: RssArticle, lines: Int) {
    Text(article.title.ifBlank { article.link }, color = Ink.copy(if (article.read) .62f else 1f),
        fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp,
        maxLines = lines, overflow = TextOverflow.Ellipsis)
    val summary = remember(article.description) {
        article.description?.take(6000)?.let { org.jsoup.Jsoup.parse(it).text().take(160) }.orEmpty()
    }
    if (summary.isNotBlank()) Text(summary, Modifier.padding(top = 4.dp), color = Ink.copy(.76f),
        fontSize = 13.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(listOfNotNull(if (article.read) "已读" else null, article.pubDate,
        article.origin.toHttpUrlOrNull()?.host).joinToString(" · "),
        Modifier.padding(top = 4.dp), color = if (article.read) Ink.copy(.6f) else Jade,
        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
