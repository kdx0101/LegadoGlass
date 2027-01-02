package io.legado.app.ui.main

import io.legado.app.help.book.authoredTitle
import io.legado.app.help.book.ambiguousTitles

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import android.widget.ImageView
import io.legado.app.utils.toastOnUi
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isWebFile
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import io.legado.app.ui.book.toc.TocActivityResult
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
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
import io.legado.app.utils.defaultSharedPreferences
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.help.book.visibleOnNovelShelf
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.import.local.ImportBookActivity
import io.legado.app.ui.book.info.BookInfoActivity
import androidx.navigation.compose.*
import io.legado.app.ui.book.search.SearchViewModel
import io.legado.app.ui.book.search.SearchSourceRange
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.ui.widget.image.CoverImageView
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.legado.app.model.localBook.LocalBook
import android.net.Uri
import java.io.File

internal val Ink @Composable get() = if (io.legado.app.help.config.AppConfig.isEInkMode) Color.Black else if (isSystemInDarkTheme()) Color(InkPalette.moonWhite) else Color(InkPalette.deep)
internal val Jade @Composable get() = if (io.legado.app.help.config.AppConfig.isEInkMode) Color.Black else if (isSystemInDarkTheme()) Color(InkPalette.mint) else Color(InkPalette.jade)
internal val Paper @Composable get() = if (io.legado.app.help.config.AppConfig.isEInkMode) Color.White else if (isSystemInDarkTheme()) Color(InkPalette.midnight) else Color(InkPalette.paper)

internal suspend fun android.content.Context.lastReadableBook(): Book? = withContext(Dispatchers.IO) {
    val url = getSharedPreferences("lake_shelf", android.content.Context.MODE_PRIVATE)
        .getString(ReadBookActivity.LAST_READER_BOOK, null)
    if (url != null) appDb.bookDao.getBook(url)?.takeIf { it.visibleOnNovelShelf }
        ?.let { return@withContext it }
    val history = appDb.readRecordDao.allShow.mapTo(hashSetOf()) { it.bookName }
    val novels = appDb.bookDao.all.filter { it.visibleOnNovelShelf }
    val ambiguous = novels.ambiguousTitles()
    novels.asSequence().filter { it.durChapterIndex > 0 || it.durChapterPos > 0 ||
        it.authoredTitle in history || (it.name !in ambiguous && it.name in history) }
        .maxByOrNull { it.durChapterTime }
}

// Book.equals compares only the URL. A fresh emission must also redraw progress and cover changes.
private class Library(val books: List<Book>)

