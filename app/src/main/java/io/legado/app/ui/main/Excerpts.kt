package io.legado.app.ui.main

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.Bookmark
import io.legado.app.ui.book.bookmark.AllBookmarkViewModel
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.utils.sendToClip
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal fun collectionRows(marks: List<Bookmark>, excerpts: Boolean, query: String,
                            book: Pair<String, String>?): List<Bookmark> {
    val key = query.trim()
    return marks.asSequence().filter { mark ->
        (!excerpts || mark.content.isNotBlank()) &&
            (book == null || book == (mark.bookName to mark.bookAuthor)) &&
            (key.isEmpty() || listOf(mark.bookName, mark.bookAuthor, mark.chapterName, mark.content, mark.bookText)
                .any { it.contains(key, true) })
    }.sortedByDescending { it.time }.toList()
}

internal fun collectionEditedNote(mark: Bookmark, note: String): String =
    note.ifBlank { if (mark.content.isNotBlank()) "书摘" else "" }

@Composable
internal fun CollectionPage(host: MainActivity, books: List<Book>, libraryKey: Any, back: () -> Unit) {
    val marks by remember { appDb.bookmarkDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    val index = remember(libraryKey) { books.associateBy { it.name to it.author } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    var filterAuthor by rememberSaveable { mutableStateOf("") }
    val filter = filterName?.let { it to filterAuthor }
    var filterOpen by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    var exportFormat by rememberSaveable { mutableIntStateOf(1) }
    var revealed by remember { mutableStateOf<Long?>(null) }
    var details by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Long?>(null) }
    var editSaving by remember { mutableStateOf(false) }
    var editError by remember { mutableStateOf(false) }
    LaunchedEffect(editing) { editError = false }
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val model = remember(host) { ViewModelProvider(host)[AllBookmarkViewModel::class.java] }
    val directory = rememberLauncherForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri ->
            when (exportFormat) {
                1 -> model.exportBookmark(uri)
                2 -> model.exportBookmarkMd(uri)
            }
        }
    }
    val visible = remember(marks, tab, query, filter) { collectionRows(marks, tab == 1, query, filter) }
    val groups = remember(marks, tab) {
        collectionRows(marks, tab == 1, "", null).groupBy { it.bookName to it.bookAuthor }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val tabState = rememberSaveableStateHolder()

    fun openOriginal(mark: Bookmark) {
        val book = index[mark.bookName to mark.bookAuthor]
        if (book == null) {
            details = mark.time
            return
        }
        details = null
        host.startActivityForBook(book) {
            putExtra("shelfChapter", mark.chapterIndex)
            putExtra("shelfPosition", mark.chapterPos)
        }
    }
    fun remove(mark: Bookmark) {
        revealed = null
        details = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { appDb.bookmarkDao.delete(mark) }
                val result = snackbars.showSnackbar(
                    message = if (mark.content.isNotBlank()) "已删除书签及书摘" else "已删除书签",
                    actionLabel = "撤销", withDismissAction = true, duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.ActionPerformed) {
                    withContext(Dispatchers.IO) { appDb.bookmarkDao.insertIfAbsent(mark) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbars.showSnackbar("操作失败，请重试")
            }
        }
    }
    fun copy(mark: Bookmark) {
        host.sendToClip(collectionShareText(mark))
    }
    fun share(mark: Bookmark) {
        host.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, collectionShareText(mark))
        }, "分享书签"))
    }

    PageFrame("书签与书摘", back) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PersonalTabs(listOf("全部书签", "书摘"), tab, {
                if (tab != it) { tab = it; revealed = null; filterName = null; filterAuthor = "" }
            }, Modifier.weight(1f))
            Bubble(R.drawable.ic_download_line, "导出书签") { revealed = null; export = true }
        }
        Spacer(Modifier.height(12.dp))
        GlassPane(Modifier.fillMaxWidth(), 24.dp, dark = isSystemInDarkTheme()) {
            TextField(query, { query = it; revealed = null }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("搜索书名、章节或笔记", color = Ink.copy(.55f)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(21.dp), tint = Jade) },
                trailingIcon = if (query.isEmpty()) null else {{ TextButton({ query = ""; revealed = null }) { Text("清除") } }},
                colors = TextFieldDefaults.colors(
                    focusedTextColor = Ink, unfocusedTextColor = Ink,
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${visible.distinctBy { it.bookName to it.bookAuthor }.size} 本书 · ${visible.size} 条",
                Modifier.weight(1f).padding(start = 6.dp), color = Jade, fontSize = 13.sp)
            TextButton(onClick = { revealed = null; filterOpen = true },
                modifier = Modifier.widthIn(max = 184.dp), enabled = groups.isNotEmpty() || filter != null) {
                Text(filter?.first ?: "全部书籍", Modifier.weight(1f, fill = false),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = Jade, fontSize = 13.sp)
                Icon(painterResource(R.drawable.ic_arrow_down), "按书籍筛选", Modifier.size(18.dp), tint = Jade)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            tabState.SaveableStateProvider(tab) {
                val list = rememberLazyListState()
                var lastQuery by rememberSaveable { mutableStateOf(query) }
                var lastBook by rememberSaveable { mutableStateOf(filterName) }
                var lastAuthor by rememberSaveable { mutableStateOf(filterAuthor) }
                LaunchedEffect(query, filter) {
                    if (query != lastQuery || filterName != lastBook || filterAuthor != lastAuthor) {
                        list.scrollToItem(0)
                        lastQuery = query
                        lastBook = filterName
                        lastAuthor = filterAuthor
                    }
                }
                LazyColumn(state = list, modifier = Modifier.fillMaxSize().imePadding(),
                    contentPadding = PaddingValues(bottom = bottom + if (snackbars.currentSnackbarData != null) 80.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(InkGlass.rowGap.dp)) {
                    if (visible.isEmpty()) item {
                        InkStatus(when {
                            query.isNotBlank() || filter != null -> "没有匹配的书签或书摘"
                            tab == 0 -> "阅读时添加书签，就能在这里查看"
                            else -> "选中正文后点击「书摘」，或给已有书签添加笔记"
                        })
                    }
                    items(visible, key = { it.time }) { mark ->
                        CollectionItem(mark, index[mark.bookName to mark.bookAuthor],
                            revealed = revealed == mark.time,
                            onReveal = { open -> if (open) revealed = mark.time else if (revealed == mark.time) revealed = null },
                            openOriginal = { revealed = null; openOriginal(mark) },
                            showDetails = { revealed = null; details = mark.time },
                            edit = { revealed = null; editing = mark.time },
                            copy = { copy(mark) }, share = { share(mark) }, remove = { remove(mark) })
                    }
                }
            }
            SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom).imePadding()) { data ->
                Snackbar(snackbarData = data, containerColor = Paper, contentColor = Ink,
                    actionColor = Jade, dismissActionContentColor = Jade)
            }
        }
    }
    if (filterOpen) InkSheet({ filterOpen = false }) {
        SheetTitle("按书籍筛选", "仅影响当前列表，不影响书签或书摘数据")
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            item {
                CollectionFilterRow("全部书籍", groups.values.sumOf { it.size }, filter == null) {
                    filterName = null; filterAuthor = ""; filterOpen = false
                }
            }
            items(groups.entries.toList(), key = { it.value.first().time }) { (book, rows) ->
                CollectionFilterRow(listOf(book.first, book.second).filter { it.isNotBlank() }.joinToString(" · "),
                    rows.size, filter == book) {
                    filterName = book.first; filterAuthor = book.second; filterOpen = false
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
    marks.firstOrNull { it.time == details }?.let { mark ->
        CollectionDetail(mark, index[mark.bookName to mark.bookAuthor] != null, { details = null },
            { openOriginal(mark) }, { details = null; editing = mark.time }, { copy(mark) }, { share(mark) })
    }
    marks.firstOrNull { it.time == editing }?.let { mark ->
        CollectionEdit(mark, editSaving, editError, { if (!editSaving) editing = null }) { body, note ->
            if (!editSaving) scope.launch {
                editSaving = true
                editError = false
                try {
                    withContext(Dispatchers.IO) {
                        appDb.bookmarkDao.update(mark.copy(bookText = body, content = collectionEditedNote(mark, note)))
                    }
                    editing = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    editError = true
                } finally {
                    editSaving = false
                }
            }
        }
    }
}

@Composable
private fun CollectionFilterRow(label: String, count: Int, selected: Boolean, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().inkClick { action() }.padding(horizontal = 18.dp, vertical = 10.dp)
        .heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = Jade, unselectedColor = Ink.copy(.5f)))
        Text(label, Modifier.weight(1f).padding(horizontal = 10.dp), color = Ink, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
        Text(count.toString(), color = Jade, fontSize = 13.sp)
    }
}

