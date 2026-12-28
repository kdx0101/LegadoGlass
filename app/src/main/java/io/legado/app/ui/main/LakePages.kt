package io.legado.app.ui.main

import io.legado.app.utils.putPrefString
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.constant.PreferKey
import androidx.compose.foundation.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.asFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.ui.book.bookmark.AllBookmarkActivity
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.book.search.SearchViewModel
import io.legado.app.ui.book.source.manage.BookSourceActivity
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook

@Composable
internal fun PageFrame(title: String, back: (() -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LakeArt(Modifier.fillMaxWidth().height(204.dp))
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(17.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (back != null) {
                    Bubble(R.drawable.ic_arrow_back,"返回",back)
                    Spacer(Modifier.width(12.dp))
                }
                LakeTitle(title)
            }
            Spacer(Modifier.height(23.dp))
            body()
        }
    }
}

@Composable
internal fun SearchRow(name: String, author: String, cover: String?, origin: String,
                      note: String, action: () -> Unit) {
    GlassPane(Modifier.fillMaxWidth().padding(vertical = 5.dp), 20.dp, dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().inkClick(action = action).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Jacket(name,author,cover,origin,Modifier.width(56.dp))
            Column(Modifier.weight(1f).padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, color = Ink, fontSize = 18.sp,fontWeight = FontWeight.Bold,
                    maxLines = 2,lineHeight = 23.sp,overflow = TextOverflow.Ellipsis)
                Text(author,color = Ink.copy(.74f), fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                Text(note,color = Jade,fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(22.dp),tint = Jade)
        }
    }
}

