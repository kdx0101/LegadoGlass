package io.legado.app.ui.main

import io.legado.app.help.book.authoredTitle

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import io.legado.app.ui.book.read.ReadBookActivity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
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
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.source.edit.BookSourceEditActivity
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.ui.book.source.manage.BookSourceActivity
import io.legado.app.ui.config.ConfigActivity
import io.legado.app.ui.config.ConfigTag
import io.legado.app.utils.startActivity
import io.legado.app.utils.getPrefString
import io.legado.app.constant.PreferKey
import io.legado.app.lib.dialogs.alert
import io.legado.app.utils.sendToClip
import io.legado.app.ui.file.HandleFileContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map

@Composable
internal fun LakeDetail(book: Book?, saved: Boolean, shelf: () -> Unit, read: () -> Unit,
                        loading: Boolean, discoveryKind: String?, action: (Int) -> Unit) {
    if (book == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InkRipple() }
        return
    }
    val dark = isSystemInDarkTheme()
    var barHeight by remember { mutableIntStateOf(0) }
    val bottom = with(LocalDensity.current) { barHeight.toDp() }
    val facts = remember(book.kind,discoveryKind,book.intro) {
        BookFacts(listOfNotNull(book.kind,discoveryKind).joinToString(","),book.intro)
    }
    val history by remember { appDb.readRecordDao.watchedTitles().map { it.toSet() } }
        .collectAsStateWithLifecycle(emptySet())
    val last = LocalContext.current.getSharedPreferences("lake_shelf",0)
        .getString(ReadBookActivity.LAST_READER_BOOK,null)
    val started = book.durChapterIndex > 0 || book.durChapterPos > 0 ||
        book.authoredTitle in history || book.name in history || book.bookUrl == last
    val raw = book.getDisplayIntro().orEmpty().trim()
    val (intro,service) = remember(raw,book.customIntro) {
        val heading = Regex("""书籍简介\s*[:：]""").find(raw)
        if (book.customIntro.isNullOrBlank() && heading != null &&
            raw.substring(0,heading.range.first).contains("当前服务")) {
            val body = raw.substring(heading.range.last+1).trim()
            val footer = Regex("""(?m)^[^\p{L}\p{N}\n]*(?:版权信息\s*[:：]|数据更新于)""").find(body)
            val lines = body.take(footer?.range?.first ?: body.length).lines()
            val novel = lines.dropLastWhile { line -> line.isBlank() || line.contains("──") }
                .joinToString("\n").trim()
            val prefix = raw.substring(0,heading.range.first).trimEnd().removeSuffix("📖").trimEnd()
            novel to listOf(prefix,body.removePrefix(novel).trim()).filter { it.isNotEmpty() }.joinToString("\n")
        } else raw to ""
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(bottom = bottom).verticalScroll(rememberScrollState())
            .padding(15.dp,15.dp,15.dp,10.dp),verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 9.dp,vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Jacket(book.name,book.author,book.getDisplayCover(),book.origin,
                    Modifier.fillMaxWidth(.35f).widthIn(max = 174.dp)
                        .shadow(14.dp,RoundedCornerShape(10.dp))
                        .clickable { action(4) })
                Column(Modifier.weight(1f).padding(start = 20.dp),verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(book.name,fontSize = if (book.name.length > 8) 20.sp else 26.sp,
                        lineHeight = if (book.name.length > 8) 26.sp else 32.sp,
                        color = Ink,fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading))
                    if (book.author.isNotBlank()) Text(book.author,color = Ink.copy(.76f),fontSize = 16.sp)
                    facts.rating?.let { Rating(it,large = true) }
                    if (facts.category != null || facts.status != null) {
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            facts.category?.let { FactTag(it,large = true) }
                            facts.status?.let { FactTag(it,status = true,large = true) }
                        }
                    }
                    val stats = listOfNotNull(
                        book.wordCount?.trim()?.takeIf { it.any(Char::isDigit) }?.let { if (it.endsWith("字")) it else "${it}字" },
                        book.totalChapterNum.takeIf { it > 0 }?.let { "$it 章" })
                    if (stats.isNotEmpty()) Text(stats.joinToString("  ·  "),color = Ink.copy(.68f),fontSize = 14.sp)
                    if (started) book.durChapterTitle?.takeIf { it.isNotBlank() }?.let {
                        Text("读至 · $it",color = Jade,fontSize = 13.sp,maxLines = 2,overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            GlassPane(Modifier.fillMaxWidth(),24.dp,dark = dark) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),verticalAlignment = Alignment.CenterVertically) {
                    @Composable fun RowScope.shortcut(label: String,icon: Int,command: Int) {
                        if (command != 0) VerticalDivider(Modifier.height(27.dp),color = Ink.copy(.11f))
                        Column(Modifier.weight(1f).clickable(role = Role.Button) { action(command) }
                            .padding(vertical = 7.dp),horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(painterResource(icon),null,Modifier.size(23.dp),tint = Jade)
                            Text(label,fontSize = 14.sp,color = Ink)
                        }
                    }
                    shortcut("目录",R.drawable.ic_toc,0)
                    if (!book.isLocal) {
                        shortcut("换源",R.drawable.ic_swap_horiz,1)
                        shortcut("刷新",R.drawable.ic_refresh_black_24dp,3)
                    }
                    shortcut("书签",R.drawable.ic_bookmark,5)
                }
            }
            GlassPane(Modifier.fillMaxWidth(),24.dp,dark = dark) {
                Row(Modifier.fillMaxWidth().clickable(enabled = !loading) { action(6) }
                    .heightIn(min = 50.dp).padding(horizontal = 16.dp),verticalAlignment = Alignment.CenterVertically) {
                    FactTag("最新",large = true)
                    val latest = book.latestChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) }
                    Text(if (loading) "正在加载目录…" else latest ?: "查看目录",
                        Modifier.weight(1f).padding(horizontal = 10.dp),fontWeight = FontWeight.Medium,
                        color = Ink,fontSize = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(18.dp),tint = Ink.copy(.6f))
                }
            }
            if (intro.isNotEmpty()) {
                Text("内容简介",Modifier.padding(start = 8.dp,top = 4.dp),fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,color = Jade)
                GlassPane(Modifier.fillMaxWidth(),24.dp,dark = dark) {
                    var full by rememberSaveable(book.bookUrl) { mutableStateOf(false) }
                    var overflow by remember(intro) { mutableStateOf(false) }
                    Column(Modifier.padding(horizontal = 18.dp,vertical = 14.dp)) {
                        Text(intro,color = Ink.copy(.92f),fontSize = 16.sp,lineHeight = 26.sp,
                            maxLines = if (full) Int.MAX_VALUE else 5,overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (!full) overflow = it.hasVisualOverflow })
                        if (overflow || full) Text(if (full) "收起" else "展开全文",
                            Modifier.align(Alignment.End).clickable { full = !full }.padding(vertical = 6.dp),
                            color = Jade,fontSize = 14.sp)
                    }
                }
            }
            if (!book.isLocal) {
                var expanded by rememberSaveable(book.bookUrl) { mutableStateOf(false) }
                GlassPane(Modifier.fillMaxWidth(),24.dp,dark = dark) {
                    Column {
                        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }
                            .heightIn(min = 52.dp).padding(horizontal = 16.dp),verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_lake_open_book),null,Modifier.size(21.dp),tint = Jade)
                            Text("书源信息",Modifier.padding(horizontal = 10.dp),fontSize = 16.sp,color = Ink)
                            Text(book.originName.replace(Regex("""\d+(?:\.\d+){2,}.*$"""),"").ifBlank { book.originName },Modifier.weight(1f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                color = Ink.copy(.68f),fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                            Icon(painterResource(R.drawable.ic_arrow_drop_down),if (expanded) "收起" else "展开",
                                Modifier.size(22.dp).rotate(if (expanded) 180f else 0f),tint = Ink.copy(.64f))
                        }
                        if (expanded) Text(listOf(book.originName,service).filter { it.isNotBlank() }.joinToString("\n"),Modifier.padding(16.dp,0.dp,16.dp,16.dp),color = Ink.copy(.78f),fontSize = 14.sp,lineHeight = 23.sp)
                    }
                }
            }
            if (saved) GlassPane(Modifier.fillMaxWidth(),24.dp,dark = dark) {
                SettingRow("书架分组",R.drawable.ic_groups) { action(2) }
            }
        }
        BookActions(saved,shelf,read,Modifier.align(Alignment.BottomCenter)
            .onSizeChanged { barHeight = it.height },started = started)
    }
}