@Composable
internal fun LakeHome(host: MainActivity) {
    val nav = rememberNavController()
    val route by nav.currentBackStackEntryAsState()
    val page = route?.destination?.route ?: "shelf"
    var showDiscovery by remember { mutableStateOf(io.legado.app.help.config.AppConfig.showDiscovery) }
    DisposableEffect(host) {
        val prefs = host.defaultSharedPreferences
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == io.legado.app.constant.PreferKey.showDiscovery) {
                showDiscovery = io.legado.app.help.config.AppConfig.showDiscovery
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val pages = primaryShelfRoutes(showDiscovery)
    var searching by androidx.compose.runtime.saveable.rememberSaveable(page) { mutableStateOf(false) }
    var seed by androidx.compose.runtime.saveable.rememberSaveable(page) { mutableStateOf("") }
    var initialSearchRange by androidx.compose.runtime.saveable.rememberSaveable(page) { mutableStateOf(SearchSourceRange.ALL) }
    val searchModel: SearchViewModel = viewModel()
    fun openSearch(keyword: String = "", sourceUrl: String? = null) {
        seed = keyword
        initialSearchRange = sourceUrl?.let(SearchSourceRange::source) ?: SearchSourceRange.ALL
        searching = true
    }
    fun go(name: String) {
        if (page == name) return
        nav.navigate(name) {
            launchSingleTop = true
            popUpTo("shelf") { saveState = page in pages }
            restoreState = true
        }
    }
    LaunchedEffect(page, showDiscovery) {
        if (!showDiscovery && page == "discover") go("shelf")
    }
    val player by io.legado.app.service.BaseReadAloudService.nowPlaying.collectAsStateWithLifecycle()
    val miniSpace = with(LocalDensity.current) { (35.sp.toDp() + 27.dp).coerceAtLeast(68.dp) }
    val showPlayer = player != null && page in pages && !searching && WindowInsets.ime.getBottom(LocalDensity.current) == 0
    val layer = rememberGraphicsLayer()
    val view = LocalView.current
    var layerOrigin by remember { mutableStateOf(Offset.Zero) }
    val backdrop = remember(layer, view) { InkBackdrop(layer) { glassScreenPosition(view, layerOrigin) } }
    val liveGlass = android.os.Build.VERSION.SDK_INT >= 31 && !io.legado.app.help.config.AppConfig.isEInkMode
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val all by remember { appDb.bookDao.flowAll().map { Library(it.filter { b -> b.visibleOnNovelShelf }) } }.collectAsStateWithLifecycle(Library(emptyList()))
    val books = all.books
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
    val dockStyle = InkThemes.style(dark)
    val dockAccent = if (io.legado.app.help.config.AppConfig.isEInkMode) Ink else remember(dockStyle, dark, liveGlass) {
        Color(glassAccent(dockStyle, dark, liveGlass, GlassSurface.DOCK))
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Jade) else lightColorScheme(primary = Jade)) {
      CompositionLocalProvider(LocalInkBackdrop provides (if (liveGlass) backdrop else null)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { layerOrigin = it.positionInRoot() }
                .drawWithContent {
                    if (liveGlass) {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    } else drawContent()
                }.background(Paper)) {
                NavHost(nav,"shelf", modifier = Modifier.padding(bottom = if (showPlayer) miniSpace else 0.dp),
                    enterTransition = { if (!InkAppearance.motionEnabled) androidx.compose.animation.EnterTransition.None else fadeIn(tween(180)) + slideInVertically(tween(InkGlass.motion)) { it / 44 } },
                    exitTransition = { if (!InkAppearance.motionEnabled) androidx.compose.animation.ExitTransition.None else fadeOut(tween(145)) },
                    popEnterTransition = { if (!InkAppearance.motionEnabled) androidx.compose.animation.EnterTransition.None else fadeIn(tween(180)) + slideInVertically(tween(InkGlass.motion)) { -it / 44 } },
                    popExitTransition = { if (!InkAppearance.motionEnabled) androidx.compose.animation.ExitTransition.None else fadeOut(tween(145)) + androidx.compose.animation.slideOutVertically(tween(180)) { it / 44 } }) {
                    composable("shelf") {
                        Shelf(host, all, grid, searching, updates)
                    }
                    composable("discover") { if (showDiscovery) LakeDiscover(host,books, ::openSearch) }
                    composable("settings") { LakeSettings(host) { nav.navigate(it) } }
                    composable("rules") { RuleSettings(host) { nav.popBackStack() } }
                    composable("advancedSettings") {
                        AdvancedSettings(open = { nav.navigate(it) }, back = { nav.popBackStack() })
                    }
                    composable("appearance") { AppearancePage(host) { nav.popBackStack() } }
                    composable("readingSettings") { ReadingSettings { nav.popBackStack() } }
                    composable("general") { GeneralSettings(host) { nav.popBackStack() } }
                    composable("rss") { SubscriptionPage(host) { nav.popBackStack() } }
                    composable("readingHistory") { ReadingFootprint(host, books, all, 1) { nav.popBackStack() } }
                    composable("readingFootprint") { ReadingFootprint(host, books, all) { nav.popBackStack() } }
                    composable("collection") { CollectionPage(host, books, all) { nav.popBackStack() } }
                    composable("storage") { StoragePage(host) { nav.popBackStack() } }
                    composable("about") { AboutPage(host) { nav.popBackStack() } }
                    composable("versionUpdate") { VersionUpdatePage(host) { nav.popBackStack() } }
                    composable("logManagement") { LogManagementPage(host) { nav.popBackStack() } }
                    composable("networkTools") { NetworkToolsPage(host) { nav.popBackStack() } }
                    composable("backup") { LakeBackup(host) }
                }
            }
            // Secondary pages have their own back affordance. Keep the main dock and global
            // search only on the three primary destinations.
            if (searching && page in pages) {
                ShelfSearch(host, searchModel, books, seed, initialSearchRange) {
                    searching = false
                    seed = ""
                    initialSearchRange = SearchSourceRange.ALL
                }
            } else if (page in pages && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                if (showPlayer) player?.let { now ->
                    MiniPlayer(host, now, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                        .padding(bottom = (PRIMARY_DOCK_OCCUPIED + 4).dp).padding(horizontal = 16.dp))
                }
                val height = PRIMARY_DOCK_HEIGHT.dp
                val tabInset = 4.dp
                val tabRadius = (height - tabInset * 2) / 2
                Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = PRIMARY_DOCK_MARGIN.dp).widthIn(max = 450.dp)
                    .fillMaxWidth().height(height),verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassPane(Modifier.weight(1f).fillMaxHeight(),height / 2,if (liveGlass) layer else null,dark,
                        sourceOrigin = { layerOrigin }, navigation = true) {
                        val active = pages.indexOf(page).let { if (it < 0) pages.lastIndex else it }
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val width = maxWidth / pages.size
                            val x = animateDpAsState(width * active, if (InkAppearance.motionEnabled) spring(.82f, 470f) else androidx.compose.animation.core.snap(), label = "active tab")
                            Spacer(Modifier.offset { androidx.compose.ui.unit.IntOffset(x.value.roundToPx(), 0) }
                                .width(width).fillMaxHeight().padding(tabInset)
                                .glassSelection(dockAccent.copy(if (dark) .20f else .16f), RoundedCornerShape(tabRadius)))
                        }
                        Row(Modifier.fillMaxSize(),verticalAlignment = Alignment.CenterVertically) {
                            pages.forEachIndexed { i, destination ->
                                val (label, icon) = when (destination) {
                                    "shelf" -> "书架" to R.drawable.ic_lake_tab_books
                                    "discover" -> "发现" to R.drawable.ic_lake_tab_explore
                                    else -> "我的" to R.drawable.ic_lake_tab_person
                                }
                                val selected = i == active
                                val tint by androidx.compose.animation.animateColorAsState(if (selected) dockAccent else Ink,
                                    animationSpec = if (InkAppearance.motionEnabled) tween(150) else snap(), label = "ink")
                                val scale by animateFloatAsState(if (selected) 1.08f else 1f,
                                    if (InkAppearance.motionEnabled) spring() else snap(), label = "tab")
                                Column(Modifier.weight(1f).fillMaxHeight().padding(tabInset).clip(RoundedCornerShape(tabRadius))
                                    .inkClick(tick = !selected) {
                                    if (selected && i == 0) scope.launch {
                                        // The fixed 3D shelf has no lazy grid to scroll.
                                        if (host.getSharedPreferences("lake_shelf", android.content.Context.MODE_PRIVATE)
                                                .getString("layout", null) != "carousel") {
                                            if (InkAppearance.motionEnabled) grid.animateScrollToItem(0) else grid.scrollToItem(0)
                                        }
                                    }
                                    else go(destination)
                                },horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Icon(painterResource(icon), null, Modifier.size(22.dp).scale(scale), tint = tint)
                                    Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                }
                            }
                        }
                    }
                    GlassPane(Modifier.size(height),height / 2,if (liveGlass) layer else null,dark,
                        sourceOrigin = { layerOrigin }, navigation = true) {
                        val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        IconButton({ openSearch() }, Modifier.fillMaxSize().inkPress(source, glass = true), interactionSource = source) {
                            Icon(painterResource(R.drawable.ic_search), "搜索书籍", Modifier.size(26.dp), tint = Ink)
                        }
                    }
                }
            }
        }
        UpdateSheet(host, host.updates)
        if (host.sourceManagerVisible) SourceManagerSheet(host, host.sourceImports) { host.sourceManagerVisible = false }
      }
    }
}

@Composable
internal fun LakeArt(modifier: Modifier, carousel: Boolean = false, grid: Boolean = false) {
    val night = isSystemInDarkTheme()
    if (io.legado.app.help.config.AppConfig.isEInkMode) Box(modifier.background(Color.White))
    else SceneArt(InkThemes.style(night), night, modifier, carousel || grid)
}

@Composable
internal fun LakeTitle(text: String) {
    Text(text, fontSize = 31.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = Ink)
}

@Composable
internal fun Bubble(icon: Int, title: String, click: () -> Unit) =
    Bubble(icon, title, null, null, click)

