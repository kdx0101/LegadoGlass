package io.legado.app.ui.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.help.book.isAudio
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun ShelfCarousel(host: MainActivity, entries: List<ShelfEntry>, visible: List<ShelfEntry>,
    modifier: Modifier, filter: Int, choose: (Int) -> Unit, order: Int, focusUrl: String?,
    clearFilter: () -> Unit, focus: (String) -> Unit) {
    Column(modifier.fillMaxSize()) {
        ShelfSummary(entries)
        if (LocalShelf.current.show(ShelfOption.Filters)) Box(Modifier.padding(start = 6.dp,end = 6.dp,top = 4.dp).fillMaxWidth().background(Paper.copy(.38f),CircleShape)) {
            ShelfControls(entries,filter,choose)
        }
        if (LocalShelf.current.show(ShelfOption.Filters)) ShelfFilterSummary(filter, visible.size) { choose(0) }
        val orderKey = remember(visible) { visible.map { it.book.bookUrl } }
        if (visible.isNotEmpty()) key(filter, order, orderKey) {
            ShelfPages(host,visible,Modifier.weight(1f).fillMaxWidth(),
                Jade,focusUrl,focus)
        } else {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                InkStatus(if (entries.isEmpty()) "这个分组还没有书籍" else "没有符合筛选条件的书籍",
                    action = if (entries.isEmpty()) "查看全部书籍" else "清除筛选", showLandscape = false, onAction = clearFilter)
            }
        }
    }
}

