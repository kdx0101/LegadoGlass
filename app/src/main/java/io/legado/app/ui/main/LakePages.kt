package io.legado.app.ui.main

import io.legado.app.utils.putPrefString
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.constant.PreferKey
import androidx.compose.foundation.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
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
import io.legado.app.ui.book.cache.CacheActivity
import io.legado.app.ui.book.import.local.ImportBookActivity
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.book.search.SearchViewModel
import io.legado.app.ui.book.source.manage.BookSourceActivity
import io.legado.app.ui.config.ConfigActivity
import io.legado.app.ui.config.ConfigTag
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
    Row(Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Jacket(name,author,cover,origin,Modifier.width(71.dp))
        Column(Modifier.weight(1f).padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, color = Ink, fontSize = 18.sp,fontWeight = FontWeight.Bold,
                maxLines = 2,lineHeight = 23.sp,overflow = TextOverflow.Ellipsis)
            Text(author,color = Ink.copy(.74f), fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
            Text(note,color = Ink.copy(.62f),fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
        }
        Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(22.dp),tint = Jade)
    }
}

@Composable
internal fun ShelfSearch(host: MainActivity, vm: SearchViewModel, books: List<Book>, close: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    val remote by remember(vm) { vm.searchBookLiveData.asFlow() }.collectAsStateWithLifecycle(emptyList())
    val busy by remember(vm) { vm.isSearchLiveData.asFlow() }.collectAsStateWithLifecycle(false)
    val sources by remember { appDb.bookSourceDao.flowEnabled() }.collectAsStateWithLifecycle(emptyList())
    val local = remember(books,query) {
        books.filter { it.name.contains(query.trim(),true) || it.author.contains(query.trim(),true) }
    }
    val focus = LocalFocusManager.current
    fun submit() {
        focus.clearFocus()
        submitted = query.trim()
        if (submitted.isNotEmpty() && sources.isNotEmpty()) vm.search(submitted)
    }
    val requester = remember { FocusRequester() }
    BackHandler(onBack = close)
    DisposableEffect(vm) { onDispose { vm.stop() } }
    LaunchedEffect(Unit) { requester.requestFocus() }
    Box(Modifier.fillMaxSize().background(Ink.copy(.15f))
        .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null, onClick = close))
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(horizontal = 14.dp,vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
        GlassPane(Modifier.weight(1f).height(52.dp),27.dp,dark = isSystemInDarkTheme()) {
            Row(Modifier.fillMaxSize().padding(start = 15.dp,end = 6.dp),verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search),null,Modifier.size(22.dp),tint = Ink)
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
        Column(Modifier.background(Paper.copy(.65f)).padding(horizontal = 16.dp,vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            TextButton({ host.startActivity<BookSourceActivity>() }) {
                Text(if (sources.isEmpty()) "添加书源" else "可用书源 · ${sources.size}",color = Ink)
            }
            Spacer(Modifier.weight(1f))
            TextButton({ if(busy) vm.stop() else submit() }) { Text(if (busy) "停止" else "搜索",color = Ink) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Jade)
        LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
            if (local.isEmpty()) item { Text("书架中没有匹配的书", color = Ink) }
            if (local.isNotEmpty()) item { Text("我的书架 · ${local.size}",color = Jade, fontSize = 14.sp,fontWeight = FontWeight.Medium) }
            items(local,key = { "local:"+it.bookUrl }) { book ->
                SearchRow(book.name,book.author,book.getDisplayCover(),book.origin,book.durChapterTitle ?: "开始阅读") {
                    host.startActivityForBook(book)
                }
            }
            if (sources.isEmpty()) item {
                Text("当前仅搜索本地书架。添加书源后可在线搜索。",Modifier.padding(vertical = 16.dp),color = Ink.copy(.7f))
            } else if (submitted.isNotEmpty() && query.trim() == submitted) {
                item { Text(if(!busy && remote.isEmpty()) "未找到在线结果" else "在线结果",color = Jade) }
                items(remote) { result ->
                    SearchRow(result.name,result.author,result.coverUrl,result.origin,
                        result.latestChapterTitle ?: result.originName) {
                        host.startActivity<BookInfoActivity> {
                            putExtra("name",result.name)
                            putExtra("author",result.author)
                            putExtra("bookUrl",result.bookUrl)
                        }
                    }
                }
                if (remote.isNotEmpty() && vm.hasMore && !busy) item {
                    TextButton({ vm.search("") }) { Text("加载更多") }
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
    fun config(tag: String) = host.startActivity<ConfigActivity> { putExtra("configTag",tag) }
    PageFrame("设置") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            GlassPane(Modifier.fillMaxWidth(),24.dp,dark = isSystemInDarkTheme()) {
                Column {
                    SettingRow("导入本地书籍", R.drawable.ic_folder_outline) { host.startActivity<ImportBookActivity>() }
                    SettingRow("我的书签", R.drawable.ic_bookmark) { host.startActivity<AllBookmarkActivity>() }
                }
            }
            GlassPane(Modifier.fillMaxWidth(),24.dp,dark = isSystemInDarkTheme()) {
                Column {
                    SettingRow("书源管理", R.drawable.ic_bottom_books_e) { open("sources") }
                    SettingRow("离线缓存", R.drawable.ic_download_line) { open("cache") }
                    SettingRow("备份与恢复", R.drawable.ic_backup) { open("backup") }
                    SettingRow("封面设置", R.drawable.ic_image) { config(ConfigTag.COVER_CONFIG) }
                }
            }
            if (!AppConfig.isEInkMode) GlassPane(Modifier.fillMaxWidth(),24.dp,dark = isSystemInDarkTheme()) {
                Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment = Alignment.CenterVertically) {
                    listOf("跟随系统","浅色","深色").forEachIndexed { index, name ->
                        val selected = AppConfig.themeMode == index.toString()
                        Text(name,Modifier.weight(1f).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(if (selected) Jade.copy(.17f) else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) {
                                if (!selected) {
                                    host.putPrefString(PreferKey.themeMode,index.toString())
                                    ThemeConfig.applyDayNight(host)
                                }
                            }.padding(vertical = 12.dp),color = if (selected) Jade else Ink,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,fontSize = 15.sp)
                    }
                }
            }
        }
    }
}