@Composable
internal fun BookActions(saved: Boolean, shelf: () -> Unit, read: () -> Unit,
                         modifier: Modifier = Modifier, started: Boolean = false) {
    val dark = isSystemInDarkTheme()
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp,vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        GlassPane(Modifier.widthIn(max = 480.dp).fillMaxWidth(),36.dp,dark = dark,navigation = true) {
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
                    Text(if (started) "继续阅读" else "开始阅读",fontSize = 17.sp,fontWeight = FontWeight.SemiBold,color = Color.White)
                }
            }
        }
    }
}

private data class SourceRow(val url: String, val title: String, val enabled: Boolean,
    val latency: Long, val group: String?, val login: Boolean, val explore: Boolean)

@Composable
internal fun SourceManagerSheet(host: MainActivity, close: () -> Unit) {
    val dao = appDb.bookSourceDao
    val rows by remember { dao.flowAll().map { all ->
        all.map { SourceRow(it.bookSourceUrl, it.bookSourceName, it.enabled, it.respondTime,
            it.bookSourceGroup, it.hasLoginUrl, it.hasExploreUrl && it.enabledExplore) }
    } }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableIntStateOf(0) }
    val exporter: io.legado.app.ui.book.manage.BookshelfManageViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val destination = rememberLauncherForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri ->
            host.alert("导出成功",uri.toString()) { okButton { host.sendToClip(uri.toString()) } }
        }
    }
    var importing by rememberSaveable { mutableStateOf(false) }
    val shown = remember(rows, filter, status) {
        rows.filter {
            (status == 0 || it.enabled == (status == 1)) &&
                (it.title.contains(filter.trim(), true) || it.group.orEmpty().contains(filter.trim(), true))
        }
    }
    val dark = isSystemInDarkTheme()
    InkSheet(close) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp,end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("书源管理",Modifier.weight(1f),color = Ink,fontSize = 21.sp,fontWeight = FontWeight.Bold)
            IconButton(onClick = close) {
                Icon(painterResource(R.drawable.ic_baseline_close),"关闭书源管理",
                    Modifier.size(21.dp),tint = Ink.copy(.72f))
            }
        }
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(.76f).imePadding(),
            contentPadding = PaddingValues(horizontal = 14.dp,vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已启用 ${rows.count { it.enabled }} / ${rows.size}",
                            Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Medium)
                        TextButton({ host.startActivity<BookSourceEditActivity>() }) { Text("新建", color = Jade) }
                        Text("导入", Modifier.clip(CircleShape).background(Jade).clickable { importing = true }
                            .padding(horizontal = 18.dp, vertical = 10.dp), color = Paper, fontSize = 15.sp)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ host.startActivity<BookSourceActivity> { putExtra("sourceAction",R.id.menu_group_manage) } }) { Text("分组",color = Jade) }
                        TextButton({ host.startActivity<BookSourceActivity>() }) { Text("批量与校验",color = Jade) }
                        TextButton({
                            exporter.saveAllUseBookSourceToFile { file ->
                                destination.launch({
                                    mode = HandleFileContract.EXPORT
                                    fileData = HandleFileContract.FileData("bookSource.json",file,"application/json")
                                })
                            }
                        }) { Text("导出在用书源",color = Jade) }
                    }
                    OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
                        shape = CircleShape, singleLine = true, placeholder = { Text("搜索名称或分组") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp), tint = Jade) },
                        trailingIcon = {
                            if (filter.isNotEmpty()) IconButton({ filter = "" }) {
                                Icon(painterResource(R.drawable.ic_baseline_close), "清空")
                            }
                        }, colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Ink.copy(.14f)))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("全部", "已启用", "已停用").forEachIndexed { index, name ->
                        Text(name, Modifier.clip(CircleShape).background(if (index == status) Jade else Jade.copy(.08f))
                            .clickable { status = index }.padding(horizontal = 16.dp, vertical = 10.dp),
                            color = if (index == status) Paper else Ink, fontSize = 14.sp)
                    }
                }
            }
            if (shown.isEmpty()) item {
                InkStatus(if (rows.isEmpty()) "暂无书源，点击上方导入" else "没有匹配的书源")
            }
            items(shown, key = { it.url }) { source ->
                GlassPane(Modifier.fillMaxWidth(), 22.dp, dark = dark) {
                    Column(Modifier.padding(horizontal = 17.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(source.title, Modifier.weight(1f).padding(end = 8.dp, top = 10.dp, bottom = 10.dp),
                                color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp)
                            InkToggle(source.enabled, { checked ->
                                scope.launch(Dispatchers.IO) { dao.enable(source.url, checked) }
                            })
                        }
                        Text(listOfNotNull(source.group?.takeIf { it.isNotBlank() } ?: "未分组",
                            if (source.explore) "发现已开启" else null,
                            if (source.latency in 1L..179999L) "${source.latency} ms" else null).joinToString("  ·  "),
                            color = Ink.copy(.65f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        HorizontalDivider(Modifier.padding(top = 12.dp), color = Jade.copy(.14f))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton({ host.startActivity<BookSourceEditActivity> { putExtra("sourceUrl", source.url) } }) {
                                Text("编辑", color = Jade)
                            }
                            if (source.login) TextButton({ host.startActivity<SourceLoginActivity> {
                                putExtra("type", "bookSource")
                                putExtra("key", source.url)
                            } }) { Text("登录", color = Jade) }
                        }
                    }
                }
            }
        }
    }
    if (importing) InkSheet({ importing = false }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("导入书源", Modifier.padding(20.dp, 10.dp), color = Ink, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            listOf("网络链接" to R.id.menu_import_onLine, "本地文件" to R.id.menu_import_local,
                "扫描二维码" to R.id.menu_import_qr).forEach { (label, id) ->
                SettingRow(label) {
                    importing = false
                    host.startActivity<BookSourceActivity> { putExtra("sourceAction", id) }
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
    var last by remember { mutableLongStateOf(0L) }
    var directory by remember { mutableStateOf(AppConfig.backupPath) }
    var remote by remember { mutableStateOf(false) }
    var sync by remember { mutableStateOf(AppConfig.syncBookProgress) }
    var pending by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri ->
            directory = if (uri.scheme == "content") uri.toString() else uri.path
            AppConfig.backupPath = directory
        }
    }
    LifecycleResumeEffect(Unit) {
        last = io.legado.app.help.config.LocalConfig.lastBackup
        directory = AppConfig.backupPath
        remote = !host.getPrefString(PreferKey.webDavUrl).isNullOrBlank()
        sync = AppConfig.syncBookProgress
        onPauseOrDispose { }
    }
    val folder = directory?.takeIf { it.isNotBlank() }?.let {
        android.net.Uri.parse(it).lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?.takeIf(String::isNotBlank) ?: "已设置"
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    PageFrame("备份与同步", back = { host.onBackPressedDispatcher.onBackPressed() }) {
        Column(Modifier.fillMaxSize().shelfFade(0.dp, bottom, Paper)
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 112.dp)) {
            InkPanel(isSystemInDarkTheme(), Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingsIcon(R.drawable.ic_outline_cloud_24)
                        Text("最近备份", Modifier.padding(start = 10.dp), color = Jade, fontSize = 15.sp)
                    }
                    Text(if (last > 0) java.text.SimpleDateFormat("yyyy年M月d日  HH:mm", java.util.Locale.CHINA)
                        .format(java.util.Date(last)) else "暂无备份记录", color = Ink, fontSize = 22.sp,
                        fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button({ pending = "backup" }, Modifier.weight(1f).heightIn(min = 46.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Jade, contentColor = Paper)) {
                            Text("立即备份")
                        }
                        Button({ pending = "restore" }, Modifier.weight(1f).heightIn(min = 46.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Jade.copy(.12f), contentColor = Jade)) {
                            Text("恢复备份")
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            SettingsGroup("备份位置") {
                SettingsLink("本地目录", R.drawable.ic_folder_outline,
                    folder?.let { if (it.length > 9) it.take(8) + "…" else it } ?: "未设置") {
                    pending = "folder"
                }
                SettingsLine()
                SettingsLink("WebDAV 与高级设置", R.drawable.ic_outline_cloud_24,
                    if (remote) "已填地址" else "未设置") { open("") }
            }
            SettingsGroup("阅读进度") {
                ToggleRow(PreferKey.syncBookProgress, true, R.drawable.ic_lake_open_book,
                    "同步阅读进度", if (remote) "通过 WebDAV 同步各设备的阅读位置" else "需先配置 WebDAV 才能跨设备同步") {
                    sync = it
                }
                if (sync) {
                    SettingsLine()
                    ToggleRow(PreferKey.syncBookProgressPlus, false, R.drawable.ic_update,
                        "检查云端进度", "返回阅读页或恢复联网时检查")
                }
            }
            SettingsGroup("保留与恢复") {
                ToggleRow(PreferKey.onlyLatestBackup, true, R.drawable.ic_history,
                    "只保留最新备份", "仅影响本地备份文件")
                SettingsLine()
                ToggleRow(PreferKey.autoCheckNewBackup, true, R.drawable.ic_update,
                    "检查新备份", "启动墨舟时检查，发现新备份后提示")
                SettingsLine()
                SettingsLink("恢复时忽略的内容", R.drawable.ic_toc) { open("ignore") }
            }
        }
    }
    if (pending.isNotEmpty()) InkSheet({ pending = "" }) {
        val action = pending
        val label = when (action) {
            "folder" -> {
                SheetTitle("本地备份目录", folder?.let { "当前目录 · $it。更换目录不会移动已有备份。" }
                    ?: "选择用于保存墨舟备份的文件夹。")
                "选择文件夹"
            }
            "restore" -> {
                SheetTitle("恢复备份", "下一步选择备份文件。恢复可能覆盖当前书架、阅读进度和设置，建议先备份。")
                "选择备份"
            }
            else -> {
                SheetTitle("立即备份", if (folder == null) "请先选择本地目录。已配置 WebDAV 时也会尝试上传。"
                    else "备份到「$folder」。已配置 WebDAV 时也会尝试上传。")
                "继续备份"
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton({ pending = "" }, Modifier.weight(1f)) { Text("取消", color = Ink) }
            Button({
                pending = ""
                if (action == "folder") picker.launch({
                    title = "本地备份目录"
                    mode = HandleFileContract.DIR_SYS
                }) else open(action)
            }, Modifier.weight(1.4f), colors = ButtonDefaults.buttonColors(containerColor = Jade, contentColor = Paper)) {
                Text(label)
            }
        }
    }
}
