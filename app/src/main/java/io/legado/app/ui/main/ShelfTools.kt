package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.help.book.*
import io.legado.app.model.CacheBook
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.book.manage.BookshelfManageViewModel
import io.legado.app.utils.startActivity
import splitties.init.appCtx
import kotlin.math.roundToInt

internal object ShelfPins {
    val prefs by lazy { appCtx.getSharedPreferences("shelf_pins",0) }
    private fun key(book: Book) = if (book.isLocal) "local:" + book.bookUrl else "pin:" + book.name.length + ":" + book.name + book.author
    fun has(book: Book) = prefs.getBoolean(key(book),false)
    fun toggle(books: List<Book>) {
        val pin = !books.all(::has)
        val edit = prefs.edit()
        books.forEach { if (pin) edit.putBoolean(key(it),true) else edit.remove(key(it)) }
        edit.putLong("revision",System.nanoTime()).apply()
    }
    fun mark(books: List<Book>) {
        val edit = appCtx.getSharedPreferences("shelf_read_marks",0).edit()
        books.forEach { edit.putInt(it.bookUrl,it.simulatedTotalChapterNum()) }
        edit.putLong("revision",System.nanoTime()).apply()
    }
}

internal object ManualShelfOrder {
    val prefs by lazy { appCtx.getSharedPreferences("manual_shelf_order",0) }

    fun positions(group: Long): Map<String,Int> {
        val raw = prefs.getString(group.toString(),null) ?: return emptyMap()
        val urls = org.json.JSONArray(raw)
        return (0 until urls.length()).associateBy { urls.getString(it) }
    }

    fun save(group: Long, books: List<Book>) {
        prefs.edit().putString(group.toString(),org.json.JSONArray(books.map { it.bookUrl }).toString())
            .putLong("revision",System.nanoTime()).apply()
    }
}

private val criteria = listOf(
    "阅读状态" to listOf("全部","在读","待读","已读至末章"),
    "连载状态" to listOf("全部","连载中","已完结","未知"),
    "更新状态" to listOf("全部","有更新","有未读","更新失败"),
    "书籍类型" to listOf("全部","网络小说","本地书籍")
)

@Composable
internal fun AdvancedShelfFilter(current: Int, close: () -> Unit, apply: (Int) -> Unit) {
    var draft by remember { mutableIntStateOf(current) }
    InkSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            criteria.forEachIndexed { index,(title,labels) ->
                Text(title,color = Ink,fontSize = 16.sp,modifier = Modifier.padding(vertical = 10.dp))
                val shift = index * 2
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    labels.forEachIndexed { i,label ->
                        val on = (draft shr shift and 3) == i
                        Text(label,Modifier.clip(RoundedCornerShape(22.dp)).background(Jade.copy(if (on) .22f else .06f))
                            .inkClick(true) { draft = (draft and (3 shl shift).inv()) or (i shl shift) }
                            .padding(horizontal = 12.dp,vertical = 11.dp),color = if (on) Jade else Ink,fontSize = 14.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp),horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ draft = 0 }) { Text("重置",color = Ink) }
                TextButton({ apply(draft); close() }) { Text("确定",color = Jade) }
            }
        }
    }
}

internal fun shelfFilterLabel(code: Int): String {
    val labels = criteria.mapIndexedNotNull { i, group ->
        val option = code shr (2 * i) and 3
        if (option == 0) null else group.second.getOrNull(option)
    }
    return when (labels.size) {
        0 -> "全部"
        1 -> labels.first()
        else -> "${labels.first()} +${labels.size - 1}"
    }
}

internal class ShelfTools(val open: (ShelfEntry) -> Unit, val toc: (Book) -> Unit,
    val latest: (Book) -> Unit, val report: () -> Unit)
internal val LocalShelfTools = staticCompositionLocalOf<ShelfTools> { error("Missing shelf controls") }

@Composable
internal fun ShelfFlags(entry: ShelfEntry,modifier: Modifier, showFinished: Boolean = true, compact: Boolean = false) {
    val style = LocalShelf.current
    val showCache = style.show(ShelfOption.Cached) && !entry.failed && !entry.pinned
    val cached by produceState(false,entry,showCache) {
        value = showCache && kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { io.legado.app.help.book.BookHelp.getChapterFiles(entry.book).any { it.endsWith(".nb") } }.getOrDefault(false)
        }
    }
    val label = when {
        entry.failed && entry.pinned -> "顶 · !"
        entry.failed -> "失败"
        entry.pinned -> "置顶"
        cached && showCache -> "有缓存"
        showFinished && entry.completed && style.show(ShelfOption.Finished) -> "完结"
        else -> return
    }
    val display = if (compact) when (label) {
        "失败" -> "!"
        "置顶" -> "顶"
        "有缓存" -> "缓存"
        "完结" -> "完"
        else -> label
    } else label
    Text(display,
        modifier.then(if (compact) Modifier.semantics { contentDescription = label } else Modifier).background(if (io.legado.app.help.config.AppConfig.isEInkMode) Color.Black else if (entry.failed) Color(0xff955541) else Color(0xff326968),RoundedCornerShape(7.dp))
            .padding(horizontal = 4.dp,vertical = 2.dp),color = Color.White,fontSize = 10.sp,lineHeight = 13.sp,maxLines = 1)
}

