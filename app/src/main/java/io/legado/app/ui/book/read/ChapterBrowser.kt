package io.legado.app.ui.book.read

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
import androidx.compose.ui.window.*
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookChapter
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.model.ReadBook
import io.legado.app.ui.main.InkPanel
import io.legado.app.ui.main.LakeArt
import kotlinx.coroutines.*

@Composable
internal fun ChapterBrowser(state: Position, dismiss: () -> Unit, manage: () -> Unit,
    targetBook: io.legado.app.data.entities.Book? = ReadBook.book,
    bookmarks: Boolean = false, latest: Boolean = false, select: (Int, Int?) -> Unit) {
    val book = targetBook ?: return
    val showWords = remember { AppConfig.tocCountWords }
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
    val rows = remember(chapters, reverse, query) {
        val filtered = chapters.orEmpty().filter { it.title.contains(query, true) }
        if (reverse) filtered.asReversed() else filtered
    }
    val active = remember(rows, state.index) { rows.indexOfFirst { it.index == state.index } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val target = (active - 3).coerceAtLeast(0)
    LaunchedEffect(chapters, reverse, query) {
        if (rows.isNotEmpty()) {
            list.scrollToItem(if (showLatest) rows.lastIndex else if (query.isEmpty()) target else 0)
            showLatest = false
        }
    }
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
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
                        IconButton(manage) {
                            Icon(painterResource(R.drawable.ic_more), "目录管理", Modifier.size(22.dp))
                        }
                    }
                }
                Row(Modifier.padding(start = 8.dp, top = 18.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(book.name, Modifier.weight(1f, false), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (tab == 0) "   共 ${chapters?.size ?: state.count} 章" else "   共 ${marks.size} 条", fontSize = 14.sp)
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
                        if (matches.isEmpty()) Text("暂无书签", Modifier.align(Alignment.Center))
                        LazyColumn {
                            items(if (reverse) matches.asReversed() else matches) { mark ->
                                Column(Modifier.fillMaxWidth().clickable {
                                    select(mark.chapterIndex, mark.chapterPos)
                                }.padding(16.dp)) {
                                    Text(mark.chapterName, color = jade)
                                    Text(mark.content.ifBlank { mark.bookText }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    } else if (chapters == null) LinearProgressIndicator(Modifier.align(Alignment.Center))
                    else if (rows.isEmpty()) Text("暂无匹配章节", Modifier.align(Alignment.Center))
                    else LazyColumn(state = list) {
                        items(rows, key = { it.index }) { chapter ->
                            val chosen = chapter.index == state.index
                            val cached = book.isLocal || chapter.isVolume || chapter.getFileName() in cache
                            Row(Modifier.fillMaxWidth().background(if (chosen) jade.copy(.14f) else Color.Transparent)
                                .clickable { select(chapter.index, null) }.heightIn(min = 51.dp)
                                .padding(end = 15.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(4.dp).height(27.dp).background(if (chosen) jade else Color.Transparent, CircleShape))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(chapter.title, Modifier.weight(1f).padding(end = 10.dp),
                                            color = if (chosen) jade else ink, fontSize = 16.sp,
                                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (chosen) Text("在读", Modifier.background(jade, CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 12.sp, color = paper)
                                        else Icon(painterResource(if (cached) R.drawable.ic_check else R.drawable.ic_outline_cloud_24),
                                            if (cached) "已缓存" else "未缓存", Modifier.size(18.dp), tint = ink.copy(.44f))
                                    }
                                    if (!chapter.isVolume) {
                                        val words = if (showWords) chapter.wordCount.orEmpty().trim() else ""
                                        // 书源可能将分卷与发布时间合并在 tag 中，保留原始格式。
                                        val tag = chapter.tag.orEmpty().trim()
                                        if (words.isNotEmpty() || tag.isNotEmpty()) {
                                            Text(buildAnnotatedString {
                                                withStyle(SpanStyle(color = jade)) { append(words) }
                                                if (words.isNotEmpty() && tag.isNotEmpty()) append("  ·  ")
                                                append(tag)
                                            }, Modifier.padding(top = 4.dp), fontSize = 12.sp, lineHeight = 17.sp,
                                                color = ink.copy(.69f))
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = jade.copy(.1f))
                        }
                    }
                }
                if (tab == 0) InkPanel(state.night, Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(7.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ scope.launch { list.scrollToItem(0) } }) { Text("↑ 顶部") }
                        TextButton({
                            query = ""
                            search = false
                            scope.launch { list.scrollToItem(target) }
                        }, Modifier.background(jade.copy(.12f), CircleShape)) { Text("定位当前章") }
                        TextButton({ scope.launch { list.scrollToItem(rows.lastIndex.coerceAtLeast(0)) } }) { Text("↓ 底部") }
                    }
                }
            }
        }
    }
}
