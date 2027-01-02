package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook

internal val GridPaper get() = if (io.legado.app.help.config.AppConfig.isEInkMode) Color.White else Color(InkPalette.paper)
private val sorts = listOf("更新排序","最近阅读","未读数量","书名排序","手动排序","阅读或更新")
internal fun shelfSortLabel(order: Int) = sorts.getOrElse(order) { sorts.first() }
private val gridTeal @Composable get() = if (io.legado.app.help.config.AppConfig.isEInkMode) Color.Black else Jade
@Composable
internal fun ReadTrack(entry: ShelfEntry, modifier: Modifier) {
    val progress = entry.progress
    val tint = gridTeal
    Box(modifier.clip(CircleShape).background(tint.copy(.125f)).progressSemantics(progress)) {
        if (progress > 0f) Spacer(Modifier.widthIn(min = 5.dp).fillMaxWidth(progress)
            .fillMaxHeight().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
                listOf(tint.copy(.72f), tint)), CircleShape))
    }
}

@Composable
internal fun ShelfTitle(name: String, size: TextUnit, line: TextUnit, modifier: Modifier = Modifier,
                        grid: Boolean = false) {
    if (grid && LocalShelf.current[ShelfOption.Lines] == 0) {
        Text(name,modifier,color = Ink,fontSize = size,lineHeight = line,fontWeight = FontWeight.SemiBold,
            maxLines = 1,overflow = TextOverflow.Ellipsis)
        return
    }
    BoxWithConstraints(modifier) {
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val width = constraints.maxWidth
        val style = LocalTextStyle.current.copy(fontSize = size, lineHeight = line,
            fontWeight = if (grid) FontWeight.SemiBold else FontWeight.Bold, lineBreak = LineBreak.Heading)
        val (label, typography) = remember(name, width, style, measurer, grid) {
            val title = name.trim()
            val split = title.indices.filter { title[it] in "：:，,！!？?、" && it < title.lastIndex }
                .minByOrNull { kotlin.math.abs(title.length - 2 * (it + 1)) }
                ?: return@remember title to style
            val first = title.take(split + 1)
            val second = title.drop(split + 1).trimStart()
            // Preserve the two-line baseline and system font scaling even on a narrow grid.
            for (step in 0..(if (grid) 5 else 2)) {
                val candidate = style.copy(fontSize = (size.value - step * .5f).sp)
                fun fits(part: String) = measurer.measure(part, candidate, softWrap = false).size.width <= width
                if (step == 0 && fits(title)) break
                if (fits(first) && fits(second)) return@remember "$first\n$second" to candidate
            }
            title to style
        }
        Text(label, color = Ink, style = typography, minLines = if (grid) 2 else 1,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
    }
}

@Composable
internal fun GridBook(entry: ShelfEntry, current: Boolean, modifier: Modifier) {
    val book = entry.book
    val onlyCover = LocalShelf.current.show(ShelfOption.GridCoverOnly)
    Column(modifier) {
        ShelfCover(entry, Modifier.fillMaxWidth(),current = current, onlyCover = onlyCover)
        if (onlyCover) return@Column
        ShelfTitle(book.name, (14.5f - LocalShelf.current[ShelfOption.Columns]).sp, 19.sp, Modifier.fillMaxWidth().padding(top = 7.dp), grid = true)
        if (!LocalShelf.current.show(ShelfOption.Progress)) return@Column
        ReadTrack(entry,Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp))
        val read = entry.read
        if (LocalShelf.current[ShelfOption.Columns] == 2) return@Column
        Text(entry.endLabel ?: when {
            read == 0 -> "待读"
            LocalShelf.current[ShelfOption.Columns] == 1 -> entry.percent
            else -> "第${read}章 · ${entry.percent}"
        },
            Modifier.padding(top = 2.dp),color = if (current) Jade else Ink.copy(.76f),fontSize = 12.sp,
            lineHeight = 15.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RecentCard(entry: ShelfEntry, position: String, host: MainActivity, focus: (String) -> Unit, open: () -> Unit) {
    val tools = LocalShelfTools.current
    val book = entry.book
    val read = entry.read
    val chapter = book.durChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) } ?: "第${read}章"
    GlassPane(Modifier.fillMaxWidth(),19.dp,dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { tools.open(entry) },onClick = open)
            .padding(horizontal = 12.dp,vertical = 8.dp),verticalAlignment = Alignment.CenterVertically) {
            ShelfJacket(book,Modifier.width(50.dp).combinedClickable(onLongClick = { tools.open(entry) },onClick = {
                focus(book.bookUrl)
                host.startActivity<io.legado.app.ui.book.info.BookInfoActivity> {
                    putExtra("bookUrl",book.bookUrl); putExtra("name",book.name); putExtra("author",book.author)
                }
            }))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp),verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val last = book.durChapterTime.takeIf { it > 0 }?.let { android.text.format.DateUtils.getRelativeTimeSpanString(it) }
                Text(listOfNotNull(last?.toString() ?: "最近阅读", position.takeIf { it.isNotEmpty() }).joinToString(" · "),
                    color = Jade, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ShelfTitle(book.name, 16.sp, 21.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (LocalShelf.current.show(ShelfOption.Progress) && read > 0) Text(chapter,Modifier.weight(1f,fill = false).then(if (entry.supportsDirectory) Modifier.combinedClickable(onLongClick = { tools.open(entry) },onClick = { tools.toc(book) }) else Modifier),color = Ink.copy(.78f),
                        fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    if (LocalShelf.current.show(ShelfOption.Unread)) Text((if (LocalShelf.current.show(ShelfOption.Progress) && read > 0) " · " else "") + (entry.endLabel ?: if (book.totalChapterNum > 0) "${entry.unread}章未读" else "暂无目录"),
                        color = Ink.copy(.75f),fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1)
                }
                if (LocalShelf.current.show(ShelfOption.Progress)) Row(verticalAlignment = Alignment.CenterVertically) {
                    ReadTrack(entry,Modifier.weight(1f).height(5.dp))
                    Text(if (read == 0) "—" else entry.percent,Modifier.padding(start = 8.dp),
                        fontSize = 12.sp,color = Jade,lineHeight = 16.sp)
                }
            }
            Row(Modifier.background(gridTeal.copy(.18f),CircleShape)
                .padding(start = 11.dp,end = 11.dp,top = 10.dp,bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (read > 0) "继续阅读" else "开始阅读",fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,color = Jade)
            }
        }
    }
}

