package io.legado.app.ui.book.read

import io.legado.app.ui.main.InkStatus

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import io.legado.app.data.entities.Bookmark
import io.legado.app.help.book.isLocalTxt
import io.legado.app.help.book.ContentProcessor
import io.legado.app.ui.main.InkConfirm
import io.legado.app.ui.main.InkSheet
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookChapter
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import io.legado.app.model.ReadBook
import io.legado.app.ui.main.InkPanel
import io.legado.app.ui.main.LakeArt
import kotlinx.coroutines.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterBrowser(state: Position, dismiss: () -> Unit, edit: (Bookmark) -> Unit,
    export: (Int) -> Unit, tocRule: () -> Unit, split: () -> Unit, log: () -> Unit,
    targetBook: io.legado.app.data.entities.Book? = ReadBook.book,
    bookmarks: Boolean = false, latest: Boolean = false, select: (Int, Int?) -> Unit) {
    val book = targetBook ?: return
    var showWords by remember { mutableStateOf(AppConfig.tocCountWords) }
    var replace by remember { mutableStateOf(AppConfig.tocUiUseReplace) }
    var menu by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Bookmark?>(null) }
    val ink = LocalContentColor.current
    val jade = MaterialTheme.colorScheme.primary
    val paper = if (state.night) Color(0xff102021) else Color(0xfff4f8f7)
    val card = if (state.night) Color(0xff192e30) else Color.White.copy(.91f)
    var tab by remember { mutableIntStateOf(if (bookmarks) 1 else 0) }
    var showLatest by remember { mutableStateOf(latest) }
    var reverse by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val chapters by produceState<List<BookChapter>?>(null, state.url, state.count) {
        value = withContext(Dispatchers.IO) { appDb.bookChapterDao.getChapterList(state.url) }
    }
    val cache by produceState(emptySet<String>(), state.url) {
        if (!book.isLocal) value = withContext(Dispatchers.IO) { BookHelp.getChapterFiles(book) }
    }
    val marks by remember(book.name, book.author) {
        appDb.bookmarkDao.flowByBook(book.name, book.author)
    }.collectAsState(initial = emptyList())
    val titles by produceState(emptyMap<Int, String>(), chapters, replace) {
        val source = chapters ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val rules = if (replace && book.getUseReplaceRule())
                ContentProcessor.get(book.name, book.origin).getTitleReplaceRules() else null
            source.associate { it.index to it.getDisplayTitle(rules, rules != null) }
        }
    }
    val groups = remember(chapters) { groupCatalogue(chapters.orEmpty()) { it.isVolume } }
    val volumeSizes = remember(groups) { groups.mapNotNull { group ->
        group.header?.let { it.url to group.chapters.size }
    }.toMap() }
    val activeVolume = remember(groups, state.index) {
        groups.firstOrNull { it.header?.index == state.index || it.chapters.any { ch -> ch.index == state.index } }?.header?.url
    }
    val latestVolume = groups.lastOrNull()?.header?.url
    val volumeKey = "catalogueExpanded:${book.bookUrl}"
    var savedExpanded by remember(book.bookUrl) {
        mutableStateOf(LocalConfig.getStringSet(volumeKey, null)?.toSet().orEmpty())
    }
    var initialized by remember(book.bookUrl) { mutableStateOf(false) }
    val mandatory = setOfNotNull(activeVolume, if (showLatest) latestVolume else null)
    val expanded = if (initialized) savedExpanded else savedExpanded + mandatory
    fun setExpanded(value: Set<String>) {
        savedExpanded = value
        LocalConfig.edit().putStringSet(volumeKey, value).apply()
    }
    LaunchedEffect(chapters, state.index) {
        if (chapters != null) {
            setExpanded((savedExpanded intersect volumeSizes.keys) + mandatory)
            initialized = true
        }
    }
    fun toggleVolume(volume: String) {
        setExpanded(if (volume in expanded) expanded - volume else expanded + volume)
    }
    val visits by remember(book.bookUrl) {
        appDb.readRecordDao.chapterVisitsForBook(book.bookUrl)
    }.collectAsState(initial = emptyList())
    val visitTimes = remember(visits) { visits.associate { it.chapterUrl to it.lastRead } }
    val timeFormat = remember { DateTimeFormatter.ofPattern("MM.dd HH:mm").withZone(ZoneId.systemDefault()) }
    val rows = remember(groups, expanded, reverse, query, titles) {
        catalogueRows(groups, expanded, reverse, query.isNotBlank(), { it.url }) {
            (titles[it.index] ?: it.title).contains(query, true)
        }
    }
    val active = remember(rows, state.index) { rows.indexOfFirst { it.index == state.index } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val volumes = remember(rows) { rows.indices.filter { rows[it].isVolume } }
    val pinned by remember(rows, list) { derivedStateOf {
        volumes.lastOrNull { it < list.firstVisibleItemIndex }?.let { rows[it] }
    } }
    val target = (active - 3).coerceAtLeast(0)
    var jumpToCurrent by remember { mutableStateOf(false) }
    var jumpToBottom by remember { mutableStateOf(false) }
    LaunchedEffect(chapters, reverse, query, tab) {
        if (tab == 0 && rows.isNotEmpty()) {
            val latestIndex = chapters?.lastOrNull()?.index
            val latestRow = rows.indexOfFirst { it.index == latestIndex }
            list.scrollToItem(if (showLatest && latestRow >= 0) latestRow else if (query.isEmpty()) target else 0)
            showLatest = false
        }
    }
    LaunchedEffect(jumpToCurrent, active, query) {
        if (jumpToCurrent && query.isEmpty() && active >= 0) {
            list.scrollToItem(target)
            jumpToCurrent = false
        }
    }
    LaunchedEffect(jumpToBottom, rows, query) {
        if (jumpToBottom && query.isEmpty()) {
            val index = chapters?.lastOrNull()?.index
            val lastRow = rows.indexOfFirst { it.index == index }
            if (lastRow >= 0) {
                list.scrollToItem(rows.lastIndex)
                jumpToBottom = false
            }
        }
    }
    pending?.let { mark ->
        InkConfirm("删除书签？", mark.chapterName, "删除", { pending = null }) {
            pending = null
            scope.launch(Dispatchers.IO) { appDb.bookmarkDao.delete(mark) }
        }
    }
    if (menu) InkSheet({ menu = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            @Composable
            fun Option(title: String, action: () -> Unit) {
                Text(title, Modifier.fillMaxWidth().clickable { menu = false; action() }.padding(16.dp), color = ink)
            }
            if (tab == 0) {
                if (volumeSizes.isNotEmpty()) {
                    Option("展开全部分卷") { setExpanded(volumeSizes.keys) }
                    Option("折叠全部分卷") { setExpanded(emptySet()) }
                }
                Option(if (showWords) "隐藏章节字数" else "显示章节字数") {
                    showWords = !showWords
                    AppConfig.tocCountWords = showWords
                }
                Option(if (replace) "关闭标题替换" else "启用标题替换") {
                    replace = !replace
                    AppConfig.tocUiUseReplace = replace
                }
                if (book.isLocalTxt) {
                    Option("目录规则", tocRule)
                    Option(if (book.getSplitLongChapter()) "取消拆分长章节" else "拆分长章节", split)
                }
                Option("查看日志", log)
            } else {
                Option("导出书签 · JSON") { export(1) }
                Option("导出书签 · Markdown") { export(2) }
            }
        }
    }
    Box {
        Box(Modifier.fillMaxSize().background(paper)) {
            LakeArt(Modifier.fillMaxWidth().height(235.dp).alpha(if (state.night) .88f else .82f), grid = true)
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(dismiss, Modifier.background(card, CircleShape)) {
                        Icon(painterResource(R.drawable.ic_arrow_right), "返回", Modifier.size(26.dp).rotate(180f))
                    }
                    ReaderTabs(listOf("目录", "书签"), tab, Modifier.weight(1f).padding(horizontal = 12.dp)
                        .background(card, CircleShape)) { tab = it; query = "" }
                    Row(Modifier.background(card, CircleShape)) {
                        IconButton({ search = !search; query = "" }) {
                            Icon(painterResource(R.drawable.ic_search), "搜索", Modifier.size(21.dp))
                        }
                        IconButton({ menu = true }) {
                            Icon(painterResource(R.drawable.ic_more), if (tab == 0) "目录管理" else "书签管理", Modifier.size(22.dp))
                        }
                    }
                }
                Row(Modifier.padding(start = 8.dp, top = 18.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(book.name, Modifier.weight(1f, false), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (tab == 0) "   共 ${chapters?.count { !it.isVolume } ?: state.count} 章" else "   共 ${marks.size} 条", fontSize = 14.sp)
                }
                if (search) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().background(card, CircleShape),
                    singleLine = true, placeholder = { Text(if (tab == 0) "搜索章节" else "搜索书签") }, shape = CircleShape)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (tab == 0) "章节列表" else "我的书签", Modifier.weight(1f).padding(start = 8.dp),
                        fontSize = 16.sp, color = jade)
                    TextButton({ reverse = !reverse }) { Text(if (reverse) "↓  倒序" else "↑  正序") }
                }
                val shape = RoundedCornerShape(24.dp)
                Box(Modifier.fillMaxWidth().weight(1f).shadow(5.dp, shape).background(card).clip(shape)) {
                    if (tab == 1) {
                        val matches = marks.filter { it.chapterName.contains(query) || it.content.contains(query) || it.bookText.contains(query) }
                        if (matches.isEmpty()) Box(Modifier.align(Alignment.Center).padding(18.dp)) {
                            InkStatus(if (query.isBlank()) "还没有书签，点阅读页顶部的书签即可添加" else "没有匹配的书签")
                        }
                        LazyColumn {
                            items(if (reverse) matches.asReversed() else matches, key = { it.time }) { mark ->
                                BookmarkRow(mark, { select(mark.chapterIndex, mark.chapterPos) },
                                    { edit(mark) }, { pending = mark })
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = jade.copy(.1f))
                            }
                        }
                    } else if (chapters == null) Box(Modifier.align(Alignment.Center).padding(18.dp)) {
                        InkStatus("正在加载目录", loading = true)
                    } else if (rows.isEmpty()) Box(Modifier.align(Alignment.Center).padding(18.dp)) {
                        InkStatus(if (query.isBlank()) "暂无章节" else "暂无匹配章节")
                    }
                    else Column {
                    if (!reverse && query.isBlank()) pinned?.let { volume ->
                        Text(titles[volume.index] ?: volume.title, Modifier.fillMaxWidth().background(jade.copy(.08f))
                            .clickable { toggleVolume(volume.url) }
                            .padding(horizontal = 16.dp, vertical = 9.dp), color = jade, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    LazyColumn(state = list) {
                        items(rows, key = { it.index }) { chapter ->
                            val chosen = chapter.index == state.index
                            val cached = book.isLocal || chapter.isVolume || chapter.getFileName() in cache
                            Row(Modifier.fillMaxWidth().background(if (chosen) jade.copy(.14f) else if (chapter.isVolume) jade.copy(.055f) else Color.Transparent)
                                .then(if (chapter.isVolume && query.isBlank()) Modifier.combinedClickable(
                                    onClick = { toggleVolume(chapter.url) },
                                    onLongClickLabel = "阅读卷标题",
                                    onLongClick = { select(chapter.index, null) }
                                ) else Modifier.clickable { select(chapter.index, null) })
                                .heightIn(min = 51.dp)
                                .padding(end = 15.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(4.dp).height(27.dp).background(if (chosen) jade else Color.Transparent, CircleShape))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    val title = titles[chapter.index] ?: chapter.title
                                    Text(buildAnnotatedString {
                                        append(title)
                                        if (query.isNotBlank()) {
                                            val start = title.indexOf(query, ignoreCase = true)
                                            if (start >= 0) addStyle(SpanStyle(color = jade, background = jade.copy(.15f), fontWeight = FontWeight.Bold), start, start + query.length)
                                        }
                                    }, Modifier.padding(end = 10.dp),
                                        color = if (chosen) jade else ink, fontSize = 16.sp,
                                        fontWeight = if (chosen || chapter.isVolume) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (chapter.isVolume) {
                                        val size = volumeSizes[chapter.url] ?: 0
                                        Text("$size 章" + if (activeVolume == chapter.url) "  ·  当前卷" else "",
                                            fontSize = 12.sp, color = jade.copy(.75f), modifier = Modifier.padding(top = 3.dp))
                                    } else {
                                        val words = if (showWords) chapter.wordCount.orEmpty().trim() else ""
                                        // 书源可能将分卷与发布时间合并在 tag 中，保留原始格式。
                                        val tag = chapter.tag.orEmpty().trim()
                                        val lastRead = visitTimes[chapter.url]?.takeIf { it > 0 }?.let {
                                            timeFormat.format(Instant.ofEpochMilli(it))
                                        }
                                        if (words.isNotEmpty() || tag.isNotEmpty() || lastRead != null) {
                                            Text(buildAnnotatedString {
                                                withStyle(SpanStyle(color = jade)) { append(words) }
                                                if (words.isNotEmpty() && tag.isNotEmpty()) append("  ·  ")
                                                append(tag)
                                                if (lastRead != null) {
                                                    if (words.isNotEmpty() || tag.isNotEmpty()) append("  ·  ")
                                                    withStyle(SpanStyle(color = jade)) { append("读过 $lastRead") }
                                                }
                                            }, Modifier.padding(top = 4.dp), fontSize = 12.sp, lineHeight = 17.sp,
                                                color = ink.copy(.69f))
                                        }
                                    }
                                }
                                if (chapter.isVolume && query.isBlank()) {
                                    Icon(painterResource(R.drawable.ic_arrow_down),
                                        if (chapter.url in expanded) "折叠分卷" else "展开分卷",
                                        Modifier.size(21.dp).rotate(if (chapter.url in expanded) 180f else 0f), tint = jade)
                                } else if (chosen) {
                                    Box(Modifier.background(jade, CircleShape).heightIn(min = 26.dp)
                                        .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                                        Text("在读", fontSize = 12.sp, lineHeight = 16.sp, color = paper)
                                    }
                                } else Icon(painterResource(if (cached) R.drawable.ic_check else R.drawable.ic_outline_cloud_24),
                                    if (cached) "已缓存" else "未缓存", Modifier.size(18.dp), tint = ink.copy(.44f))
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = jade.copy(.1f))
                        }
                    }
                    }
                }
                if (tab == 0) InkPanel(state.night, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp)) {
                        if (rows.size > 40) {
                            var dragging by remember(rows) { mutableStateOf<Int?>(null) }
                            val position = (dragging ?: list.firstVisibleItemIndex).coerceIn(rows.indices)
                            val chapter = rows[position]
                            if (dragging != null) Text(titles[chapter.index] ?: chapter.title,
                                Modifier.padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = jade, fontSize = 13.sp)
                            InkSlider(position.toFloat(), rows.lastIndex, Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                change = { dragging = (it + .5f).toInt().coerceIn(rows.indices) }) {
                                val at = dragging
                                dragging = null
                                if (at != null) scope.launch { list.scrollToItem(at) }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ scope.launch { list.scrollToItem(0) } }) {
                                Icon(painterResource(R.drawable.ic_arrow_down), "定位顶部", Modifier.size(21.dp).rotate(180f), tint = jade)
                            }
                            TextButton({
                                search = false
                                query = ""
                                activeVolume?.let { setExpanded(expanded + it) }
                                jumpToCurrent = true
                            }, Modifier.background(jade.copy(.12f), CircleShape)) { Text("定位当前章") }
                            IconButton({
                                if (reverse) scope.launch { list.scrollToItem(rows.lastIndex.coerceAtLeast(0)) }
                                else {
                                    search = false
                                    query = ""
                                    latestVolume?.let { setExpanded(expanded + it) }
                                    jumpToBottom = true
                                }
                            }) {
                                Icon(painterResource(R.drawable.ic_arrow_down), "定位底部", Modifier.size(21.dp), tint = jade)
                            }
                        }
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun BookmarkRow(mark: Bookmark, select: () -> Unit, edit: () -> Unit, remove: () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) remove()
        false
    })
    SwipeToDismissBox(state, enableDismissFromStartToEnd = false, backgroundContent = {
        if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error.copy(alpha = .12f)).padding(end = 18.dp),
                contentAlignment = Alignment.CenterEnd) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        }
    }) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(alpha = .045f))
            .combinedClickable(onClick = select, onLongClick = edit, onLongClickLabel = "编辑书签").heightIn(min = 52.dp)
            .padding(horizontal = io.legado.app.ui.main.InkGlass.rowInset.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
            Text(mark.chapterName, color = MaterialTheme.colorScheme.primary, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val preview = mark.content.takeUnless { it.isBlank() || it == "书摘" } ?: mark.bookText
            if (preview.isNotBlank()) Text(preview, color = LocalContentColor.current.copy(alpha = .76f),
                fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
