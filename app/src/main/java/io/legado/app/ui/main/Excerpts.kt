package io.legado.app.ui.main

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.Bookmark
import io.legado.app.ui.book.bookmark.AllBookmarkViewModel
import io.legado.app.ui.book.bookmark.BookmarkDialog
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.utils.sendToClip
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun CollectionPage(host: MainActivity, books: List<Book>, libraryKey: Any, back: () -> Unit) {
    val marks by remember { appDb.bookmarkDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    val index = remember(libraryKey) { books.associateBy { it.name to it.author } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var export by remember { mutableStateOf(false) }
    var exportFormat by rememberSaveable { mutableIntStateOf(1) }
    var remove by remember { mutableStateOf<Bookmark?>(null) }
    val model = remember(host) { ViewModelProvider(host)[AllBookmarkViewModel::class.java] }
    val directory = rememberLauncherForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri ->
            when (exportFormat) {
                1 -> model.exportBookmark(uri)
                2 -> model.exportBookmarkMd(uri)
            }
        }
    }
    val clips = remember(marks) { marks.filter { it.content.isNotBlank() }.sortedByDescending { it.time } }
    val visible = remember(marks, clips, tab, query) {
        val key = query.trim()
        (if (tab == 0) marks else clips).filter {
            key.isEmpty() || listOf(it.bookName, it.bookAuthor, it.chapterName, it.content, it.bookText)
                .any { field -> field.contains(key, true) }
        }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val tabState = rememberSaveableStateHolder()
    PageFrame("我的收藏", back) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PersonalTabs(listOf("全部书签", "书摘"), tab, { tab = it }, Modifier.weight(1f))
            Bubble(R.drawable.ic_more, "导出书签") { export = true }
        }
        Spacer(Modifier.height(12.dp))
        GlassPane(Modifier.fillMaxWidth(), 24.dp, dark = isSystemInDarkTheme()) {
            TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("搜索书名、章节或笔记", color = Ink.copy(.55f)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(21.dp), tint = Jade) },
                trailingIcon = if (query.isEmpty()) null else {{ TextButton({ query = "" }) { Text("清除") } }},
                colors = TextFieldDefaults.colors(
                    focusedTextColor = Ink, unfocusedTextColor = Ink,
                    focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent))
        }
        Text("${visible.distinctBy { it.bookName to it.bookAuthor }.size} 本书 · ${visible.size} 条",
            Modifier.padding(horizontal = 6.dp, vertical = 10.dp), color = Jade, fontSize = 13.sp)
        tabState.SaveableStateProvider(tab) {
            val list = rememberLazyListState()
            var lastQuery by rememberSaveable { mutableStateOf(query) }
            LaunchedEffect(query) {
                if (query != lastQuery) {
                    list.scrollToItem(0)
                    lastQuery = query
                }
            }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize().imePadding().shelfFade(0.dp, bottom, Paper),
                contentPadding = PaddingValues(bottom = bottom + 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (visible.isEmpty()) item {
                    InkStatus(when {
                        query.isNotBlank() -> "没有匹配的收藏"
                        tab == 0 -> "阅读时添加书签，就能在这里查看"
                        else -> "选中正文后点击「书摘」，或给已有书签添加笔记"
                    })
                }
                items(visible, key = { it.time }) { mark ->
                    CollectionItem(host, mark, index[mark.bookName to mark.bookAuthor]) { remove = mark }
                }
            }
        }
    }
    if (export) InkSheet({ export = false }) {
        SheetTitle("导出全部书签", "包含书摘、笔记和普通书签，不受当前标签或搜索影响。")
        listOf(1 to "JSON 文件", 2 to "Markdown 文件").forEach { (format, label) ->
            SettingRow(label, R.drawable.ic_download_line) {
                export = false
                exportFormat = format
                directory.launch({ requestCode = format })
            }
        }
    }
    remove?.let { mark ->
        InkConfirm("删除收藏？", "《${mark.bookName}》 · ${mark.chapterName}，将同时从书签和书摘中删除该条记录。",
            "删除", { remove = null }) {
            remove = null
            host.lifecycleScope.launch(Dispatchers.IO) { appDb.bookmarkDao.delete(mark) }
        }
    }
}

@Composable
private fun CollectionItem(host: MainActivity, mark: Bookmark, book: Book?, remove: () -> Unit) {
    val note = mark.content.takeUnless { it == "书摘" }.orEmpty()
    val source = "《${mark.bookName}》 · ${mark.chapterName}"
    val text = listOf(mark.bookText, note, source).filter { it.isNotBlank() }.joinToString("\n")
    val date = remember(mark.time) { SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()).format(Date(mark.time)) }
    InkPanel(isSystemInDarkTheme(), Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(source, color = Jade, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(listOf(mark.bookAuthor, date).filter { it.isNotBlank() }.joinToString(" · "),
                color = Ink.copy(.62f), fontSize = 12.sp)
            if (mark.bookText.isNotBlank()) Text(mark.bookText, color = Ink, fontSize = 16.sp, lineHeight = 25.sp)
            if (note.isNotBlank()) Text(note, color = Ink.copy(.72f), fontSize = 14.sp)
            // Keep destructive action separate from editing; all tabs share the same record.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                @Composable fun action(label: String, click: () -> Unit) {
                    Text(label, Modifier.inkClick(true, click).padding(vertical = 12.dp), color = Jade, fontSize = 14.sp)
                }
                if (book != null) action("原文") {
                    host.startActivityForBook(book) {
                        putExtra("shelfChapter", mark.chapterIndex)
                        putExtra("shelfPosition", mark.chapterPos)
                    }
                }
                action("编辑") { BookmarkDialog(mark.copy()).show(host.supportFragmentManager, "collection") }
                action("复制") { host.sendToClip(text) }
                action("分享") {
                    host.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }, "分享收藏"))
                }
                action("删除", remove)
            }
        }
    }
}