@Composable
internal fun SwipeShelfRow(entry: ShelfEntry, expanded: Boolean, expand: (Boolean) -> Unit,
    move: () -> Unit, content: @Composable () -> Unit) {
    val tools = LocalShelfTools.current
    val actions = listSwipeActions(LocalShelf.current[ShelfOption.ListSwipe])
    val distance = with(LocalDensity.current) { 144.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val offset by androidx.compose.animation.core.animateFloatAsState(if (expanded) -distance else 0f,
        if (InkAppearance.motionEnabled) androidx.compose.animation.core.spring() else androidx.compose.animation.core.snap(), label = "书籍操作")
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) {
        if (offset + drag < -1f) Row(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
            actions.forEach { action ->
                TextButton(onClick = {
                    expand(false)
                    when (action) {
                        ShelfSwipeAction.Pin -> ShelfPins.toggle(listOf(entry.book))
                        ShelfSwipeAction.Move -> move()
                        ShelfSwipeAction.More -> tools.open(entry)
                    }
                }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(when (action) {
                        ShelfSwipeAction.Pin -> if (entry.pinned) "取消置顶" else "置顶"
                        ShelfSwipeAction.Move -> "移组"
                        ShelfSwipeAction.More -> "更多"
                    }, color = Jade, maxLines = 1)
                }
            }
        }
        Box(Modifier.offset { IntOffset((offset+drag).coerceIn(-distance,0f).roundToInt(),0) }
            .draggable(rememberDraggableState { delta ->
                drag = (offset + drag + delta).coerceIn(-distance,0f) - offset
            },Orientation.Horizontal,onDragStarted = { if (!expanded) expand(false) },onDragStopped = { velocity ->
                expand(when { velocity < -600 -> true; velocity > 600 -> false; else -> offset + drag < -distance * .4f })
                drag = 0f
            })) { content() }
    }
}

