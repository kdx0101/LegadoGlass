package io.legado.app.ui.book.read

import android.view.MenuItem
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    R.id.tv_chapter_name -> R.drawable.ic_web_outline to "章节原文"
    R.id.tv_source_action -> R.drawable.ic_cfg_source to "书源操作"
    R.id.menu_change_source -> R.drawable.ic_exchange to "换源"
    R.id.menu_refresh -> R.drawable.ic_refresh_black_24dp to "刷新"
    R.id.menu_download -> R.drawable.ic_download_line to "离线缓存"
    R.id.menu_update_toc -> R.drawable.ic_toc to "更新目录"
    R.id.menu_edit_content -> R.drawable.ic_edit to "编辑正文"
    R.id.menu_enable_replace -> R.drawable.ic_find_replace to "替换净化"
    R.id.menu_same_title_removed -> R.drawable.ic_read_dedup to "标题去重"
    R.id.menu_reverse_content -> R.drawable.ic_read_paragraph to "正文倒序"
    R.id.menu_image_style -> R.drawable.ic_image to "图片样式"
    R.id.menu_effective_replaces -> R.drawable.ic_find_replace to "生效规则"
    R.id.menu_get_progress -> R.drawable.ic_outline_cloud_24 to "获取进度"
    R.id.menu_cover_progress -> R.drawable.ic_update to "覆盖云端进度"
    R.id.menu_simulated_reading -> R.drawable.ic_lake_open_book to "模拟阅读"
    R.id.menu_log -> R.drawable.ic_history to "阅读日志"
    R.id.menu_re_segment -> R.drawable.ic_read_paragraph to "重新分段"
    R.id.menu_toc_regex -> R.drawable.ic_chapter_list to "目录规则"
    R.id.menu_set_charset -> R.drawable.ic_translate to "字符编码"
    R.id.menu_del_ruby_tag -> R.drawable.ic_translate to "移除注音"
    R.id.menu_del_h_tag -> R.drawable.ic_chapter_list to "移除标题标签"
    R.id.menu_chapter_change_source -> R.drawable.ic_chapter_list to "单章换源"
    R.id.menu_book_change_source -> R.drawable.ic_lake_open_book to "整书换源"
    R.id.menu_refresh_dur -> R.drawable.ic_refresh_black_24dp to "刷新当前章"
    R.id.menu_refresh_after -> R.drawable.ic_read_next_chapters to "刷新之后章节"
    R.id.menu_refresh_all -> R.drawable.ic_lake_open_book to "刷新全部章节"
    R.id.menu_login -> R.drawable.ic_lock_outline to title.toString()
    R.id.menu_chapter_pay -> R.drawable.ic_lake_open_book to title.toString()
    R.id.menu_edit_source -> R.drawable.ic_edit to "编辑书源"
    R.id.menu_disable_source -> R.drawable.ic_baseline_close to "停用书源"
    else -> R.drawable.ic_settings to title.toString()
}

internal enum class ReadingOptionSection(val label: String, val icon: Int) {
    QUICK("常用", R.drawable.ic_lake_open_book),
    EDITING("正文处理", R.drawable.ic_edit),
    SOURCE("书源操作", R.drawable.ic_cfg_source),
    SYNC("进度同步", R.drawable.ic_outline_cloud_24),
    OTHER("更多工具", R.drawable.ic_more)
}

// Keep every action in exactly one section; new/unknown actions remain reachable under 更多工具.
internal fun readingOptionSection(itemId: Int): ReadingOptionSection = when (itemId) {
    R.id.menu_book_change_source, R.id.menu_refresh_dur, R.id.menu_update_toc,
    R.id.menu_download, R.id.menu_toc_regex, R.id.menu_enable_replace,
    R.id.menu_change_source, R.id.menu_refresh -> ReadingOptionSection.QUICK
    R.id.menu_edit_content, R.id.menu_same_title_removed, R.id.menu_re_segment,
    R.id.menu_del_ruby_tag, R.id.menu_del_h_tag, R.id.menu_reverse_content,
    R.id.menu_image_style, R.id.menu_effective_replaces, R.id.menu_set_charset -> ReadingOptionSection.EDITING
    R.id.tv_chapter_name, R.id.tv_source_action, R.id.menu_chapter_change_source,
    R.id.menu_refresh_after, R.id.menu_refresh_all, R.id.menu_login,
    R.id.menu_chapter_pay, R.id.menu_edit_source, R.id.menu_disable_source -> ReadingOptionSection.SOURCE
    R.id.menu_get_progress, R.id.menu_cover_progress -> ReadingOptionSection.SYNC
    else -> ReadingOptionSection.OTHER
}

private val commonOrder = listOf(R.id.menu_book_change_source, R.id.menu_refresh_dur,
    R.id.menu_update_toc, R.id.menu_download, R.id.menu_toc_regex)

