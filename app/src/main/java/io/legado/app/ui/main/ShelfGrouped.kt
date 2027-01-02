package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R

@Composable
internal fun GroupedShelfHeader(entries: List<ShelfEntry>, filter: Int, visibleCount: Int,
    groupCount: Int, overview: Boolean, spines: Boolean, change: (Boolean) -> Unit,
    choose: (Int) -> Unit, back: () -> Unit) {
    val style = LocalShelf.current
    Column(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 3.dp)) {
        if (style.show(ShelfOption.Summary)) ShelfSummary(entries)
        if (style.show(ShelfOption.Filters)) {
            ShelfControls(entries, filter, choose)
            ShelfFilterSummary(filter, visibleCount) { choose(0) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (overview) Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(3.dp, 16.dp).background(Jade, CircleShape))
                    Text("分组书架", Modifier.padding(start = 7.dp), color = Ink, fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("共 $groupCount 组", Modifier.padding(start = 10.dp), color = Ink.copy(.68f), fontSize = 12.sp)
            } else Box(Modifier.weight(1f)) {
                TextButton(onClick = back, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), null, Modifier.size(15.dp), tint = Jade)
                    Text("全部分组", Modifier.padding(start = 3.dp), color = Jade, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.background(Jade.copy(.09f), CircleShape).padding(3.dp).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically) {
                listOf(false to "封面", true to "书脊").forEach { (value, label) ->
                    val selected = value == spines
                    Box(Modifier.heightIn(min = 40.dp)
                        .background(if (selected) Jade.copy(.21f) else Jade.copy(0f), CircleShape)
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { change(value) })
                        .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                        Text(label, color = if (selected) Jade else Ink.copy(.75f), fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** One independent horizontal shelf. Covers use three slots; spines use adaptive density.
 * A sparse final page still draws an uninterrupted glass ledge. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupedShelfRow(section: GroupedShelfSection, folded: Boolean, anchorUrl: String?,
    spines: Boolean, columns: Int, toggle: () -> Unit, viewAll: () -> Unit, pageAnchor: (String) -> Unit, open: (ShelfEntry) -> Unit) {
    val books = section.books
    if (books.isEmpty()) return
    val tools = LocalShelfTools.current
    val style = LocalShelf.current
    val updates = books.count { it.hasUpdates }
    val metadata = "${books.size} 本" +
        if (style.show(ShelfOption.Updates) && updates > 0) " · $updates 本更新" else ""
    Column(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = if (folded) "展开分组" else "折叠分组", onClick = toggle)
                .padding(vertical = 4.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(3.dp, 15.dp).background(Jade, CircleShape))
                    Text(section.title, Modifier.weight(1f, fill = false).padding(start = 7.dp),
                        color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(painterResource(R.drawable.ic_arrow_drop_down),
                        if (folded) "已折叠" else "已展开",
                        Modifier.padding(start = 2.dp).size(20.dp).rotate(if (folded) -90f else 0f), tint = Jade)
                }
                Text(metadata, Modifier.padding(start = 10.dp), color = Ink.copy(.65f),
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = viewAll, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp)) {
                Text("查看全部", color = Jade, fontSize = 13.sp)
                Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(15.dp), tint = Jade)
            }
        }

        if (!folded) {
            val pages = groupedShelfPageCount(books.size, columns)
            val order = books.map { it.book.bookUrl }
            val latestPageAnchor by rememberUpdatedState(pageAnchor)
            val latestAnchorUrl by rememberUpdatedState(anchorUrl)
            // On sort/filter changes, restore the anchored book rather than a stale page index.
            key(order, columns, spines) {
                val initialPage = groupedShelfPageIndex(order.indexOfFirst { it == anchorUrl }, columns).coerceIn(0, pages - 1)
                val pager = rememberPagerState(initialPage = initialPage, pageCount = { pages })
                LaunchedEffect(pager.settledPage, order) {
                    val index = groupedPageAnchorIndex(order.indexOfFirst { it == latestAnchorUrl },
                        pager.settledPage, columns, books.size)
                    books.getOrNull(index)?.book?.bookUrl?.let(latestPageAnchor)
                }
                HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().clipToBounds(),
                    userScrollEnabled = pages > 1, pageSpacing = 0.dp,
                    contentPadding = PaddingValues(0.dp)) { page ->
                    Row(Modifier.fillMaxWidth()) {
                        repeat(columns) { slot ->
                            val entry = books.getOrNull(groupedShelfPageStart(page, columns) + slot)
                            val action = if (entry == null) Modifier else Modifier.combinedClickable(
                                role = Role.Button, onClickLabel = "打开书籍",
                                onLongClickLabel = "书籍操作", onLongClick = { tools.open(entry) },
                                onClick = { open(entry) })
                            Box(Modifier.weight(1f)) {
                                if (spines) GroupedSpineCell(entry, slot, columns, action)
                                else PhysicalShelfCell(entry, slot, columns, action)
                            }
                        }
                    }
                }
                if (pages > 1) {
                    val current = pager.currentPage.coerceIn(0, pages - 1)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                        .semantics { contentDescription = "第 ${current + 1} 页，共 $pages 页，左右滑动切换" },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Text("${current + 1} / $pages", color = Jade, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
