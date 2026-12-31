package io.legado.app.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import io.legado.app.help.config.AppConfig
import io.legado.app.help.source.SourceHelp
import io.legado.app.lib.dialogs.alert
import io.legado.app.ui.book.manage.BookshelfManageViewModel
import io.legado.app.ui.book.source.edit.BookSourceEditActivity
import io.legado.app.utils.ACache
import io.legado.app.utils.isAbsUrl
import io.legado.app.utils.splitNotBlank
import io.legado.app.ui.book.source.manage.BookSourceViewModel
import io.legado.app.model.CheckSource
import io.legado.app.utils.share
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.utils.sendToClip
import io.legado.app.utils.startActivity
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

internal data class SourceRow(val url: String, val title: String, val enabled: Boolean,
    val latency: Long, val group: String?, val login: Boolean, val hasRules: Boolean, val explore: Boolean,
    val updated: Long = 0, val weight: Int = 0)

private enum class SourcePanel { Tools, Import, NetworkImport, Actions, Delete, Groups, GroupName, GroupDelete, Batch, BatchDelete, Check, Sort, Filters }
private enum class GroupEdit { Create, Rename, Add, Remove }

@Composable
internal fun SourceManagerSheet(host: AppCompatActivity, imports: SourceImportController,
    standalone: Boolean = false, legacyAction: Int = 0, onActionConsumed: () -> Unit = {}, close: () -> Unit) {
    val dao = appDb.bookSourceDao
    val rows by remember { dao.flowAll().map { all ->
        all.map { SourceRow(it.bookSourceUrl, it.bookSourceName, it.enabled, it.respondTime,
            it.bookSourceGroup, it.hasLoginUrl, it.hasExploreUrl, it.enabledExplore, it.lastUpdateTime, it.weight) }
    } }.collectAsStateWithLifecycle(emptyList())
    val exporter: BookshelfManageViewModel = viewModel()
    val sourceExporter: BookSourceViewModel = viewModel()
    val checkProgress by CheckSource.progress.collectAsStateWithLifecycle()
    val destination = rememberLauncherForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri ->
            host.alert("导出成功", uri.toString()) { okButton { host.sendToClip(uri.toString()) } }
        }
    }
    val displayPrefs = remember(host) { host.getSharedPreferences("lake_source_manager", 0) }
    var compactList by remember(displayPrefs) { mutableStateOf(displayPrefs.getBoolean("compact_list", false)) }
    DisposableEffect(displayPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "compact_list" || key == null) compactList = displayPrefs.getBoolean("compact_list", false)
        }
        displayPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { displayPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var filter by rememberSaveable { mutableStateOf("") }
    var groupFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableIntStateOf(0) }
    var sortIndex by rememberSaveable { mutableIntStateOf(0) }
    var reverseSort by rememberSaveable { mutableStateOf(false) }
    var specialIndex by rememberSaveable { mutableIntStateOf(0) }
    val sortMode = SourceListSort.entries.getOrElse(sortIndex) { SourceListSort.Manual }
    val special = SourceListFilter.entries.getOrElse(specialIndex) { SourceListFilter.All }
    var panel by remember { mutableStateOf<SourcePanel?>(null) }
    var target by remember { mutableStateOf<SourceRow?>(null) }
    var revealed by remember(filter, status, groupFilter, specialIndex, sortIndex, reverseSort) { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<List<SourceRow>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var batch by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var pendingGroup by remember { mutableStateOf<String?>(null) }
    var groupEdit by remember { mutableStateOf(GroupEdit.Create) }
    var groupTarget by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val groups = remember(rows) { rows.flatMap { sourceGroupNames(it.group) }.distinct().sorted() }
    val validSelected = remember(rows, selected) { rows.map { it.url }.filter { it in selected }.toSet() }
    val list = rememberLazyListState()
    val enabled = remember(rows) { rows.count { it.enabled } }
    val visibleRows = remember(rows, filter, status, groupFilter, special) {
        val q = filter.trim()
        val group = groupFilter
        rows.filter {
            (status == 0 || it.enabled == (status == 1)) && special.matches(it) &&
                (group == null || group in sourceGroupNames(it.group)) &&
                (it.title.contains(q, true) || it.group.orEmpty().contains(q, true) || it.url.contains(q, true))
        }
    }
    val shown = remember(visibleRows, sortMode, reverseSort) { sortSourceRows(visibleRows, sortMode, reverseSort) }
    LaunchedEffect(rows) { selected = selected.intersect(rows.map { it.url }.toSet()) }
    LaunchedEffect(filter, status, groupFilter, specialIndex, sortIndex, reverseSort) { list.scrollToItem(0) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) revealed = null }
    fun finishBatch() {
        batch = false
        selected = emptySet()
        pendingGroup = null
        panel = null
    }
    fun beginBatch(group: String? = null) {
        panel = null
        revealed = null
        selected = emptySet()
        pendingGroup = group
        batch = true
        if (group != null) { filter = ""; status = 0; groupFilter = null; specialIndex = 0 }
    }
    fun back() {
        when {
            saving || busy -> return
            panel != null -> panel = null
            draft != null -> draft = null
            batch -> finishBatch()
            revealed != null -> revealed = null
            else -> close()
        }
    }
    fun edit(source: SourceRow) {
        if (CheckSource.progress.value.running) {
            host.toastOnUi("校验进行中，请稍后编辑")
            return
        }
        panel = null
        revealed = null
        host.startActivity<BookSourceEditActivity> { putExtra("sourceUrl", source.url) }
    }
    fun runMutation(message: String, action: () -> Unit, complete: () -> Unit = {}) {
        if (busy || CheckSource.progress.value.running) {
            host.toastOnUi("请等待当前操作或校验结束")
            return
        }
        busy = true
        host.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                host.toastOnUi(message)
                complete()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                host.toastOnUi("书源操作失败，请重试")
            } finally { busy = false }
        }
    }
    fun changeGroups(keys: Set<String>?, old: String?, new: String?, message: String,
        complete: () -> Unit = {}) {
        runMutation(message, {
            appDb.runInTransaction {
                val latest = if (keys == null) dao.allPart else keys.mapNotNull(dao::getBookSourcePart)
                latest.forEach { part ->
                    val updated = replaceSourceGroup(part.bookSourceGroup, old, new)
                    if (updated != sourceGroupNames(part.bookSourceGroup)) {
                        dao.upGroup(part.bookSourceUrl, updated.joinToString(","))
                    }
                }
            }
        }, complete)
    }
    fun batchAction(action: SourceBatchAction) {
        val keys = validSelected
        if (keys.isEmpty() || busy) return
        panel = null
        when (action) {
            SourceBatchAction.Enable, SourceBatchAction.Disable,
            SourceBatchAction.EnableExplore, SourceBatchAction.DisableExplore -> runMutation("已更新选中书源", {
                appDb.runInTransaction {
                    val parts = keys.mapNotNull(dao::getBookSourcePart)
                    when (action) {
                        SourceBatchAction.Enable -> dao.enable(true, parts)
                        SourceBatchAction.Disable -> dao.enable(false, parts)
                        SourceBatchAction.EnableExplore -> dao.enableExplore(true, parts)
                        SourceBatchAction.DisableExplore -> dao.enableExplore(false, parts)
                        else -> Unit
                    }
                }
            })
            SourceBatchAction.AddGroup, SourceBatchAction.RemoveGroup -> {
                groupEdit = if (action == SourceBatchAction.AddGroup) GroupEdit.Add else GroupEdit.Remove
                groupTarget = ""
                panel = SourcePanel.GroupName
            }
            SourceBatchAction.Top, SourceBatchAction.Bottom -> runMutation("已调整书源顺序", {
                appDb.runInTransaction {
                    val latest = dao.allPart
                    val ordered = moveSelectedSources(latest.map { it.bookSourceUrl }, keys,
                        action == SourceBatchAction.Top)
                    ordered.forEachIndexed { index, url -> dao.upOrder(url, index) }
                }
            })
            SourceBatchAction.Export, SourceBatchAction.Share -> sourceExporter.exportSelectedSources(keys) { file ->
                if (action == SourceBatchAction.Share) host.share(file, "application/json")
                else destination.launch {
                    mode = HandleFileContract.EXPORT
                    fileData = HandleFileContract.FileData("bookSource.json", file, "application/json")
                }
            }
            SourceBatchAction.Check -> panel = SourcePanel.Check
            SourceBatchAction.Delete -> panel = SourcePanel.BatchDelete
        }
    }
    fun updateSource(action: () -> Unit) {
        if (CheckSource.progress.value.running) {
            host.toastOnUi("校验进行中，请稍后操作")
            return
        }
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
        if (saving || CheckSource.progress.value.running) return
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

    // Legacy action intents are handled inside the new manager.
    LaunchedEffect(legacyAction) {
        if (legacyAction != 0) {
            onActionConsumed()
            when (legacyAction) {
                R.id.menu_group_manage -> panel = SourcePanel.Groups
                R.id.menu_add_book_source -> host.startActivity<BookSourceEditActivity>()
                R.id.menu_import_onLine -> panel = SourcePanel.NetworkImport
                R.id.menu_import_local -> imports.importSourceFile()
                R.id.menu_import_qr -> imports.scanSourceQr()
            }
        }
    }

    val content: @Composable () -> Unit = {
        val focus = LocalFocusManager.current
        val night = isSystemInDarkTheme()
        val sorting = draft != null
        val compact = LocalConfiguration.current.screenHeightDp < 490
        val stackActions = sorting &&
            minOf(640, LocalConfiguration.current.screenWidthDp) / LocalDensity.current.fontScale < 340f
        val headerActions: @Composable () -> Unit = {
            if (sorting) {
                TextButton({ draft = null }, enabled = !saving) {
                    Text("取消", color = Ink.copy(alpha = if (saving) .42f else 1f), maxLines = 1)
                }
                InkDoneButton(::saveOrder, enabled = !checkProgress.running, saving = saving)
            } else if (!batch) {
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
                IconButton(::back, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_baseline_close), "关闭书源管理", Modifier.size(21.dp), tint = Ink)
                }
            }
        }
        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(if (standalone) 1f else .96f).imePadding()
            .padding(horizontal = if (standalone) 0.dp else 9.dp)
            .clip(RoundedCornerShape(if (standalone) 0.dp else 28.dp)).background(Paper)) {
            LakeArt(Modifier.fillMaxWidth().height(224.dp), carousel = true)
            Column(Modifier.fillMaxSize().background(Paper.copy(if (night) .15f else .27f))) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = if (compact) 4.dp else 15.dp,
                    bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (sorting) "调整顺序" else if (batch) "批量与校验" else "书源管理", color = Ink, fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Serif, fontSize = 24.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (sorting) "拖动右侧手柄 · ${draft?.size} 个书源" else if (batch)
                            "已选 ${validSelected.size} 个 · 当前列表 ${shown.size} 个" else
                            "共 ${rows.size} 个 · 已启用 $enabled 个" + (if (compactList) " · 紧凑" else ""),
                            color = Ink.copy(.74f), fontSize = 13.sp)
                        if (batch && !sorting) pendingGroup?.let { group ->
                            Text("新建分组「$group」 · 请选择书源", color = Jade, fontSize = 13.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!stackActions) headerActions()
                }
                if (stackActions) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    headerActions()
                }
                if (!sorting) {
                    SourceSearchField(filter, "搜索名称、分组或网址") { filter = it }
                    SourceListToolbar(
                        group = groupFilter, status = status, filter = special, sort = sortMode,
                        reverse = reverseSort, sortingAvailable = !batch, canSort = rows.size > 1,
                        selectGroup = { focus.clearFocus(); panel = SourcePanel.Groups },
                        clearGroup = { groupFilter = null },
                        selectStatus = { status = it },
                        selectFilter = { focus.clearFocus(); panel = SourcePanel.Filters },
                        selectSort = { focus.clearFocus(); revealed = null; panel = SourcePanel.Sort },
                        reset = { specialIndex = 0; sortIndex = 0; reverseSort = false }
                    )
                }
                if (checkProgress.message.isNotBlank()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(checkProgress.message, Modifier.weight(1f), color = Jade, fontSize = 13.sp)
                        if (checkProgress.running) TextButton({ CheckSource.stop(host) }) {
                            Text("停止", color = Jade)
                        } else TextButton({ CheckSource.clearProgress() }) { Text("收起", color = Jade) }
                    }
                }
                val order = draft
                if (order != null) {
                    SourceReorder(order, list, saving, compactList) { draft = it }
                } else {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list,
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 3.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compactList) 2.dp else 10.dp)) {
                        if (shown.isEmpty()) item {
                            InkStatus(if (rows.isEmpty()) "还没有书源" else "没有匹配的书源",
                                action = if (rows.isEmpty()) "导入书源" else "清除筛选") {
                                if (rows.isEmpty()) panel = SourcePanel.Import else { filter = ""; status = 0; groupFilter = null; specialIndex = 0 }
                            }
                        }
                        items(shown, key = { it.url }) { source ->
                            if (batch) {
                                val checked = source.url in validSelected
                                SourceCard(source, Modifier.selectable(checked, enabled = !busy, role = Role.Checkbox) {
                                    selected = if (source.url in selected) selected - source.url else selected + source.url
                                }, checkMessage = checkProgress.results[source.url], compact = compactList) { InkCheck(checked) }
                            } else SourceSwipeCard(source, revealed == source.url,
                                reveal = { revealed = if (it) source.url else null },
                                edit = { focus.clearFocus(); edit(source) },
                                toggle = { checked -> updateSource { dao.enable(source.url, checked) } },
                                actions = {
                                    focus.clearFocus()
                                    if (revealed != null) revealed = null
                                    else { target = source; panel = SourcePanel.Actions }
                                },
                                delete = { revealed = null; target = source; panel = SourcePanel.Delete },
                                checkMessage = checkProgress.results[source.url], compact = compactList)
                        }
                    }
                    if (batch) {
                        val visible = shown.map { it.url }
                        val visibleSelected = visible.count { it in validSelected }
                        SourceBatchFooter(
                            visibleCount = visible.size, visibleSelected = visibleSelected,
                            selectedCount = validSelected.size, busy = busy,
                            checking = checkProgress.running, creatingGroup = pendingGroup != null,
                            toggleAll = {
                                selected = if (visibleSelected == visible.size) validSelected - visible.toSet()
                                else validSelected + visible
                            },
                            selectRange = { selected = validSelected + selectedSourceInterval(visible, validSelected) },
                            clear = { selected = emptySet() },
                            finish = { focus.clearFocus(); finishBatch() },
                            proceed = {
                                focus.clearFocus()
                                val group = pendingGroup
                                if (group != null) changeGroups(validSelected, null, group, "已新建分组") {
                                    finishBatch()
                                    groupFilter = group
                                } else panel = SourcePanel.Batch
                            }
                        )
                    }
                }
            }
        }
    }
    if (standalone) {
        BackHandler { back() }
        Box(Modifier.fillMaxSize().background(Paper).safeDrawingPadding(),
            contentAlignment = Alignment.Center) { content() }
    } else Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false)) { content() }
    val current = target?.let { selected -> rows.find { it.url == selected.url } }
    when (panel) {
        SourcePanel.Tools -> InkSheet({ panel = null }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SheetTitle("书源工具", "长按书源编辑，左滑删除")
                SettingRow(if (compactList) "切换为普通卡片" else "切换为紧凑列表",
                    if (compactList) R.drawable.ic_view_quilt else R.drawable.ic_shelf_list) {
                    revealed = null
                    compactList = !compactList
                    displayPrefs.edit().putBoolean("compact_list", compactList).apply()
                    panel = null
                }
                SettingRow("新建书源", R.drawable.ic_add) { panel = null; host.startActivity<BookSourceEditActivity>() }
                SettingRow("批量与校验", R.drawable.ic_check) { beginBatch() }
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
        SourcePanel.Sort -> SourceSortPanel(sortMode, reverseSort,
            canDrag = visibleRows.size > 1 && !checkProgress.running,
            close = { panel = null },
            choose = { mode -> sortIndex = mode.ordinal; panel = null },
            changeDirection = { reverseSort = it },
            drag = {
                sortIndex = 0
                reverseSort = false
                draft = visibleRows
                panel = null
            })
        SourcePanel.Filters -> SourceFilterPanel(special, { panel = null }) {
            specialIndex = it.ordinal
            panel = null
        }
        SourcePanel.Groups -> SourceGroupPanel(rows, { panel = null }, selected = groupFilter,
            manage = !batch,
            create = { groupEdit = GroupEdit.Create; groupTarget = ""; panel = SourcePanel.GroupName },
            clear = { groupFilter = null; panel = null },
            choose = { groupFilter = it; filter = ""; status = 0; specialIndex = 0; panel = null },
            rename = { groupEdit = GroupEdit.Rename; groupTarget = it; panel = SourcePanel.GroupName },
            delete = { groupTarget = it; panel = SourcePanel.GroupDelete })
        SourcePanel.GroupName -> SourceGroupNamePanel(
            title = when (groupEdit) {
                GroupEdit.Create -> "新建分组"
                GroupEdit.Rename -> "重命名分组"
                GroupEdit.Add -> "添加到分组"
                GroupEdit.Remove -> "移出分组"
            },
            initial = if (groupEdit == GroupEdit.Rename) groupTarget else "",
            existing = groups,
            allowExisting = groupEdit == GroupEdit.Add || groupEdit == GroupEdit.Remove,
            requireExisting = groupEdit == GroupEdit.Remove,
            close = { panel = if (groupEdit == GroupEdit.Create || groupEdit == GroupEdit.Rename) SourcePanel.Groups else SourcePanel.Batch },
            accept = { name ->
                when (groupEdit) {
                    GroupEdit.Create -> beginBatch(name)
                    GroupEdit.Rename -> {
                        val old = groupTarget
                        panel = SourcePanel.Groups
                        changeGroups(null, old, name, "已重命名分组") {
                            if (groupFilter == old) groupFilter = name
                        }
                    }
                    GroupEdit.Add -> { panel = null; changeGroups(validSelected, null, name, "已添加到分组") }
                    GroupEdit.Remove -> { panel = null; changeGroups(validSelected, name, null, "已移出分组") }
                }
            })
        SourcePanel.GroupDelete -> InkConfirm("删除分组？",
            "仅移除「$groupTarget」分组标记，书源及其他分组不会被删除。", "删除",
            { panel = SourcePanel.Groups }) {
            val group = groupTarget
            panel = SourcePanel.Groups
            changeGroups(null, group, null, "已删除分组") {
                if (groupFilter == group) groupFilter = null
            }
        }
        SourcePanel.Batch -> SourceBatchPanel(validSelected.size, { panel = null }, ::batchAction)
        SourcePanel.BatchDelete -> InkConfirm("删除选中书源？",
            "将删除选中的 ${validSelected.size} 个书源及其配置，无法撤销。", "删除", { panel = null }) {
            val keys = validSelected
            panel = null
            runMutation("已删除选中书源", {
                SourceHelp.deleteBookSourceParts(keys.mapNotNull(dao::getBookSourcePart))
                val prefs = host.getSharedPreferences("lake_discovery", 0).edit()
                keys.forEach { prefs.remove("category:$it").remove("favorites:$it") }
                prefs.apply()
            }) { selected = emptySet() }
        }
        SourcePanel.Check -> SourceCheckPanel(validSelected.size, { panel = null }) { config ->
            val keys = validSelected
            panel = null
            if (keys.isNotEmpty() && !busy && !CheckSource.progress.value.running) {
                busy = true
                host.lifecycleScope.launch {
                    try {
                        val parts = withContext(Dispatchers.IO) { keys.mapNotNull(dao::getBookSourcePart) }
                        if (parts.isEmpty()) host.toastOnUi("没有可校验的书源")
                        else if (!CheckSource.progress.value.running) {
                            config.save(host)
                            CheckSource.start(host, parts)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        host.toastOnUi("启动书源校验失败，请重试")
                    } finally { busy = false }
                }
            }
        }
        SourcePanel.Import -> SourceImportSheet(imports) { panel = null }
        SourcePanel.NetworkImport -> SourceImportSheet(imports, initialNetwork = true) { panel = null }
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

/** One scrolling toolbar keeps even long group and sort labels on the same line. */
@Composable
private fun SourceListToolbar(
    group: String?, status: Int, filter: SourceListFilter, sort: SourceListSort,
    reverse: Boolean, sortingAvailable: Boolean, canSort: Boolean,
    selectGroup: () -> Unit, clearGroup: () -> Unit, selectStatus: (Int) -> Unit,
    selectFilter: () -> Unit, selectSort: () -> Unit, reset: () -> Unit
) {
    val sortActive = sort != SourceListSort.Manual || reverse
    val filterActive = filter != SourceListFilter.All
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SourceToolbarChip(group?.let { "分组：$it" } ?: "分组",
            description = "书源分组：${group ?: "全部分组"}", active = group != null,
            maxWidth = 148.dp, action = selectGroup)
        if (group != null) {
            IconButton(clearGroup, Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_baseline_close), "清除分组筛选",
                    Modifier.size(18.dp), tint = Ink.copy(.7f))
            }
        }
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf("全部", "启用", "停用").forEachIndexed { i, title ->
                SourceToolbarChip(title, description = listOf("全部书源", "已启用书源", "已停用书源")[i],
                    active = status == i, radio = true) { selectStatus(i) }
            }
        }
        SourceToolbarChip(if (filterActive) "筛选：${filter.label}" else "筛选",
            description = "筛选：${filter.label}", active = filterActive, action = selectFilter)
        if (sortingAvailable || sortActive) {
            val order = sort.label + if (reverse) " ↓" else " ↑"
            SourceToolbarChip(if (sortActive) "排序：$order" else "排序",
                description = "排序：$order", active = sortActive,
                enabled = sortingAvailable && canSort, action = selectSort)
        }
        if (filterActive || sortActive) {
            SourceToolbarChip("重置", description = "重置筛选和排序", action = reset)
        }
    }
}