@Composable
internal fun ShelfSearch(host: MainActivity, vm: SearchViewModel, books: List<Book>, seed: String, close: () -> Unit) {
    var query by rememberSaveable { mutableStateOf(seed) }
    var submitted by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable(query.trim()) { mutableIntStateOf(0) }
    val shelfKeys = remember(books) { books.map { it.name to it.author }.toSet() }
    val remote by remember(vm) { vm.searchBookLiveData.asFlow() }.collectAsStateWithLifecycle(emptyList())
    val busy by remember(vm) { vm.isSearchLiveData.asFlow() }.collectAsStateWithLifecycle(false)
    val sources by remember { appDb.bookSourceDao.flowNovelSources() }.collectAsStateWithLifecycle(emptyList())
    val local = remember(books,query) {
        books.filter { it.name.contains(query.trim(),true) || it.author.contains(query.trim(),true) }
    }
    val history by remember { appDb.searchKeywordDao.flowByTime() }
        .collectAsStateWithLifecycle(emptyList())
    val focus = LocalFocusManager.current
    fun submit() {
        focus.clearFocus()
        section = 0
        submitted = query.trim()
        if (submitted.isNotEmpty()) {
            vm.saveSearchKey(submitted)
            if (sources.isNotEmpty()) vm.search(submitted)
        }
    }
    val requester = remember { FocusRequester() }
    BackHandler(onBack = close)
    DisposableEffect(vm) { onDispose { vm.stop() } }
    LaunchedEffect(Unit) { if (seed.isNotBlank()) submit() else requester.requestFocus() }
    Box(Modifier.fillMaxSize().background(Ink.copy(.15f))
        .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null, onClick = close))
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Spacer(Modifier.fillMaxWidth().height(inset + 112.dp).background(
        androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Paper, .76f to Paper, 1f to Color.Transparent
        )
    ))
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()
        .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
        GlassPane(Modifier.weight(1f).height(46.dp),23.dp,dark = isSystemInDarkTheme()) {
            Row(Modifier.fillMaxSize().padding(start = 15.dp,end = 6.dp),verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search),null,Modifier.size(20.dp),tint = Ink)
                BasicTextField(query, { query = it },Modifier.weight(1f).padding(horizontal = 10.dp).focusRequester(requester),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                    singleLine = true, cursorBrush = SolidColor(Jade),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    decorationBox = { field ->
                        if (query.isEmpty()) Text("书名或作者",color = Ink.copy(.6f))
                        field()
                    })
                if (query.isNotEmpty()) IconButton({
                    vm.stop()
                    query = ""
                    submitted = ""
                }) { Icon(painterResource(R.drawable.ic_baseline_close),"清空",tint = Ink) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Bubble(R.drawable.ic_baseline_close,"关闭搜索",close)
        }
        if (query.isBlank()) return@Column
        Spacer(Modifier.height(10.dp))
        GlassPane(Modifier.fillMaxWidth().weight(1f,fill = false),24.dp,dark = isSystemInDarkTheme()) {
        Column(Modifier.background(Paper.copy(.94f)).padding(horizontal = 16.dp,vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            TextButton({ host.startActivity<BookSourceActivity>() }) {
                Text(if (sources.isEmpty()) "添加书源" else "可用书源 · ${sources.size}",color = Ink)
            }
            Spacer(Modifier.weight(1f))
            TextButton({ if(busy) vm.stop() else submit() }) { Text(if (busy) "停止" else "搜索", Modifier.background(Jade, CircleShape).padding(horizontal = 18.dp, vertical = 7.dp), color = Paper) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Jade)
        val searched = sources.isNotEmpty() && submitted.isNotEmpty() && query.trim() == submitted
        if (searched) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).selectableGroup()
                .background(Jade.copy(.09f), CircleShape).padding(3.dp)) {
                listOf("全部", "书架 ${local.size}", "在线 ${remote.size}").forEachIndexed { index, title ->
                    val active = section == index
                    Text(title, Modifier.weight(1f).clip(CircleShape)
                        .background(if (active) Jade else Color.Transparent)
                        .selectable(active, role = Role.Tab) { section = index }.padding(vertical = 9.dp),
                        textAlign = TextAlign.Center, color = if (active) Paper else Ink,
                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val resultScroll = remember(query.trim(), section, submitted) { LazyListState() }
        LazyColumn(state = resultScroll, contentPadding = PaddingValues(bottom = 12.dp)) {
            if (query.isBlank() && history.isNotEmpty()) item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(history.take(12), key = { it.word }) { key ->
                        Row(Modifier.clip(CircleShape).background(Jade.copy(.1f)),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(key.word, Modifier.widthIn(max = 170.dp).inkClick {
                                query = key.word
                                submit()
                            }.padding(start = 14.dp, top = 10.dp, bottom = 10.dp),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink, fontSize = 14.sp)
                            IconButton({ vm.deleteHistory(key) }, Modifier.size(40.dp)) {
                                Icon(painterResource(R.drawable.ic_baseline_close), "删除搜索记录 ${key.word}",
                                    Modifier.size(16.dp), tint = Jade)
                            }
                        }
                    }
                }
            }
            if (sources.isNotEmpty() && local.isEmpty() && query.trim() != submitted) item {
                Text("书架暂无匹配，点击搜索查找在线书籍", Modifier.padding(vertical = 14.dp), color = Ink.copy(.7f), fontSize = 14.sp)
            }
            if (!searched || section != 2) {
                if (searched && section == 1 && local.isEmpty()) item {
                    InkStatus("书架中没有匹配的书籍")
                }
                if (local.isNotEmpty()) item { Text("我的书架 · ${local.size}",color = Jade, fontSize = 14.sp,fontWeight = FontWeight.Medium) }
                items(local,key = { "local:"+it.bookUrl }) { book ->
                    SearchRow(book.name,book.author,book.getDisplayCover(),book.origin,book.durChapterTitle ?: "开始阅读") {
                        host.startActivityForBook(book)
                    }
                }
            }
            if (sources.isEmpty()) item {
                Text("当前仅搜索本地书架。添加书源后可在线搜索。",Modifier.padding(vertical = 16.dp),color = Ink.copy(.7f))
            } else if (searched && section != 1) {
                item {
                    Text(when {
                        busy -> "正在搜索 · 已找到 ${remote.size} 本"
                        remote.isEmpty() -> "暂无在线结果，试试其他书名或作者"
                        else -> "在线结果 · ${remote.size} 本"
                    }, Modifier.padding(vertical = 10.dp), color = Jade, fontSize = 14.sp)
                }
                if (remote.isEmpty()) item {
                    if (busy) InkRipple() else TextButton({ submit() }) { Text("重新搜索", color = Jade) }
                }
                itemsIndexed(remote) { index, result ->
                    DiscoveryBook(result, null, index == 0, index == remote.lastIndex,
                        (result.name to result.author) in shelfKeys, result.origins.size) {
                        host.startActivity<BookInfoActivity> {
                            putExtra("name",result.name)
                            putExtra("author",result.author)
                            putExtra("bookUrl",result.bookUrl)
                        }
                    }
                }
                if (remote.isNotEmpty() && vm.hasMore && !busy) item {
                    TextButton({ vm.search("") }, Modifier.fillMaxWidth()) { Text("加载更多", color = Jade) }
                }
            }
        }
        }
        }
    }
}