@Composable
internal fun ChapterUpdateBadge(count: Int, modifier: Modifier = Modifier, compact: Boolean = false) {
    val dark = isSystemInDarkTheme()
    val eink = io.legado.app.help.config.AppConfig.isEInkMode
    val fill = if (eink) Color.White else Color(mixInk(InkThemes.colors.paper, InkThemes.colors.accent, .10f))
    val ink = if (eink) Color.Black else Color(InkPalette.accent)
    Text(if (compact) (if (count > 999) "999+" else "+$count") else "更新 +$count", modifier
        .clearAndSetSemantics { contentDescription = "新增 $count 章" }
        .background(fill.copy(.97f),CircleShape)
        .border(.7.dp,ink.copy(if (eink) 1f else .10f),CircleShape)
        .padding(horizontal = if (compact) 4.dp else 7.dp,vertical = if (compact) 1.dp else 3.dp),
        fontSize = if (compact) 10.sp else 11.sp,lineHeight = 15.sp,fontWeight = FontWeight.SemiBold,
        color = ink,maxLines = 1,style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
}

@Composable
internal fun ShelfSummary(entries: List<ShelfEntry>) {
    val style = LocalShelf.current
    if (!style.show(ShelfOption.Summary)) return
    val tools = LocalShelfTools.current
    val failed = entries.count { it.failed }
    Text("共 ${entries.size} 本" + (if (style.show(ShelfOption.Unread)) " · ${entries.count { it.unread > 0 }} 本有未读" else "") +
        (if (failed > 0) " · $failed 本更新失败，点此查看" else ""),
        Modifier.padding(start = 23.dp,end = 12.dp).inkClick(true,tools.report), color = Ink,fontSize = 14.sp,lineHeight = 19.sp,maxLines = 2)
}

@Composable
internal fun ShelfHeader(host: MainActivity, entries: List<ShelfEntry>, recentBooks: List<ShelfEntry>,
                        filter: Int, visibleCount: Int, choose: (Int) -> Unit, focus: (String) -> Unit) {
    // This area scrolls away under the fixed shelf toolbar. Lay out only the sections
    // the user enabled rather than reserving blank space for hidden cards.
    Column(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 6.dp)) {
        if (LocalShelf.current.show(ShelfOption.Summary)) {
            ShelfSummary(entries)
            Spacer(Modifier.height(9.dp))
        }
        if (filter == 0 && recentBooks.isNotEmpty() && LocalShelf.current.show(ShelfOption.Recent)) Box(Modifier.padding(horizontal = 14.dp)) {
            key(recentBooks.first().book.bookUrl) {
                val pager = androidx.compose.foundation.pager.rememberPagerState { recentBooks.size }
                androidx.compose.foundation.pager.HorizontalPager(state = pager,pageSpacing = 10.dp) { i ->
                    val item = recentBooks[i]
                    RecentCard(item,if (recentBooks.size > 1) "${i+1}/${recentBooks.size}" else "",host,focus) {
                        focus(item.book.bookUrl)
                        host.startActivityForBook(item.book)
                    }
                }
            }
        }
        if (LocalShelf.current.show(ShelfOption.Filters)) {
            ShelfControls(entries,filter,choose)
            ShelfFilterSummary(filter, visibleCount) { choose(0) }
        }
    }
}

