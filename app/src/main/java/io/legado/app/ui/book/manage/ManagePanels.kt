package io.legado.app.ui.book.manage

import android.view.MenuItem
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.main.*

@Composable
private fun Tool(icon: Int, label: String, click: () -> Unit) {
    GlassPane(Modifier.size(42.dp).inkClick(true, click), 21.dp, dark = isSystemInDarkTheme()) {
        Icon(painterResource(icon), label, Modifier.align(Alignment.Center).size(21.dp), tint = Ink)
    }
}

@Composable
private fun SheetTitle(title: String) {
    Text(title, Modifier.padding(start = 20.dp, top = 6.dp, bottom = 14.dp),
        color = Ink, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp)
}

@Composable
internal fun ManageHeader(
    cache: Boolean, total: Int, group: Long, filters: List<Pair<Long, String>>, query: String,
    back: () -> Unit, search: (String) -> Unit, choose: (Long) -> Unit,
    changeTitleAction: (Boolean) -> Unit, markAll: () -> Unit
) {
    var groups by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val name = filters.firstOrNull { it.first == group }?.second.orEmpty()
    val compact = LocalConfiguration.current.screenHeightDp < 480
    Column(Modifier.padding(horizontal = 16.dp, vertical = if (compact) 3.dp else 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Tool(R.drawable.ic_arrow_back, "返回", back)
            Column(Modifier.weight(1f)) {
                Text(if (cache) "批量缓存" else "书籍管理", color = Ink, fontSize = 21.sp,
                    fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f, false), color = Ink.copy(.72f), fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (total >= 0) Text(" · ${total} 本", color = Jade, fontSize = 12.sp)
                }
            }
            Tool(R.drawable.ic_folder_outline, "筛选分组") { focus.clearFocus(); groups = true }
            Tool(R.drawable.ic_more, "管理选项") { focus.clearFocus(); options = true }
        }
        Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
        GlassPane(Modifier.fillMaxWidth(), 23.dp, dark = isSystemInDarkTheme()) {
            BasicTextField(query, search, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = TextStyle(color = Ink, fontSize = 15.sp), cursorBrush = SolidColor(Jade),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })) { input ->
                Row(Modifier.heightIn(min = 46.dp).padding(start = 15.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_search), null, Modifier.size(19.dp), tint = Jade)
                    Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        if (query.isEmpty()) Text("搜索书名、作者或书源", color = Ink.copy(.55f), fontSize = 14.sp)
                        input()
                    }
                    if (query.isNotEmpty()) IconButton({ search("") }) {
                        Icon(painterResource(R.drawable.ic_baseline_close), "清空搜索", Modifier.size(18.dp), tint = Ink)
                    }
                }
            }
        }
    }
    if (groups) InkSheet({ groups = false }) {
        SheetTitle("筛选分组")
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(horizontal = 14.dp)) {
            items(filters, key = { it.first }) { (id, label) ->
                val active = group == id
                Row(Modifier.fillMaxWidth().background(Jade.copy(if (active) .12f else 0f), CircleShape)
                    .inkClick(true) { groups = false; choose(id) }.heightIn(min = 50.dp)
                    .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_folder_outline), null, Modifier.size(20.dp), tint = Jade)
                    Text(label, Modifier.weight(1f).padding(horizontal = 12.dp), color = if (active) Jade else Ink)
                    if (active) Icon(painterResource(R.drawable.ic_check), "当前分组", Modifier.size(20.dp), tint = Jade)
                }
            }
        }
    }
    if (options) InkSheet({ options = false }) {
        var open by remember { mutableStateOf(AppConfig.openBookInfoByClickTitle) }
        SheetTitle("管理选项")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SettingsGroup("点按偏好") {
                Row(Modifier.fillMaxWidth().toggleable(open, role = Role.Switch) {
                    open = it
                    changeTitleAction(it)
                }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("点击书名打开详情", color = Ink)
                        Text(if (open) "点按卡片其他区域可多选" else "点按书名也可多选",
                            color = Ink.copy(.62f), fontSize = 12.sp)
                    }
                    InkToggle(open)
                }
            }
            SettingsGroup("整个书架") {
                SettingRow("全部标为已读", R.drawable.ic_check) { options = false; markAll() }
            }
        }
    }
}

@Composable
internal fun ManageEmpty(loading: Boolean, searching: Boolean) {
    Box(Modifier.padding(20.dp)) {
        InkStatus(when {
            loading -> "正在整理书架"
            searching -> "当前分组没有匹配的书籍"
            else -> "这个分组还没有书籍"
        }, loading = loading)
    }
}

