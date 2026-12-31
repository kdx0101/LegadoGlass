package io.legado.app.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.legado.app.R
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.search.SearchSourceRange
import io.legado.app.ui.book.search.SearchMatch

@Composable
internal fun SearchSourcePicker(
    sources: List<BookSourcePart>,
    selected: String,
    expanded: Boolean,
    usage: SearchSourceUsageStore,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onManage: () -> Unit
) {
    val eink = AppConfig.isEInkMode
    val label = remember(selected, sources) { SearchSourceRange.labelWithCount(selected, sources) }
    Box {
        SearchPill(label, R.drawable.ic_ink_source_layers, "书源", expanded, stretch = true, onExpand = onExpand)
        if (expanded) {
            val configuration = LocalConfiguration.current
            val maxWidth = (configuration.screenWidthDp - 28).coerceAtLeast(1).dp
            val maxHeight = (configuration.screenHeightDp.dp * .70f).coerceIn(200.dp, 420.dp)
            val gap = with(LocalDensity.current) { 2.dp.roundToPx() }
            val position = remember(gap) { SourcePickerPosition(gap) }
            Popup(
                popupPositionProvider = position,
                onDismissRequest = onDismiss,
                properties = PopupProperties(focusable = true)
            ) {
                Surface(
                    modifier = Modifier.width(minOf(310.dp, maxWidth)).heightIn(max = maxHeight),
                    shape = RoundedCornerShape(22.dp),
                    color = if (eink) Color.White else Paper.copy(alpha = InkGlass.opacity(.98f, .94f)),
                    border = BorderStroke(1.dp, if (eink) Color.Black else Jade.copy(.16f)),
                    shadowElevation = if (eink) 0.dp else InkGlass.shadow.dp
                ) {
                    var filter by remember { mutableStateOf("") }
                    val groups = remember(sources) {
                        SearchSourceRange.groupNames(sources).map { name ->
                            name to SearchSourceRange.resolve(SearchSourceRange.group(name), sources).size
                        }
                    }
                    val term = filter.trim()
                    val filtered = remember(sources, term) {
                        sources.filter {
                            it.bookSourceName.contains(term, ignoreCase = true) ||
                                it.bookSourceUrl.contains(term, ignoreCase = true)
                        }
                    }
                    val sections = remember(sources, usage.favorites, usage.recents) {
                        SearchSourceUsage.sections(sources, usage.favorites, usage.recents)
                    }
                    @Composable fun SourceRow(source: BookSourcePart) {
                        val key = SearchSourceRange.source(source.bookSourceUrl)
                        SourceRangeRow(source.bookSourceName, selected == key,
                            favorite = source.bookSourceUrl in usage.favorites,
                            onFavorite = { usage.toggleFavorite(source.bookSourceUrl) }) { onSelect(key) }
                    }
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("选择书源", Modifier.padding(start = 5.dp, top = 2.dp, bottom = 6.dp),
                            color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        // Keep the filter visible even after scrolling a long list.
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(CircleShape)
                                .background(if (eink) Paper else Jade.copy(.075f))
                                .then(if (eink) Modifier.border(1.dp, Ink, CircleShape) else Modifier)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(16.dp), tint = Jade)
                            BasicTextField(
                                filter, { filter = it }, Modifier.weight(1f).padding(start = 9.dp),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = Ink),
                                cursorBrush = SolidColor(Jade),
                                decorationBox = { inner ->
                                    if (filter.isEmpty()) Text("搜索书源名称", color = Ink.copy(if (eink) 1f else .65f), fontSize = 12.sp)
                                    inner()
                                }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(
                            Modifier.weight(1f, fill = false),
                            contentPadding = PaddingValues(bottom = 4.dp)
                        ) {
                            item {
                                SourceRangeRow("全部书源", selected == SearchSourceRange.ALL, sources.size) {
                                    onSelect(SearchSourceRange.ALL)
                                }
                            }
                            if (term.isEmpty()) {
                                if (sections.favorites.isNotEmpty()) {
                                    item { SourceRangeHeading("常用书源") }
                                    items(sections.favorites, key = { "source:" + it.bookSourceUrl }) { SourceRow(it) }
                                }
                                if (sections.recents.isNotEmpty()) {
                                    item { SourceRangeHeading("最近使用") }
                                    items(sections.recents, key = { "source:" + it.bookSourceUrl }) { SourceRow(it) }
                                }
                            }
                            if (term.isEmpty() && groups.isNotEmpty()) {
                                item { SourceRangeHeading("书源分组") }
                                items(groups, key = { "group:" + it.first }) { (group, count) ->
                                    val key = SearchSourceRange.group(group)
                                    SourceRangeRow(group, selected == key, count) { onSelect(key) }
                                }
                            }
                            val available = if (term.isEmpty()) sections.others else filtered
                            if (available.isNotEmpty() || filtered.isEmpty()) item { SourceRangeHeading("指定书源") }
                            if (filtered.isEmpty()) {
                                item {
                                    Text(if (sources.isEmpty()) "暂无启用的小说书源" else "没有匹配的书源",
                                        Modifier.padding(10.dp), fontSize = 12.sp, color = Ink.copy(if (eink) 1f else .72f))
                                }
                            }
                            items(available, key = { "source:" + it.bookSourceUrl }) { SourceRow(it) }
                        }
                        HorizontalDivider(color = Ink.copy(if (eink) 1f else .14f))
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clickable(role = Role.Button, onClick = onManage).padding(horizontal = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("管理书源", color = Jade, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.weight(1f))
                            Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(16.dp), tint = Jade)
                        }
                        Text("星标收藏常用书源；不会改变书源启用状态",
                            Modifier.padding(start = 5.dp, end = 5.dp, bottom = 2.dp),
                            fontSize = 11.sp, color = Ink.copy(if (eink) 1f else .7f))
                    }
                }
            }
        }
    }
}

