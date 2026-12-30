package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import io.legado.app.help.config.AppConfig

@Composable
internal fun SearchFilterButton(count: Int, open: () -> Unit) {
    val compact = LocalConfiguration.current.screenWidthDp < 350 || LocalDensity.current.fontScale > 1.15f
    val active = count > 0
    val color = if (active) Jade else Ink.copy(.8f)
    val eink = AppConfig.isEInkMode
    Box(Modifier.heightIn(min = 48.dp).clip(CircleShape)
        .semantics { contentDescription = if (active) "筛选，已应用 $count 项" else "筛选" }
        .clickable(role = Role.Button, onClick = open), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 34.dp).clip(CircleShape)
            .background(if (eink) Paper else Jade.copy(if (active) .16f else .09f))
            .border(1.dp, if (eink) Ink else Jade.copy(if (active) .35f else .12f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Canvas(Modifier.size(16.dp)) {
                repeat(3) { line ->
                    val y = size.height * (.22f + .28f * line)
                    val inset = size.width * (.06f + .15f * line)
                    drawLine(color, Offset(inset, y), Offset(size.width - inset, y), 1.6.dp.toPx(), StrokeCap.Round)
                }
            }
            if (!compact || active) Text(if (compact) "$count" else if (active) "筛选 $count" else "筛选",
                color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
internal fun SearchFilterSheet(current: SearchFilters, close: () -> Unit, apply: (SearchFilters) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(current) }
    InkSheet(close) {
        Text("搜索筛选", Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)) {
            Choices("连载状态", SerialState.entries, draft.serial, { it.label }) { draft = draft.copy(serial = it) }
            Choices("小说字数", WordRange.entries, draft.length, { it.label }) { draft = draft.copy(length = it) }
            Choices("书架状态", OnShelf.entries, draft.shelf, { it.label }) { draft = draft.copy(shelf = it) }
            Choices("结果排序", ResultOrder.entries, draft.order, { it.label }) { draft = draft.copy(order = it) }
            FilterSwitch("仅显示有封面的书籍", draft.coverOnly) { draft = draft.copy(coverOnly = it) }
            FilterSwitch("合并同名同作者的在线结果", draft.merge) { draft = draft.copy(merge = it) }
            Text("状态和字数以书源提供的信息为准，缺失时归入未知。书源数量只统计符合条件的在线结果。",
                color = Ink.copy(.7f), fontSize = 12.sp, lineHeight = 18.sp)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton({ draft = SearchFilters() }, Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(containerColor = Jade.copy(.10f), contentColor = Jade)) {
                Text("重置")
            }
            Button({ apply(draft) }, Modifier.weight(2f).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Jade, contentColor = Paper)) {
                Text(if (draft.count > 0) "应用筛选 · ${draft.count}" else "应用筛选")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, values: List<T>, selected: T, label: (T) -> String, choose: (T) -> Unit) {
    Text(title, Modifier.padding(top = 10.dp, bottom = 3.dp), color = Ink, fontSize = 15.sp,
        fontWeight = FontWeight.Medium)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { option ->
            val active = option == selected
            Box(Modifier.heightIn(min = 46.dp).clip(CircleShape)
                .selectable(active, role = Role.RadioButton) { choose(option) }, contentAlignment = Alignment.Center) {
                Text(label(option), Modifier.background(if (active) Jade else Jade.copy(.09f), CircleShape)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                    color = if (active) Paper else Ink, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun FilterSwitch(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
        .toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
        InkToggle(checked)
    }
}
