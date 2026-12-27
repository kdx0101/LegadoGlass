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
import io.legado.app.utils.startActivityForBook
import java.text.Collator
import java.util.Locale

internal val GridPaper = Color(0xfff4f8f7)
private val sorts = listOf("更新排序","最近阅读","未读数量","书名排序")
private val gridTeal @Composable get() = if (isSystemInDarkTheme()) Jade else Color(0xff448a89)
internal fun List<ShelfEntry>.sortedForShelf(order: Int): List<ShelfEntry> = when (order) {
    1 -> sortedByDescending { it.book.durChapterTime }
    2 -> sortedByDescending { it.unread }
    3 -> {
        val collator = Collator.getInstance(Locale.CHINA)
        sortedWith { a,b -> collator.compare(a.book.name,b.book.name) }
    }
    else -> sortedByDescending { it.book.latestChapterTime }
}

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
    Column(modifier) {
        ShelfCover(entry, Modifier.fillMaxWidth(),current = current)
        ShelfTitle(book.name, (14.5f - LocalShelf.current[ShelfOption.Columns]).sp, 19.sp, Modifier.fillMaxWidth().padding(top = 7.dp), grid = true)
        if (!LocalShelf.current.show(ShelfOption.Progress)) return@Column
        ReadTrack(entry,Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp))
        val read = entry.read
        Text(if (read == 0) "待读" else "第${read}章 · ${entry.percent}",
            Modifier.padding(top = 2.dp),color = if (current) Jade else Ink.copy(.76f),fontSize = 12.sp,
            lineHeight = 15.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RecentCard(entry: ShelfEntry, open: () -> Unit) {
    val book = entry.book
    val read = entry.read
    val chapter = book.durChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) } ?: "第${read}章"
    GlassPane(Modifier.fillMaxWidth(),19.dp,dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button,onClick = open)
            .padding(horizontal = 14.dp,vertical = 9.dp),verticalAlignment = Alignment.CenterVertically) {
            Jacket(book.name,book.author,book.getDisplayCover(),book.origin,Modifier.width(58.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp),verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (read > 0) "最近阅读" else "待读",color = Jade,fontSize = 12.sp,lineHeight = 16.sp)
                ShelfTitle(book.name, 16.sp, 21.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (LocalShelf.current.show(ShelfOption.Progress) && read > 0) Text(chapter,Modifier.weight(1f,fill = false),color = Ink.copy(.78f),
                        fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    if (LocalShelf.current.show(ShelfOption.Unread)) Text((if (LocalShelf.current.show(ShelfOption.Progress) && read > 0) " · " else "") + if (book.totalChapterNum > 0) "${entry.unread}章未读" else "暂无目录",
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
internal fun ChapterUpdateBadge(count: Int, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val fill = if (dark) Color(0xff194a4b) else Color(0xffdbf1ed)
    val ink = if (dark) Color(0xffbaf9ee) else Color(0xff155957)
    Text("更新 +$count", modifier
        .clearAndSetSemantics { contentDescription = "新增 $count 章" }
        .background(fill.copy(.97f),CircleShape)
        .border(.7.dp,ink.copy(.10f),CircleShape)
        .padding(horizontal = 7.dp,vertical = 3.dp),
        fontSize = 11.sp,lineHeight = 15.sp,fontWeight = FontWeight.SemiBold,
        color = ink,maxLines = 1,style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
}

@Composable
internal fun ShelfSummary(entries: List<ShelfEntry>) {
    val style = LocalShelf.current
    if (!style.show(ShelfOption.Summary)) return
    val updates = entries.count { it.hasUpdates }
    Text("共 ${entries.size} 本" + (if (style.show(ShelfOption.Unread)) " · ${entries.count { it.unread > 0 }} 本有未读" else "") +
        if (updates > 0 && style.show(ShelfOption.Updates)) " · $updates 本有更新" else "",
        Modifier.padding(start = 23.dp), color = Ink,fontSize = 14.sp,lineHeight = 19.sp)
}

@Composable
internal fun ShelfHeader(host: MainActivity, entries: List<ShelfEntry>, recent: ShelfEntry, top: Dp,
                        filter: Int, choose: (Int) -> Unit, order: Int, sort: (Int) -> Unit) {
    Box(Modifier.padding(top = top + 58.dp)) { ShelfSummary(entries) }
    Column(Modifier.fillMaxWidth().padding(top = top + 150.dp)) {
        if (LocalShelf.current.show(ShelfOption.Recent)) Box(Modifier.padding(horizontal = 14.dp)) {
            RecentCard(recent) { host.startActivityForBook(recent.book) }
        }
        if (LocalShelf.current.show(ShelfOption.Filters)) ShelfControls(entries.size,filter,choose,order,sort)
    }
}

@Composable
internal fun ShelfControls(count: Int, filter: Int, choose: (Int) -> Unit, order: Int, sort: (Int) -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    var sorting by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp),verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("全部 $count","有未读","连载中","完结").forEachIndexed { i, name ->
                    val selected = filter == i
                    Box(Modifier.heightIn(min = 44.dp).selectable(selected,role = Role.Tab) { if (!selected) view.inkTick(); choose(i) },
                        contentAlignment = Alignment.Center) {
                        Text(name,Modifier.background(if (selected) Jade else gridTeal.copy(.065f),CircleShape)
                            .padding(horizontal = 9.dp,vertical = 4.dp),fontSize = 13.sp,lineHeight = 17.sp,
                            color = if (selected) Paper else Jade,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
            Row(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { sorting = true }.padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(listOf("更新","最近","未读","书名")[order],color = Ink.copy(.68f),fontSize = 13.sp)
                Icon(painterResource(R.drawable.ic_arrow_drop_down),"排序",Modifier.size(18.dp),tint = Ink.copy(.65f))
            }
        }
    }
    if (sorting) InkSheet({ sorting = false }) {
        Text("书架排序",Modifier.padding(horizontal = 22.dp,vertical = 10.dp),
            fontSize = 19.sp,fontWeight = FontWeight.Bold,color = Ink)
        sorts.forEachIndexed { i, name ->
            Row(Modifier.fillMaxWidth().selectable(i == order,role = Role.RadioButton) {
                if (i != order) view.inkTick()
                sort(i)
                sorting = false
            }.padding(horizontal = 22.dp,vertical = 14.dp),verticalAlignment = Alignment.CenterVertically) {
                Text(name,Modifier.weight(1f),color = if (i == order) Jade else Ink,fontSize = 16.sp)
                InkCheck(i == order)
            }
        }
    }
}