@Composable
internal fun ShelfFilterSummary(filter: Int, count: Int, clear: () -> Unit) {
    if (filter == 0) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("${shelfFilterLabel(filter)} · 符合条件 $count 本", Modifier.weight(1f),
            color = Ink.copy(.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(clear, Modifier.heightIn(min = 40.dp),
            contentPadding = PaddingValues(horizontal = 7.dp, vertical = 3.dp)) {
            Text("清除 ×", color = Jade, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun ShelfControls(entries: List<ShelfEntry>, filter: Int, choose: (Int) -> Unit) {
    val count = entries.size
    val allLabel = shelfAllFilterLabel(count, LocalShelf.current.show(ShelfOption.Summary))
    var advanced by remember { mutableStateOf(false) }
    if (advanced) AdvancedShelfFilter(filter,{ advanced = false },choose)
    val quick = listOf(0,16,1,2)
    val view = androidx.compose.ui.platform.LocalView.current
    Box(Modifier.padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp),verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f)) {
                Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(allLabel,"有更新 ${entries.count { it.hasUpdates }}","在读","待读").forEachIndexed { i, name ->
                    val selected = filter == quick[i]
                    Box(Modifier.heightIn(min = 44.dp).selectable(selected,role = Role.Tab) { if (!selected) view.inkTick(); choose(quick[i]) },
                        contentAlignment = Alignment.Center) {
                        Text(name,Modifier.background(if (selected) Jade else gridTeal.copy(.035f),CircleShape)
                            .padding(horizontal = 9.dp,vertical = 4.dp),fontSize = 13.sp,lineHeight = 17.sp,
                            color = if (selected) Paper else Jade,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
            }
            Text(if (filter in quick) "筛选 ▾" else "已筛选 ▾",Modifier.inkClick(true) { advanced = true }
                .padding(start = 7.dp,top = 12.dp,bottom = 12.dp),color = Jade,fontSize = 13.sp)
        }
    }
}

@Composable
internal fun ShelfSort(order: Int, sort: (Int) -> Unit, close: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    InkSheet(close) {
        Text("书架排序",Modifier.padding(horizontal = 22.dp,vertical = 10.dp),
            fontSize = 19.sp,fontWeight = FontWeight.Bold,color = Ink)
        sorts.forEachIndexed { i, name ->
            Row(Modifier.fillMaxWidth().selectable(i == order,role = Role.RadioButton) {
                if (i != order) view.inkTick()
                sort(i)
                close()
            }.padding(horizontal = 22.dp,vertical = 14.dp),verticalAlignment = Alignment.CenterVertically) {
                Text(name,Modifier.weight(1f),color = if (i == order) Jade else Ink,fontSize = 16.sp)
                InkCheck(i == order)
            }
        }
    }
}
