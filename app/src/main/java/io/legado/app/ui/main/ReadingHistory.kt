package io.legado.app.ui.main

import io.legado.app.help.book.authoredTitle
import io.legado.app.help.book.ambiguousTitles

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.ReadRecordShow
import io.legado.app.help.config.LocalConfig
import io.legado.app.ui.book.search.SearchActivity
import io.legado.app.utils.cnCompare
import io.legado.app.utils.putInt
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ReadingHistory(host: MainActivity, books: List<Book>, libraryKey: Any,
                            stats: ReadingStats?, today: LocalDate, enabled: Boolean, manage: () -> Unit) {
    val night = isSystemInDarkTheme()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var sort by rememberSaveable { mutableIntStateOf(LocalConfig.getInt("readRecordSort", 2)) }
    var query by rememberSaveable { mutableStateOf("") }
    var remove by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val rows = remember(stats?.books, query, sort) {
        val key = query.trim()
        val matches = stats?.books.orEmpty().filter { it.bookName.contains(key, true) }
        when (sort) {
            0 -> matches.sortedWith { a,b -> a.bookName.cnCompare(b.bookName) }
            1 -> matches
            else -> matches.sortedByDescending { it.lastRead }
        }
    }
    val grouped = remember(rows, sort, today) {
        if (sort != 2) mapOf("" to rows) else rows.groupBy {
            val day = Instant.ofEpochMilli(it.lastRead).atZone(ZoneId.systemDefault()).toLocalDate()
            when (day) {
                today -> "今天"
                today.minusDays(1) -> "昨天"
                else -> "更早"
            }
        }
    }
    // Key by the library emission; Book equality alone ignores cover and progress changes.
    val shelf = remember(libraryKey) {
        val ambiguous = books.ambiguousTitles()
        buildMap {
            for (book in books.asReversed()) {
                put(book.authoredTitle, book)
                if (book.name !in ambiguous) put(book.name, book)
            }
        }
    }
    val scope = rememberCoroutineScope()
    if (stats == null) {
        InkRipple()
        return
    }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(bottom = bottom + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            GlassPane(Modifier.fillMaxWidth(), 24.dp, dark = night) {
                TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("搜索阅读记录", color = Ink.copy(.55f)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(21.dp), tint = Jade) },
                    trailingIcon = if (query.isEmpty()) null else {{ TextButton({ query = "" }) { Text("清除") } }},
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = Ink, unfocusedTextColor = Ink,
                        focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(2 to "最近阅读", 1 to "阅读时长", 0 to "书名").forEach { (id, title) ->
                    Text(title, Modifier.clip(RoundedCornerShape(50))
                        .background(if (sort == id) Jade else Jade.copy(.09f))
                        .inkClick(tick = true) {
                            sort = id
                            LocalConfig.putInt("readRecordSort", id)
                            scope.launch { list.scrollToItem(0) }
                        }.padding(horizontal = 11.dp, vertical = 8.dp),
                        color = if (sort == id) Paper else Ink, fontSize = 13.sp)
                }
            }
        }
        if (!enabled) item { InkStatus("已暂停记录阅读时长", action = "管理") { manage() } }
        if (rows.isEmpty()) item { InkStatus(if (query.isBlank()) "还没有阅读记录" else "没有找到相关书籍") }
        grouped.forEach { (day, records) ->
            if (day.isNotEmpty()) item(key = "date:$day") {
                Text("$day · ${records.size} 本", color = Jade, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            items(records, key = { "record:" + it.bookName }) { row ->
                val book = shelf[row.bookName]
                HistoryBook(row, book, today, { remove = row.bookName }) {
                    if (book != null) host.startActivityForBook(book)
                    else SearchActivity.start(host, row.bookName)
                }
            }
        }
    }
    remove?.let { title ->
        val close = { remove = null }
        InkConfirm("删除《$title》的记录？",
            "将同时删除对应的累计时长、每日统计与章节足迹。书架和阅读进度不受影响。", "删除", close) {
            close()
            host.lifecycleScope.launch(Dispatchers.IO) { appDb.readRecordDao.deleteByName(title) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun HistoryBook(row: ReadRecordShow, book: Book?, today: LocalDate, remove: () -> Unit, open: () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) remove()
        false
    })
    val time = remember(row.lastRead, today) {
        if (row.lastRead <= 0) "暂无时间" else Instant.ofEpochMilli(row.lastRead)
            .atZone(ZoneId.systemDefault()).let {
                val clock = it.format(DateTimeFormatter.ofPattern("HH:mm"))
                when (it.toLocalDate()) {
                    today -> "今天 $clock"
                    today.minusDays(1) -> "昨天 $clock"
                    else -> it.format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))
                }
            }
    }
    SwipeToDismissBox(state, enableDismissFromStartToEnd = false, backgroundContent = {
        if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error.copy(.1f), RoundedCornerShape(22.dp))
                .padding(end = 18.dp), contentAlignment = Alignment.CenterEnd) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        }
    }) {
        GlassPane(Modifier.fillMaxWidth(), InkGlass.rowRadius.dp, dark = isSystemInDarkTheme()) {
            Row(Modifier.fillMaxWidth().combinedClickable(onClick = open, onLongClick = remove,
                onLongClickLabel = "删除记录").padding(horizontal = InkGlass.rowInset.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Jacket(row.bookName, book?.author.orEmpty(), book?.getDisplayCover(), book?.origin.orEmpty(), Modifier.width(46.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(row.bookName, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, lineHeight = 20.sp, overflow = TextOverflow.Ellipsis)
                    val chapter = book?.durChapterTitle?.takeIf { it.isNotBlank() }
                    if (chapter != null) Text(chapter, color = Ink.copy(.68f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                    if (book != null && book.totalChapterNum > 0) {
                        val fraction = ((book.durChapterIndex + 1f) / book.totalChapterNum).coerceIn(0f, 1f)
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Jade.copy(.13f))) {
                            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Jade))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$time · ${duration(row.readTime)}", Modifier.weight(1f), color = Jade, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (book == null) Text("搜书",
                            Modifier.background(Jade.copy(.12f), RoundedCornerShape(50)).padding(11.dp, 5.dp),
                            color = Jade, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
