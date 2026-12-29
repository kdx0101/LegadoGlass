package io.legado.app.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.help.source.SourceHelp
import io.legado.app.lib.dialogs.alert
import io.legado.app.ui.book.manage.BookshelfManageViewModel
import io.legado.app.ui.book.source.edit.BookSourceEditActivity
import io.legado.app.ui.book.source.manage.BookSourceActivity
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.utils.sendToClip
import io.legado.app.utils.startActivity
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

private data class SourceRow(val url: String, val title: String, val enabled: Boolean,
    val latency: Long, val group: String?, val login: Boolean, val hasRules: Boolean, val explore: Boolean)

private enum class SourcePanel { Tools, Import, Actions, Delete }

@Composable
internal fun SourceManagerSheet(host: MainActivity, close: () -> Unit) {
    val dao = appDb.bookSourceDao
    val rows by remember { dao.flowAll().map { all ->
        all.map { SourceRow(it.bookSourceUrl, it.bookSourceName, it.enabled, it.respondTime,
            it.bookSourceGroup, it.hasLoginUrl, it.hasExploreUrl, it.enabledExplore) }
    } }.collectAsStateWithLifecycle(emptyList())
    val exporter: BookshelfManageViewModel = viewModel()
    val destination = rememberLauncherForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri ->
            host.alert("导出成功", uri.toString()) { okButton { host.sendToClip(uri.toString()) } }
        }
    }
    var filter by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableIntStateOf(0) }
    var panel by remember { mutableStateOf<SourcePanel?>(null) }
    var target by remember { mutableStateOf<SourceRow?>(null) }
    var revealed by remember(filter, status) { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<List<SourceRow>?>(null) }
    var saving by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val enabled = remember(rows) { rows.count { it.enabled } }
    val shown = remember(rows, filter, status) {
        val q = filter.trim()
        rows.filter {
            (status == 0 || it.enabled == (status == 1)) && (it.title.contains(q, true) ||
                it.group.orEmpty().contains(q, true) || it.url.contains(q, true))
        }
    }
    LaunchedEffect(filter, status) { list.scrollToItem(0) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) revealed = null }
    fun back() {
        when {
            saving -> return
            draft != null -> draft = null
            revealed != null -> revealed = null
            else -> close()
        }
    }
    fun edit(source: SourceRow) {
        panel = null
        revealed = null
        host.startActivity<BookSourceEditActivity> { putExtra("sourceUrl", source.url) }
    }
    fun manage(id: Int? = null) {
        panel = null
        host.startActivity<BookSourceActivity> { if (id != null) putExtra("sourceAction", id) }
    }
    fun updateSource(action: () -> Unit) {
        host.lifecycleScope.launch(Dispatchers.IO) {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                host.toastOnUi("书源操作失败，请重试")
            }
        }
    }
    fun saveOrder() {
        if (saving) return
        val order = draft?.map { it.url } ?: return
        saving = true
        host.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    appDb.runInTransaction {
                        val latest = dao.allPart
                        val sorted = mergeSourceOrder(latest.map { it.bookSourceUrl }, order)
                        val old = latest.associate { it.bookSourceUrl to it.customOrder }
                        sorted.forEachIndexed { i, url -> if (old[url] != i) dao.upOrder(url, i) }
                    }
                }
                draft = null
                host.toastOnUi("书源顺序已保存")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                host.toastOnUi("保存失败，请重试")
            } finally { saving = false }
        }
    }

    Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val focus = LocalFocusManager.current
        val night = isSystemInDarkTheme()
        val sorting = draft != null
        val compact = LocalConfiguration.current.screenHeightDp < 490
        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(.96f).imePadding()
            .padding(horizontal = 9.dp).clip(RoundedCornerShape(28.dp)).background(Paper)) {
            LakeArt(Modifier.fillMaxWidth().height(224.dp), carousel = true)
            Column(Modifier.fillMaxSize().background(Paper.copy(if (night) .15f else .27f))) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = if (compact) 4.dp else 15.dp,
                    bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (sorting) "调整顺序" else "书源管理", color = Ink, fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Serif, fontSize = 24.sp)
                        Text(if (sorting) "拖动右侧手柄 · ${draft?.size} 个书源" else
                            "共 ${rows.size} 个 · 已启用 $enabled 个", color = Ink.copy(.74f), fontSize = 13.sp)
                    }
                    if (sorting) {
                        TextButton({ draft = null }, enabled = !saving) { Text("取消", color = Ink) }
                        TextButton(::saveOrder, enabled = !saving) { Text(if (saving) "保存中" else "完成", color = Jade) }
                    } else {
                        IconButton({ focus.clearFocus(); panel = SourcePanel.Import }) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(Jade),
                                contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_add), "导入书源",
                                    Modifier.size(24.dp), tint = Paper)
                            }
                        }
                        IconButton({ focus.clearFocus(); panel = SourcePanel.Tools }) {
                            Icon(painterResource(R.drawable.ic_more), "书源工具", tint = Ink)
                        }
                        IconButton(close) {
                            Icon(painterResource(R.drawable.ic_baseline_close), "关闭书源管理", Modifier.size(21.dp), tint = Ink)
                        }
                    }
                }
                if (!sorting) {
                    SourceSearchField(filter, "搜索名称、分组或网址") { filter = it }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("全部", "已启用", "已停用").forEachIndexed { i, title ->
                                Text(title, Modifier.clip(CircleShape)
                                    .background(if (status == i) Jade else Paper.copy(.78f))
                                    .inkClick(true) { status = i }.padding(horizontal = 13.dp, vertical = 8.dp),
                                    fontSize = 13.sp, color = if (status == i) Paper else Ink)
                            }
                        }
                        TextButton({
                            focus.clearFocus()
                            revealed = null
                            draft = shown
                        }, enabled = shown.size > 1) {
                            val tint = Ink.copy(if (shown.size > 1) .86f else .42f)
                            Icon(painterResource(R.drawable.ic_sort), null, Modifier.size(17.dp), tint = tint)
                            Text("排序", Modifier.padding(start = 4.dp), color = tint, fontSize = 13.sp)
                        }
                    }
                }
                val order = draft
                if (order != null) {
                    SourceReorder(order, list, saving) { draft = it }
                } else {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list,
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 3.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (shown.isEmpty()) item {
                            InkStatus(if (rows.isEmpty()) "还没有书源" else "没有匹配的书源",
                                action = if (rows.isEmpty()) "导入书源" else "清除筛选") {
                                if (rows.isEmpty()) panel = SourcePanel.Import else { filter = ""; status = 0 }
                            }
                        }
                        items(shown, key = { it.url }) { source ->
                            SourceSwipeCard(source, revealed == source.url,
                                reveal = { revealed = if (it) source.url else null },
                                edit = { focus.clearFocus(); edit(source) },
                                toggle = { checked -> updateSource { dao.enable(source.url, checked) } },
                                actions = {
                                    focus.clearFocus()
                                    if (revealed != null) revealed = null
                                    else { target = source; panel = SourcePanel.Actions }
                                },
                                delete = { revealed = null; target = source; panel = SourcePanel.Delete })
                        }
                    }
                }
            }
        }
    }
    val current = target?.let { selected -> rows.find { it.url == selected.url } }
    when (panel) {
        SourcePanel.Tools -> InkSheet({ panel = null }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SheetTitle("书源工具", "长按卡片编辑，左滑删除")
                SettingRow("新建书源", R.drawable.ic_add) { panel = null; host.startActivity<BookSourceEditActivity>() }
                SettingRow("分组管理", R.drawable.ic_folder_outline) { manage(R.id.menu_group_manage) }
                SettingRow("批量与校验", R.drawable.ic_check) { manage() }
                SettingRow("导出在用书源", R.drawable.ic_download_line) {
                    panel = null
                    exporter.saveAllUseBookSourceToFile { file ->
                        destination.launch({
                            mode = HandleFileContract.EXPORT
                            fileData = HandleFileContract.FileData("bookSource.json",file,"application/json")
                        })
                    }
                }
            }
        }
        SourcePanel.Import -> SourceImportSheet(host) { panel = null }
        SourcePanel.Actions -> if (current != null) InkSheet({ panel = null }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SheetTitle(current.title, current.group.orEmpty().ifBlank { "未分组" })
                SettingRow("编辑书源", R.drawable.ic_edit) { edit(current) }
                if (current.hasRules) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("在发现页显示", Modifier.weight(1f), color = Ink)
                    InkToggle(current.explore) { checked ->
                        updateSource { dao.enableExplore(current.url, checked) }
                    }
                }
                if (current.login) SettingRow("登录", R.drawable.ic_lock_outline) {
                    panel = null
                    host.startActivity<SourceLoginActivity> {
                        putExtra("type", "bookSource")
                        putExtra("key", current.url)
                    }
                }
                SettingRow("删除书源", R.drawable.ic_outline_delete) { panel = SourcePanel.Delete }
            }
        }
        SourcePanel.Delete -> if (current != null) InkConfirm("删除书源？",
            "将删除「${current.title}」及其配置，此操作无法撤销。", "删除", { panel = null }) {
            panel = null
            updateSource {
                SourceHelp.deleteBookSource(current.url)
                host.getSharedPreferences("lake_discovery", 0).edit()
                    .remove("category:${current.url}").remove("favorites:${current.url}").apply()
                host.toastOnUi("已删除书源")
            }
        }
        null -> Unit
    }
}