@Composable
internal fun ShelfActions(host: MainActivity,entry: ShelfEntry,groups: List<BookGroup>,
    updates: MainViewModel,manager: BookshelfManageViewModel,tools: ShelfTools,initialPage: String = "",close: () -> Unit) {
    val b = entry.book
    var page by remember(b.bookUrl, initialPage) { mutableStateOf(initialPage) }
    if (page == "移动分组") {
        var bits by remember { mutableLongStateOf(b.group) }
        InkSheet(close) {
            SheetTitle("移动分组","可多选，取消所有分组后归入未分组")
            LazyColumn(Modifier.weight(1f,false)) {
                items(groups) { group ->
                    Row(Modifier.fillMaxWidth().inkClick(true) { bits = bits xor group.groupId }.padding(18.dp)) {
                        Text(group.groupName,Modifier.weight(1f),color = Ink)
                        InkCheck(bits and group.groupId != 0L)
                    }
                }
            }
            SettingRow("保存分组") { updates.editShelfBook(b.bookUrl) { it.group = bits }; close() }
        }
    } else if (page.isNotEmpty()) {
        val remove = page == "移出书架"
        InkConfirm(page+"？",when(page) {
            "移出书架" -> "移出《${b.name}》及其阅读记录，保留本地原文件。"
            "离线缓存" -> "从当前章节下载至最新章，可能使用移动数据。"
            "清理缓存" -> "清除《${b.name}》已下载的章节。"
            else -> "清除当前未读和更新提示，保留阅读位置。"
        },"确定",close,remove || page == "清理缓存") {
            when(page) {
                "移出书架" -> manager.deleteBook(listOf(b),false)
                "离线缓存" -> CacheBook.start(host,b,b.durChapterIndex.coerceIn(0,b.lastChapterIndex),b.lastChapterIndex)
                "清理缓存" -> manager.clearCache(listOf(b))
                else -> ShelfPins.mark(listOf(b))
            }
            close()
        }
    } else InkSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp,vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Jacket(b.name,b.author,b.getDisplayCover(),b.origin,Modifier.width(50.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(b.name,color = Ink,fontSize = 18.sp,maxLines = 2,overflow = TextOverflow.Ellipsis)
                    Text(listOf(b.author,b.originName).filter { it.isNotBlank() }.joinToString(" · "),
                        color = Ink.copy(.66f),fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    Text(if (entry.read > 0) "读至第${entry.read}章 · ${entry.percent}" else "待读",color = Jade,fontSize = 13.sp)
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({ close(); host.startActivity<BookInfoActivity> { putExtra("bookUrl",b.bookUrl);putExtra("name",b.name);putExtra("author",b.author) } }) { Text("书籍详情",color = Jade) }
                if (entry.supportsDirectory) TextButton({ close(); tools.toc(b) }) { Text("章节目录",color = Jade) }
                if (entry.supportsSourceChange) TextButton({ close(); host.chooseShelfSource(b) }) { Text("换源",color = Jade) }
            }
            SettingRow(if (entry.pinned) "取消置顶" else "置顶书籍",R.drawable.ic_shelf_grid) { ShelfPins.toggle(listOf(b)); close() }
            SettingRow("移动分组",R.drawable.ic_groups) {
                if (groups.isEmpty()) {
                    close()
                    io.legado.app.ui.book.group.GroupEditDialog().show(host.supportFragmentManager,"createGroup")
                } else page = "移动分组"
            }
            SettingRow("更换封面",R.drawable.ic_image) { close(); host.changeShelfCover(b) }
            if (entry.online) {
                if (!b.isAudio && b.totalChapterNum > 0) SettingRow("离线缓存",R.drawable.ic_download_line) { page = "离线缓存" }
                if (b.canUpdate) SettingRow("检查更新",R.drawable.ic_refresh_black_24dp) { close(); updates.checkSelection(listOf(b)) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text("允许更新",Modifier.weight(1f),color = Ink)
                    InkToggle(b.canUpdate) { on -> updates.editShelfBook(b.bookUrl) { it.canUpdate = on } }
                }
                if (!b.isAudio) SettingRow("清理缓存",R.drawable.ic_clear_all) { page = "清理缓存" }
            }
            if (b.isLocal) Text(b.bookUrl,Modifier.padding(horizontal = 22.dp),color = Ink.copy(.7f),fontSize = 12.sp,maxLines = 3,overflow = TextOverflow.Ellipsis)
            SettingRow("标为已读") { page = "标为已读" }
            Text("移出书架",Modifier.fillMaxWidth().inkClick { page = "移出书架" }.padding(22.dp),color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun UpdatePanel(state: MainViewModel.ShelfRefresh,group: List<ShelfEntry>,all: List<ShelfEntry>,
    enabled: Boolean,unknown: Boolean,setUnknown: (Boolean) -> Unit,updates: MainViewModel,
    close: () -> Unit,show: (Long) -> Unit) {
    val failed = all.filter { it.failed || it.book.bookUrl in state.failed }
    InkSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SheetTitle(if (state.running) "正在检查" else "章节更新",state.message.ifBlank { "检查允许更新的网络书籍" })
            if (state.running) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp),color = Jade)
                SettingRow("停止检查") { updates.cancelShelfCheck() }
            }
            else {
                if (enabled) SettingRow("检查当前分组的连载书籍") { close(); updates.refreshOngoing(group,unknown) }
                else Text("此分组已关闭刷新，可在分组管理中开启",Modifier.padding(18.dp),color = Jade)
                SettingRow("检查全部网络书籍") { close(); updates.checkSelection(all.map { it.book }) }
                if (failed.isNotEmpty()) {
                    SettingRow("重试失败书籍（${failed.size}）") { close(); updates.checkSelection(failed.map { it.book }) }
                    Text(failed.take(5).joinToString(" · ") { it.book.name },Modifier.padding(horizontal = 22.dp),color = Ink.copy(.66f),fontSize = 13.sp)
                }
                Row(Modifier.padding(horizontal = 22.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text("检查连载时包含未知状态",Modifier.weight(1f),color = Ink)
                    InkToggle(unknown,setUnknown)
                }
                ToggleRow(io.legado.app.constant.PreferKey.autoRefresh,false,R.drawable.ic_refresh_black_24dp,
                    "自动检查章节更新","启动时检查允许更新的网络书籍")
            }
            if (state.updated.isNotEmpty()) {
                Text("本次更新 · " + all.filter { it.book.bookUrl in state.updated }.take(5).joinToString("、") { it.book.name },
                    Modifier.padding(horizontal = 22.dp,vertical = 8.dp),color = Jade,fontSize = 14.sp)
            }
            SettingRow("查看有更新的书（${all.count { it.hasUpdates }}）") { close(); show(UPDATED_GROUP) }
            if (all.any { it.failed }) SettingRow("查看更新失败的书") { close(); show(BookGroup.IdError) }
        }
    }
}