private fun collectionShareText(mark: Bookmark): String =
    listOf(mark.bookText, mark.content.takeUnless { it == "书摘" }.orEmpty(),
        "《${mark.bookName}》 · ${mark.chapterName}").filter { it.isNotBlank() }.joinToString("\n")

@Composable
private fun CollectionItem(mark: Bookmark, book: Book?, revealed: Boolean, onReveal: (Boolean) -> Unit,
                           openOriginal: () -> Unit, showDetails: () -> Unit, edit: () -> Unit,
                           copy: () -> Unit, share: () -> Unit, remove: () -> Unit) {
    val note = mark.content.takeUnless { it == "书摘" }.orEmpty()
    val date = remember(mark.time) { SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()).format(Date(mark.time)) }
    var menu by remember { mutableStateOf(false) }
    val width = with(LocalDensity.current) { 76.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val offset = if (dragging) drag else if (revealed) -width else 0f
    val currentReveal by rememberUpdatedState(onReveal)
    val state = rememberDraggableState { delta -> drag = (drag + delta).coerceIn(-width, 0f) }
    val radius = InkGlass.rowRadius.dp
    val error = MaterialTheme.colorScheme.error

    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(radius))
        .semantics { customActions = listOf(CustomAccessibilityAction("删除") { remove(); true }) }) {
        if (offset < -1f) {
            Box(Modifier.matchParentSize()) {
                Column(Modifier.align(Alignment.CenterEnd).width(with(LocalDensity.current) { (-offset).toDp() })
                    .fillMaxHeight().background(error.copy(.13f)).clickable(enabled = revealed && !dragging, onClick = remove),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(R.drawable.ic_outline_delete), null, Modifier.size(21.dp), tint = error)
                    Text("删除", color = error, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
        GlassPane(Modifier.fillMaxWidth().offset { IntOffset(offset.roundToInt(), 0) }
            .draggable(state, Orientation.Horizontal,
                onDragStarted = { drag = offset; dragging = true; menu = false },
                onDragStopped = { velocity ->
                    val open = drag < -width * .4f || velocity < -600f
                    dragging = false; currentReveal(open && velocity < 600f)
                }), radius, dark = isSystemInDarkTheme()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.Top) {
                Box(Modifier.clip(RoundedCornerShape(8.dp)).inkClick {
                    onReveal(false)
                    openOriginal()
                }.semantics { contentDescription = "打开${mark.bookName}原文" }) {
                    Jacket(mark.bookName, mark.bookAuthor, book?.getDisplayCover(), book?.origin.orEmpty(), Modifier.width(48.dp))
                }
                Column(Modifier.weight(1f).inkClick { onReveal(false); showDetails() }
                    .padding(start = 12.dp, top = 1.dp, bottom = 1.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(mark.bookName, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                        lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOf(mark.bookAuthor, mark.chapterName).filter { it.isNotBlank() }.joinToString(" · "),
                        color = Jade, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val preview = mark.bookText.trim().ifBlank { note.trim() }
                    if (preview.isNotBlank()) Text(preview, color = Ink.copy(.82f), fontSize = 14.sp,
                        lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (note.isNotBlank() && mark.bookText.isNotBlank()) Text("笔记：$note", color = Jade,
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(date, color = Ink.copy(.58f), fontSize = 11.sp, maxLines = 1)
                }
                Box {
                    IconButton(onClick = { onReveal(false); menu = true }) {
                        Icon(painterResource(R.drawable.ic_more_vert), "更多操作", Modifier.size(20.dp), tint = Jade)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                        modifier = Modifier.background(Paper)) {
                        @Composable fun entry(label: String, icon: Int, action: () -> Unit) {
                            DropdownMenuItem(text = { Text(label, color = Ink) },
                                leadingIcon = { Icon(painterResource(icon), null, Modifier.size(20.dp), tint = Jade) },
                                onClick = { menu = false; action() })
                        }
                        entry("查看详情", R.drawable.ic_lake_open_book, showDetails)
                        entry("编辑", R.drawable.ic_edit, edit)
                        entry("复制", R.drawable.ic_copy, copy)
                        entry("分享", R.drawable.ic_share, share)
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionDetail(mark: Bookmark, hasBook: Boolean, close: () -> Unit, open: () -> Unit,
                             edit: () -> Unit, copy: () -> Unit, share: () -> Unit) {
    val note = mark.content.takeUnless { it == "书摘" }.orEmpty()
    val date = remember(mark.time) { SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()).format(Date(mark.time)) }
    InkSheet(close) {
        SheetTitle(mark.bookName, listOf(mark.chapterName, mark.bookAuthor, date).filter { it.isNotBlank() }.joinToString(" · "))
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (mark.bookText.isNotBlank()) Text(mark.bookText, color = Ink, fontSize = 16.sp, lineHeight = 25.sp)
            if (note.isNotBlank()) Text("笔记：$note", color = Jade, fontSize = 14.sp, lineHeight = 21.sp)
            if (!hasBook) Text("该书已不在书架，重新加入对应书籍后可定位原文。", color = Ink.copy(.6f), fontSize = 13.sp)
        }
        if (hasBook) SettingRow("跳转原文", R.drawable.ic_lake_open_book, open)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            @Composable fun action(label: String, click: () -> Unit) {
                TextButton(onClick = click, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(0.dp)) { Text(label, color = Jade, fontSize = 14.sp) }
            }
            action("编辑", edit); action("复制", copy); action("分享", share)
        }
    }
}

@Composable
private fun CollectionEdit(mark: Bookmark, saving: Boolean, error: Boolean,
                           close: () -> Unit, save: (String, String) -> Unit) {
    var body by rememberSaveable(mark.time) { mutableStateOf(mark.bookText) }
    var note by rememberSaveable(mark.time) { mutableStateOf(mark.content.takeUnless { it == "书摘" }.orEmpty()) }
    InkSheet(close) {
        SheetTitle("编辑书签", "《${mark.bookName}》 · ${mark.chapterName}")
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("原文摘录") },
                minLines = 3, maxLines = 8)
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("笔记（可选）") },
                minLines = 2, maxLines = 6)
            if (error) Text("保存失败，请重试", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(close, Modifier.weight(1f)) { Text("取消", color = Ink) }
            TextButton({ save(body, note) }, Modifier.weight(1f).background(Jade.copy(.13f), RoundedCornerShape(24.dp))) {
                Text("保存", color = Jade, fontWeight = FontWeight.Medium)
            }
        }
    }
}
