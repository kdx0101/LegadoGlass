package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import io.legado.app.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.cache.CacheActivity
import io.legado.app.ui.book.source.manage.BookSourceActivity
import io.legado.app.ui.config.ConfigActivity
import io.legado.app.ui.config.ConfigTag
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map

@Composable
internal fun LakeDetail(book: Book?, saved: Boolean, shelf: () -> Unit, read: () -> Unit, action: (Int) -> Unit) {
    if (book == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Jade) }
        return
    }
    val dark = isSystemInDarkTheme()
    val layer = rememberGraphicsLayer()
    var barHeight by remember { mutableIntStateOf(0) }
    val bottom = with(LocalDensity.current) { barHeight.toDp() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }.verticalScroll(rememberScrollState())
            .padding(20.dp,20.dp,20.dp,bottom + 16.dp),verticalArrangement = Arrangement.spacedBy(18.dp)) {
            GlassPane(Modifier.fillMaxWidth(),26.dp,dark = dark) {
                Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment = Alignment.CenterVertically) {
                    Jacket(book.name,book.author,book.getDisplayCover(),book.origin,Modifier.width(93.dp).clickable { action(4) })
                    Column(Modifier.padding(start = 16.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(book.name,color = Ink,fontSize = 21.sp,lineHeight = 27.sp,fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading))
                        if (book.author.isNotBlank()) Text(book.author,color = Ink)
                        Text(if(book.isLocal) "本地书籍" else book.originName,color = Jade,fontSize = 14.sp)
                        book.durChapterTitle?.takeIf { it.isNotBlank() }?.let {
                            Text("读至 · $it",color = Ink.copy(.72f),fontSize = 13.sp,maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            GlassPane(Modifier.fillMaxWidth(),24.dp,dark = dark) {
                Column {
                    SettingRow("目录与书签") { action(0) }
                    if(!book.isLocal) {
                        SettingRow("切换书源") { action(1) }
                        SettingRow("刷新书籍信息") { action(3) }
                    }
                    if(saved) SettingRow("书架分组") { action(2) }
                }
            }
            book.getDisplayIntro()?.takeIf { it.isNotBlank() }?.let {
                val intro = it.trim()
                GlassPane(Modifier.fillMaxWidth(),24.dp,dark = dark) {
                    Column(Modifier.padding(18.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("简介",fontSize = 18.sp,color = Ink,fontWeight = FontWeight.Bold)
                        Text(intro,color = Ink.copy(.85f),fontSize = 16.sp,lineHeight = 28.sp)
                    }
                }
            }
        }
        BookActions(saved,shelf,read,Modifier.align(Alignment.BottomCenter)
            .onSizeChanged { barHeight = it.height },layer)
    }
}

@Composable
internal fun BookActions(saved: Boolean, shelf: () -> Unit, read: () -> Unit,
                         modifier: Modifier = Modifier, layer: GraphicsLayer? = null) {
    val dark = isSystemInDarkTheme()
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp,vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        GlassPane(Modifier.widthIn(max = 480.dp).fillMaxWidth(),36.dp,source = layer,dark = dark) {
            Row(Modifier.fillMaxWidth().padding(7.dp),verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(CircleShape).clickable(role = Role.Button,onClick = shelf)
                    .heightIn(min = 50.dp),horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(if (saved) R.drawable.ic_check else R.drawable.ic_add),
                        null,Modifier.size(21.dp),tint = Jade)
                    Spacer(Modifier.width(6.dp))
                    Text(if (saved) "移出书架" else "加入书架",fontSize = 16.sp,color = Ink)
                }
                Spacer(Modifier.width(5.dp))
                Row(Modifier.weight(1.14f).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xff20877f),Color(0xff00675f))))
                    .border(1.dp,Color.White.copy(.22f),CircleShape)
                    .clickable(role = Role.Button,onClick = read).heightIn(min = 50.dp),
                    horizontalArrangement = Arrangement.Center,verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_lake_open_book),null,Modifier.size(21.dp),tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("阅读",fontSize = 17.sp,fontWeight = FontWeight.SemiBold,color = Color.White)
                }
            }
        }
    }
}

private data class SourceRow(val url: String,val title: String,val enabled: Boolean,val latency: Long)

