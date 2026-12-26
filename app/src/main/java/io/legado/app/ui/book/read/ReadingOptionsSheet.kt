package io.legado.app.ui.book.read

import android.view.MenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.ui.main.InkPanel
import io.legado.app.ui.main.inkClick

internal class ReadingOptionGrid(
    val title: String,
    val items: List<MenuItem>,
    val select: (MenuItem) -> Unit
)

private fun MenuItem.presentation() = when (itemId) {
    R.id.menu_change_source -> R.drawable.ic_exchange to "换源"
    R.id.menu_refresh -> R.drawable.ic_refresh_black_24dp to "刷新"
    R.id.menu_download -> R.drawable.ic_download_line to "离线缓存"
    R.id.menu_update_toc -> R.drawable.ic_toc to "更新目录"
    R.id.menu_edit_content -> R.drawable.ic_edit to "编辑正文"
    R.id.menu_enable_replace -> R.drawable.ic_find_replace to "替换净化"
    R.id.menu_same_title_removed -> R.drawable.ic_read_dedup to "标题去重"
    R.id.menu_re_segment -> R.drawable.ic_read_paragraph to "重新分段"
    R.id.menu_toc_regex -> R.drawable.ic_chapter_list to "目录规则"
    R.id.menu_set_charset -> R.drawable.ic_translate to "字符编码"
    R.id.menu_del_ruby_tag -> R.drawable.ic_translate to "移除注音"
    R.id.menu_del_h_tag -> R.drawable.ic_chapter_list to "移除标题标签"
    R.id.menu_chapter_change_source -> R.drawable.ic_chapter_list to "单章换源"
    R.id.menu_book_change_source -> R.drawable.ic_lake_open_book to "整书换源"
    R.id.menu_refresh_dur -> R.drawable.ic_refresh_black_24dp to "当前章节"
    R.id.menu_refresh_after -> R.drawable.ic_read_next_chapters to "之后章节"
    R.id.menu_refresh_all -> R.drawable.ic_lake_open_book to "全部章节"
    else -> R.drawable.ic_settings to title.toString()
}

@Composable
internal fun ReadingOptionsSheet(grid: ReadingOptionGrid, night: Boolean, close: () -> Unit) {
    val ink = if (night) Color(0xffebf6f4) else Color(0xff16292a)
    val jade = if (night) Color(0xff80daca) else Color(0xff276e68)
    androidx.activity.compose.BackHandler(onBack = close)
    InkPanel(night, Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(grid.title, Modifier.weight(1f).padding(start = 9.dp), fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, color = ink)
                IconButton(close) {
                    Icon(painterResource(R.drawable.ic_baseline_close), "关闭", Modifier.size(21.dp), tint = ink)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val capacity = (maxWidth.value / (72 * LocalDensity.current.fontScale)).toInt().coerceIn(2, 4)
                val columns = minOf(capacity, grid.items.size.coerceAtLeast(1))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    grid.items.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { item ->
                                val (icon, label) = item.presentation()
                                val active = item.isCheckable && item.isChecked
                                val click = if (item.isEnabled) Modifier.inkClick(tick = true) {
                                    close()
                                    grid.select(item)
                                } else Modifier
                                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                    .semantics(mergeDescendants = true) {
                                        role = Role.Button
                                        if (item.isCheckable) selected = active
                                        if (!item.isEnabled) disabled()
                                    }.then(click).padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(Modifier.size(44.dp).background(
                                        if (active) jade else jade.copy(.085f), RoundedCornerShape(16.dp)),
                                        contentAlignment = Alignment.Center) {
                                        Icon(painterResource(icon), null, Modifier.size(23.dp),
                                            tint = if (active) { if (night) Color(0xff142b2c) else Color.White } else jade)
                                    }
                                    Text(label, color = if (active) jade else ink, fontSize = 13.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                            if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                        }
                    }
                }
            }
        }
    }
}