@Composable
internal fun SettingRow(label: String, icon: Int? = null, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).padding(horizontal = 20.dp,vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(painterResource(icon),null,Modifier.size(20.dp),tint = Jade)
            Spacer(Modifier.width(14.dp))
        }
        Text(label,Modifier.weight(1f),color = Ink,fontSize = 16.sp)
        Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(20.dp),tint = Ink.copy(.6f))
    }
}

@Composable
internal fun LakeSettings(host: MainActivity, open: (String) -> Unit) {
    var themeMode by remember { mutableStateOf(AppConfig.themeMode) }
    val stats = readingStats()
    val marks by remember { appDb.bookmarkDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    val rules by remember { appDb.replaceRuleDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    var revision by remember { mutableIntStateOf(0) }
    var usage by remember { mutableStateOf<Usage?>(null) }
    var backup by remember { mutableLongStateOf(0L) }
    LaunchedEffect(revision) {
        if (revision > 0) try {
            usage = measureStorage(host)
        } catch (e: java.io.IOException) { usage = null }
    }
    fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(host,bytes)
    var hasDirectory by remember { mutableStateOf(!AppConfig.backupPath.isNullOrBlank()) }
    LifecycleResumeEffect(Unit) {
        revision++
        backup = host.getSharedPreferences("lake_backup_status",0).getLong("localSuccess",0L)
        themeMode = AppConfig.themeMode
        hasDirectory = !AppConfig.backupPath.isNullOrBlank()
        onPauseOrDispose {}
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val paper = if (isSystemInDarkTheme()) Paper else GridPaper
    Box(Modifier.fillMaxSize().background(paper).shelfFade(top,bottom,paper)) {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            LakeArt(Modifier.fillMaxWidth().height(top + 166.dp),grid = true)
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 580.dp).fillMaxWidth()
                .padding(start = 16.dp,end = 16.dp,top = top + 16.dp,bottom = bottom + 112.dp)) {
                ReadingCard(stats) { open("readingStats") }
                ReadingShortcuts(host,listOf("${marks.size} 枚",stats?.let { "${it.books.size} 本" } ?: "—",
                    usage?.let { size(it.books) } ?: "—","${marks.count { it.content.isNotBlank() }} 条"),{ open("readingHistory") }) { open("excerpts") }
                SettingsGroup("阅读与管理") {
                    SettingsLink("阅读设置", R.drawable.ic_lake_open_book) { open("readingOptions") }
                    SettingsLine()
                    SettingsLink("外观设置", R.drawable.ic_image,
                        if (themeMode == "3") "墨水屏" else themeLabels.getOrNull(themeMode?.toIntOrNull() ?: 0)
                    ) { open("appearance") }
                    SettingsLine()
                    SettingsLink("规则管理", R.drawable.ic_toc,"替换规则 ${rules.count { it.isEnabled }} 条启用") { open("rules") }
                }
                SettingsGroup("数据与服务") {
                    SettingsLink("备份与同步",R.drawable.ic_outline_cloud_24,
                        if (backup > 0) "本地 · ${android.text.format.DateUtils.getRelativeTimeSpanString(backup)}" else if (hasDirectory) "已设置目录" else "未设置目录") { open("backup") }
                    SettingsLine()
                    SettingsLink("数据管理", R.drawable.ic_folder_outline, usage?.let { size(it.total) } ?: "存储与缓存") { open("storage") }
                }
                SettingsGroup("应用与设置") {
                    SettingsLink("通用设置", R.drawable.ic_settings) { open("general") }
                    SettingsLine()
                    SettingsLink("应用管理", R.drawable.ic_update, "日志与更新") { open("application") }
                    SettingsLine()
                    SettingsLink("关于墨舟", R.drawable.ic_lake_open_book, io.legado.app.BuildConfig.VERSION_NAME.removeSuffix("debug").trimEnd('-','.')) { open("about") }
                }
                Text(host.getString(R.string.ink_launch_tagline), Modifier.align(Alignment.CenterHorizontally)
                    .padding(vertical = 6.dp), color = Jade.copy(.8f), fontFamily = FontFamily.Serif,
                    fontSize = 13.sp, letterSpacing = 1.5.sp)
            }
        }
    }
}

