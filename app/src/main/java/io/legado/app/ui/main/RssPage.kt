package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// Room entities compare by primary key, even when names or read flags change.
private class RssSnapshot<T>(val rows: List<T>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RssPage(host: MainActivity, back: () -> Unit) {
    val dao = appDb.rssSourceDao
    val snapshot by remember { dao.flowAll().map { RssSnapshot(it) } }
        .collectAsStateWithLifecycle(null)
    val sources = snapshot?.rows.orEmpty()
    val counts by remember { appDb.rssArticleDao.counts() }.collectAsStateWithLifecycle(emptyList())
    val totals = remember(counts) { counts.associateBy { it.origin } }
    val stars by remember { appDb.rssStarDao.liveAll() }.collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<RssSource?>(null) }
    var removing by remember { mutableStateOf<RssSource?>(null) }
    var origin by rememberSaveable { mutableStateOf<String?>(null) }
    var link by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val current = sources.find { it.sourceUrl == selected && it.enabled }
    val openArticle: (RssArticle) -> Unit = { origin = it.origin; link = it.link }
    val states = rememberSaveableStateHolder()
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var tools by remember { mutableStateOf(false) }
    var prior by remember { mutableStateOf<Set<String>?>(null) }
    val prefs = remember(host) { host.getSharedPreferences("rss_reader", 0) }
    val enabled = sources.filter { it.enabled && !it.singleUrl }
    LaunchedEffect(snapshot != null, enabled.map { it.sourceUrl }) {
        if (snapshot == null) return@LaunchedEffect
        val old = prior
        prior = enabled.map { it.sourceUrl }.toSet()
        withContext(Dispatchers.IO) {
            appDb.rssReadRecordDao.migrateUnambiguousLinks()
            val days = prefs.getInt("expire", 0)
            rssCacheCutoff(days, System.currentTimeMillis())?.let { appDb.rssArticleDao.trimRead(it) }
        }
        if (old != null) {
            val added = enabled.filterNot { it.sourceUrl in old }
            if (added.isNotEmpty()) {
                message = "正在获取新订阅…"
                val failed = refreshSubscriptions(added)
                message = if (failed == 0) "新订阅已更新" else "$failed 个新订阅加载失败，可下拉重试"
            }
        }
    }
    if (tools) RssTools(sources, prefs, close = { tools = false }, done = { message = it })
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
    BackHandler(current != null) { selected = null }
    if (current != null) {
        states.SaveableStateProvider("feed:" + current.sourceUrl) {
            FeedPage(current, { selected = null }, openArticle)
        }
    } else PageFrame("RSS 订阅", back) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${sources.size} 个订阅 · ${counts.sumOf { it.unread }} 篇未读",
                Modifier.weight(1f), color = Jade, fontSize = 14.sp)
            if (working) InkRipple() else Bubble(R.drawable.ic_refresh_black_24dp, "刷新全部订阅") { refresh() }
            Bubble(R.drawable.ic_more, "订阅管理") { tools = true }
            Bubble(R.drawable.ic_add, "添加订阅") { editing = RssSource() }
        }
        Spacer(Modifier.height(12.dp))
        PersonalTabs(listOf("订阅源", "全部", "未读", "收藏"), tab, { tab = it }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        val pull = rememberPullToRefreshState()
        states.SaveableStateProvider(tab) {
            var query by rememberSaveable { mutableStateOf("") }
            val state = rememberLazyListState()
            SourceSearchField(query, if (tab == 0) "搜索名称、分组或网址" else "搜索文章标题") {
                query = it
                state.requestScrollToItem(0)
            }
            if (message.isNotEmpty() && !working) Text(message, Modifier.padding(top = 8.dp), color = Jade, fontSize = 13.sp)
            Box(Modifier.fillMaxSize().pullToRefresh(isRefreshing = working, state = pull,
                enabled = tab != 3, onRefresh = ::refresh)) {
                if (tab == 0) {
                    SubscriptionList(sources, totals, state, query.trim(), edit = { editing = it },
                        remove = { removing = it }, reorder = { order ->
                            scope.launch(Dispatchers.IO) {
                                appDb.runInTransaction { order.forEachIndexed { i, row -> dao.setOrder(row.sourceUrl, i) } }
                            }
                        }) { source ->
                        when {
                            !source.enabled -> editing = source
                            source.singleUrl -> openArticle(RssArticle(origin = source.sourceUrl,
                                link = source.sourceUrl, title = source.sourceName))
                            else -> selected = source.sourceUrl
                        }
                    }
                } else {
                    val rows = if (tab == 3) remember(stars) { stars.map { it.toRssArticle() } } else {
                        val timeline by remember { appDb.rssArticleDao.timeline().map { RssSnapshot(it) } }
                            .collectAsStateWithLifecycle(RssSnapshot(emptyList()))
                        timeline.rows
                    }
                    val visible = rows.filter { (tab != 2 || !it.read) && it.title.contains(query.trim(), true) }
                    ArticleList(visible, state, openArticle) {
                        if (visible.isEmpty() && !working) item {
                            when {
                                query.isNotBlank() -> RssNotice("没有匹配的文章")
                                tab == 3 -> RssNotice("在文章中点收藏，即可在这里重读")
                                tab == 2 && counts.isEmpty() -> RssNotice("尚未获取文章", "刷新全部", ::refresh)
                                tab == 2 -> RssNotice("暂时没有未读文章")
                                else -> RssNotice("刷新订阅，看看最近的文章", "刷新全部", ::refresh)
                            }
                        }
                    }
                }
                if (pull.distanceFraction > 0f && !working) InkRipple(Modifier.align(Alignment.TopCenter).size(28.dp),
                    pull.distanceFraction.coerceAtMost(1f))
            }
        }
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
            // New articles always open in water-ink reading. Both system Back and
            // the reader toolbar return from web mode before closing the article.
            var webMode by remember(from, href) { mutableStateOf(false) }
            Dialog(onDismissRequest = { if (webMode) webMode = false else link = null },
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
                             state: LazyListState, query: String, edit: (RssSource) -> Unit,
                             remove: (RssSource) -> Unit, reorder: (List<RssSource>) -> Unit,
                             open: (RssSource) -> Unit) {
    var group by rememberSaveable { mutableStateOf("") }
    val groups = sources.map { it.sourceGroup.orEmpty().ifBlank { "未分组" } }.distinct()
    var order by remember(sources.map { it.sourceUrl }) { mutableStateOf(sources.map { it.sourceUrl }) }
    val indexByUrl = sources.associateBy { it.sourceUrl }
    val visible = order.mapNotNull(indexByUrl::get).filter {
        (group !in groups || group == it.sourceGroup.orEmpty().ifBlank { "未分组" }) &&
            (it.getDisplayNameGroup().contains(query, true) || it.sourceUrl.contains(query, true))
    }
    val latest by rememberUpdatedState(visible)
    Column {
        if (groups.size > 1) Row(Modifier.horizontalScroll(rememberScrollState())) {
            (listOf("") + groups).forEach { label ->
                TextButton({ group = label; state.requestScrollToItem(0) }) {
                    Text(label.ifBlank { "全部分组" }, color = if (group == label) Jade else Ink.copy(.65f))
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), state,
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
                            onLongClickLabel = "编辑订阅", onLongClick = { edit(source) })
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
                            else IconButton({ edit(source) }) { Icon(painterResource(R.drawable.ic_more), "管理订阅", tint = Ink) }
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

@Composable
private fun FeedPage(source: RssSource, back: () -> Unit, open: (RssArticle) -> Unit) {
    val sortStates = rememberSaveableStateHolder()
    var categories by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(source) {
        categories = source.sortUrls().ifEmpty { listOf("" to source.sourceUrl) }
    }
    PageFrame("订阅文章", back) {
        Text(source.sourceName, color = Ink, fontWeight = FontWeight.Bold, fontSize = 20.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (categories.isEmpty()) {
            InkRipple()
            return@PageFrame
        }
        if (categories.size > 1) Row(Modifier.horizontalScroll(rememberScrollState())) {
            categories.forEachIndexed { i, category ->
                TextButton({ index = i }) { Text(category.first.ifBlank { "全部" }, color = if (index == i) Jade else Ink) }
            }
        }
        val (sort, url) = categories.getOrElse(index) { categories.first() }
        sortStates.SaveableStateProvider(sort + "\n" + url) {
            val snapshot by remember { appDb.rssArticleDao.flowByOriginSort(source.sourceUrl, sort)
                .map { RssSnapshot(it) } }.collectAsStateWithLifecycle(RssSnapshot(emptyList()))
            val articles = snapshot.rows
            val state = rememberLazyListState()
            var request by remember { mutableStateOf<FeedRequest?>(null) }
            var visited by rememberSaveable { mutableStateOf(false) }
            var next by rememberSaveable { mutableStateOf<String?>(null) }
            var loading by remember { mutableStateOf(true) }
            var error by remember { mutableStateOf(false) }
            var lastPage by rememberSaveable { mutableIntStateOf(1) }
            LaunchedEffect(request) {
                if (request == null && visited) { loading = false; return@LaunchedEffect }
                val task = request ?: FeedRequest(url, 1)
                loading = true
                error = false
                try {
                    next = withContext(Dispatchers.IO) { refreshFeed(source, sort, task) }
                    visited = true
                    lastPage = task.page
                    if (request != null && task.page == 1) state.scrollToItem(0)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    error = true
                } finally { loading = false }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${articles.size} 篇 · ${articles.count { !it.read }} 篇未读", Modifier.weight(1f), color = Jade)
                if (loading) InkRipple()
                else Bubble(R.drawable.ic_refresh_black_24dp, "刷新文章") {
                    request = FeedRequest(url, 1, (request?.revision ?: 0) + 1)
                }
            }
            ArticleList(articles, state, open) {
                if (error) item {
                    RssNotice(if (articles.isEmpty()) "加载失败，请检查网络、订阅地址或解析规则" else "加载失败，已保留已有文章",
                        "重试") { request = (request ?: FeedRequest(url, 1)).copy(revision = (request?.revision ?: 0) + 1) }
                } else if (!loading) next?.let { more ->
                    item { TextButton({ request = FeedRequest(more, lastPage + 1) }, Modifier.fillMaxWidth()) {
                        Text("加载更多", color = Jade)
                    } }
                }
            }
        }
    }
}

@Composable
private fun ArticleList(articles: List<RssArticle>, state: LazyListState, open: (RssArticle) -> Unit,
                        footer: LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), state,
        contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(InkGlass.rowGap.dp)) {
        items(articles, key = { "${it.origin.length}:${it.origin}${it.link}" }) { article ->
            GlassPane(Modifier.fillMaxWidth(), InkGlass.rowRadius.dp, dark = isSystemInDarkTheme()) {
                Row(Modifier.fillMaxWidth().inkClick { open(article) }.padding(horizontal = InkGlass.rowInset.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!article.image.isNullOrBlank()) {
                        FeedImage(article.image, Modifier.size(56.dp))
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                    Text(article.title.ifBlank { article.link }, color = Ink.copy(if (article.read) .62f else 1f),
                        fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(if (article.read) "已读" else null, article.pubDate,
                        article.origin.toHttpUrlOrNull()?.host).joinToString(" · "),
                        Modifier.padding(top = 4.dp), color = if (article.read) Ink.copy(.6f) else Jade, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        footer()
    }
}
