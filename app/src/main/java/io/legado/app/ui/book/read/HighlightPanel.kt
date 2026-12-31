package io.legado.app.ui.book.read

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import io.legado.app.ui.main.InkSheet
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.utils.getMeanColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R

@Composable
internal fun HighlightPanel() {
    val current = ReadingColorPeriod.current()
    var period by rememberSaveable(current) { mutableStateOf(current) }
    var rule by rememberSaveable { mutableIntStateOf(0) }
    var styles by remember(period) { mutableStateOf(ReaderHighlight.stylesForPeriod(period)) }
    var options by remember(period) { mutableStateOf(ReaderHighlight.protectionForPeriod(period)) }
    var advanced by remember { mutableStateOf(false) }
    fun applyOptions(next: ReaderHighlight.Protection) {
        options = next
        ReaderHighlight.setOptions(next, period)
    }
    val style = styles[rule]
    fun save(next: HighlightStyle) {
        ReaderHighlight.update(rule, next, period = period)
        styles = ReaderHighlight.stylesForPeriod(period)
    }
    val ink = MaterialTheme.colorScheme.onSurface
    val config = ReadBookConfig.paletteConfig(period)
    val normal = config.curTextColor(period)
    val palette = ReaderHighlight.palette(normal)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!AppConfig.isEInkMode) {
            ReaderTabs(listOf("日间高亮", "夜间高亮"), if (period == ReadingColorPeriod.NIGHT) 1 else 0, Modifier.fillMaxWidth()) {
                period = if (it == 1) ReadingColorPeriod.NIGHT else ReadingColorPeriod.DAY
            }
            val name = ReadingThemes.forPeriod(period)?.config?.name
            Text(period.label + (name?.takeIf(String::isNotBlank)?.let { " · " + it } ?: " · 高亮配色") +
                if (period != current) " · 不切换阅读模式" else "", fontSize = 12.sp, color = ink.copy(.7f))
        }
        ParagraphBubblePanel()
        ReaderTabs(listOf("“对话”", "【提示】", "自定义"), rule, Modifier.fillMaxWidth()) { rule = it }
        var input by remember(period) { mutableStateOf(ReaderHighlight.inputForPeriod(period)) }
        if (rule == 2) {
            var editing by remember(period) { mutableStateOf(false) }
            if (editing) {
                var draft by remember { mutableStateOf(input) }
                InkSheet({ editing = false }) {
                    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("自定义匹配", fontSize = 20.sp)
                            Text("每行一条关键词，或用 … 连接起止标记。同一主题日夜共用匹配规则，清空可移除全部规则。", fontSize = 14.sp)
                            OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 6,
                                placeholder = { Text("墨舟\n《…》\n（…）") },
                                shape = RoundedCornerShape(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ editing = false }) { Text("取消") }
                        TextButton(onClick = {
                            val firstEntry = input.isBlank()
                            input = draft.trim()
                            ReaderHighlight.saveMatches(input, period)
                            if (firstEntry && input.isNotBlank() && !style.enabled) save(style.copy(mode = 1))
                            editing = false
                        }) { Text("保存") }
                    }
                    }
                }
            }
            OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (input.isBlank()) "添加匹配规则" else "编辑匹配规则 · " + HighlightRanges.parse(input).size + " 条")
            }
        }
        val sample = when (rule) {
            0 -> "“风停了，我们去看海吧。”"
            1 -> "【获得一封来自远方的信】"
            else -> HighlightRanges.parse(input).firstOrNull()?.example() ?: "《墨舟》"
        }
        HighlightPeriodPreview(rule, sample, style, config, period, options, palette)
        key(period, rule) { HighlightPresets(style, period, ::save) }
        Text("文字颜色", fontSize = 14.sp)
        ReaderTabs(listOf("关闭", "单色", "渐变"), style.mode, Modifier.fillMaxWidth()) {
            save(style.copy(mode = it))
        }
        val custom = style.mode == 2 && style.gradient == HighlightGradient.CUSTOM
        key(period, rule) { ColorStopEditor(rule, style, palette, ::save) }
        Text(if (custom) "点选色点换色或删除，添加会插在选中点之后" else if (rule == 0) "匹配同段的 “ ”、‘ ’、「 」、 『 』 和英文双引号" else if (rule == 1) "识别同段成对的【】及其中的文字" else "同段内优先高亮自定义内容，所有自定义规则共用此配色",
            color = ink.copy(.72f), fontSize = 12.sp)
        key(period, rule) {
            HighlightDecorationEditor(rule, style, palette, period) { effects, commit ->
                ReaderHighlight.update(rule, ReaderHighlight.stylesForPeriod(period)[rule].copy(effects = effects), commit, period)
                styles = ReaderHighlight.stylesForPeriod(period)
            }
        }
        if (styles.any { it.enabled }) {
            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(.12f))
            Text("高亮显示设置 · 同一主题日夜共用", fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("智能背景适配", Modifier.weight(1f), fontSize = 14.sp)
                io.legado.app.ui.main.InkToggle(options.adaptive) { applyOptions(options.copy(adaptive = it)) }
            }
            TextButton({ advanced = !advanced }, Modifier.fillMaxWidth()) {
                Text(if (advanced) "收起高级显示设置" else "高级显示设置")
            }
            androidx.compose.animation.AnimatedVisibility(visible = advanced) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("微阴影", Modifier.weight(1f))
                        io.legado.app.ui.main.InkToggle(options.shadow) { applyOptions(options.copy(shadow = it)) }
                    }
                    Text("高亮对比度保护", fontSize = 14.sp)
                    ReaderTabs(listOf("关闭", "柔和", "标准", "清晰"), options.level, Modifier.fillMaxWidth()) {
                        applyOptions(options.copy(level = it))
                    }
                }
            }
        }
    }
}


