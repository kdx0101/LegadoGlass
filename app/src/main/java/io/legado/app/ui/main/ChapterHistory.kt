package io.legado.app.ui.main

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.ChapterReading
import io.legado.app.ui.book.search.SearchActivity
import io.legado.app.utils.startActivityForBook
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Show the last real visit to each chapter, not a guessed "all earlier chapters read" list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterHistory(host: MainActivity, today: LocalDate, enabled: Boolean, manage: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableIntStateOf(200) }
    var deleting by remember { mutableStateOf<ChapterReading?>(null) }
    var opening by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val source = remember(query, limit) { appDb.readRecordDao.recentChapterVisits(query.trim(), limit) }
    val rows by source.collectAsState(initial = emptyList())
    val zone = remember { ZoneId.systemDefault() }
    val formatter = remember { DateTimeFormatter.ofPattern("HH:mm").withZone(zone) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("yyyy.MM.dd") }
    val grouped = remember(rows, zone) {
        rows.groupBy { Instant.ofEpochMilli(it.lastRead).atZone(zone).toLocalDate() }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(bottom = bottom + 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            GlassPane(Modifier.fillMaxWidth(), 24.dp, dark = isSystemInDarkTheme()) {
                TextField(query, { query = it; limit = 200 }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("搜索书名、作者或章节", color = Ink.copy(.55f)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(21.dp), tint = Jade) },
                    trailingIcon = if (query.isEmpty()) null else {{ TextButton({ query = ""; limit = 200 }) { Text("清除") } }},
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = Ink, unfocusedTextColor = Ink,
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            }
        }
        item {
            Text("每章最近一次阅读 · 点按回到当时位置，长按删除", color = Ink.copy(.65f), fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
        }
        if (!enabled) item { InkStatus("已暂停记录章节足迹", action = "管理") { manage() } }
        if (rows.isEmpty()) item {
            InkStatus(if (query.isBlank()) "还没有章节足迹，新阅读的章节将显示在这里" else "没有匹配章节")
        }
        grouped.forEach { (day, entries) ->
            item(key = "date:$day") {
                val label = when (day) {
                    today -> "今天"
                    today.minusDays(1) -> "昨天"
                    else -> day.format(dateFormatter)
                }
                Text(label, color = Jade, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp))
            }
            items(entries, key = { "${it.bookUrl.length}:${it.bookUrl}${it.chapterUrl}" }) { row ->
                GlassPane(Modifier.fillMaxWidth(), InkGlass.rowRadius.dp, dark = isSystemInDarkTheme()) {
                    Row(Modifier.fillMaxWidth().combinedClickable(
                        enabled = !opening,
                        onClick = {
                            opening = true
                            scope.launch {
                                try {
                                    val (book, chapter) = withContext(Dispatchers.IO) {
                                        appDb.bookDao.getBook(row.bookUrl) to
                                            appDb.bookChapterDao.getChapterByUrl(row.bookUrl, row.chapterUrl)
                                    }
                                    if (book != null && chapter != null) {
                                        host.startActivityForBook(book) {
                                            putExtra("shelfChapterUrl", row.chapterUrl)
                                            putExtra("shelfPosition", row.position)
                                        }
                                    } else if (book != null) {
                                        host.toastOnUi("原章节已失效，将打开书籍当前进度")
                                        host.startActivityForBook(book)
                                    } else {
                                        host.toastOnUi("原书籍已不在书架，可重新搜索")
                                        SearchActivity.start(host, row.bookName)
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    host.toastOnUi("无法打开章节，请稍后重试")
                                } finally {
                                    opening = false
                                }
                            }
                        },
                        onLongClickLabel = "删除章节足迹",
                        onLongClick = { deleting = row }
                    ).padding(horizontal = InkGlass.rowInset.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(row.chapterTitle, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(row.bookName + if (row.author.isBlank()) "" else " · ${row.author}",
                                color = Ink.copy(.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(formatter.format(Instant.ofEpochMilli(row.lastRead)),
                            color = Jade, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
        if (rows.size >= limit) item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton({ limit += 200 }) { Text("加载更多", color = Jade) }
            }
        }
    }
    deleting?.let { row ->
        InkConfirm("删除章节足迹？", "仅移除这条章节记录，累计时长与阅读进度不变。",
            "删除", { deleting = null }) {
            deleting = null
            host.lifecycleScope.launch(Dispatchers.IO) {
                appDb.readRecordDao.deleteChapterVisit(row.bookUrl, row.chapterUrl)
            }
        }
    }
}
