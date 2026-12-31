package io.legado.app.ui.main

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.model.CheckSource
import io.legado.app.utils.putPrefString

internal enum class SourceBatchAction(val label: String, val icon: Int) {
    Check("校验选中书源", R.drawable.ic_network_check),
    Enable("启用选中", R.drawable.ic_check),
    Disable("停用选中", R.drawable.ic_baseline_close),
    AddGroup("添加到分组", R.drawable.ic_folder_outline),
    RemoveGroup("移出分组", R.drawable.ic_folder_outline),
    EnableExplore("启用发现", R.drawable.ic_web_outline),
    DisableExplore("停用发现", R.drawable.ic_web_outline),
    Top("移动到顶部", R.drawable.ic_sort),
    Bottom("移动到底部", R.drawable.ic_sort),
    Export("导出选中书源", R.drawable.ic_download_line),
    Share("分享选中书源", R.drawable.ic_share),
    Delete("删除选中书源", R.drawable.ic_outline_delete)
}

@Composable
internal fun SourceBatchPanel(count: Int, close: () -> Unit, choose: (SourceBatchAction) -> Unit) {
    InkSheet(close) {
        SheetTitle("批量操作", "将作用于已选中的 $count 个书源")
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            SourceBatchAction.entries.forEach { action ->
                SettingRow(action.label, action.icon) { choose(action) }
            }
        }
    }
}

@Composable
internal fun SourceGroupPanel(rows: List<SourceRow>, close: () -> Unit, create: () -> Unit,
    choose: (String) -> Unit, rename: (String) -> Unit, delete: (String) -> Unit,
    selected: String? = null, manage: Boolean = true, clear: () -> Unit = close) {
    val counts = remember(rows) { rows.flatMap { sourceGroupNames(it.group) }.groupingBy { it }.eachCount() }
    val groups = remember(counts) { counts.keys.sorted() }
    InkSheet(close) {
        SheetTitle(if (manage) "分组管理" else "选择分组", "点击分组筛选书源；一个书源可加入多个分组")
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("共 ${groups.size} 个分组", Modifier.weight(1f), color = Ink.copy(.72f), fontSize = 13.sp)
            if (manage) TextButton(create, enabled = rows.isNotEmpty()) {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(20.dp), tint = Jade)
                Text("新建分组", color = Jade)
            }
        }
        LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 420.dp).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                GlassPane(Modifier.fillMaxWidth(), 18.dp, dark = isSystemInDarkTheme()) {
                    Row(Modifier.fillMaxWidth().selectable(selected == null, role = Role.RadioButton, onClick = clear)
                        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("全部分组 · ${rows.size} 个书源", Modifier.weight(1f),
                            color = if (selected == null) Jade else Ink)
                        InkCheck(selected == null)
                    }
                }
            }
            if (groups.isEmpty()) item {
                Text(if (rows.isEmpty()) "请先导入书源" else if (manage) "暂无分组，可新建分组" else "暂无已有分组",
                    Modifier.padding(14.dp), color = Ink.copy(.7f), fontSize = 14.sp)
            }
            items(groups, key = { it }) { group ->
                GlassPane(Modifier.fillMaxWidth(), 18.dp, dark = isSystemInDarkTheme()) {
                    Row(Modifier.fillMaxWidth().padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).selectable(selected == group, role = Role.RadioButton) { choose(group) }
                            .heightIn(min = 48.dp).padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (selected == group) InkCheck(true)
                            else Icon(painterResource(R.drawable.ic_folder_outline), null, Modifier.size(22.dp), tint = Jade)
                            Column(Modifier.weight(1f)) {
                                Text(group, color = if (selected == group) Jade else Ink)
                                Text("${counts[group]} 个书源", color = Ink.copy(.65f), fontSize = 12.sp)
                            }
                        }
                        if (manage) {
                            IconButton({ rename(group) }) {
                                Icon(painterResource(R.drawable.ic_edit), "重命名 $group", tint = Ink)
                            }
                            IconButton({ delete(group) }) {
                                Icon(painterResource(R.drawable.ic_outline_delete), "删除分组 $group",
                                    tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SourceGroupNamePanel(title: String, initial: String, existing: List<String>,
    allowExisting: Boolean, requireExisting: Boolean, close: () -> Unit, accept: (String) -> Unit) {
    var text by remember(title, initial) { mutableStateOf(initial) }
    val name = text.trim()
    val error = when {
        name.isEmpty() -> null
        !validSourceGroupName(name) -> "分组名称不能包含逗号或分号"
        requireExisting && name !in existing -> "请选择一个已有分组"
        !allowExisting && name in existing && name != initial -> "该分组已存在"
        else -> null
    }
    InkSheet(close) {
        SheetTitle(title, if (title == "新建分组") "输入名称后选择需要加入的书源" else "仅修改分组标记，不删除书源")
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                label = { Text("分组名称") }, singleLine = true, shape = RoundedCornerShape(20.dp),
                isError = error != null, supportingText = { error?.let { Text(it) } })
            if (allowExisting && existing.isNotEmpty()) {
                Text("已有分组", Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = Ink.copy(.72f), fontSize = 13.sp)
                Column {
                    existing.forEach { group ->
                        Row(Modifier.fillMaxWidth().inkClick(true) { text = group }
                            .padding(horizontal = 22.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(group, Modifier.weight(1f), color = Ink)
                            InkCheck(name == group)
                        }
                    }
                }
            }
        }
        InkSheetFooter {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InkSheetSecondaryAction("取消", close, Modifier.weight(1f))
                InkSheetPrimaryAction("确定", { accept(name) }, Modifier.weight(2f),
                    enabled = name.isNotEmpty() && error == null)
            }
        }
    }
}

internal data class SourceCheckOptions(val keyword: String, val timeoutSeconds: Long,
    val search: Boolean, val discovery: Boolean, val info: Boolean, val category: Boolean, val content: Boolean) {
    fun save(context: Context) {
        CheckSource.keyword = keyword
        CheckSource.timeout = timeoutSeconds * 1000
        CheckSource.checkSearch = search
        CheckSource.checkDiscovery = discovery
        CheckSource.checkInfo = info
        CheckSource.checkCategory = category
        CheckSource.checkContent = content
        CheckSource.putConfig()
        context.putPrefString(PreferKey.checkSource, CheckSource.summary)
    }
}

@Composable
internal fun SourceCheckPanel(count: Int, close: () -> Unit, start: (SourceCheckOptions) -> Unit) {
    var keyword by remember { mutableStateOf(CheckSource.keyword) }
    var timeout by remember { mutableStateOf((CheckSource.timeout / 1000).toString()) }
    var search by remember { mutableStateOf(CheckSource.checkSearch || !CheckSource.checkDiscovery) }
    var discovery by remember { mutableStateOf(CheckSource.checkDiscovery) }
    var info by remember { mutableStateOf(CheckSource.checkInfo) }
    var category by remember { mutableStateOf(CheckSource.checkInfo && CheckSource.checkCategory) }
    var content by remember { mutableStateOf(CheckSource.checkInfo && CheckSource.checkCategory && CheckSource.checkContent) }
    val seconds = timeout.toLongOrNull()?.takeIf { it in 1L..(Long.MAX_VALUE / 1000L) }
    InkSheet(close) {
        SheetTitle("校验书源", "将校验选中的 $count 个书源，结果及失效分组会自动更新")
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            OutlinedTextField(keyword, { keyword = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                label = { Text("搜索关键词") }, singleLine = true, shape = RoundedCornerShape(20.dp))
            OutlinedTextField(timeout, { timeout = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                label = { Text("超时时间（秒）") }, singleLine = true, shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = seconds == null)
            SourceCheckToggle("搜索", search) { search = it; if (!search && !discovery) discovery = true }
            SourceCheckToggle("发现", discovery) { discovery = it; if (!discovery && !search) search = true }
            SourceCheckToggle("书籍详情", info) { info = it; if (!info) { category = false; content = false } }
            SourceCheckToggle("章节目录", category, info) { category = it; if (!category) content = false }
            SourceCheckToggle("正文", content, info && category) { content = it }
        }
        InkSheetFooter {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InkSheetSecondaryAction("取消", close, Modifier.weight(1f))
                InkSheetPrimaryAction("开始校验", {
                    seconds?.let { start(SourceCheckOptions(keyword.trim().ifBlank { CheckSource.keyword },
                        it, search, discovery, info, category, content)) }
                }, Modifier.weight(2f), enabled = seconds != null && count > 0)
            }
        }
    }
}

@Composable
private fun SourceCheckToggle(label: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink.copy(if (enabled) 1f else .4f), fontSize = 15.sp)
        InkToggle(checked, if (enabled) change else null)
    }
}