@Composable
private fun SourceToolbarChip(
    label: String, description: String = label, active: Boolean = false,
    radio: Boolean = false, enabled: Boolean = true, maxWidth: Dp? = null,
    action: () -> Unit
) {
    val foreground = if (active) Paper else Ink
    val fill = if (active) Jade else Jade.copy(.08f)
    val view = LocalView.current
    val click = { view.inkTick(); action() }
    val input = if (radio) Modifier.selectable(active, enabled = enabled, role = Role.RadioButton, onClick = click)
        else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = click)
    Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .then(if (maxWidth != null) Modifier.widthIn(max = maxWidth) else Modifier)
        .clip(CircleShape).then(input).semantics { contentDescription = description },
        contentAlignment = Alignment.Center) {
        Text(label, Modifier.clip(CircleShape).background(fill)
            .then(if (AppConfig.isEInkMode) Modifier.border(1.dp, Ink, CircleShape) else Modifier)
            .padding(horizontal = 9.dp, vertical = 6.dp), fontSize = 13.sp,
            color = foreground.copy(alpha = if (enabled || active) 1f else .42f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The weighted source list scrolls separately; every batch action stays in this footer. */
@Composable
private fun SourceBatchFooter(
    visibleCount: Int, visibleSelected: Int, selectedCount: Int,
    busy: Boolean, checking: Boolean, creatingGroup: Boolean,
    toggleAll: () -> Unit, selectRange: () -> Unit, clear: () -> Unit,
    finish: () -> Unit, proceed: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(Paper)) {
        HorizontalDivider(color = Ink.copy(if (AppConfig.isEInkMode) .4f else .12f))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(toggleAll, enabled = visibleCount > 0 && !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = Jade)) {
                Text(if (visibleCount > 0 && visibleSelected == visibleCount) "取消全选" else "全选当前")
            }
            TextButton(selectRange, enabled = visibleSelected > 1 && !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = Jade)) { Text("区间选择") }
            TextButton(clear, enabled = selectedCount > 0 && !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = Jade)) { Text("清空") }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            InkDoneButton(finish, enabled = !busy)
            InkSheetPrimaryAction(if (creatingGroup) "加入分组 · $selectedCount" else "批量操作 · $selectedCount",
                proceed, Modifier.weight(1f), enabled = selectedCount > 0 && !busy && !checking)
        }
    }
}

