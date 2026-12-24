package io.legado.app.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.simulatedTotalChapterNum
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.book.toc.TocActivityResult
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.launch
import kotlin.math.abs

private val statusField = Regex("""(?:书籍状态|连载状态|作品状态|状态)\s*[:：]\s*(已?完[结本]|连载中?)""")
private val categoryField = Regex("""(?:书籍分类|作品分类|分类)\s*[:：]\s*([\p{L}]{2,10})""")
private val tagBreak = Regex("""[,，、|/\s·]+""")

internal fun Book.shelfReadCount(): Int =
    if (durChapterIndex <= 0 && durChapterPos == 0 && durChapterTitle.isNullOrBlank()) 0
    else (durChapterIndex + 1).coerceIn(0, totalChapterNum.coerceAtLeast(0))

internal class ShelfEntry(val book: Book) {
    private val tags = book.kind.orEmpty().split(tagBreak).filter { it.isNotBlank() }
    private val state = tags.firstOrNull { it in listOf("连载","连载中","已完结","已完本","完结","完本") }
        ?: statusField.find(book.intro.orEmpty())?.groupValues?.get(1)
    val ongoing = state?.startsWith("连载") == true
    val completed = state != null && !ongoing
    val labels = listOfNotNull(
        categoryField.find(book.intro.orEmpty())?.groupValues?.get(1)
            ?: tags.firstOrNull { it != state && it.length in 2..8 && it.all(Char::isLetter) },
        state?.let { if (ongoing) "连载中" else "已完结" }
    ).distinct()
    val total = book.totalChapterNum.coerceAtLeast(0)
    val read = book.shelfReadCount()
    val unread = total - read
    val hasUpdates = !book.isLocal && book.simulatedTotalChapterNum() > read
    val latest = book.latestChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) }
}

internal fun List<ShelfEntry>.shelfFilter(filter: Int) = when (filter) {
    1 -> filter { it.hasUpdates }
    2 -> filter { it.ongoing }
    3 -> filter { it.completed }
    else -> this
}

@Composable
internal fun ShelfCarousel(host: MainActivity, books: List<Book>, room: Dp, modifier: Modifier) {
    // Book equality ignores changed progress and source metadata.
    val entries = books.map(::ShelfEntry)
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val visible = entries.shelfFilter(filter)
    val dark = isSystemInDarkTheme()
    val accent = if (dark) Jade else Color(0xff388588)
    val updates = entries.count { it.hasUpdates }
    Column(modifier.fillMaxWidth()) {
        Text("共 ${books.size} 本 · " + if (updates > 0) "有更新" else "暂无更新",
            Modifier.padding(start = 22.dp),color = Ink.copy(.76f),fontSize = 14.sp,lineHeight = 20.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 21.dp, end = 21.dp, top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("全部 ${books.size}", "未读更新", "连载中").forEachIndexed { n, label ->
                val active = n == filter
                val fill by animateColorAsState(if (active) accent else Paper.copy(.84f),label = "filter")
                Text(label,Modifier.clip(CircleShape).background(fill)
                    .border(1.dp,Color.White.copy(if (active || dark) .18f else .83f),CircleShape)
                    .selectable(active,role = Role.Tab) { filter = n }
                    .padding(horizontal = 14.dp,vertical = 7.dp),
                    color = if (active) Paper else Ink.copy(.84f),fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,lineHeight = 19.sp)
            }
        }
        if (visible.isEmpty()) {
            GlassPane(Modifier.padding(22.dp).fillMaxWidth(),24.dp,dark = dark) {
                Column(Modifier.padding(22.dp)) {
                    Text(if (filter == 2) "暂无标记为连载中的书籍" else "暂无未读更新",color = Ink)
                    TextButton({ filter = 0 }) { Text("查看全部书籍",color = Jade) }
                }
            }
        } else key(filter) {
            ShelfPages(host,visible,room,accent)
        }
    }
}