/** Position relative to the actual measured pill, not a fixed toolbar offset. */
internal class SourcePickerPosition(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left
            else anchorBounds.right - popupContentSize.width
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val y = when {
            below + popupContentSize.height <= windowSize.height -> below
            above >= 0 -> above
            windowSize.height - anchorBounds.bottom >= anchorBounds.top -> below
            else -> above
        }
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        )
    }
}

@Composable
private fun SourceRangeHeading(title: String) {
    val eink = AppConfig.isEInkMode
    Row(Modifier.fillMaxWidth().padding(start = 5.dp, end = 5.dp, top = 9.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(title, color = Ink.copy(if (eink) 1f else .73f),
            fontWeight = FontWeight.Medium, fontSize = 12.sp)
        HorizontalDivider(Modifier.weight(1f), color = Ink.copy(if (eink) 1f else .13f))
    }
}

@Composable
private fun SourceRangeRow(title: String, selected: Boolean, count: Int? = null, hint: String? = null,
    favorite: Boolean? = null, onFavorite: (() -> Unit)? = null, onClick: () -> Unit) {
    val eink = AppConfig.isEInkMode
    val shape = RoundedCornerShape(11.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
            .background(if (selected && !eink) Jade.copy(.13f) else Color.Transparent)
            .then(if (selected && eink) Modifier.border(1.dp, Ink, shape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = if (favorite == null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) Jade else Ink, fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null) Text(hint, color = Ink.copy(if (eink) 1f else .72f),
                fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (count != null) Text(count.toString(), color = if (selected) Jade else Ink.copy(if (eink) 1f else .7f),
            fontSize = 12.sp)
        if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(17.dp), tint = Jade)
        else Spacer(Modifier.size(17.dp))
        if (favorite != null && onFavorite != null) {
            IconButton(onClick = onFavorite, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(if (favorite) R.drawable.ic_star else R.drawable.ic_star_border),
                    if (favorite) "取消常用 $title" else "设为常用 $title",
                    Modifier.size(20.dp), tint = if (favorite) Jade else Ink.copy(if (eink) 1f else .54f))
            }
        }
    }
}

@Composable
private fun SearchPill(label: String, icon: Int, kind: String, expanded: Boolean, stretch: Boolean = false, onExpand: () -> Unit) {
    val eink = AppConfig.isEInkMode
    val compact = LocalConfiguration.current.screenWidthDp < 350 || LocalDensity.current.fontScale > 1.15f
    // The pill looks slim, but its entire 48 dp row is a touch target.
    Box(
        Modifier.heightIn(min = 48.dp)
            .clip(CircleShape).clickable(role = Role.Button, onClick = onExpand),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            Modifier.heightIn(min = 34.dp).clip(CircleShape)
                .background(if (eink) Paper else Jade.copy(if (expanded) .16f else .09f))
                .border(1.dp, if (eink) Ink else Jade.copy(.12f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (!compact) Icon(painterResource(icon), null, Modifier.size(16.dp), tint = Jade)
            Text(
                label, Modifier.weight(1f, fill = stretch), color = Jade, fontSize = 13.sp,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Icon(
                painterResource(if (expanded) R.drawable.ic_arrow_drop_up else R.drawable.ic_arrow_drop_down),
                if (expanded) "收起$kind" else "选择$kind", Modifier.size(17.dp), tint = Jade
            )
        }
    }
}

@Composable
internal fun SearchMatchPicker(selected: SearchMatch, onExpand: () -> Unit, select: (SearchMatch) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SearchPill(selected.label, R.drawable.ic_sort, "匹配规则", expanded) {
            onExpand()
            expanded = true
        }
        if (expanded) {
            val configuration = LocalConfiguration.current
            val gap = with(LocalDensity.current) { 2.dp.roundToPx() }
            val position = remember(gap) { SourcePickerPosition(gap) }
            val eink = AppConfig.isEInkMode
            Popup(popupPositionProvider = position, onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true)) {
                Surface(
                    modifier = Modifier.width(minOf(272.dp, (configuration.screenWidthDp - 28).coerceAtLeast(1).dp))
                        .heightIn(max = configuration.screenHeightDp.dp * .65f),
                    shape = RoundedCornerShape(22.dp),
                    color = if (eink) Color.White else Paper.copy(alpha = InkGlass.opacity(.98f, .94f)),
                    border = BorderStroke(1.dp, if (eink) Color.Black else Jade.copy(.16f)),
                    shadowElevation = if (eink) 0.dp else InkGlass.shadow.dp
                ) {
                    LazyColumn(contentPadding = PaddingValues(10.dp)) {
                        item { SourceRangeHeading("匹配规则") }
                        items(SearchMatch.entries) { option ->
                            SourceRangeRow(option.label, selected == option, hint = option.hint) {
                                expanded = false
                                select(option)
                            }
                        }
                    }
                }
            }
        }
    }
}