@Composable
internal fun ColorStopEditor(rule: Int, style: HighlightStyle, palette: IntArray, save: (HighlightStyle) -> Unit,
                             solidLabel: String = "文字") {
    val ink = MaterialTheme.colorScheme.onSurface
    @Composable fun colors(title: String, selected: Int, pick: (Int) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            var showPicker by remember { mutableStateOf(false) }
            Text(title, fontSize = 14.sp)
            if (showPicker) HighlightPicker(palette.resolveInk(selected), { showPicker = false }) {
                pick(it)
                showPicker = false
            }
            palette.forEachIndexed { i, color ->
                Box(Modifier.weight(1f).height(44.dp).clip(CircleShape)
                    .semantics { contentDescription = title + ReaderHighlight.names[i] }
                    .clickable(role = Role.RadioButton) { RecentInkColors.add(color); pick(i) },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(31.dp)
                        .border(1.dp, if (i == selected) Color(color) else Color.Transparent, CircleShape)
                        .padding(3.dp).background(Color(color), CircleShape), contentAlignment = Alignment.Center) {
                        if (i == selected) Icon(painterResource(R.drawable.ic_check), "已选",
                            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.surface)
                    }
                }
            }
            Box(Modifier.size(44.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "自定义选色") { showPicker = true }
                .semantics { contentDescription = "自定义选色" }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(32.dp).background(Brush.sweepGradient(
                    (0..6).map { Color.hsv(it * 60f, .75f, .92f) }), CircleShape).padding(4.dp)
                    .background(if (selected < 0) Color(selected) else MaterialTheme.colorScheme.surface, CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (selected >= 0) Text("＋", color = ink, fontSize = 15.sp)
                }
            }
        }
    }
    if (style.mode == 2) {
        Row(Modifier.fillMaxWidth()) {
            HighlightGradient.entries.forEach { preset ->
                val active = style.gradient == preset
                val swatch = preset.resolve(style.custom)
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .selectable(active, role = Role.RadioButton) { save(style.copy(gradient = preset)) }
                    .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(38.dp)
                        .border(2.dp, if (active) ink else Color.Transparent, CircleShape)
                        .padding(4.dp).background(Brush.linearGradient(swatch.map { Color(palette.resolveInk(it)) }), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (active) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(19.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.dp), tint = ink)
                    }
                    Text(preset.label, fontSize = 13.sp, color = ink.copy(if (active) 1f else .76f))
                }
            }
        }
    }
    val custom = style.mode == 2 && style.gradient == HighlightGradient.CUSTOM
    if (style.mode == 1) colors(solidLabel, style.solid) { save(style.copy(solid = it)) }
    if (custom) key(rule) {
        val stops = style.custom
        var selected by remember(rule) { mutableIntStateOf(0) }
        if (selected !in stops.indices) selected = 0
        val latestStops by rememberUpdatedState(stops)
        val reorder by rememberUpdatedState(save)
        val strip = rememberLazyListState()
        LaunchedEffect(stops.size) {
            if (selected > 0) strip.animateScrollToItem(selected)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("色点 ${selected + 1} / ${stops.size}", Modifier.weight(1f), fontSize = 14.sp)
            TextButton(enabled = stops.size > 2, onClick = {
                val remaining = stops.toMutableList().apply { removeAt(selected) }
                selected = selected.coerceAtMost(remaining.lastIndex)
                save(style.copy(custom = remaining))
            }) { Text("删除") }
            TextButton(onClick = {
                val next = (stops[selected].coerceAtLeast(-1) + 1) % palette.size
                val color = if (next == stops.getOrNull(selected + 1)) (next + 1) % palette.size else next
                val updated = stops.toMutableList().apply { add(selected + 1, color) }
                selected++
                save(style.copy(custom = updated))
            }) { Text("＋ 添加") }
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
            .background(Brush.horizontalGradient(stops.map { Color(palette.resolveInk(it)) })))
        Text("长按色点左右拖动排序", fontSize = 12.sp, color = ink.copy(.65f))
        LazyRow(state = strip, modifier = Modifier.fillMaxWidth()) {
            items(stops.size) { i ->
                Box(Modifier.size(48.dp).clip(CircleShape)
                    .pointerInput(rule, i) {
                        var delta = 0f
                        detectDragGesturesAfterLongPress(onDragStart = { selected = i; delta = 0f }) { event, drag ->
                            event.consume()
                            delta += drag.x
                            val next = selected + if (delta > 0) 1 else -1
                            if (kotlin.math.abs(delta) >= size.width * .7f && next in latestStops.indices) {
                                val moved = latestStops.toMutableList()
                                moved.add(next, moved.removeAt(selected))
                                selected = next
                                reorder(style.copy(custom = moved))
                                delta = 0f
                            }
                        }
                    }
                    .semantics { contentDescription = "色点${i + 1} " + (ReaderHighlight.names.getOrNull(stops[i]) ?: "#${stops[i].hexRgb()}") }
                    .selectable(i == selected, role = Role.RadioButton) { selected = i },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(37.dp)
                        .border(2.dp, if (i == selected) ink else Color.Transparent, CircleShape)
                        .padding(4.dp).background(Color(palette.resolveInk(stops[i])), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = if (Color(palette.resolveInk(stops[i])).luminance() > .4f) Color.Black else Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
        colors("换色", stops[selected]) { color ->
            save(style.copy(custom = stops.toMutableList().apply { set(selected, color) }))
        }
    }
}

private data class HighlightPreviewPaper(val image: Bitmap?, val base: Int)

@Composable
private fun HighlightPeriodPreview(rule: Int, sample: String, style: HighlightStyle,
                                   config: ReadBookConfig.Config, period: ReadingColorPeriod,
                                   protection: ReaderHighlight.Protection, palette: IntArray) {
    val type = config.curBgType(period)
    val source = config.curBgStr(period)
    val effects = config.paletteEffects(period)
    val alpha = ReadBookConfig.paletteLayout(period).paletteEffects(period).alpha.coerceIn(0, 100)
    val fallback = if (period == ReadingColorPeriod.NIGHT) 0xff102223.toInt() else 0xfff7faf9.toInt()
    val solid = if (type == 0) runCatching { android.graphics.Color.parseColor(source) }
        .getOrDefault(fallback) else fallback
    val paper by key(period, type, source, effects) {
        produceState<HighlightPreviewPaper?>(null) {
            if (type != 0) {
                val copy = config.copy()
                value = withContext(Dispatchers.IO) {
                    val drawable = runCatching { copy.curBgDrawable(640, 220, period) }.getOrNull()
                    val bitmap = (drawable as? BitmapDrawable)?.bitmap
                    HighlightPreviewPaper(bitmap, bitmap?.getMeanColor() ?: (drawable as? ColorDrawable)?.color ?: fallback)
                }
            }
        }
    }
    val bg = paper?.base ?: solid
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(bg))) {
        paper?.image?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(),
            contentScale = ContentScale.FillBounds, alpha = alpha / 100f) }
        HighlightExample(rule, sample, style, config.curTextColor(period), palette, bg, protection, config, period)
    }
}