@Composable
internal fun Bubble(icon: Int, title: String, longLabel: String?, longClick: (() -> Unit)?, click: () -> Unit) {
    Box(Modifier.size(48.dp),contentAlignment = Alignment.Center) {
        GlassPane(Modifier.size(42.dp),21.dp,dark = isSystemInDarkTheme(), surface = GlassSurface.CONTROL) {}
        val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        if (longClick != null) {
            Box(Modifier.fillMaxSize().clip(CircleShape).inkPress(source, glass = true)
                .combinedClickable(interactionSource = source, indication = LocalIndication.current,
                    role = androidx.compose.ui.semantics.Role.Button, onLongClickLabel = longLabel,
                    onLongClick = longClick, onClick = click), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), title, Modifier.size(24.dp), tint = Ink)
            }
        } else IconButton(click, Modifier.fillMaxSize().inkPress(source, glass = true), interactionSource = source) {
            Icon(painterResource(icon), title, Modifier.size(22.dp), tint = Ink)
        }
    }
}

@Composable
internal fun Jacket(name: String, author: String, cover: String?, origin: String, modifier: Modifier, ratio: Float = 5f/7f, framed: Boolean = true) {
    key(name,author,cover,origin) {
        if (name == "山海来信" && cover.isNullOrBlank() && origin == "loc_book") {
            Box(modifier.aspectRatio(ratio).then(if (framed && !io.legado.app.help.config.AppConfig.isEInkMode)
                Modifier.shadow(4.dp,RoundedCornerShape(7.dp)) else Modifier).background(Color(0xffe5f2f2))) {
                LakeArt(Modifier.fillMaxSize())
                Text("山\n海\n来\n信",Modifier.padding(7.dp), fontFamily = FontFamily.Serif,
                    color = Color(0xff11373b),fontSize = 12.sp,lineHeight = 15.sp)
            }
        } else AndroidView(factory = { ctx ->
            CoverImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                load(cover,name,author,io.legado.app.help.config.AppConfig.loadCoverOnlyWifi,origin)
            }
        }, modifier = modifier.aspectRatio(ratio).then(if (framed && !io.legado.app.help.config.AppConfig.isEInkMode) Modifier.shadow(4.dp, RoundedCornerShape(7.dp)) else Modifier))
    }
}

/** Small shelf covers use the same radius/shadow preferences as the main covers. */
@Composable
internal fun ShelfJacket(book: Book, modifier: Modifier) {
    val style = LocalShelf.current
    val eink = io.legado.app.help.config.AppConfig.isEInkMode
    val shape = RoundedCornerShape((3 + 4 * style[ShelfOption.Radius]).dp)
    val shadow = !eink && style.show(ShelfOption.Shadow)
    Jacket(book.name, book.author, book.getDisplayCover(), book.origin,
        modifier.shadow(if (shadow) 4.dp else 0.dp, shape, clip = false).clip(shape), framed = false)
}

