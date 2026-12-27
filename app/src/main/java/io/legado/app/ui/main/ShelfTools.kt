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

internal val ShelfEntry.failed get() = book.isUpError
internal val ShelfEntry.online get() = !book.isLocal && !book.isWebFile
internal const val RECENT_GROUP = -101L
internal const val UPDATED_GROUP = -102L
internal val smartNames = linkedMapOf(RECENT_GROUP to "最近阅读",UPDATED_GROUP to "有更新",
    BookGroup.IdError to "更新失败",BookGroup.IdLocal to "本地书籍",BookGroup.IdAudio to "有声书")

internal fun List<ShelfEntry>.inGroup(id: Long,mask: Long) = when(id) {
    RECENT_GROUP -> filter { it.read > 0 }.sortedByDescending { it.book.durChapterTime }.take(20)
    UPDATED_GROUP -> filter { it.hasUpdates }
    BookGroup.IdError -> filter { it.failed }
    BookGroup.IdLocal -> filter { it.book.isLocal }
    BookGroup.IdAudio -> filter { it.book.isAudio }
    else -> filter { inShelfGroup(it.book.group,id,mask) }
}

private val criteria = listOf(
    "阅读状态" to listOf("全部","在读","待读","已读完"),
    "连载状态" to listOf("全部","连载中","已完结","未知"),
    "更新状态" to listOf("全部","有更新","有未读","更新失败"),
    "书籍类型" to listOf("全部","网络小说","本地书籍","有声书")
)

// Each category occupies two bits. Quick filters use the same values as the sheet.
internal fun List<ShelfEntry>.shelfFilter(code: Int) = filter { e ->
    val reading = when { e.read == 0 -> 2; e.total > 0 && e.read >= e.total -> 3; else -> 1 }
    val state = when { e.ongoing -> 1; e.completed -> 2; else -> 3 }
    val type = when { e.book.isAudio -> 3; e.book.isLocal -> 2; else -> 1 }
    (code and 3 == 0 || code and 3 == reading) &&
        (code shr 2 and 3 == 0 || code shr 2 and 3 == state) &&
        (code shr 6 and 3 == 0 || code shr 6 and 3 == type) &&
        when (code shr 4 and 3) { 1 -> e.hasUpdates; 2 -> e.unread > 0; 3 -> e.failed; else -> true }
}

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

internal class ShelfTools(val open: (ShelfEntry) -> Unit,val toc: (Book) -> Unit,val report: () -> Unit)
internal val LocalShelfTools = staticCompositionLocalOf<ShelfTools> { error("Missing shelf controls") }

@Composable
internal fun ShelfFlags(entry: ShelfEntry,modifier: Modifier, showFinished: Boolean = true) {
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
    Text(label,
        modifier.background(if (entry.failed) Color(0xff955541) else Color(0xff326968),RoundedCornerShape(7.dp))
            .padding(horizontal = 4.dp,vertical = 2.dp),color = Color.White,fontSize = 10.sp,lineHeight = 13.sp,maxLines = 1)
}

@Composable
internal fun ShelfLocator(books: List<ShelfEntry>,close: () -> Unit,select: (Int) -> Unit) {
    var query by remember { mutableStateOf("") }
    InkSheet(close) {
        OutlinedTextField(query,{ query = it },Modifier.fillMaxWidth().padding(14.dp),singleLine = true,
            placeholder = { Text("定位书名或作者") },shape = RoundedCornerShape(24.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(books.indices.filter { books[it].book.name.contains(query,true) || books[it].book.author.contains(query,true) }) { i ->
                SettingRow("${i+1}  ${books[i].book.name}") { select(i) }
            }
        }
    }
}

@Composable
internal fun SwipeShelfRow(entry: ShelfEntry,content: @Composable () -> Unit) {
    val tools = LocalShelfTools.current
    val distance = with(LocalDensity.current) { 144.dp.toPx() }
    var expanded by remember(entry.book.bookUrl) { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val offset by androidx.compose.animation.core.animateFloatAsState(if (expanded) -distance else 0f,label = "书籍操作")
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) {
        if (offset + drag < -1f) Row(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
            TextButton({ expanded = false; ShelfPins.toggle(listOf(entry.book)) }) { Text(if (entry.pinned) "取消置顶" else "置顶",color = Jade) }
            TextButton({ expanded = false; tools.open(entry) }) { Text("更多",color = Jade) }
        }
        Box(Modifier.offset { IntOffset((offset+drag).coerceIn(-distance,0f).roundToInt(),0) }
            .draggable(rememberDraggableState { delta ->
                drag = (offset + drag + delta).coerceIn(-distance,0f) - offset
            },Orientation.Horizontal,onDragStopped = { velocity ->
                expanded = when { velocity < -600 -> true; velocity > 600 -> false; else -> offset + drag < -distance * .4f }
                drag = 0f
            })) { content() }
    }
}

@Composable
internal fun ShelfActions(host: MainActivity,entry: ShelfEntry,groups: List<BookGroup>,
    updates: MainViewModel,manager: BookshelfManageViewModel,tools: ShelfTools,close: () -> Unit) {
    val b = entry.book
    var page by remember { mutableStateOf("") }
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
                if (!b.isAudio) TextButton({ close(); tools.toc(b) }) { Text("章节目录",color = Jade) }
                if (entry.online && !b.isAudio) TextButton({ close(); host.chooseShelfSource(b) }) { Text("换源",color = Jade) }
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
            if (state.running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp),color = Jade)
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
