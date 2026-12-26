package io.legado.app.ui.book.read

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R

@Composable
internal fun HighlightPanel() {
    var rule by remember { mutableIntStateOf(0) }
    var styles by remember { mutableStateOf(ReaderHighlight.styles) }
    var options by remember { mutableStateOf(ReaderHighlight.protection) }
    fun applyOptions(next: ReaderHighlight.Protection) {
        options = next
        ReaderHighlight.setOptions(next)
    }
    val style = styles[rule]
    fun save(next: HighlightStyle) {
        ReaderHighlight.update(rule, next)
        styles = ReaderHighlight.styles
    }
    val ink = MaterialTheme.colorScheme.onSurface
    val normal = if (androidx.compose.foundation.isSystemInDarkTheme()) 0xffe4f2ef.toInt() else 0xff172828.toInt()
    val palette = ReaderHighlight.palette(normal)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("匹配内容", Modifier.weight(1f))
            ReaderTabs(listOf("“对话”", "【提示】"), rule, Modifier.fillMaxWidth(.70f)) { rule = it }
        }
        val sample = if (rule == 0) "“风停了，我们去看海吧。”" else "【获得一封来自远方的信】"
        Text(buildAnnotatedString {
            append(if (rule == 0) "她轻声说：" else "眼前浮现一行字：")
            sample.forEachIndexed { index, ch ->
                val color = ReaderHighlight.color(rule, index.toFloat() / sample.lastIndex, normal)
                withStyle(SpanStyle(color = Color(color))) { append(ch) }
            }
        }, Modifier.fillMaxWidth().background(Color(normal).copy(.05f), RoundedCornerShape(16.dp))
            .padding(14.dp), color = Color(normal), fontSize = 17.sp, lineHeight = 26.sp)
        ReaderTabs(listOf("关闭", "单色", "渐变"), style.mode, Modifier.fillMaxWidth()) {
            save(style.copy(mode = it))
        }
        if (style.mode != 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("智能背景适配", Modifier.weight(1f), fontSize = 14.sp)
                io.legado.app.ui.main.InkToggle(options.adaptive) { applyOptions(options.copy(adaptive = it)) }
                Spacer(Modifier.width(16.dp))
                Text("微阴影", Modifier.weight(.72f), fontSize = 14.sp)
                io.legado.app.ui.main.InkToggle(options.shadow) { applyOptions(options.copy(shadow = it)) }
            }
            Text("对比度保护", fontSize = 14.sp)
            ReaderTabs(listOf("关闭", "柔和", "标准", "清晰"), options.level, Modifier.fillMaxWidth()) {
                applyOptions(options.copy(level = it))
            }
        }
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
                        .clickable(role = Role.RadioButton) { pick(i) },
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
        if (style.mode == 1) colors("文字", style.solid) { save(style.copy(solid = it)) }
        if (custom) key(rule) {
            val stops = style.custom
            var selected by remember { mutableIntStateOf(0) }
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
            LazyRow(state = strip, modifier = Modifier.fillMaxWidth()) {
                items(stops.size) { i ->
                    Box(Modifier.size(44.dp).clip(CircleShape)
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
        Text(if (custom) "点选色点换色或删除，添加会插在选中点之后" else if (rule == 0) "匹配同段的 “ ”、‘ ’、「 」、 『 』 和英文双引号" else "识别同段成对的【】及其中的文字",
            color = ink.copy(.72f), fontSize = 12.sp)
    }
}
