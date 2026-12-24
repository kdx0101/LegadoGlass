package io.legado.app.ui.main

import android.widget.ImageView
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import io.legado.app.help.book.simulatedTotalChapterNum
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isWebFile
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.isAudio
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.import.local.ImportBookActivity
import io.legado.app.ui.book.info.BookInfoActivity
import androidx.navigation.compose.*
import io.legado.app.ui.book.search.SearchViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.ui.widget.image.CoverImageView
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.legado.app.model.localBook.LocalBook
import android.net.Uri
import java.io.File

internal val Ink @Composable get() = if (isSystemInDarkTheme()) Color(0xffe2f3f1) else Color(0xff142629)
internal val Jade @Composable get() = if (isSystemInDarkTheme()) Color(InkPalette.mint) else Color(InkPalette.jade)
internal val Paper @Composable get() = if (isSystemInDarkTheme()) Color(0xff101c1e) else Color(0xfff7faf9)

// Book.equals compares only the URL. A fresh emission must also redraw progress and cover changes.
private class Library(val books: List<Book>)

@Composable
internal fun LakeHome(host: MainActivity) {
    val nav = rememberNavController()
    val route by nav.currentBackStackEntryAsState()
    val page = route?.destination?.route ?: "shelf"
    val pages = listOf("shelf","discover","settings")
    var searching by androidx.compose.runtime.saveable.rememberSaveable(page) { mutableStateOf(false) }
    val searchModel: SearchViewModel = viewModel()
    fun go(name: String) {
        if (page == name) return
        nav.navigate(name) {
            launchSingleTop = true
            popUpTo("shelf") { saveState = page in pages }
            restoreState = true
        }
    }
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val all by remember { appDb.bookDao.flowAll().map { Library(it.filterNot { b -> b.isNotShelf }) } }.collectAsStateWithLifecycle(Library(emptyList()))
    val books = all.books
    var openingReader by remember { mutableStateOf(false) }
    fun resumeReading() {
        if (openingReader) return
        openingReader = true
        scope.launch {
            try {
                val lastUrl = host.getSharedPreferences("lake_shelf", android.content.Context.MODE_PRIVATE)
                    .getString(ReadBookActivity.LAST_READER_BOOK,null)
                val last = withContext(Dispatchers.IO) {
                    val readable = books.filterNot { it.isAudio }
                    readable.firstOrNull { it.bookUrl == lastUrl } ?: run {
                        // Older installations have progress but no explicit last-reader key.
                        val history = appDb.readRecordDao.allShow.mapTo(hashSetOf()) { it.bookName }
                        readable.firstOrNull {
                            it.durChapterIndex > 0 || it.durChapterPos > 0 || it.name in history
                        }
                    }
                }
                if (last != null) host.startActivityForBook(last)
                else android.widget.Toast.makeText(host,"暂无阅读记录，请先从书架打开一本书",0).show()
            } finally {
                openingReader = false
            }
        }
    }
    // Adding a book can outlive the detail screen's metadata request.
    val updates = viewModel<MainViewModel>()
    val attempted = remember { mutableSetOf<String>() }
    LaunchedEffect(all) {
        attempted.retainAll(books.filter { it.totalChapterNum <= 0 }.map { it.bookUrl }.toSet())
        val incomplete = books.filter {
            !it.isLocal && !it.isWebFile && it.canUpdate && it.totalChapterNum <= 0 &&
                attempted.add(it.bookUrl)
        }
        if (incomplete.isNotEmpty()) updates.upToc(incomplete)
    }
    val dark = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Jade) else lightColorScheme(primary = Jade)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }.background(Paper)) {
                NavHost(nav,"shelf",
                    enterTransition = { fadeIn(tween(180)) + slideInVertically(tween(210)) { it / 44 } },
                    exitTransition = { fadeOut(tween(130)) }) {
                    composable("shelf") {
                        var managing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                        Shelf(host, books, grid, searching, { managing = true })
                        if (managing) ShelfManager(host, books) { managing = false }
                    }
                    composable("discover") { LakeDiscover(host,searching,{ searching = false }) { nav.navigate("sources") } }
                    composable("settings") { LakeSettings(host) { nav.navigate(it) } }
                    composable("sources") { LakeSources(host) }
                    composable("cache") { LakeCache(host, books) }
                    composable("backup") { LakeBackup(host) }
                }
            }
            if (searching && page == "shelf") {
                ShelfSearch(host,searchModel,books) { searching = false }
            } else if (WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                val height = 68.dp
                Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 450.dp)
                    .fillMaxWidth().height(height),verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassPane(Modifier.weight(1f).fillMaxHeight(),height / 2,layer,dark,navigation = true) {
                        Row(Modifier.fillMaxSize(),verticalAlignment = Alignment.CenterVertically) {
                            listOf("书架" to R.drawable.ic_bottom_books_e,
                                "发现" to R.drawable.ic_bottom_explore_e, "设置" to R.drawable.ic_settings).forEachIndexed { i, (label,icon) ->
                                val selected = page == pages[i] || (i == 2 && page !in pages)
                                val tint by androidx.compose.animation.animateColorAsState(if (selected) Jade else Ink,label = "ink")
                                val highlight by animateFloatAsState(if (selected) .105f else 0f,label = "selection")
                                val scale by animateFloatAsState(if (selected) 1.08f else 1f, spring(), label = "tab")
                                Column(Modifier.weight(1f).fillMaxHeight().padding(5.dp).clip(RoundedCornerShape(29.dp))
                                    .background(Jade.copy(highlight)).clickable {
                                    if (selected && i == 0) scope.launch { grid.animateScrollToItem(0) }
                                    else go(pages[i])
                                },horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Icon(painterResource(icon), null, Modifier.size(22.dp).scale(scale), tint = tint)
                                    Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    GlassPane(Modifier.size(height),height / 2,layer,dark,navigation = true) {
                        val resume = page !in listOf("shelf", "discover")
                        IconButton({ if (resume) resumeReading() else searching = true },Modifier.fillMaxSize()) {
                            Icon(painterResource(if (resume) R.drawable.ic_lake_open_book else R.drawable.ic_search),
                                when (page) {
                                    "settings","sources","cache","backup" -> "继续阅读"
                                    "discover" -> "搜索书源"
                                    else -> "搜索书籍"
                                },
                                Modifier.size(28.dp),tint = Ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LakeArt(modifier: Modifier, carousel: Boolean = false, grid: Boolean = false) {
    val night = isSystemInDarkTheme()
    val base = if (grid && !night) GridPaper else Paper
    Image(painterResource(R.drawable.glass_lake),null,modifier.drawWithCache {
        val fade = if (grid) Brush.verticalGradient(
            0f to Color.Transparent, .37f to base.copy(.20f), .47f to base.copy(.08f), .65f to base.copy(.24f),
            .70f to base.copy(.44f), .83f to base.copy(.48f), .96f to base
        ) else if (carousel) Brush.verticalGradient(
            0f to Color.Transparent, .24f to Color.Transparent, .46f to base.copy(.24f),
            .57f to base.copy(.76f), .68f to base
        ) else Brush.verticalGradient(0f to Color.Transparent, .5f to Color.Transparent, 1f to base)
        onDrawWithContent { drawContent(); drawRect(fade) }
    },contentScale = ContentScale.FillBounds, alpha = if (night) .24f else 1f)
}

@Composable
internal fun LakeTitle(text: String) {
    Text(text, fontSize = 31.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = Ink)
}

@Composable
internal fun Bubble(icon: Int, title: String, click: () -> Unit) {
    GlassPane(Modifier.size(46.dp), 23.dp, dark = isSystemInDarkTheme()) {
        IconButton(click, Modifier.fillMaxSize()) {
            Icon(painterResource(icon), title, Modifier.size(22.dp), tint = Ink)
        }
    }
}

@Composable
internal fun Jacket(name: String, author: String, cover: String?, origin: String, modifier: Modifier, ratio: Float = 5f/7f) {
    key(name,author,cover,origin) {
        if (name == "山海来信" && cover.isNullOrBlank() && origin == "loc_book") {
            Box(modifier.aspectRatio(ratio).shadow(4.dp,RoundedCornerShape(7.dp)).background(Color(0xffe5f2f2))) {
                LakeArt(Modifier.fillMaxSize())
                Text("山\n海\n来\n信",Modifier.padding(7.dp), fontFamily = FontFamily.Serif,
                    color = Color(0xff11373b),fontSize = 12.sp,lineHeight = 15.sp)
            }
        } else AndroidView(factory = { ctx ->
            CoverImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                load(cover,name,author,false,origin)
            }
        }, modifier = modifier.aspectRatio(ratio).shadow(4.dp, RoundedCornerShape(7.dp)))
    }
}

@Composable
internal fun ShelfCover(book: Book, modifier: Modifier, grid: Boolean = false) {
    Box(modifier) {
        val layer = rememberGraphicsLayer()
        var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        Jacket(book.name,book.author,book.getDisplayCover(),book.origin,
            Modifier.fillMaxWidth()
                .onGloballyPositioned { origin = it.positionInRoot() }
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }, ratio = if (grid) .75f else 5f/7f)
        val unread = (book.simulatedTotalChapterNum() - book.shelfReadCount()).coerceAtLeast(0)
        if (unread > 0) {
            GlassPane(Modifier.align(Alignment.TopEnd).padding(6.dp)
                .clearAndSetSemantics { contentDescription = "未读 $unread 章" },
                12.dp, layer, dark = true, sourceOrigin = { origin }) {
                Row(Modifier.background(Color.Black.copy(.16f)).padding(horizontal = 6.dp,vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(6.dp).background(Color(0xffb5e8e0),RoundedCornerShape(50)))
                    Text(unread.toString(),Modifier.padding(start = 4.dp),fontSize = 11.sp,lineHeight = 15.sp,
                        fontFamily = FontFamily.Monospace,fontWeight = FontWeight.Medium,color = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelf(host: MainActivity, books: List<Book>, grid: LazyGridState, searching: Boolean, manage: () -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val prefs = remember(host) { host.getSharedPreferences("lake_shelf", android.content.Context.MODE_PRIVATE) }
    var mode by remember(prefs) {
        val previous = if (prefs.getBoolean("list_mode",false)) "list" else "grid"
        mutableStateOf(prefs.getString("layout",previous))
    }
    val listMode = mode == "list"
    val carousel = mode == "carousel" && books.isNotEmpty()
    val standard = !carousel && books.isNotEmpty()
    var filter by androidx.compose.runtime.saveable.rememberSaveable(listMode) { mutableIntStateOf(0) }
    val sortKey = if (listMode) "list_sort" else "grid_sort"
    var sort by remember(prefs,sortKey) { mutableIntStateOf(prefs.getInt(sortKey,0).coerceIn(0,3)) }
    val entries = if (standard) books.map(::ShelfEntry) else emptyList()
    val displayed = if (standard) entries.shelfFilter(filter).map { it.book }.sortedForGrid(sort) else books
    val lastUrl = prefs.getString(ReadBookActivity.LAST_READER_BOOK,null)
    val recent = books.firstOrNull { it.bookUrl == lastUrl } ?: entries.firstOrNull { it.read > 0 }?.book
    val count = if (listMode) 1 else 3
    val screen = LocalConfiguration.current.screenHeightDp.dp
    val room = screen - top - bottom
    val dark = isSystemInDarkTheme()
    fun importFile() = host.startActivity<ImportBookActivity>()
    LazyVerticalGrid(GridCells.Fixed(count), state = grid,
        modifier = Modifier.fillMaxSize().background(if (standard && !dark) GridPaper else Paper)
            .then(if (listMode) Modifier.shelfFade(top,bottom, if (dark) Paper else GridPaper) else Modifier),
        contentPadding = PaddingValues(bottom = bottom + if (carousel) 94.dp else 104.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
            Box(Modifier.fillMaxWidth()) {
                LakeArt(Modifier.fillMaxWidth().height(top + if (carousel) 244.dp else if (standard) 202.dp else 210.dp),carousel = carousel,grid = standard)
                if (!searching) Row(Modifier.padding(start = 23.dp, end = 20.dp, top = top + 15.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically) {
                    LakeTitle("书架")
                    Spacer(Modifier.weight(1f))
                    val next = when (mode) {
                        "list" -> Triple("carousel", R.drawable.ic_shelf_depth, "切换到 3D 书架")
                        "carousel" -> Triple("grid", R.drawable.ic_shelf_grid, "切换到三列网格")
                        else -> Triple("list", R.drawable.ic_shelf_list, "切换到列表")
                    }
                    Bubble(next.second,next.third) {
                        mode = next.first
                        prefs.edit().putString("layout",mode).apply()
                    }
                    Spacer(Modifier.width(10.dp))
                    Bubble(R.drawable.ic_more,"书架管理",manage)
                }
                val book = books.firstOrNull()
                if (carousel) ShelfCarousel(host,books,room,Modifier.padding(top = top + 58.dp))
                else if (standard) {
                    ShelfHeader(host,entries,recent ?: books.first(),listMode,top,filter,{ filter = it },sort) {
                        sort = it
                        prefs.edit().putInt(sortKey,it).apply()
                    }
                } else GlassPane(Modifier.padding(start = 18.dp,end = 18.dp,top = top + 174.dp,bottom = 20.dp)
                    .fillMaxWidth(), 26.dp, dark = dark) {
                    Row(Modifier.fillMaxWidth().clickable {
                        if (book == null) importFile() else host.startActivityForBook(book)
                    }.padding(14.dp).heightIn(min = 84.dp),verticalAlignment = Alignment.CenterVertically) {
                        if (book != null) {
                            Jacket(book.name,book.author,book.getDisplayCover(),book.origin,Modifier.width(63.dp))
                            Spacer(Modifier.width(14.dp))
                        }
                        Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(book?.name ?: "导入第一本书",color = Ink,fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,lineHeight = 25.sp,
                                style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading))
                            Text(if (book == null) "支持本地 TXT 和 EPUB" else book.durChapterTitle ?: "开始阅读",
                                color = Ink.copy(alpha = .72f),fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                            if (book != null) {
                                val progress = if (book.durChapterTitle.isNullOrBlank() && book.durChapterPos == 0) 0f
                                    else ((book.durChapterIndex+1f)/book.totalChapterNum.coerceAtLeast(1)).coerceIn(0f,1f)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LinearProgressIndicator(progress = { progress },modifier = Modifier.weight(1f),color = Jade)
                                    Text("  ${(100*progress).toInt()}%", color = Ink, fontSize = 12.sp)
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Icon(painterResource(if(book == null) R.drawable.ic_add else R.drawable.ic_arrow_right),
                            null, Modifier.size(24.dp),tint = Ink)
                    }
                }
            }
        }
        if (books.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            val scope = rememberCoroutineScope()
            var loading by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(enabled = !loading, onClick = {
                    loading = true
                    scope.launch {
                        try {
                            val sample = withContext(Dispatchers.IO) {
                                val f = File(host.filesDir, "山海来信.txt")
                                if (!f.exists()) host.assets.open("lake-preview.txt").use { input ->
                                    f.outputStream().use { output -> input.copyTo(output) }
                                }
                                val uri = Uri.fromFile(f)
                                appDb.bookDao.getBook(uri.toString()) ?: LocalBook.importFile(uri)
                            }
                            host.startActivityForBook(sample)
                        } catch (e: java.io.IOException) {
                            android.widget.Toast.makeText(host,"试读文件打开失败",0).show()
                        } finally { loading = false }
                    }
                }) { Text("试读《山海来信》",color = Jade) }
            }
        }
        if (standard && displayed.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                Text(when (filter) { 2 -> "暂无标记为连载中的书籍"; 3 -> "暂无已完结的书籍"; else -> "暂无未读更新" },color = Ink)
                TextButton({ filter = 0 }) { Text("查看全部书籍",color = Jade) }
            }
        }
        if (!carousel) itemsIndexed(displayed,key = { _, book -> "book:" + book.bookUrl }) { index,book ->
            val action = Modifier.combinedClickable(
                onClick = { host.startActivityForBook(book) },
                onLongClick = { host.startActivity<BookInfoActivity> {
                    putExtra("name",book.name)
                    putExtra("author",book.author)
                    putExtra("bookUrl",book.bookUrl)
                } }
            )
            if (listMode) {
                ShelfListRow(book, index == 0, index == displayed.lastIndex,
                    recent?.bookUrl == book.bookUrl, action)
            } else GridBook(book, Modifier.fillMaxWidth().padding(horizontal = 14.dp,vertical = 6.dp).then(action))
        }
    }
}