@Composable
internal fun SourceSortPanel(sort: SourceListSort, reverse: Boolean, canDrag: Boolean,
    close: () -> Unit, choose: (SourceListSort) -> Unit, changeDirection: (Boolean) -> Unit,
    drag: () -> Unit) {
    InkSheet(close) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            SheetTitle("书源排序", "列表排序仅改变显示顺序；拖动排序才会修改书源优先级。")
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (reverse) "降序排列" else "升序排列", Modifier.weight(1f), color = Ink)
                InkToggle(reverse, changeDirection)
            }
            SourceListSort.entries.forEach { mode ->
                Row(Modifier.fillMaxWidth().inkClick(true) { choose(mode) }
                    .padding(horizontal = 22.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(mode.label, Modifier.weight(1f), color = if (sort == mode) Jade else Ink)
                    InkCheck(sort == mode)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Ink.copy(.12f))
            TextButton(drag, Modifier.fillMaxWidth().padding(horizontal = 16.dp), enabled = canDrag) {
                Text("拖动调整实际顺序", color = if (canDrag) Jade else Ink.copy(.4f))
            }
        }
    }
}

@Composable
internal fun SourceFilterPanel(filter: SourceListFilter, close: () -> Unit, choose: (SourceListFilter) -> Unit) {
    InkSheet(close) {
        SheetTitle("筛选书源", "与顶部启停状态及选中分组共同生效。")
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            SourceListFilter.entries.forEach { option ->
                Row(Modifier.fillMaxWidth().selectable(filter == option, role = Role.RadioButton) { choose(option) }
                    .heightIn(min = 48.dp).padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(option.label, Modifier.weight(1f), color = if (filter == option) Jade else Ink)
                    InkCheck(filter == option)
                }
            }
        }
    }
}
