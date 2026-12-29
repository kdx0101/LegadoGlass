package io.legado.app.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.legado.app.R
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.ui.book.search.SearchSourceRange

@Composable
internal fun SearchSourcePicker(
    sources: List<BookSourcePart>,
    selected: String,
    expanded: Boolean,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onManage: () -> Unit
) {
    Box {
        GlassPane(Modifier.height(44.dp).widthIn(max = 250.dp), 16.dp, dark = isSystemInDarkTheme()) {
            Row(
                Modifier.clickable(onClick = onExpand, role = Role.Button)
                    .height(44.dp).padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(painterResource(R.drawable.ic_ink_source_layers), null, Modifier.size(16.dp), tint = Jade)
                Text(
                    SearchSourceRange.label(selected, sources),
                    Modifier.widthIn(max = 180.dp), color = Jade, fontSize = 13.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Icon(
                    painterResource(if (expanded) R.drawable.ic_arrow_drop_up else R.drawable.ic_arrow_drop_down),
                    if (expanded) "收起书源" else "选择书源", Modifier.size(17.dp), tint = Jade
                )
            }
        }
        if (expanded) {
            val offset = with(LocalDensity.current) { IntOffset(0, 50.dp.roundToPx()) }
            val maxWidth = (LocalConfiguration.current.screenWidthDp - 28).coerceAtLeast(1).dp
            Popup(
                alignment = Alignment.TopStart,
                offset = offset,
                onDismissRequest = onDismiss,
                properties = PopupProperties(focusable = true)
            ) {
                Surface(
                    modifier = Modifier.width(minOf(310.dp, maxWidth)),
                    shape = RoundedCornerShape(22.dp),
                    color = Paper.copy(alpha = .98f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (isSystemInDarkTheme()) .12f else .9f)),
                    shadowElevation = 9.dp
                ) {
                    var filter by remember { mutableStateOf("") }
                    val groups = SearchSourceRange.groupNames(sources)
                    val filtered = sources.filter {
                        it.bookSourceName.contains(filter.trim(), ignoreCase = true) ||
                            it.bookSourceUrl.contains(filter.trim(), ignoreCase = true)
                    }
                    LazyColumn(
                        Modifier.heightIn(max = 420.dp).padding(horizontal = 12.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 5.dp, end = 5.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("选择书源", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text("搜索范围", color = Ink.copy(.60f), fontSize = 11.sp)
                            }
                            SourceRangeRow("全部书源", selected == SearchSourceRange.ALL) {
                                onSelect(SearchSourceRange.ALL)
                            }
                        }
                        if (groups.isNotEmpty()) {
                            item { SourceRangeHeading("书源分组") }
                            items(groups, key = { "group:" + it }) { group ->
                                val key = SearchSourceRange.group(group)
                                SourceRangeRow(group, selected == key) { onSelect(key) }
                            }
                        }
                        item {
                            SourceRangeHeading("指定书源")
                            Row(
                                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                                    .background(Jade.copy(.075f)).padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(painterResource(R.drawable.ic_search), null, Modifier.size(16.dp), tint = Jade)
                                BasicTextField(
                                    filter, { filter = it }, Modifier.weight(1f).padding(start = 9.dp),
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = Ink),
                                    cursorBrush = SolidColor(Jade),
                                    decorationBox = { inner ->
                                        if (filter.isEmpty()) Text("搜索书源名称", color = Ink.copy(.5f), fontSize = 12.sp)
                                        inner()
                                    }
                                )
                            }
                        }
                        if (filtered.isEmpty()) {
                            item {
                                Text(if (sources.isEmpty()) "暂无启用的小说书源" else "没有匹配的书源",
                                    Modifier.padding(10.dp), fontSize = 12.sp, color = Ink.copy(.62f))
                            }
                        }
                        items(filtered, key = { "source:" + it.bookSourceUrl }) { source ->
                            val key = SearchSourceRange.source(source.bookSourceUrl)
                            SourceRangeRow(source.bookSourceName, selected == key) { onSelect(key) }
                        }
                        item {
                            Spacer(Modifier.height(6.dp))
                            Row(Modifier.fillMaxWidth().clickable(onClick = onManage).padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("管理书源", color = Jade, fontSize = 13.sp)
                                Spacer(Modifier.weight(1f))
                                Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(15.dp), tint = Jade)
                            }
                            Text("仅影响本次搜索范围，不改变书源启用状态",
                                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                fontSize = 10.sp, color = Ink.copy(.56f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceRangeHeading(title: String) {
    Text(title, Modifier.padding(start = 5.dp, top = 12.dp, bottom = 4.dp),
        color = Ink.copy(.65f), fontWeight = FontWeight.Medium, fontSize = 12.sp)
}

@Composable
private fun SourceRangeRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(11.dp))
            .background(if (selected) Jade.copy(.13f) else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), color = if (selected) Jade else Ink,
            fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (selected) Icon(painterResource(R.drawable.ic_check), "已选中", Modifier.size(17.dp), tint = Jade)
        else Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(14.dp), tint = Ink.copy(.46f))
    }
}