@Composable
internal fun ReadingOptionsSheet(grid: ReadingOptionGrid, night: Boolean, rules: () -> Unit, close: () -> Unit) {
    val ink = io.legado.app.ui.main.Ink
    val jade = io.legado.app.ui.main.Jade
    var expanded by remember(grid) { mutableStateOf<ReadingOptionSection?>(null) }
    androidx.activity.compose.BackHandler(onBack = close)

    fun action(item: MenuItem): Tool {
        val (icon, name) = item.presentation()
        return Tool(icon, name, item.isCheckable && item.isChecked, item.isEnabled, item.isCheckable) {
            if (item.isEnabled) {
                close()
                grid.select(item)
            }
        }
    }

    val sections = grid.items.filter { it.isVisible }.groupBy { readingOptionSection(it.itemId) }
    val common = sections[ReadingOptionSection.QUICK].orEmpty()
    val replace = common.firstOrNull { it.itemId == R.id.menu_enable_replace }
    val quick = common.filterNot { it.itemId == R.id.menu_enable_replace }
        .sortedBy { commonOrder.indexOf(it.itemId).let { order -> if (order == -1) Int.MAX_VALUE else order } }
    InkPanel(night, Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(grid.title, Modifier.weight(1f).padding(start = 9.dp), fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, color = ink)
                IconButton(close) {
                    Icon(painterResource(R.drawable.ic_baseline_close), "关闭", Modifier.size(21.dp), tint = ink)
                }
            }
            // Header stays fixed even if an expanded group exceeds the available floating space.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (quick.isNotEmpty()) ToolGrid(quick.map(::action), jade, ink)
                replace?.let {
                    val tool = action(it)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(jade.copy(.08f)).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("替换净化", Modifier.weight(1f), color = ink, fontSize = 14.sp)
                        Text("规则管理", Modifier.inkClick { rules() }.padding(horizontal = 12.dp, vertical = 14.dp),
                            color = jade, fontSize = 13.sp)
                        io.legado.app.ui.main.InkToggle(tool.active,
                            if (tool.enabled) { _ -> tool.select() } else null)
                    }
                }
                ReadingOptionSection.entries.filterNot { it == ReadingOptionSection.QUICK }.forEach { section ->
                    val items = sections[section].orEmpty()
                    if (items.isNotEmpty()) {
                        OptionSection(section, expanded == section, jade, ink,
                            toggle = { expanded = if (expanded == section) null else section }) {
                            ToolGrid(items.map(::action), jade, ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionSection(section: ReadingOptionSection, expanded: Boolean, jade: Color, ink: Color,
                          toggle: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(jade.copy(.055f))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = if (expanded) "已展开" else "已收起"
            }.inkClick(tick = true, action = toggle).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(section.icon), null, Modifier.size(20.dp), tint = jade)
            Text(section.label, Modifier.weight(1f).padding(start = 10.dp),
                color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Icon(painterResource(R.drawable.ic_arrow_right), null,
                Modifier.size(17.dp).rotate(if (expanded) 90f else 0f), tint = jade)
        }
        if (expanded) {
            HorizontalDivider(Modifier.padding(horizontal = 10.dp), color = jade.copy(.12f))
            Box(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) { content() }
        }
    }
}

private class Tool(val icon: Int, val name: String, val active: Boolean = false,
                   val enabled: Boolean = true, val checkable: Boolean = false, val select: () -> Unit) {
    fun click() = Modifier.semantics(mergeDescendants = true) {
        role = Role.Button
        if (checkable) {
            selected = active
            stateDescription = if (active) "已开启" else "已关闭"
        }
        if (!enabled) disabled()
    }.then(if (enabled) Modifier.inkClick(tick = true, action = select) else Modifier)
}

@Composable
private fun ToolGrid(tools: List<Tool>, jade: Color, ink: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val capacity = (maxWidth.value / (68 * LocalDensity.current.fontScale)).toInt().coerceIn(2, 4)
        val columns = minOf(if (capacity == 3 && tools.size % 4 == 0) 2 else capacity, tools.size.coerceAtLeast(1))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            tools.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { tool ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .background(if (tool.active) jade.copy(.14f) else Color.Transparent)
                            .then(tool.click()).padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(painterResource(tool.icon), null, Modifier.size(24.dp),
                                tint = if (tool.enabled) jade else jade.copy(.4f))
                            Text(tool.name + if (tool.checkable) (if (tool.active) " · 开" else " · 关") else "", color = when {
                                !tool.enabled -> ink.copy(.4f)
                                tool.active -> jade
                                else -> ink
                            }, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
                                fontWeight = if (tool.active) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                    if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                }
            }
        }
    }
}

@Composable
internal fun ReaderLayoutCards(open: (Int) -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    val ink = LocalContentColor.current
    val muted = ink.copy(.69f)
    val paper = MaterialTheme.colorScheme.surface.copy(.72f)
    val shape = RoundedCornerShape(20.dp)
    val wideText = LocalDensity.current.fontScale > 1.35f
    val gap = Arrangement.spacedBy(10.dp)

    Column(Modifier.fillMaxWidth(), verticalArrangement = gap) {
        @Composable fun layoutCard(margins: Boolean, modifier: Modifier) {
            Column(modifier.clip(shape).background(paper)
                .inkClick(tick = true) { open(if (margins) 15 else 14) }.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PageSketch(margins, jade)
                    Spacer(Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(16.dp), tint = muted)
                }
                Text(if (margins) "页面边距" else "页眉与页脚", fontWeight = FontWeight.Medium, fontSize = 15.sp)
            }
        }
        if (wideText) {
            layoutCard(true, Modifier.fillMaxWidth())
            layoutCard(false, Modifier.fillMaxWidth())
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = gap) {
                layoutCard(true, Modifier.weight(1f).fillMaxHeight())
                layoutCard(false, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun PageSketch(margins: Boolean, jade: Color) {
    Canvas(Modifier.size(30.dp, 35.dp)) {
        val w = size.width
        val h = size.height
        drawRoundRect(jade.copy(.10f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        for (i in 0..3) {
            val y = h * (.32f + i * .12f)
            drawLine(jade.copy(.65f), Offset(.25f * w, y), Offset(w * if (i == 3) .56f else .75f, y), 1.dp.toPx())
        }
        for (edge in listOf(.1f, .84f)) {
            if (margins) drawRect(jade, Offset(edge * w, .15f * h), Size(.06f * w, .7f * h))
            else drawRect(jade, Offset(.18f * w, edge * h), Size(.64f * w, .06f * h))
        }
    }
}