@Composable
private fun ReadingShortcuts(host: MainActivity, counts: List<String>, history: () -> Unit, excerpts: () -> Unit) {
    GlassPane(Modifier.fillMaxWidth().padding(bottom = 18.dp), 24.dp, dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            @Composable fun Entry(index: Int, label: String, icon: Int, action: () -> Unit) {
                Column(Modifier.weight(1f).inkClick(tick = true, action = action).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(icon), null, Modifier.size(24.dp), tint = Jade)
                    Text(label, color = Ink, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Text(counts[index],color = Ink.copy(.63f),fontSize = 11.sp,maxLines = 1)
                }
            }
            Entry(0,"我的书签", R.drawable.ic_bookmark) { host.startActivity<AllBookmarkActivity>() }
            Entry(1,"阅读记录", R.drawable.ic_history, history)
            Entry(2,"离线缓存", R.drawable.ic_download_line) { host.startActivity<io.legado.app.ui.book.cache.CacheActivity>() }
            Entry(3,"我的书摘", R.drawable.ic_edit,excerpts)
        }
    }
}

@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title,Modifier.padding(start = 7.dp, bottom = 9.dp).semantics { heading() },
        color = Jade, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
        fontSize = 16.sp, lineHeight = 24.sp)
    GlassPane(Modifier.fillMaxWidth(),23.dp,dark = isSystemInDarkTheme()) {
        Column(Modifier.fillMaxWidth(),content = content)
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
internal fun SettingsLine() {
    HorizontalDivider(Modifier.padding(start = 68.dp,end = 16.dp),thickness = .7.dp,color = Ink.copy(.10f))
}

@Composable
internal fun SettingsIcon(icon: Int? = null) {
    val color = Jade
    Box(Modifier.size(36.dp).background(color.copy(.055f),RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center) {
        if (icon != null) Icon(painterResource(icon),null,Modifier.size(22.dp),tint = color)
        else Canvas(Modifier.size(17.dp)) {
            drawCircle(color,style = Stroke(1.6.dp.toPx()))
            drawArc(color,-90f,180f,useCenter = true)
        }
    }
}

@Composable
internal fun SettingsLink(label: String, icon: Int, detail: String? = null, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button,onClick = action)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp,vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(icon)
        Text(label,Modifier.padding(start = 14.dp).weight(1f),color = Ink,
            fontSize = 16.5.sp,fontWeight = FontWeight.Medium)
        if (detail != null) Text(detail,Modifier.widthIn(max = 156.dp).padding(horizontal = 7.dp),maxLines = 1,overflow = TextOverflow.Ellipsis,color = Ink.copy(.65f),fontSize = 13.sp)
        Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(18.dp),tint = Ink.copy(.55f))
    }
}

private val themeLabels = listOf("跟随系统", "浅色", "深色")

@Composable
internal fun ThemeSelector(host: MainActivity) {
    var mode by remember { mutableStateOf(AppConfig.themeMode) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val stack = maxWidth < 60.dp + 248.dp * scale
        val choices: @Composable (Modifier) -> Unit = { modifier ->
            Row(modifier.selectableGroup().clip(CircleShape).background(Ink.copy(.035f))
                .border(1.dp,Ink.copy(.065f),CircleShape).padding(2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                themeLabels.forEachIndexed { index, name ->
                    val selected = mode == index.toString()
                    Box(Modifier.weight(if (index == 0) 1.55f else 1f).clip(CircleShape)
                        .background(if (selected) Jade.copy(.16f) else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton) {
                            if (!selected) {
                                host.window.decorView.inkTick()
                                mode = index.toString()
                                host.putPrefString(PreferKey.themeMode,mode)
                                ThemeConfig.applyDayNight(host)
                            }
                        }.heightIn(min = 35.dp),contentAlignment = Alignment.Center) {
                        Text(name,color = if (selected) Jade else Ink.copy(.72f),
                            textAlign = TextAlign.Center,fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),verticalAlignment = Alignment.CenterVertically) {
                SettingsIcon()
                Text("主题",Modifier.padding(start = 14.dp),color = Ink,fontSize = 16.sp,fontWeight = FontWeight.Medium)
                if (!stack) {
                    Spacer(Modifier.weight(1f))
                    choices(Modifier.width(208.dp * scale))
                }
            }
            if (stack) choices(Modifier.fillMaxWidth().padding(bottom = 12.dp))
        }
    }
}