@Composable
internal fun SourceImportSheet(imports: SourceImportController, initialNetwork: Boolean = false, close: () -> Unit) {
    var network by rememberSaveable { mutableStateOf(initialNetwork) }
    if (network) {
        SourceNetworkImportSheet(back = { if (initialNetwork) close() else network = false },
            preview = { input ->
                close()
                imports.previewSourceImport(input)
            })
    } else InkSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SheetTitle("导入书源", "选择导入方式")
            SettingRow("网络链接", R.drawable.ic_web_outline) { network = true }
            SettingRow("本地文件", R.drawable.ic_folder_outline) {
                close()
                imports.importSourceFile()
            }
            SettingRow("扫描二维码", R.drawable.ic_scan) {
                close()
                imports.scanSourceQr()
            }
        }
    }
}

@Composable
private fun SourceNetworkImportSheet(back: () -> Unit, preview: (String) -> Unit) {
    val cache = remember { ACache.get(cacheDir = false) }
    var history by remember {
        mutableStateOf(cache.getAsString("bookSourceRecordKey")?.splitNotBlank(",")?.toList().orEmpty())
    }
    var input by rememberSaveable { mutableStateOf("") }
    fun saveHistory(values: List<String>) {
        history = values
        cache.put("bookSourceRecordKey", values.joinToString(","))
    }
    InkSheet(back) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            SheetTitle("网络导入", "输入链接或粘贴书源 JSON，预览后再导入")
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                InkInput(input, "输入或粘贴书源链接", lines = 4) { input = it }
            }
            if (history.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("导入历史", Modifier.weight(1f), color = Ink.copy(.68f), fontSize = 13.sp)
                    TextButton({ saveHistory(emptyList()) }) { Text("清空", color = Jade) }
                }
                Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                    history.forEach { url ->
                        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(url, Modifier.weight(1f).inkClick(true) { input = url }
                                .padding(vertical = 10.dp), color = Ink, fontSize = 13.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            IconButton({ saveHistory(history.filterNot { it == url }) }) {
                                Icon(painterResource(R.drawable.ic_baseline_close), "删除导入历史", tint = Ink.copy(.65f))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(back, Modifier.weight(1f)) { Text("返回", color = Jade) }
                Button({
                    val value = input.trim()
                    if (value.isAbsUrl()) saveHistory(listOf(value) + history.filterNot { it == value })
                    preview(value)
                }, Modifier.weight(2f), enabled = input.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Jade, contentColor = Paper)) {
                    Text("预览书源")
                }
            }
        }
    }
}