@Composable
internal fun ManageBookRow(
    book: Book, groups: String, selected: Boolean, openTitle: Boolean,
    toggle: () -> Unit, open: () -> Unit, group: () -> Unit, delete: () -> Unit
) {
    GlassPane(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth(),
        21.dp, dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().background(Jade.copy(if (selected) .12f else 0f))
            .toggleable(selected, role = Role.Checkbox) { toggle() }
            .padding(start = 12.dp, end = 3.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            InkCheck(selected)
            Spacer(Modifier.width(10.dp))
            Jacket(book.name, book.author, book.getDisplayCover(), book.origin, Modifier.width(50.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(book.name, if (openTitle) Modifier.inkClick(action = open) else Modifier,
                    color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                    lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val source = if (book.isLocal) "本地书籍" else book.originName
                Text(listOf(book.author, source).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Ink.copy(.66f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.inkClick(true, group).heightIn(min = 34.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_folder_outline), "修改分组", Modifier.size(16.dp), tint = Jade)
                    Text(groups.ifBlank { "未分组" }, Modifier.padding(start = 5.dp), color = Jade,
                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(delete) {
                Icon(painterResource(R.drawable.ic_outline_delete), "删除《${book.name}》",
                    Modifier.size(19.dp), tint = Ink.copy(.58f))
            }
        }
    }
}

@Composable
internal fun ManageFooter(
    cache: Boolean, selected: Int, total: Int, items: List<MenuItem>,
    all: (Boolean) -> Unit, invert: () -> Unit, primary: () -> Unit, action: (MenuItem) -> Unit
) {
    var more by remember { mutableStateOf(false) }
    val enabled = selected > 0
    val full = enabled && selected == total
    GlassPane(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        .fillMaxWidth(), 28.dp, dark = isSystemInDarkTheme(), navigation = true) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(enabled = total > 0) { all(!full) }.heightIn(min = 46.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(if (full) "取消全选" else "全选", color = Jade, fontSize = 14.sp)
                Text("已选 $selected", color = Ink.copy(.65f), fontSize = 11.sp)
            }
            TextButton(invert, enabled = total > 0) { Text("反选", color = Ink.copy(if (total > 0) 1f else .4f)) }
            TextButton(primary, enabled = enabled, colors = ButtonDefaults.textButtonColors(
                containerColor = Jade.copy(.14f), contentColor = Jade,
                disabledContainerColor = Ink.copy(.06f), disabledContentColor = Ink.copy(.4f))) {
                Text(if (cache) "开始缓存" else "移至分组", Modifier.padding(horizontal = 6.dp))
            }
            IconButton({ more = true }, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_more), "批量操作", tint = Ink.copy(if (enabled) 1f else .35f))
            }
        }
    }
    LaunchedEffect(enabled) { if (!enabled) more = false }
    if (enabled && more) InkSheet({ more = false }) {
        SheetTitle("已选 $selected 本")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            val blocks = items.groupBy {
                when (it.itemId) {
                    R.id.menu_del_selection, R.id.menu_clear_cache -> "清理"
                    R.id.shelf_check, R.id.menu_update_enable, R.id.menu_update_disable,
                    R.id.menu_change_source -> "更新与书源"
                    R.id.shelf_export, R.id.shelf_cache_selection -> "缓存与导出"
                    else -> "整理书籍"
                }
            }
            for (title in listOf("整理书籍", "更新与书源", "缓存与导出", "清理")) {
                val rows = blocks[title] ?: continue
                SettingsGroup(title) {
                    rows.forEach { item ->
                        SettingRow(item.title.toString()) { more = false; action(item) }
                    }
                }
            }
        }
    }
}

internal class ManageConfirmation(
    val title: String, val message: String, val label: String, val accept: () -> Unit
)

@Composable
internal fun ManageDelete(books: List<Book>, close: () -> Unit, accept: (Boolean) -> Unit) {
    val local = books.count { it.isLocal }
    var original by remember(books) {
        mutableStateOf(local > 0 && io.legado.app.help.config.LocalConfig.deleteBookOriginal)
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = close) {
        InkPanel(isSystemInDarkTheme(), Modifier.widthIn(max = 360.dp).fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("从书架删除？", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(if (books.size == 1) "《${books.first().name}》" else "已选择 ${books.size} 本书",
                    color = Ink.copy(.8f))
                if (local > 0) {
                    Row(Modifier.fillMaxWidth().toggleable(original, role = Role.Checkbox) { original = it }
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        InkCheck(original)
                        Text("同时删除 ${local} 本本地书的原文件", Modifier.padding(start = 9.dp), color = Ink)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(close, Modifier.weight(1f).background(Ink.copy(.06f), CircleShape)) {
                        Text("取消", color = Ink)
                    }
                    val danger = if (isSystemInDarkTheme()) androidx.compose.ui.graphics.Color(0xffffaba1)
                        else androidx.compose.ui.graphics.Color(0xffab433b)
                    TextButton({ accept(original) }, Modifier.weight(1f).background(danger.copy(.12f), CircleShape)) {
                        Text(if (original) "连同原文件删除" else "删除", color = danger)
                    }
                }
            }
        }
    }
}
