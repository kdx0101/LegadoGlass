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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.help.book.simulatedTotalChapterNum
import io.legado.app.utils.startActivityForBook
import java.text.Collator
import java.util.Locale

internal val GridPaper = Color(0xfff4f8f7)
private val sorts = listOf("更新排序","最近阅读","未读数量","书名排序")
private val gridTeal @Composable get() = if (isSystemInDarkTheme()) Jade else Color(0xff448a89)
internal val Book.progress get() = if (totalChapterNum <= 0) 0f else shelfReadCount().toFloat()/totalChapterNum
internal val Book.unread get() = (simulatedTotalChapterNum() - shelfReadCount()).coerceAtLeast(0)

internal fun List<Book>.sortedForGrid(order: Int): List<Book> = when (order) {
    1 -> sortedByDescending { it.durChapterTime }
    2 -> sortedByDescending { it.unread }
    3 -> {
        val collator = Collator.getInstance(Locale.CHINA)
        sortedWith { a,b -> collator.compare(a.name,b.name) }
    }
    else -> sortedByDescending { it.latestChapterTime }
}

@Composable
private fun ReadTrack(book: Book, modifier: Modifier) {
    val progress = book.progress
    val tint = gridTeal
    Box(modifier.clip(CircleShape).background(tint.copy(.16f)).progressSemantics(progress)) {
        if (progress > 0f) Spacer(Modifier.widthIn(min = 5.dp).fillMaxWidth(progress)
            .fillMaxHeight().background(tint.copy(.84f),CircleShape))
    }
}

@Composable
internal fun GridBook(book: Book, modifier: Modifier) {
    Column(modifier) {
        ShelfCover(book, Modifier.fillMaxWidth(),grid = true)
        val title = book.name.trim()
        // Prefer a title/subtitle break over splitting the first word after the colon.
        val colon = title.indexOfAny(charArrayOf('：',':'))
        val label = if (colon in 1..5 && title.length > 7 && title.length-colon <= 8)
            title.take(colon+1) + "\n" + title.drop(colon+1).trimStart() else title
        Text(label,Modifier.fillMaxWidth().padding(top = 7.dp),color = Ink,
            fontSize = 14.sp,lineHeight = 17.sp,fontWeight = FontWeight.SemiBold,
            minLines = 2,maxLines = 2,overflow = TextOverflow.Ellipsis,textAlign = TextAlign.Start,
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading))
        ReadTrack(book,Modifier.padding(top = 5.dp).fillMaxWidth().height(4.dp))
        val read = book.shelfReadCount()
        Text(if (read == 0) "待读" else "第${read}章 · ${(book.progress*100).toInt()}%",
            Modifier.padding(top = 4.dp),color = Ink.copy(.64f),fontSize = 11.sp,
            lineHeight = 15.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RecentCard(book: Book, open: () -> Unit) {
    val read = book.shelfReadCount()
    val chapter = book.durChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) } ?: "第${read}章"
    GlassPane(Modifier.fillMaxWidth(),19.dp,dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button,onClick = open)
            .padding(horizontal = 14.dp,vertical = 11.dp),verticalAlignment = Alignment.CenterVertically) {
            Jacket(book.name,book.author,book.getDisplayCover(),book.origin,Modifier.width(58.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp),verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (read > 0) "最近阅读" else "待读",color = Jade,fontSize = 12.sp,lineHeight = 16.sp)
                Text(book.name,fontSize = 16.sp,lineHeight = 21.sp,fontWeight = FontWeight.Bold,
                    color = Ink,maxLines = 1,overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (read > 0) Text(chapter,Modifier.weight(1f,fill = false),color = Ink.copy(.78f),
                        fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    Text((if (read > 0) " · " else "") + if (book.totalChapterNum > 0) "${book.unread}章未读" else "暂无目录",
                        color = Ink.copy(.75f),fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ReadTrack(book,Modifier.weight(1f).height(5.dp))
                    Text("${(book.progress * 100).toInt()}%",Modifier.padding(start = 8.dp),
                        fontSize = 12.sp,color = Jade,lineHeight = 16.sp)
                }
            }
            Row(Modifier.background(gridTeal.copy(.18f),CircleShape)
                .padding(start = 12.dp,end = 8.dp,top = 8.dp,bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (read > 0) "继续阅读" else "开始阅读",fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,color = Jade)
                Icon(painterResource(R.drawable.ic_play_24dp),null,Modifier.size(17.dp),tint = Jade)
            }
        }
    }
}

@Composable
internal fun ShelfHeader(host: MainActivity, entries: List<ShelfEntry>, recent: Book, listMode: Boolean, top: Dp,
                        filter: Int, choose: (Int) -> Unit, order: Int, sort: (Int) -> Unit) {
    var sorting by remember { mutableStateOf(false) }
    Text("共 ${entries.size} 本 · ${entries.count { it.hasUpdates }} 本有更新",
        Modifier.padding(start = 23.dp,top = top + 58.dp),color = Ink.copy(.94f),
        fontSize = 14.sp,lineHeight = 19.sp)
    Column(Modifier.fillMaxWidth().padding(start = 14.dp,end = 14.dp,top = top + 159.dp)) {
        RecentCard(recent) { host.startActivityForBook(recent) }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp),verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("全部 ${entries.size}","未读更新",if (listMode) "完结" else "连载中").forEachIndexed { index, name ->
                    val i = if (listMode && index == 2) 3 else index
                    val selected = filter == i
                    Box(Modifier.heightIn(min = 44.dp).selectable(selected,role = Role.Tab) { choose(i) },
                        contentAlignment = Alignment.Center) {
                        Text(name,Modifier.background(if (selected) gridTeal else gridTeal.copy(.10f),CircleShape)
                            .padding(horizontal = 11.dp,vertical = 5.dp),fontSize = 13.sp,lineHeight = 17.sp,
                            color = if (selected) Paper else Jade,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
            Row(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { sorting = true }.padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(sorts[order],color = Ink.copy(.68f),fontSize = 13.sp)
                Icon(painterResource(R.drawable.ic_arrow_drop_down),"排序",Modifier.size(18.dp),tint = Ink.copy(.65f))
            }
        }
    }
    if (sorting) InkSheet({ sorting = false }) {
        Text("书架排序",Modifier.padding(horizontal = 22.dp,vertical = 10.dp),
            fontSize = 19.sp,fontWeight = FontWeight.Bold,color = Ink)
        sorts.forEachIndexed { i, name ->
            Row(Modifier.fillMaxWidth().selectable(i == order,role = Role.RadioButton) {
                sort(i)
                sorting = false
            }.padding(horizontal = 22.dp,vertical = 14.dp),verticalAlignment = Alignment.CenterVertically) {
                Text(name,Modifier.weight(1f),color = if (i == order) Jade else Ink,fontSize = 16.sp)
                InkCheck(i == order)
            }
        }
    }
}