@Composable
private fun SourceCard(source: SourceRow, modifier: Modifier, checkMessage: String? = null,
    compact: Boolean = false, trailing: @Composable () -> Unit) {
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 58.dp else 74.dp)
            .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = if (compact) 4.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)) {
            val accent = if (source.enabled) Jade else Ink.copy(.52f)
            if (compact) {
                Spacer(Modifier.size(3.dp, 28.dp).background(accent, CircleShape))
            } else Box(Modifier.size(42.dp).background(accent.copy(.1f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) {
                Text(source.title.firstOrNull { it.isLetterOrDigit() }?.toString() ?: "源",
                    color = accent, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 5.dp)) {
                Text(source.title.ifBlank { source.url }, color = Ink.copy(if (source.enabled) 1f else .62f),
                    fontSize = if (compact) 15.sp else 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                val detail = buildList {
                    if (!source.enabled) add("已停用")
                    if (source.hasRules && source.explore) add("发现")
                    if (source.login) add("可登录")
                    if (source.latency in 1L..99999L) add("${source.latency} ms")
                    add(source.group.orEmpty().ifBlank { "未分组" })
                }
                Text(detail.joinToString(" · "), color = Ink.copy(.64f), fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                checkMessage?.let {
                    Text(it, color = if (AppConfig.isEInkMode) Ink else if (it.startsWith("校验失败")) MaterialTheme.colorScheme.error else Jade,
                        fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            trailing()
        }
    }
    if (compact) {
        // Flat, opaque rows improve density and keep the swipe reveal behind the row.
        Column(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Paper)) {
            content()
            HorizontalDivider(Modifier.padding(horizontal = 12.dp),
                color = Ink.copy(if (AppConfig.isEInkMode) .4f else .12f))
        }
    } else {
        GlassPane(modifier.fillMaxWidth(), 21.dp, dark = isSystemInDarkTheme()) { content() }
    }
}

@Composable
private fun SourceSwipeCard(source: SourceRow, revealed: Boolean, reveal: (Boolean) -> Unit,
    edit: () -> Unit, toggle: (Boolean) -> Unit, actions: () -> Unit, delete: () -> Unit,
    checkMessage: String? = null, compact: Boolean = false) {
    val width = with(LocalDensity.current) { 82.dp.toPx() }
    var drag by remember { mutableStateOf<Float?>(null) }
    val settled by androidx.compose.animation.core.animateFloatAsState(
        drag ?: if (revealed) -width else 0f,
        if (drag != null || !InkAppearance.motionEnabled) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.spring(.95f, 540f), label = "source swipe")
    val x = drag ?: settled
    val shape = RoundedCornerShape(if (compact) 10.dp else 21.dp)
    Box(Modifier.fillMaxWidth().clip(shape)) {
        if (x < 0f) Box(Modifier.matchParentSize().background(if (AppConfig.isEInkMode) Color.Black else Color(0xFFAE514A)),
            contentAlignment = Alignment.CenterEnd) {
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
            .combinedClickable(onLongClickLabel = "编辑书源", onLongClick = edit, onClick = actions),
            checkMessage = checkMessage, compact = compact) {
            InkToggle(source.enabled, toggle)
        }
    }
}

@Composable
private fun SourceReorder(order: List<SourceRow>, list: LazyListState, saving: Boolean,
    compact: Boolean, change: (List<SourceRow>) -> Unit) {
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
        contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 10.dp)) {
        itemsIndexed(order, key = { _, row -> row.url }) { index, row ->
            val active = moving == row.url
            SourceCard(row, Modifier.zIndex(if (active) 1f else 0f).graphicsLayer {
                if (active) {
                    translationY = top - (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.url }?.offset ?: 0)
                    shadowElevation = if (AppConfig.isEInkMode) 0f else 8.dp.toPx()
                    shape = RoundedCornerShape(if (compact) 10.dp else 21.dp)
                }
            }, compact = compact) {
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