@Composable
internal fun SourceImportSheet(host: MainActivity, close: () -> Unit) {
    InkSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SheetTitle("导入书源", "选择导入方式")
            fun launch(id: Int) {
                close()
                host.startActivity<BookSourceActivity> { putExtra("sourceAction", id) }
            }
            SettingRow("网络链接", R.drawable.ic_web_outline) { launch(R.id.menu_import_onLine) }
            SettingRow("本地文件", R.drawable.ic_folder_outline) { launch(R.id.menu_import_local) }
            SettingRow("扫描二维码", R.drawable.ic_scan) { launch(R.id.menu_import_qr) }
        }
    }
}

@Composable
private fun SourceCard(source: SourceRow, modifier: Modifier, trailing: @Composable () -> Unit) {
    GlassPane(modifier.fillMaxWidth(), 21.dp, dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val accent = if (source.enabled) Jade else Ink.copy(.52f)
            Box(Modifier.size(42.dp).background(accent.copy(.1f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) {
                Text(source.title.firstOrNull { it.isLetterOrDigit() }?.toString() ?: "源",
                    color = accent, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(source.title.ifBlank { source.url }, color = Ink.copy(if (source.enabled) 1f else .62f),
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val detail = buildList {
                    if (!source.enabled) add("已停用")
                    if (source.hasRules && source.explore) add("发现")
                    if (source.login) add("可登录")
                    if (source.latency in 1L..99999L) add("${source.latency} ms")
                    add(source.group.orEmpty().ifBlank { "未分组" })
                }
                Text(detail.joinToString(" · "), color = Ink.copy(.64f), fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            trailing()
        }
    }
}

@Composable
private fun SourceSwipeCard(source: SourceRow, revealed: Boolean, reveal: (Boolean) -> Unit,
    edit: () -> Unit, toggle: (Boolean) -> Unit, actions: () -> Unit, delete: () -> Unit) {
    val width = with(LocalDensity.current) { 82.dp.toPx() }
    var drag by remember { mutableStateOf<Float?>(null) }
    val settled by androidx.compose.animation.core.animateFloatAsState(
        drag ?: if (revealed) -width else 0f,
        if (drag != null || !InkAppearance.motion) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.spring(.95f, 540f), label = "source swipe")
    val x = drag ?: settled
    val shape = RoundedCornerShape(21.dp)
    Box(Modifier.fillMaxWidth().clip(shape)) {
        if (x < 0f) Box(Modifier.matchParentSize().background(Color(0xFFAE514A)), contentAlignment = Alignment.CenterEnd) {
            Column(Modifier.width(82.dp).fillMaxHeight().inkClick(true, delete),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_outline_delete), null, Modifier.size(21.dp), tint = Color.White)
                Text("删除", color = Color.White, fontSize = 13.sp)
            }
        }
        SourceCard(source, Modifier.offset { IntOffset(x.roundToInt(), 0) }.clip(shape)
            .background(if (x < 0f) Paper else Color.Transparent)
            .draggable(rememberDraggableState { delta -> drag = ((drag ?: settled) + delta).coerceIn(-width, 0f) },
                Orientation.Horizontal, onDragStarted = { drag = settled; reveal(false) },
                onDragStopped = { velocity ->
                    reveal(velocity < -width * 5 || (velocity < width * 5 && (drag ?: 0f) < -width * .42f))
                    drag = null
                })
            .combinedClickable(onLongClickLabel = "编辑书源", onLongClick = edit, onClick = actions)) {
            InkToggle(source.enabled, toggle)
        }
    }
}

@Composable
private fun SourceReorder(order: List<SourceRow>, list: LazyListState, saving: Boolean, change: (List<SourceRow>) -> Unit) {
    val latest by rememberUpdatedState(order)
    var moving by remember { mutableStateOf<String?>(null) }
    var top by remember { mutableFloatStateOf(0f) }
    val view = LocalView.current
    fun move(from: Int, to: Int): Boolean {
        if (saving || from !in latest.indices || to !in latest.indices || from == to) return false
        change(latest.toMutableList().apply { add(to, removeAt(from)) })
        view.inkTick()
        return true
    }
    LaunchedEffect(moving, saving) {
        val key = moving ?: return@LaunchedEffect
        if (saving) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { }
            val layout = list.layoutInfo
            val current = layout.visibleItemsInfo.firstOrNull { it.key == key } ?: break
            if (latest.getOrNull(current.index)?.url != key) continue
            val center = top + current.size / 2f
            val next = layout.visibleItemsInfo.firstOrNull {
                (it.index == current.index + 1 && center > it.offset + it.size / 2f) ||
                    (it.index == current.index - 1 && center < it.offset + it.size / 2f)
            }
            if (next != null) {
                list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                move(current.index, next.index)
            } else {
                val speed = current.size * .09f
                if (top < layout.viewportStartOffset) list.scrollBy(-speed)
                else if (top + current.size > layout.viewportEndOffset) list.scrollBy(speed)
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, userScrollEnabled = moving == null,
        contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(order, key = { _, row -> row.url }) { index, row ->
            val active = moving == row.url
            SourceCard(row, Modifier.zIndex(if (active) 1f else 0f).graphicsLayer {
                if (active) {
                    translationY = top - (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.url }?.offset ?: 0)
                    shadowElevation = 8.dp.toPx()
                    shape = RoundedCornerShape(21.dp)
                }
            }) {
                Box(Modifier.size(48.dp).semantics {
                    contentDescription = "拖动排序"
                    customActions = listOf(CustomAccessibilityAction("上移") { move(index, index - 1) },
                        CustomAccessibilityAction("下移") { move(index, index + 1) })
                }.pointerInput(row.url, saving) {
                    if (!saving) detectVerticalDragGestures(
                        onDragStart = {
                            list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.url }?.let {
                                top = it.offset.toFloat()
                                moving = row.url
                                view.inkTick()
                            }
                        },
                        onDragEnd = { moving = null }, onDragCancel = { moving = null }
                    ) { event, delta -> event.consume(); top += delta }
                }, contentAlignment = Alignment.Center) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) { Spacer(Modifier.size(20.dp, 2.dp).background(if (active) Jade else Ink.copy(.55f), CircleShape)) }
                    }
                }
            }
        }
    }
}