@Composable
private fun ShelfPages(host: MainActivity, items: List<ShelfEntry>, modifier: Modifier, accent: Color,
    focusUrl: String?, focus: (String) -> Unit) {
    // Start at a multiple of the real count. A singleton never scrolls.
    val tools = LocalShelfTools.current
    val style = LocalShelf.current
    val eink = io.legado.app.help.config.AppConfig.isEInkMode
    val motion = InkAppearance.motionEnabled && style.show(ShelfOption.Motion)
    val angle = if (eink) 0f else listOf(25f,42f,55f)[style[ShelfOption.Angle]]
    val depthEnabled = !eink && style.show(ShelfOption.Depth)
    val count = items.size
    val middle = if (count == 1) 0 else (100000 / count).coerceAtLeast(1) * count
    val initial = remember { items.indexOfFirst { it.book.bookUrl == focusUrl }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = middle + initial, pageCount = { middle * 2 + count })
    val scope = rememberCoroutineScope()
    val index = pager.currentPage % count
    val selected = items[index]
    LaunchedEffect(pager.settledPage,selected.book.bookUrl) {
        focus(items[pager.settledPage % count].book.bookUrl)
        if (count > 1 && (pager.settledPage == 0 || pager.settledPage == pager.pageCount - 1))
            pager.scrollToPage(middle + index)
    }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) MiniShelf(items, index, { picking = false }) { target ->
        picking = false
        scope.launch { pager.scrollToPage(middle + target) }
    }
    fun details(book: Book) = host.startActivity<BookInfoActivity> {
        putExtra("name",book.name)
        putExtra("author",book.author)
        putExtra("bookUrl",book.bookUrl)
    }
    @Composable fun CoverPager(area: Modifier, compactCard: Boolean) {
        BoxWithConstraints(area, contentAlignment = Alignment.Center) {
            // Measure after the fixed summary, indicator, detail card and dock have taken
            // their actual space. Respect the size preference without overflowing the viewport.
            val coverPadding = minOf(16.dp, maxHeight * .05f)
            val availableHeight = (maxHeight - coverPadding * 2).coerceAtLeast(0.dp)
            if (availableHeight < 12.dp) return@BoxWithConstraints
            val width = carouselCoverWidth(maxWidth.value, availableHeight.value, style[ShelfOption.Size]).dp
            val shift = (maxWidth - width * .86f) * (if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f)
            if (depthEnabled && android.os.Build.VERSION.SDK_INT >= 31) {
                // A blurred copy follows the actual cover palette, including offline artwork.
                androidx.compose.animation.Crossfade(selected.book, Modifier.align(Alignment.Center),
                    animationSpec = if (motion) androidx.compose.animation.core.tween(220) else androidx.compose.animation.core.snap(),
                    label = "cover wash") { cover ->
                    Jacket(cover.name,cover.author,cover.getDisplayCover(),cover.origin,
                        Modifier.width(width * 1.1f).blur(46.dp,BlurredEdgeTreatment.Unbounded).alpha(.095f))
                }
            }
            HorizontalPager(state = pager,
                flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                    state = pager, snapPositionalThreshold = .38f,
                    snapAnimationSpec = if (!motion) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(dampingRatio = .91f, stiffness = 320f)
                ),
                contentPadding = PaddingValues(vertical = coverPadding),
                beyondViewportPageCount = 2, modifier = Modifier.fillMaxWidth().align(Alignment.Center)) { page ->
                val entry = items[page % count]
                val book = entry.book
                val distance = page - pager.currentPage - pager.currentPageOffsetFraction
                val tilt = distance.coerceIn(-1f,1f)
                val depth = if (!depthEnabled) 0f else abs(tilt) * abs(tilt) * (3f - 2f * abs(tilt))
                Box(Modifier.fillMaxWidth().zIndex(2f - abs(distance)).graphicsLayer {
                    translationX = -distance * shift.toPx()
                },contentAlignment = Alignment.Center) {
                    val shape = RoundedCornerShape((6 + style[ShelfOption.Radius] * 5).dp)
                    val shadow = !eink && style.show(ShelfOption.Shadow)
                    Box(Modifier.width(width).graphicsLayer {
                        cameraDistance = 12f * density
                        rotationY = -tilt * angle
                        scaleX = 1f - .18f * depth
                        scaleY = scaleX
                        alpha = 1f - .32f * depth
                        translationY = 4.dp.toPx() * depth
                    }.then(if (depth > .35f) Modifier.blur(((depth - .35f) * 1.8f).dp) else Modifier)
                         .shadow(if (!shadow) 0.dp else (15f - 7f * depth).dp, shape, clip = false,
                            ambientColor = Color(0x40334846), spotColor = Color(0x6042352d))
                        .shadow(if (shadow) 2.dp else 0.dp,shape).clip(shape).background(Paper).combinedClickable(
                            onLongClick = { tools.open(entry) },
                            onClick = {
                                if (page == pager.currentPage) host.startActivityForBook(book)
                                else scope.launch { if (motion) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
                            }
                        )) {
                        val layer = rememberGraphicsLayer()
                        Jacket(book.name,book.author,book.getDisplayCover(),book.origin,
                            Modifier.fillMaxWidth().drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }, framed = false)
                        if (!eink) Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
                            0f to Color.Black.copy(.28f), .018f to Color.White.copy(.28f),
                            .04f to Color.Black.copy(.19f), .065f to Color.Transparent,
                            .975f to Color.Transparent, 1f to Color.White.copy(.18f)
                        )).border(.7.dp, Color.White.copy(.28f),shape))
                        if (!eink && style.show(ShelfOption.CarouselBinding) && page == pager.currentPage) {
                            val light = if (isSystemInDarkTheme()) .18f else .40f
                            Canvas(Modifier.matchParentSize()) {
                                val right = size.width - 1.dp.toPx()
                                val bottom = size.height - 1.dp.toPx()
                                val step = .65.dp.toPx()
                                // Fine bevel and page-block highlights remain inside the measured jacket.
                                repeat(3) { i ->
                                    val inset = (i + 1) * step
                                    drawLine(Color.White.copy(light / (i + 1)),
                                        androidx.compose.ui.geometry.Offset(right - inset, 6.dp.toPx()),
                                        androidx.compose.ui.geometry.Offset(right - inset, bottom - 4.dp.toPx()), step)
                                    drawLine(Color.Black.copy(.12f / (i + 1)),
                                        androidx.compose.ui.geometry.Offset(7.dp.toPx(), bottom - inset),
                                        androidx.compose.ui.geometry.Offset(right - 4.dp.toPx(), bottom - inset), step)
                                }
                            }
                        }
                        ShelfFlags(entry,Modifier.align(Alignment.TopStart).padding(7.dp))
                        if ((!style.show(ShelfOption.Card) || !style.show(ShelfOption.Latest) || compactCard) && style.show(ShelfOption.Updates) &&
                            entry.hasUpdates && page == pager.currentPage) {
                            ChapterUpdateBadge(entry.updateCount,Modifier.align(Alignment.BottomStart).padding(9.dp))
                        }
                        if (style.show(ShelfOption.Unread) && entry.unread > 0 && page == pager.currentPage) {
                            GlassPane(Modifier.align(Alignment.TopEnd).padding(9.dp),16.dp,layer,true) {
                                Row(Modifier.background(if (eink) Color.White else Color.Black.copy(.24f)).padding(horizontal = 9.dp,vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(Modifier.size(6.dp).background(if (eink) Color.Black else Color.White.copy(.58f),CircleShape))
                                    Text("未读 ${entry.unread}",Modifier.padding(start = 5.dp),fontSize = 12.sp,
                                        lineHeight = 15.sp,color = if (eink) Color.Black else Color.White)
                                }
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
    @Composable fun PageIndicator() {
        Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center) {
            LazyRow(Modifier.widthIn(max = 196.dp).clearAndSetSemantics {},state = dots,
                verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(items.size) { i ->
                    val offset = pager.currentPageOffsetFraction
                    val neighbour = (index + (if (offset < 0) count - 1 else 1)) % count
                    val weight = when (i) {
                        index -> 1f - abs(offset)
                        neighbour -> abs(offset)
                        else -> 0f
                    }
                    val length = (7f + 17f * weight).dp
                    Spacer(Modifier.size(length,7.dp).background(lerp(Ink.copy(.21f),accent,weight),CircleShape))
                }
            }
            Row(Modifier.padding(start = 6.dp).clip(CircleShape)
                .background(accent.copy(.09f)).clickable(role = Role.Button, onClickLabel = "打开迷你书架") { picking = true }
                .heightIn(min = 40.dp).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_shelf_grid), null, Modifier.size(15.dp), tint = accent)
                Text("选书 ${index + 1}/$count", color = accent, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
    @Composable fun DetailCard(compact: Boolean) {
        if (style.show(ShelfOption.Card)) Box(Modifier.graphicsLayer {
            alpha = if (!motion) 1f else (1f - abs(pager.currentPageOffsetFraction) * .72f).coerceIn(.64f, 1f)
        }) {
            ShelfCard(selected,accent,compact,details = { details(selected.book) },
                read = { host.startActivityForBook(selected.book) },
                chapters = { tools.toc(selected.book) },
                change = { host.chooseShelfSource(selected.book) })
        }
    }
    BoxWithConstraints(modifier) {
        val wide = maxWidth >= 520.dp && maxWidth > maxHeight * 1.35f && style.show(ShelfOption.Card)
        val extraTextRoom = 120.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)
        val compact = maxHeight < (if (wide) 240.dp else 340.dp) + extraTextRoom
        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    CoverPager(Modifier.weight(1f).fillMaxWidth(), compact)
                    PageIndicator()
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { DetailCard(compact) }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                CoverPager(Modifier.weight(1f).fillMaxWidth(), compact)
                PageIndicator()
                DetailCard(compact)
            }
        }
    }
}

@Composable
private fun MiniShelf(entries: List<ShelfEntry>, index: Int, close: () -> Unit, pick: (Int) -> Unit) {
    InkSheet(close) {
        val style = LocalShelf.current
        val scroll = rememberLazyListState(initialFirstVisibleItemIndex = (index - 2).coerceAtLeast(0))
        var query by rememberSaveable { mutableStateOf("") }
        val matches = remember(entries, query) {
            val term = query.trim()
            entries.indices.filter { i ->
                val book = entries[i].book
                book.name.contains(term, true) || book.author.contains(term, true)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("迷你书架 · ${matches.size} 本", Modifier.weight(1f), color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            TextButton(close) { Text("关闭", color = Jade) }
        }
        if (entries.size > 12) androidx.compose.foundation.text.BasicTextField(query, { query = it },
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().background(Jade.copy(.09f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 12.dp), singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = Ink, fontSize = 15.sp),
            cursorBrush = SolidColor(Jade), decorationBox = { input ->
                if (query.isEmpty()) Text("查找书名或作者", color = Ink.copy(.62f), fontSize = 15.sp)
                input()
            })
        LaunchedEffect(query) { if (query.isNotBlank()) scroll.scrollToItem(0) }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp),
            state = scroll, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            if (matches.isEmpty()) item { InkStatus("当前书架没有匹配的书籍", showLandscape = false) }
            items(matches.size, key = { entries[matches[it]].book.bookUrl }) { position ->
                val i = matches[position]
                val entry = entries[i]
                val book = entry.book
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (i == index) Jade.copy(.13f) else Color.Transparent)
                    .clickable { pick(i) }.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShelfJacket(book, Modifier.width(36.dp))
                    Column(Modifier.weight(1f)) {
                        Text(book.name, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                        val info = listOfNotNull(book.author.takeIf { style.show(ShelfOption.Author) && it.isNotBlank() },
                            (entry.endLabel ?: entry.percent).takeIf { style.show(ShelfOption.Progress) })
                        if (info.isNotEmpty()) Text(info.joinToString(" · "), color = Ink.copy(.74f), fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (i == index) InkCheck(true) else Text("${i + 1}", color = Ink.copy(.66f), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun ShelfCard(entry: ShelfEntry, accent: Color, compact: Boolean, details: () -> Unit, read: () -> Unit,
                      chapters: () -> Unit, change: () -> Unit) {
    val book = entry.book
    GlassPane(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 4.dp),
        21.dp,dark = isSystemInDarkTheme()) {
        val eink = io.legado.app.help.config.AppConfig.isEInkMode
        val style = LocalShelf.current
        val status = entry.serialLabel?.takeIf {
            style.show(ShelfOption.Labels) && (!entry.completed || style.show(ShelfOption.Finished))
        }
        @Composable fun tag(label: String) {
            Text(label, Modifier.background(accent.copy(.11f), CircleShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
                color = if (eink) Ink else accent, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = if (compact) 12.dp else 16.dp,
            vertical = if (compact) 7.dp else 9.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = details), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(book.name, Modifier.weight(1f),
                    color = Ink,fontSize = if (compact) 17.sp else 20.sp,lineHeight = if (compact) 22.sp else 25.sp,
                    fontWeight = FontWeight.Bold,maxLines = if (compact) 1 else 2,overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading))
                if (compact && status != null) tag(status)
            }
            if (!compact) {
                val tools = LocalShelfTools.current
                val author = book.author.takeIf { style.show(ShelfOption.Author) && it.isNotBlank() }
                val category = entry.category?.takeIf { style.show(ShelfOption.Labels) && it != entry.serialLabel }
                val source = book.originName.takeIf { style.show(ShelfOption.Source) && it.isNotBlank() }
                if (author != null || category != null || status != null || source != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (author != null) Text(author, Modifier.weight(1f, fill = false), color = Ink.copy(.8f),
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (status != null) tag(status)
                        if (category != null || source != null) Text(listOfNotNull(category, source).joinToString(" · "),
                            Modifier.weight(1f, fill = false), color = Ink.copy(.74f), fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (style.show(ShelfOption.Progress)) {
                    val progress = entry.progress
                    Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(4.dp).clip(CircleShape)
                        .background(accent.copy(.14f)).progressSemantics(progress)) {
                        if (progress > 0f) Spacer(Modifier.widthIn(min = 5.dp).fillMaxWidth(progress)
                            .fillMaxHeight().background(accent,CircleShape))
                    }
                    Row(Modifier.padding(top = 4.dp).fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                        val chapter = book.durChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) } ?: "第${entry.read}章"
                        Text(entry.endLabel ?: if (entry.read == 0) "待读" else "读至 $chapter",
                            Modifier.weight(1f).padding(end = 8.dp),maxLines = 1,overflow = TextOverflow.Ellipsis,
                            fontSize = 13.sp,color = Ink.copy(.78f))
                        Text(when {
                            entry.total == 0 -> "暂无目录"
                            entry.read == 0 -> ""
                            else -> {
                                val lastRead = book.durChapterTime.takeIf { it > 0L }?.let {
                                    android.text.format.DateUtils.getRelativeTimeSpanString(it).toString()
                                }
                                listOfNotNull(entry.percent, lastRead?.let { "读于 $it" }).joinToString(" · ")
                            }
                        }, Modifier.weight(.85f, fill = false), fontSize = 12.sp, color = Ink.copy(.72f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
                    }
                }
                if (style.show(ShelfOption.Latest)) Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(.075f))
                    .then(if (entry.supportsDirectory) Modifier.clickable(onClickLabel = "定位最新章") { tools.latest(book) } else Modifier)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 11.dp),verticalAlignment = Alignment.CenterVertically) {
                    if (entry.hasUpdates && style.show(ShelfOption.Updates)) ChapterUpdateBadge(entry.updateCount)
                    else Text("最新",Modifier.background(accent.copy(.1f),RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp,vertical = 3.dp),color = accent,fontSize = 12.sp)
                    Text(entry.latest ?: if (entry.total > 0) "共 ${entry.total} 章" else "查看目录",
                        Modifier.weight(1f).padding(horizontal = 8.dp),color = Ink,
                        fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    if (style.show(ShelfOption.Time) && entry.online && book.latestChapterTime > 0)
                        Text("检出 " + android.text.format.DateUtils.getRelativeTimeSpanString(book.latestChapterTime),
                            color = Ink.copy(.7f), fontSize = 11.sp, maxLines = 1)
                    if (entry.supportsDirectory) Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(18.dp),tint = Ink.copy(.42f))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = if (compact) 5.dp else 7.dp),horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 9.dp)) {
                @Composable fun RowScope.action(name: String, primary: Boolean = false, invoke: () -> Unit) {
                    val shape = RoundedCornerShape(12.dp)
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(if (pressed) .94f else 1f,
                        if (InkAppearance.motionEnabled) androidx.compose.animation.core.spring(.62f,650f)
                         else androidx.compose.animation.core.snap(), label = "press")
                    Box(Modifier.scale(scale).weight(if (primary) 2.35f else 1f).heightIn(min = 48.dp).clip(shape)
                        .background(if (primary) accent else if (eink) Paper else accent.copy(.10f))
                        .then(if (eink && !primary) Modifier.border(1.dp, Ink, shape) else Modifier)
                        .clickable(interactionSource = interaction,indication = null,role = Role.Button,onClick = invoke).padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center) {
                        Text(name,color = if (primary) Paper else Jade,fontSize = if (compact) 13.sp else 15.sp,
                            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
                val primary = if (book.isAudio) {
                    if (entry.read == 0) "开始收听" else "继续收听"
                } else if (entry.read == 0) "开始阅读" else "继续阅读"
                action(primary,true,read)
                if (entry.supportsDirectory) action("目录",invoke = chapters)
                if (entry.supportsSourceChange) action("换源",invoke = change)
            }
        }
    }
}