@Composable
private fun ShelfPages(host: MainActivity, items: List<ShelfEntry>, room: Dp, accent: Color) {
    val pager = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val index = pager.currentPage.coerceIn(items.indices)
    val selected = items[index]
    var tocBook by rememberSaveable { mutableStateOf<String?>(null) }
    val toc = rememberLauncherForActivityResult(TocActivityResult()) { result ->
        val target = items.firstOrNull { it.book.bookUrl == tocBook }?.book
        tocBook = null
        if (target != null && result != null) {
            host.startActivityForBook(target) {
                putExtra("shelfChapter",result.first)
                putExtra("shelfPosition",result.second)
            }
        }
    }
    fun details(book: Book) = host.startActivity<BookInfoActivity> {
        putExtra("name",book.name)
        putExtra("author",book.author)
        putExtra("bookUrl",book.bookUrl)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = minOf(maxWidth * .51f, 272.dp, ((room - 528.dp) * (5f/7f)).coerceAtLeast(142.dp))
        val shift = (maxWidth - width * .89f) * (if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f)
        HorizontalPager(state = pager, key = { items[it].book.bookUrl },
            contentPadding = PaddingValues(top = 20.dp,bottom = 15.dp),
            beyondViewportPageCount = 2, modifier = Modifier.fillMaxWidth()) { page ->
            val entry = items[page]
            val book = entry.book
            val distance = page - pager.currentPage - pager.currentPageOffsetFraction
            val tilt = distance.coerceIn(-1f,1f)
            val depth = abs(tilt)
            Box(Modifier.fillMaxWidth().zIndex(2f - abs(distance)).graphicsLayer {
                translationX = -distance * shift.toPx()
            },contentAlignment = Alignment.Center) {
                val shape = RoundedCornerShape(11.dp)
                Box(Modifier.width(width).graphicsLayer {
                    cameraDistance = 12f * density
                    rotationY = -tilt * 37f
                    scaleX = 1f - .19f * depth
                    scaleY = scaleX
                    alpha = 1f - .23f * depth
                }.shadow(18.dp,shape,clip = false,ambientColor = Color(0x88412e24),spotColor = Color(0x99412e24))
                    .shadow(5.dp,shape).background(Paper).combinedClickable(
                        onLongClick = { details(book) },
                        onClick = {
                            if (page == pager.currentPage) host.startActivityForBook(book)
                            else scope.launch { pager.animateScrollToPage(page) }
                        }
                    )) {
                    val layer = rememberGraphicsLayer()
                    Jacket(book.name,book.author,book.getDisplayCover(),book.origin,
                        Modifier.fillMaxWidth().drawWithContent {
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        })
                    if (entry.unread > 0 && page == index) {
                        GlassPane(Modifier.align(Alignment.TopEnd).padding(9.dp),16.dp,layer,true) {
                            Row(Modifier.background(Color.Black.copy(.24f)).padding(horizontal = 9.dp,vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.size(6.dp).background(Color.White.copy(.58f),CircleShape))
                                Text("未读 ${entry.unread}",Modifier.padding(start = 5.dp),fontSize = 12.sp,
                                    lineHeight = 15.sp,color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
    val dots = rememberLazyListState()
    LaunchedEffect(index,items.size) {
        if (items.size > 12) dots.scrollToItem((index - 5).coerceAtLeast(0))
    }
    Row(Modifier.fillMaxWidth().height(39.dp),verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        LazyRow(Modifier.widthIn(max = 196.dp).clearAndSetSemantics {},state = dots,
            verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(items.size) { i ->
                val length by animateDpAsState(if (index == i) 24.dp else 7.dp,label = "position")
                Spacer(Modifier.size(length,7.dp).background(if (index == i) accent else Ink.copy(.21f),CircleShape))
            }
        }
        Text("${index + 1} / ${items.size}",Modifier.padding(start = 11.dp),color = Ink.copy(.64f),fontSize = 14.sp)
    }
    ShelfCard(selected,accent,details = { details(selected.book) },
        read = { host.startActivityForBook(selected.book) },
        chapters = { tocBook = selected.book.bookUrl; toc.launch(selected.book.bookUrl) },
        change = { host.chooseShelfSource(selected.book) })
}

@Composable
private fun ShelfCard(entry: ShelfEntry, accent: Color, details: () -> Unit, read: () -> Unit,
                      chapters: () -> Unit, change: () -> Unit) {
    val book = entry.book
    GlassPane(Modifier.fillMaxWidth().padding(horizontal = 21.dp).padding(top = 5.dp),
        21.dp,dark = isSystemInDarkTheme()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 19.dp,vertical = 17.dp)) {
            Text(book.name,Modifier.fillMaxWidth().clickable(onClick = details),
                color = Ink,fontSize = 21.sp,lineHeight = 27.sp,fontWeight = FontWeight.Bold,
                style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading))
            Row(Modifier.fillMaxWidth().padding(top = 7.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),verticalAlignment = Alignment.CenterVertically) {
                if (book.author.isNotBlank()) Text(book.author,color = Ink.copy(.8f),fontSize = 15.sp)
                entry.labels.forEach {
                    Text(it,Modifier.background(accent.copy(.1f),CircleShape)
                        .padding(horizontal = 9.dp,vertical = 2.dp),color = Ink.copy(.78f),
                        fontSize = 12.sp,lineHeight = 17.sp)
                }
            }
            val progress = if (entry.total == 0) 0f else entry.read.toFloat() / entry.total
            Box(Modifier.padding(top = 15.dp).fillMaxWidth().height(6.dp).clip(CircleShape)
                .background(accent.copy(.14f)).progressSemantics(progress)) {
                if (progress > 0f) Spacer(Modifier.widthIn(min = 5.dp).fillMaxWidth(progress)
                    .fillMaxHeight().background(accent,CircleShape))
            }
            Row(Modifier.padding(top = 6.dp).fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (entry.read == 0) "尚未阅读" else "已读 第${entry.read}章",
                    fontSize = 13.sp,color = Ink.copy(.72f))
                Text(if (entry.total == 0) "暂无目录" else if (entry.unread == 0) "已读完" else "${entry.unread}章未读",
                    fontSize = 13.sp,color = Ink.copy(.72f))
            }
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(accent.copy(.075f)).clickable(onClick = chapters).heightIn(min = 45.dp)
                .padding(horizontal = 11.dp),verticalAlignment = Alignment.CenterVertically) {
                Text("最新",Modifier.background(accent.copy(.1f),RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp,vertical = 3.dp),color = accent,fontSize = 12.sp)
                Text(entry.latest ?: if (entry.total > 0) "共 ${entry.total} 章" else "查看目录",
                    Modifier.weight(1f).padding(horizontal = 8.dp),color = Ink,
                    fontSize = 15.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(18.dp),tint = Ink.copy(.42f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp),horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                @Composable fun RowScope.action(name: String, primary: Boolean = false, invoke: () -> Unit) {
                    val shape = RoundedCornerShape(12.dp)
                    Box(Modifier.weight(if (primary) 2.35f else 1f).heightIn(min = 45.dp).clip(shape)
                        .background(if (primary) accent else Color.Transparent)
                        .border(1.dp,if (primary) Color.Transparent else accent.copy(.34f),shape)
                        .clickable(role = Role.Button,onClick = invoke).padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center) {
                        Text(name,color = if (primary) Paper else Ink.copy(.8f),fontSize = 16.sp,
                            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
                action(if (entry.read == 0) "开始阅读" else "继续阅读",true,read)
                action("目录",invoke = chapters)
                if (!book.isLocal) action("换源",invoke = change)
            }
        }
    }
}