@Composable
internal fun LakeSources(host: MainActivity) {
    val dao = appDb.bookSourceDao
    val rows by remember { dao.flowAll().map { all ->
        all.map { SourceRow(it.bookSourceUrl,it.bookSourceName,it.enabled,it.respondTime) }
    } }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf("") }
    PageFrame("书源管理",back = { host.onBackPressedDispatcher.onBackPressed() }) {
        GlassPane(Modifier.fillMaxWidth(),22.dp,dark = isSystemInDarkTheme()) {
            Column {
                SettingRow("导入与批量管理") { host.startActivity<BookSourceActivity>() }
                if (rows.isNotEmpty()) OutlinedTextField(filter,{ filter = it },
                    Modifier.fillMaxWidth().padding(start = 14.dp,end = 14.dp,bottom = 14.dp),
                    shape = CircleShape,singleLine = true,placeholder = { Text("按名称筛选书源") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search),null,Modifier.size(20.dp),tint = Jade) },
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Ink.copy(.14f)))
            }
        }
        Text("已启用 ${rows.count { it.enabled }} / ${rows.size}",Modifier.padding(vertical = 16.dp),color = Ink)
        LazyColumn(contentPadding = PaddingValues(bottom = 130.dp)) {
            items(rows.filter { it.title.contains(filter,true) },key = { it.url }) { source ->
                GlassPane(Modifier.fillMaxWidth().padding(bottom = 10.dp),22.dp,dark = isSystemInDarkTheme()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp,vertical = 8.dp),verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(source.title,color = Ink)
                        if(source.latency in 1L..179999L) Text("${source.latency} ms",color = Jade,fontSize = 12.sp)
                    }
                    InkToggle(source.enabled,{ checked ->
                        scope.launch(Dispatchers.IO) { dao.enable(source.url,checked) }
                    })
                }
                }
            }
        }
    }
}

@Composable
internal fun LakeCache(host: MainActivity, books: List<Book>) {
    val online = remember(books) { books.filterNot { it.isLocal } }
    PageFrame("离线缓存",back = { host.onBackPressedDispatcher.onBackPressed() }) {
        GlassPane(Modifier.fillMaxWidth(),24.dp,dark = isSystemInDarkTheme()) {
            SettingRow("下载与管理缓存") { host.startActivity<CacheActivity>() }
        }
        LazyColumn(contentPadding = PaddingValues(top = 18.dp,bottom = 124.dp)) {
            if (online.isEmpty()) item { Text("本地书籍无需下载。在线书籍加入书架后会显示在这里。",color = Ink) }
            items(online,key = { it.bookUrl }) { b ->
                val count by produceState<Int?>(null,b.bookUrl) {
                    value = withContext(Dispatchers.IO) { BookHelp.cachedChapterUrls(b).size }
                }
                GlassPane(Modifier.fillMaxWidth().padding(bottom = 12.dp),22.dp,dark = isSystemInDarkTheme()) {
                    Row(Modifier.fillMaxWidth().clickable { host.startActivityForBook(b) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Jacket(b.name,b.author,b.getDisplayCover(),b.origin,Modifier.width(44.dp))
                        Column(Modifier.padding(start = 14.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(b.name,color = Ink,fontWeight = FontWeight.Medium)
                            Text(count?.let { "已缓存 $it 章" } ?: "统计中",color = Jade,fontSize = 13.sp)
                            if (b.totalChapterNum > 0) LinearProgressIndicator(
                                progress = { ((count ?: 0).toFloat()/b.totalChapterNum).coerceIn(0f,1f) },
                                modifier = Modifier.fillMaxWidth(),color = Jade,trackColor = Jade.copy(.1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LakeBackup(host: MainActivity) {
    fun open(action: String) {
        host.startActivity<ConfigActivity> {
            putExtra("configTag", ConfigTag.BACKUP_CONFIG)
            putExtra("glassAction",action)
        }
    }
    PageFrame("备份与恢复",back = { host.onBackPressedDispatcher.onBackPressed() }) {
        GlassPane(Modifier.fillMaxWidth(),24.dp,dark = isSystemInDarkTheme()) {
            Column {
                SettingRow("备份目录与 WebDAV") { open("") }
                SettingRow("立即备份") { open("backup") }
                SettingRow("选择备份恢复") { open("restore") }
            }
        }
        Row(Modifier.padding(horizontal = 12.dp,vertical = 20.dp),verticalAlignment = Alignment.CenterVertically) {
            val ready = !AppConfig.backupPath.isNullOrBlank()
            Spacer(Modifier.size(8.dp).background(if (ready) Jade else Ink.copy(.32f),CircleShape))
            Text(if (ready) "已配置本地备份目录" else "尚未设置本地备份目录",
                Modifier.padding(start = 10.dp),color = Ink.copy(.76f),fontSize = 14.sp)
        }
    }
}