@Composable
internal fun ShelfCover(entry: ShelfEntry, modifier: Modifier, current: Boolean, onlyCover: Boolean = false) {
    val book = entry.book
    val style = LocalShelf.current
    val compact = style[ShelfOption.Columns] > 0
    val narrow = style[ShelfOption.Columns] == 2
    val shape = RoundedCornerShape((5 + 5 * style[ShelfOption.Radius]).dp)
    val eink = io.legado.app.help.config.AppConfig.isEInkMode
    val shadow = !eink && style.show(ShelfOption.Shadow)
    Box(modifier.then(if (onlyCover) Modifier.semantics { contentDescription = book.name } else Modifier).shadow(if (shadow) 7.dp else 0.dp,shape,clip = false,ambientColor = Color(0x42324441),
        spotColor = Color(0x60324441)).shadow(if (shadow) 1.dp else 0.dp,shape,clip = true)
         .border(if (current) 1.25.dp else .6.dp,
            if (eink) Color.Black else if (current) Jade.copy(.75f) else Color.White.copy(.38f),shape)) {
        if (onlyCover) {
            Jacket(book.name,book.author,book.getDisplayCover(),book.origin,Modifier.fillMaxWidth(),ratio = .76f,framed = false)
            return@Box
        }
        val layer = rememberGraphicsLayer()
        var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        Jacket(book.name,book.author,book.getDisplayCover(),book.origin,
            Modifier.fillMaxWidth()
                .onGloballyPositioned { origin = it.positionInRoot() }
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }, ratio = .76f,framed = false)
        Column(Modifier.matchParentSize().padding(if (compact) 3.dp else 5.dp)) {
            ShelfFlags(entry,Modifier.align(Alignment.Start).padding(bottom = 2.dp), compact = narrow)
            val unread = entry.unread
            if (unread > 0 && style.show(ShelfOption.Unread)) {
                GlassPane(Modifier.align(Alignment.End)
                    .clearAndSetSemantics { contentDescription = "未读 $unread 章" },
                    12.dp, layer, dark = true, sourceOrigin = { origin }) {
                    Row(Modifier.background(if (eink) Color.White else Color.Black.copy(.16f)).padding(horizontal = if (compact) 4.dp else 6.dp,vertical = if (compact) 1.dp else 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!compact) Spacer(Modifier.size(6.dp).background(if (eink) Color.Black else Color(0xffb5e8e0),RoundedCornerShape(50)))
                        Text(shelfBadgeNumber(unread, narrow),Modifier.padding(start = if (compact) 0.dp else 4.dp),maxLines = 1,fontSize = if (compact) 10.sp else 11.sp,lineHeight = 15.sp,
                            fontFamily = FontFamily.Monospace,fontWeight = FontWeight.Medium,color = if (eink) Color.Black else Color.White)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (entry.hasUpdates && style.show(ShelfOption.Updates)) {
                ChapterUpdateBadge(entry.updateCount, Modifier.align(Alignment.Start),compact)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelf(host: MainActivity, library: Library, grid: LazyGridState, searching: Boolean,
                  updates: MainViewModel) {
    val books = library.books
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val prefs = remember(host) { host.getSharedPreferences("lake_shelf", android.content.Context.MODE_PRIVATE) }
    val style = remember(prefs) { ShelfStyle(prefs) }
    var popup by remember { mutableStateOf(false) }
    var appearance by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var groupId by remember(prefs) { mutableLongStateOf(prefs.getLong("current_group",-1L)) }
    LaunchedEffect(groupId) { prefs.edit().putLong("current_group",groupId).apply() }
    val groups by remember { appDb.bookGroupDao.flowSelect() }.collectAsStateWithLifecycle(null)
    val custom = groups.orEmpty().filter { it.groupId > 0 }
    val mask = custom.fold(0L) { value, group -> value or group.groupId }
    val active = custom.find { it.groupId == groupId }
    LaunchedEffect(groups,groupId) {
        if (groups != null && groupId > 0 && active == null) groupId = -1L
    }
    val batch = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.data?.getBooleanExtra("checkBooks",false) == true) {
            val urls = prefs.getStringSet("pending_check",emptySet()).orEmpty()
            prefs.edit().remove("pending_check").apply()
            updates.checkSelection(books.filter { it.bookUrl in urls })
        }
    }
    fun manage(cache: Boolean, sortingBooks: Boolean = false) = batch.launch(android.content.Intent(host,
        io.legado.app.ui.book.manage.BookshelfManageActivity::class.java).apply {
        putExtra("cacheMode",cache)
        putExtra("groupId",groupId)
        putExtra("startSorting", sortingBooks)
    })
    val marks = remember(host) { host.getSharedPreferences("shelf_read_marks",0) }
    var revision by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf(false) }
    var unknown by remember { mutableStateOf(prefs.getBoolean("check_unknown",false)) }
    var currentTools by remember { mutableStateOf<String?>(null) }
    var currentToolsPage by remember { mutableStateOf("") }
    var focusUrl by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pickedForSwitch by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    fun focusBook(url: String) {
        focusUrl = url
        pickedForSwitch = url
    }
    var target by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val handleChapter: (Triple<Int, Int, Boolean>?) -> Unit = { result ->
        val b = books.find { it.bookUrl == target }
        if (b != null && result != null) host.startActivityForBook(b) {
            putExtra("shelfChapter",result.first)
            putExtra("shelfPosition",result.second)
        }
        target = null
    }
    val toc = androidx.activity.compose.rememberLauncherForActivityResult(TocActivityResult(), handleChapter)
    val latest = androidx.activity.compose.rememberLauncherForActivityResult(
        TocActivityResult(TocActivityResult.Destination.LATEST), handleChapter)
    val tools = remember(toc, latest) { ShelfTools({ focusBook(it.book.bookUrl); currentToolsPage = ""; currentTools = it.book.bookUrl },
        { focusBook(it.bookUrl); target = it.bookUrl; toc.launch(it.bookUrl) },
        { focusBook(it.bookUrl); target = it.bookUrl; latest.launch(it.bookUrl) }, { report = true }) }
    val manager: io.legado.app.ui.book.manage.BookshelfManageViewModel = viewModel()
    var mode by remember(prefs) {
        val previous = if (prefs.getBoolean("list_mode",false)) "list" else "grid"
        mutableStateOf(prefs.getString("layout",previous))
    }
    var choosingLayout by remember { mutableStateOf(false) }
    var filteringFromToolbar by remember { mutableStateOf(false) }
    val listMode = mode == "list"
    val physical = mode == "physical"
    val ledgeMaterial = if (physical) physicalShelfMaterial(style[ShelfOption.PhysicalMaterial]) else PhysicalShelfMaterial.Glass
    val bookBinding = if (physical) physicalBookBinding(style[ShelfOption.PhysicalBinding]) else null
    val grouped = mode == "grouped"
    val groupedOverview = grouped && groupId == -1L
    val groupedPresentation = style[ShelfOption.GroupedSpines]
    val groupedSpines = groupedPresentation == 1
    val groupedFolders = groupedPresentation == 2 && groupedOverview
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val carousel = mode == "carousel" && books.isNotEmpty()
    val standard = !carousel && books.isNotEmpty()
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val defaultSort = prefs.getInt("shelf_sort",prefs.getInt(if (listMode) "list_sort" else "grid_sort",0))
    val inherited = when (active?.bookSort) {
        0 -> 1
        1 -> 0
        2 -> 3
        3 -> 4
        4 -> 5
        else -> if (groupId == RECENT_GROUP) 1 else defaultSort
    }
    var sort by remember(groupId,inherited) { mutableIntStateOf(prefs.getInt("order_$groupId",inherited).coerceIn(0,5)) }
    val sortShelf: (Int) -> Unit = {
        if (it == 4) manage(false, sortingBooks = true)
        else {
            sort = it
            prefs.edit().putInt("order_$groupId",it).apply()
        }
    }
    val history by remember { appDb.readRecordDao.watchedTitles().map { it.toSet() } }
        .collectAsStateWithLifecycle(emptySet())
    var lastUrl by remember { mutableStateOf(prefs.getString(ReadBookActivity.LAST_READER_BOOK,null)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == ReadBookActivity.LAST_READER_BOOK) lastUrl = store.getString(key, null)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    DisposableEffect(marks) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "revision") revision++
        }
        marks.registerOnSharedPreferenceChangeListener(listener)
        ManualShelfOrder.prefs.registerOnSharedPreferenceChangeListener(listener)
        ShelfPins.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            marks.unregisterOnSharedPreferenceChangeListener(listener)
            ManualShelfOrder.prefs.unregisterOnSharedPreferenceChangeListener(listener)
            ShelfPins.prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    LaunchedEffect(revision, groupId) {
        sort = prefs.getInt("order_$groupId", inherited).coerceIn(0, 5)
    }
    val allEntries = remember(library,history,lastUrl,revision) {
        val ambiguous = books.ambiguousTitles()
        books.map { ShelfEntry(it, it.bookUrl == lastUrl || it.authoredTitle in history ||
            (it.name !in ambiguous && it.name in history),marks.getInt(it.bookUrl,0),ShelfPins.has(it)) }
    }
    val entries = remember(allEntries,groupId,mask) {
        allEntries.inGroup(groupId,mask)
    }
    if (sorting) ShelfSort(sort,sortShelf) { sorting = false }
    if (picking) ShelfGroups(host,custom,allEntries,groupId,mask,{ picking = false }) {
        groupId = it
        filter = 0
        focusUrl = null
        pickedForSwitch = null
        grid.requestScrollToItem(0)
    }
    LaunchedEffect(style.show(ShelfOption.Filters)) {
        if (!style.show(ShelfOption.Filters)) filter = 0
    }
    val displayed = remember(entries,filter,sort,groupId,revision) {
        val ordered = entries.shelfFilter(filter).sortedForShelf(sort)
        val positions = if (sort == 4) ManualShelfOrder.positions(groupId) else emptyMap()
        val arranged = if (positions.isEmpty()) ordered else ordered.sortedBy { positions[it.book.bookUrl] ?: Int.MAX_VALUE }
        arranged.sortedByDescending { it.pinned }
    }
    val groupSections = remember(groupedOverview, groups, displayed, mask) {
        if (groupedOverview && groups != null) groupedShelfSections(displayed, custom, mask) else emptyList()
    }
    var foldedGroups by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(longArrayOf()) }
    val groupPageAnchors = remember(prefs) {
        mutableStateMapOf<Long, String>().apply {
            prefs.all.forEach { (key, value) ->
                if (key.startsWith("group_page_anchor_") && value is String)
                    key.removePrefix("group_page_anchor_").toLongOrNull()?.let { put(it, value) }
            }
        }
    }
    fun saveGroupAnchor(id: Long, url: String) {
        if (groupPageAnchors[id] != url) {
            groupPageAnchors[id] = url
            prefs.edit().putString("group_page_anchor_$id", url).apply()
        }
    }
    var pendingGroupAnchor by remember { mutableStateOf<String?>(null) }
    fun openGroupedSection(section: GroupedShelfSection) {
        pendingGroupAnchor = groupPageAnchors[section.id]
        groupId = section.id
        grid.requestScrollToItem(0)
    }
    val groupToolbarOffset = with(LocalDensity.current) { (top + 64.dp).roundToPx() }
    fun returnToGroupOverview() {
        val previousGroup = groupId
        val sections = if (groups != null) groupedShelfSections(allEntries.shelfFilter(filter), custom, mask) else emptyList()
        val index = sections.indexOfFirst { it.id == previousGroup }
        groupId = -1L
        if (index > 0) grid.requestScrollToItem(SHELF_HEADER_ITEM_COUNT + index, -groupToolbarOffset)
        else grid.requestScrollToItem(0)
    }
    androidx.activity.compose.BackHandler(enabled = grouped && !groupedOverview && !searching && !picking && !appearance) {
        returnToGroupOverview()
    }
    val recentBooks = remember(entries,lastUrl) { entries.recentReading(lastUrl) }
    val recent = recentBooks.firstOrNull()
    var expandedRow by remember(mode, groupId, filter, sort) { mutableStateOf<String?>(null) }
    LaunchedEffect(grid.isScrollInProgress) { if (grid.isScrollInProgress) expandedRow = null }
    val count = if (grouped) groupedShelfGridColumns(groupedPresentation, groupedOverview, screenWidth)
        else shelfLayoutColumns(mode, style[ShelfOption.Columns], style[ShelfOption.PhysicalColumns])
    LaunchedEffect(groupId, displayed, count, pendingGroupAnchor) {
        val url = pendingGroupAnchor ?: return@LaunchedEffect
        if (grouped && !groupedOverview) {
            val index = displayed.indexOfFirst { it.book.bookUrl == url }
            if (index >= 0) grid.requestScrollToItem(SHELF_HEADER_ITEM_COUNT + index / count * count, -groupToolbarOffset)
        }
        pendingGroupAnchor = null
    }
    LaunchedEffect(grouped, groupId, displayed) {
        if (!grouped || groupId < 0) return@LaunchedEffect
        var wasScrolling = false
        snapshotFlow {
            grid.isScrollInProgress to grid.layoutInfo.visibleItemsInfo.firstOrNull {
                it.key.toString().startsWith("book:") && it.offset.y + it.size.height > groupToolbarOffset
            }?.key?.toString()?.removePrefix("book:")
        }.collect { (scrolling, url) ->
            if (wasScrolling && !scrolling && url != null && displayed.any { it.book.bookUrl == url })
                saveGroupAnchor(groupId, url)
            wasScrolling = scrolling
        }
    }
    val dark = isSystemInDarkTheme()
    var importing by remember { mutableStateOf(false) }
    if (importing) ShelfImport(
        close = { importing = false },
        local = { host.startActivity<ImportBookActivity>() },
        scan = { host.startActivity<ImportBookActivity> { putExtra("scanFolder",true) } },
        remote = { host.startActivity<io.legado.app.ui.book.import.remote.RemoteBookActivity>() },
        addUrl = { url ->
            io.legado.app.ui.association.AddToBookshelfDialog(url).show(host.supportFragmentManager, "addBookUrl")
        }
    )
    val refresh by updates.shelfRefresh.collectAsStateWithLifecycle()
    val lastReport by updates.shelfReport.collectAsStateWithLifecycle()
    val canCheck = active?.enableRefresh != false
    fun checkGroup() {
        if (refresh.running || !canCheck) report = true
        else updates.refreshOngoing(entries,unknown)
    }
    currentTools?.let { url ->
        allEntries.find { it.book.bookUrl == url }?.let { entry ->
            ShelfActions(host,entry,custom,updates,manager,tools, initialPage = currentToolsPage) { currentTools = null; currentToolsPage = "" }
        }
    }
    if (report) UpdatePanel(if (refresh.running) refresh else lastReport,entries,allEntries,canCheck,unknown,
        { unknown = it; prefs.edit().putBoolean("check_unknown",it).apply() },updates,{ report = false }) {
        groupId = it
        filter = 0
        focusUrl = null
        pickedForSwitch = null
        grid.requestScrollToItem(0)
    }
    val shelfPaper = if (standard && !dark && !io.legado.app.help.config.AppConfig.isEInkMode) GridPaper else Paper
    val toolbarHeight = top + 64.dp
    val density = LocalDensity.current
    val toolbarHeightPx = with(density) { toolbarHeight.roundToPx() }
    val compactThresholdPx = with(density) { 24.dp.roundToPx() }
    // Derive the collapsed state from the scrolling hero's position, not a layout height
    // mutation: the sticky row keeps one stable size and the grid's book anchors stay put.
    val gridCompact by remember(grid, toolbarHeightPx, compactThresholdPx) {
        derivedStateOf {
            val hero = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "header" }
            shelfToolbarCompact(hero?.offset?.y, toolbarHeightPx, compactThresholdPx,
                grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > compactThresholdPx ||
                    grid.layoutInfo.visibleItemsInfo.any { it.index >= SHELF_HEADER_ITEM_COUNT })
        }
    }
    val compact = !carousel && gridCompact
    fun changeGroupedPresentation(presentation: Int) {
        if (presentation == 2 && !groupedOverview) {
            style.set(ShelfOption.GroupedSpines, presentation)
            returnToGroupOverview()
            return
        }
        if (presentation == groupedPresentation) return
        if (groupedOverview && gridCompact) {
            val firstGroup = grid.layoutInfo.visibleItemsInfo.firstOrNull {
                it.key.toString().startsWith("grouped:") && it.offset.y + it.size.height > toolbarHeightPx
            }?.key?.toString()?.substringAfter("grouped:")?.toLongOrNull()
            val index = groupSections.indexOfFirst { it.id == firstGroup }
            if (index >= 0) grid.requestScrollToItem(SHELF_HEADER_ITEM_COUNT + index, -toolbarHeightPx)
        } else if (!groupedOverview && gridCompact) {
            val visible = grid.layoutInfo.visibleItemsInfo.filter { it.key.toString().startsWith("book:") }
            val first = visible.firstOrNull { it.offset.y >= toolbarHeightPx }
                ?: visible.firstOrNull { it.offset.y + it.size.height > toolbarHeightPx }
            if (first != null) {
                val previous = displayed.indexOfFirst { it.book.bookUrl == focusUrl }
                val anchor = shelfAnchor(first.index - SHELF_HEADER_ITEM_COUNT, previous, count, displayed.size)
                val nextColumns = groupedShelfGridColumns(presentation, false, screenWidth)
                if (anchor >= 0) grid.requestScrollToItem(SHELF_HEADER_ITEM_COUNT + anchor / nextColumns * nextColumns, -toolbarHeightPx)
            }
        }
        style.set(ShelfOption.GroupedSpines, presentation)
    }
    if (appearance) {
        val previewGroups = remember(allEntries, custom, mask, sort) {
            groupedShelfSections(allEntries.sortedForShelf(sort), custom, mask)
        }
        ShelfAppearance(style, mode, previewGroups, onGroupPresentation = { value ->
            if (grouped) changeGroupedPresentation(value) else style.set(ShelfOption.GroupedSpines, value)
        }) { appearance = false }
    }
    val layouts = listOf(
        Triple("grid", R.drawable.ic_shelf_grid, "网格"),
        Triple("list", R.drawable.ic_shelf_list, "列表"),
        Triple("carousel", R.drawable.ic_shelf_depth, "3D 轮播"),
        Triple("physical", R.drawable.ic_shelf_physical, "立体书架"),
        Triple("grouped", R.drawable.ic_groups, "分组书架")
    )
    if (choosingLayout) InkSheet({ choosingLayout = false }) {
        Text("书架布局",Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
            fontWeight = FontWeight.Bold,fontSize = 19.sp,color = Ink)
        layouts.forEach { (layout,icon,label) ->
            val selected = layout == mode
            Row(Modifier.fillMaxWidth().clickable {
                if (layout != mode) {
                    val previous = displayed.indexOfFirst { it.book.bookUrl == focusUrl }
                    val visible = grid.layoutInfo.visibleItemsInfo.filter { it.key.toString().startsWith("book:") }
                    val first = visible.firstOrNull { it.offset.y >= toolbarHeightPx }
                        ?: visible.firstOrNull { it.offset.y + it.size.height > toolbarHeightPx }
                    // Near the end the grid may not scroll far enough to put the target row first.
                    val explicit = displayed.indexOfFirst { it.book.bookUrl == pickedForSwitch }
                    val lastRead = displayed.indexOfFirst { it.book.bookUrl == lastUrl }
                    val keepCurrent = !grid.canScrollForward && previous >= 0 && visible.any {
                        it.key == "book:$focusUrl" && it.offset.y >= toolbarHeightPx
                    }
                    val anchor = if (groupedOverview) {
                        val firstGroup = grid.layoutInfo.visibleItemsInfo.firstOrNull {
                            it.key.toString().startsWith("grouped:") && it.offset.y + it.size.height > toolbarHeightPx
                        }?.key?.toString()?.substringAfter("grouped:")?.toLongOrNull()
                        val section = groupSections.firstOrNull { it.id == firstGroup }
                        val visibleUrl = section?.let { groupPageAnchors[it.id] ?: it.books.firstOrNull()?.book?.bookUrl }
                        when {
                            explicit >= 0 -> explicit
                            visibleUrl != null -> displayed.indexOfFirst { it.book.bookUrl == visibleUrl }
                                .takeIf { it >= 0 } ?: lastRead.coerceAtLeast(0)
                            else -> lastRead.coerceAtLeast(0)
                        }
                    } else switchShelfAnchor(displayed.size, explicit, previous, lastRead,
                        first?.let { it.index - SHELF_HEADER_ITEM_COUNT }, count, carousel, keepCurrent)
                    focusUrl = displayed.getOrNull(anchor)?.book?.bookUrl
                    pickedForSwitch = null
                    if (layout == "grouped") {
                        // Enter the all-group overview; keep the selected book in its real group.
                        val sections = if (groups != null) groupedShelfSections(allEntries.shelfFilter(filter), custom, mask) else emptyList()
                        val preferred = sections.indexOfFirst { it.id == groupId && it.books.any { e -> e.book.bookUrl == focusUrl } }
                        val sectionIndex = if (preferred >= 0) preferred else sections.indexOfFirst { it.books.any { e -> e.book.bookUrl == focusUrl } }
                        val section = sections.getOrNull(sectionIndex)
                        if (section != null) {
                            focusUrl?.let { saveGroupAnchor(section.id, it) }
                            foldedGroups = foldedGroups.filter { it != section.id }.toLongArray()
                        }
                        groupId = -1L
                        if (sectionIndex > 0 || (sectionIndex == 0 && compact))
                            grid.requestScrollToItem(SHELF_HEADER_ITEM_COUNT + sectionIndex, -toolbarHeightPx)
                        else grid.requestScrollToItem(0)
                    } else if (layout != "carousel") {
                        val columns = shelfLayoutColumns(layout, style[ShelfOption.Columns], style[ShelfOption.PhysicalColumns])
                        if (anchor < 0 || (anchor == 0 && !compact)) grid.requestScrollToItem(0)
                        else grid.requestScrollToItem(SHELF_HEADER_ITEM_COUNT + anchor / columns * columns, -toolbarHeightPx)
                    }
                    mode = layout
                    prefs.edit().putString("layout",layout).apply()
                }
                choosingLayout = false
            }.padding(horizontal = 22.dp, vertical = 15.dp),verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon),null,Modifier.size(21.dp),tint = if (selected) Jade else Ink)
                Text(label,Modifier.weight(1f).padding(start = 14.dp),fontSize = 16.sp,color = if (selected) Jade else Ink)
                InkCheck(selected)
            }
        }
    }
    if (filteringFromToolbar) AdvancedShelfFilter(filter, { filteringFromToolbar = false }) {
        filter = it
        grid.requestScrollToItem(0)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalShelf provides style,LocalShelfTools provides tools) {
    ShelfPull(refresh, top, !searching, { checkGroup() }, { report = true }) {
        val toolbar: @Composable () -> Unit = {
            Box(Modifier.fillMaxWidth().height(toolbarHeight).background(shelfPaper)) {
                if (compact) HorizontalDivider(Modifier.align(Alignment.BottomCenter),
                    color = Ink.copy(.08f), thickness = 1.dp)
                if (!searching) Row(Modifier.padding(start = 18.dp, end = 12.dp, top = top + 4.dp)
                    .fillMaxWidth().height(56.dp),verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).pointerInput(groupId,custom,allEntries,carousel) {
                        if (carousel) return@pointerInput
                        val order = listOf(-1L) + smartNames.keys.filter {
                            it == groupId || allEntries.inGroup(it,mask).isNotEmpty()
                        } + custom.map { it.groupId } + 0L
                        var drag = 0f
                        detectHorizontalDragGestures(onDragStart = { drag = 0f },onDragEnd = {
                            if (kotlin.math.abs(drag) >= 42.dp.toPx()) {
                                order.getOrNull(order.indexOf(groupId) + if (drag < 0) 1 else -1)?.let {
                                    groupId = it
                                    filter = 0
                                    focusUrl = null
                                    pickedForSwitch = null
                                    grid.requestScrollToItem(0)
                                }
                            }
                        }) { _,dx -> drag += dx }
                    }.inkClick(true) { picking = true },
                        verticalAlignment = Alignment.CenterVertically) {
                        val title = if (groupId == -1L) "书架" else active?.groupName ?: smartNames[groupId] ?: "未分组"
                        val titleSize by animateFloatAsState(
                            if (compact) 21f else if (groupId == -1L) 29f else 23f,
                            if (InkAppearance.motionEnabled) tween(150) else snap(), label = "shelf title")
                        Text(title,Modifier.weight(1f,false),color = Ink,fontSize = titleSize.sp,
                            fontFamily = if (groupId == -1L) FontFamily.Serif else FontFamily.Default,
                            fontWeight = FontWeight.Bold,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        Icon(painterResource(R.drawable.ic_arrow_drop_down),"切换书架分组",Modifier.size(24.dp),tint = Ink)
                    }
                    if (compact && style.show(ShelfOption.Filters)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.height(48.dp).widthIn(max = 76.dp).clip(CircleShape)
                                .clickable(onClickLabel = "筛选书架 · ${shelfFilterLabel(filter)}") { filteringFromToolbar = true },
                                contentAlignment = Alignment.Center) {
                                Text(if (filter == 0) "全部" else "${displayed.size}本", Modifier.background(Jade.copy(.12f), CircleShape)
                                    .padding(horizontal = 9.dp, vertical = 6.dp), fontSize = 12.sp,
                                    color = Jade, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (filter != 0) Box(Modifier.height(48.dp).width(32.dp)
                                .clickable(onClickLabel = "清除筛选") { filter = 0; grid.requestScrollToItem(0) },
                                contentAlignment = Alignment.Center) { Text("×", color = Jade, fontSize = 17.sp) }
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Bubble(layouts.firstOrNull { it.first == mode }?.second ?: R.drawable.ic_shelf_grid,
                        "切换书架布局") { choosingLayout = true }
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(
                        onClick = { checkGroup() },onLongClick = { report = true },
                        onLongClickLabel = "更新选项"),contentAlignment = Alignment.Center) {
                        GlassPane(Modifier.size(42.dp),21.dp,dark = dark, surface = GlassSurface.CONTROL) {}
                        if (refresh.running) InkRipple(Modifier.align(Alignment.Center).size(23.dp)
                            .semantics { contentDescription = "正在检查章节更新" })
                        else Icon(painterResource(R.drawable.ic_refresh_black_24dp),"检查章节更新",
                            Modifier.align(Alignment.Center).size(22.dp),tint = Ink)
                    }
                    Spacer(Modifier.width(4.dp))
                    Box {
                        Bubble(R.drawable.ic_more,"书架快捷操作") { popup = true }
                        if (popup) ShelfPopup(
                            close = { popup = false },
                            manage = { manage(false) },
                            groups = { io.legado.app.ui.book.group.GroupManageDialog().show(host.supportFragmentManager,"shelfGroups") },
                            importFile = { importing = true },
                            cache = { manage(true) },
                            appearance = { appearance = true },
                            order = shelfSortLabel(sort), sort = { sorting = true }
                        )
                    }
                }
            }
        }
        if (carousel) {
            // A fixed viewport: the summary and filters never move under the toolbar.
            // The cover consumes only the space left above the bottom dock and details.
            Column(Modifier.fillMaxSize().background(shelfPaper)
                .padding(bottom = bottom + (PRIMARY_DOCK_OCCUPIED + 2).dp)) {
                toolbar()
                // Dispatch vertical gestures to ShelfPull without moving the fixed carousel.
                // The pager continues to handle horizontal drags, even with a single book.
                val verticalDrag = rememberScrollableState { 0f }
                Box(Modifier.weight(1f).fillMaxWidth()
                    .scrollable(verticalDrag, Orientation.Vertical, enabled = !searching)) {
                    LakeArt(Modifier.fillMaxWidth().height(180.dp), carousel = true)
                    androidx.compose.runtime.key(groupId) {
                        ShelfCarousel(host,entries,displayed,Modifier.fillMaxSize().padding(top = 4.dp),
                            filter,{ filter = it },sort,focusUrl,{ filter = 0; if (entries.isEmpty()) groupId = -1L }) { focusUrl = it }
                    }
                }
            }
        } else {
            LazyVerticalGrid(GridCells.Fixed(count), state = grid,
                modifier = Modifier.fillMaxSize().background(shelfPaper)
                    .then(if (standard) Modifier.shelfFade(0.dp, bottom, shelfPaper) else Modifier),
                contentPadding = PaddingValues(bottom = bottom + (PRIMARY_DOCK_OCCUPIED + 12).dp)) {

                stickyHeader(key = "toolbar") { toolbar() }
                item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                    Box(Modifier.fillMaxWidth()) {
                        if (standard) {
                            LakeArt(Modifier.matchParentSize(),grid = true)
                            if (grouped) GroupedShelfHeader(entries, filter, displayed.size, groupSections.size,
                                groupedOverview, groupedPresentation, ::changeGroupedPresentation, { filter = it }, ::returnToGroupOverview)
                            else if (physical) PhysicalShelfHeader(entries, recentBooks, filter, displayed.size,
                                { filter = it }, { entry -> focusBook(entry.book.bookUrl); host.startActivityForBook(entry.book) })
                            else ShelfHeader(host,entries,recentBooks,filter,displayed.size,{ filter = it }, ::focusBook)
                        } else {
                            LakeArt(Modifier.matchParentSize())
                            GlassPane(Modifier.padding(start = 18.dp,end = 18.dp,top = 76.dp,bottom = 20.dp)
                                .fillMaxWidth(), 26.dp, dark = dark) {
                                Row(Modifier.fillMaxWidth().clickable { importing = true }.padding(14.dp)
                                    .heightIn(min = 84.dp),verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text("导入第一本书",color = Ink,fontSize = 19.sp,fontWeight = FontWeight.Bold)
                                        Text("支持本地 TXT 和 EPUB",color = Ink.copy(.72f),fontSize = 14.sp)
                                    }
                                    Icon(painterResource(R.drawable.ic_add),null,Modifier.size(24.dp),tint = Jade)
                                }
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
                                    host.toastOnUi("试读文件打开失败")
                                } finally { loading = false }
                            }
                        }) { Text("试读《山海来信》",color = Jade) }
                    }
                }
                if (books.isNotEmpty() && displayed.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        InkStatus(if (entries.isEmpty()) "这个分组还没有书籍" else "没有符合筛选条件的书籍",
                            action = if (entries.isEmpty()) "查看全部书籍" else "清除筛选") {
                            filter = 0
                            if (entries.isEmpty()) groupId = -1L
                            grid.requestScrollToItem(0)
                        }
                    }
                }
                if (groupedOverview) {
                    if (groups == null && displayed.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("正在加载分组…", Modifier.padding(18.dp), color = Ink.copy(.65f), fontSize = 14.sp)
                    }
                    items(groupSections, key = { "grouped:" + it.id },
                        span = { GridItemSpan(if (groupedFolders) 1 else maxLineSpan) }) { section ->
                        if (groupedFolders) GroupedFolderCard(section, open = { openGroupedSection(section) }, manage = {
                            val targetGroup = custom.firstOrNull { it.groupId == section.id }
                            if (targetGroup != null) io.legado.app.ui.book.group.GroupEditDialog(targetGroup)
                                .show(host.supportFragmentManager, "shelfGroupEdit")
                            else io.legado.app.ui.book.group.GroupManageDialog()
                                .show(host.supportFragmentManager, "shelfGroups")
                        })
                        else
                        GroupedShelfRow(section, section.id in foldedGroups, groupPageAnchors[section.id],
                            groupedSpines, count,
                            toggle = {
                                foldedGroups = if (section.id in foldedGroups)
                                    foldedGroups.filter { it != section.id }.toLongArray()
                                else foldedGroups + section.id
                            },
                            viewAll = { openGroupedSection(section) },
                            pageAnchor = { saveGroupAnchor(section.id, it) },
                            open = { entry -> saveGroupAnchor(section.id, entry.book.bookUrl); focusBook(entry.book.bookUrl); host.startActivityForBook(entry.book) }
                        )
                    }
                } else {
                itemsIndexed(displayed,key = { _, entry -> "book:" + entry.book.bookUrl }) { index,entry ->
                    val book = entry.book
                    val action = Modifier.combinedClickable(
                        onClick = {
                            if (grouped && groupId >= 0) saveGroupAnchor(groupId, book.bookUrl)
                            focusBook(book.bookUrl); host.startActivityForBook(book)
                        },
                        onLongClick = { tools.open(entry) }
                    )
                    if (listMode) {
                        SwipeShelfRow(entry, expandedRow == book.bookUrl, { expandedRow = if (it) book.bookUrl else null },
                            move = { focusBook(book.bookUrl); currentToolsPage = "移动分组"; currentTools = book.bookUrl }) {
                            ShelfListRow(entry, index == 0, index == displayed.lastIndex,
                                recent?.book?.bookUrl == book.bookUrl, action)
                        }
                    } else if (grouped && groupedSpines) GroupedSpineCell(entry, index % count, count, action)
                    else if (physical || grouped) PhysicalShelfCell(entry, index % count, count, action, ledgeMaterial, bookBinding)
                    else GridBook(entry, recent === entry && entry.read > 0, Modifier.fillMaxWidth().padding(horizontal = (12 - 3 * (count - 3)).dp,vertical = 4.dp).then(action))
                }
                // Complete the last glass ledge without adding fake books or changing book keys.
                if ((physical || grouped) && displayed.isNotEmpty()) {
                    val missing = physicalShelfFillers(displayed.size, count)
                    items(missing, key = { "physical-empty:$it" }) { i ->
                        if (grouped && groupedSpines) GroupedSpineCell(null, count - missing + i, count, Modifier)
                        else PhysicalShelfCell(null, count - missing + i, count, Modifier, ledgeMaterial, bookBinding)
                    }
                }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShelfPull(refresh: MainViewModel.ShelfRefresh, top: Dp, enabled: Boolean,
                      check: () -> Unit, details: () -> Unit, content: @Composable () -> Unit) {
    val pull = rememberPullToRefreshState()
    val view = androidx.compose.ui.platform.LocalView.current
    Box(Modifier.fillMaxSize().pullToRefresh(
        isRefreshing = refresh.running, state = pull, enabled = enabled, onRefresh = { view.inkTick(); check() }
    )) {
        content()
        val distance = pull.distanceFraction
        val dragging = !pull.isAnimating && !refresh.running && distance > 0f
        val message = when {
            dragging && distance >= 1f -> "松开检查连载"
            dragging -> "下拉检查连载"
            refresh.failed.isNotEmpty() -> refresh.message + " · 点此查看并重试"
            else -> refresh.message
        }
        if (enabled && message.isNotEmpty()) {
            val fraction = if (dragging) distance.coerceIn(0f, 1f) else 1f
            GlassPane(Modifier.align(Alignment.TopCenter).padding(horizontal = 22.dp).padding(top = top + 68.dp)
                .graphicsLayer {
                    alpha = fraction
                    translationY = (fraction - 1f) * 24.dp.toPx()
                }, 23.dp, dark = isSystemInDarkTheme()) {
                Row(Modifier.clickable(enabled = !dragging, onClickLabel = "查看章节更新", onClick = details)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (refresh.running || dragging) InkRipple(Modifier.size(18.dp), if (dragging) fraction else null)
                    Text(message,Modifier.weight(1f, false),fontSize = 13.sp,lineHeight = 18.sp,color = Ink,textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
