package io.legado.app.ui.book.read

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.constant.EventBus
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.utils.postEvent
import kotlin.math.roundToInt

@Composable
internal fun UnderlinePanel() {
    val config = ReadBookConfig.config
    var enabled by remember { mutableStateOf(config.underline) }
    var style by remember { mutableStateOf(UnderlineStyle.read(config.underlineStyle, config.underline)) }
    var dirty by remember { mutableStateOf(false) }

    fun persist() {
        if (dirty) {
            ReadBookConfig.save()
            dirty = false
        }
    }
    fun update(next: UnderlineStyle, on: Boolean = true, sliding: Boolean = false) {
        style = next
        enabled = on
        config.underlineStyle = next.encode()
        config.underline = on
        dirty = true
        postEvent(EventBus.UP_CONFIG, arrayListOf(9, 6, 11))
        if (!sliding) persist()
    }
    DisposableEffect(Unit) { onDispose { persist() } }

    UnderlineControls(enabled, style, false, ::persist, change = ::update)
}

@Composable
internal fun UnderlineControls(enabled: Boolean, style: UnderlineStyle, matched: Boolean,
                               finish: () -> Unit, palette: IntArray = LetteringPaint.palette(),
                               change: (UnderlineStyle, Boolean, Boolean) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val ink = LocalContentColor.current
    fun update(next: UnderlineStyle, on: Boolean = true, sliding: Boolean = false) = change(next, on, sliding)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        LinePattern.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { pattern ->
                    val selected = if (enabled) pattern == style.pattern else pattern == LinePattern.NONE
                    val shape = RoundedCornerShape(13.dp)
                    val color = if (selected) accent else ink
                    Column(Modifier.weight(1f).clip(shape)
                        .background(accent.copy(if (selected) .12f else .035f))
                        .border(1.dp, accent.copy(if (selected) .65f else .12f), shape)
                        .selectable(selected, role = Role.RadioButton) {
                            if (pattern == LinePattern.NONE) update(style, false)
                            else update(style.copy(pattern = pattern))
                        }.padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(pattern.label, color = color, fontSize = 13.sp)
                        Canvas(Modifier.fillMaxWidth(.85f).height(16.dp)) {
                            UnderlinePainter.current().draw(drawContext.canvas.nativeCanvas,
                                UnderlineStyle(pattern = pattern, width = 2, opacity = 90),
                                intArrayOf(color.toArgb()), 0f, size.width, size.height * .85f, density)
                        }
                    }
                }
            }
        }
    }
    if (!enabled) return
    if (!matched) ReaderTabs(listOf("仅文字区域", "整行铺满"), if (style.full) 1 else 0,
        Modifier.fillMaxWidth().padding(top = 8.dp)) { update(style.copy(full = it == 1)) }
    fun dpLabel(value: Int) = if (value % 2 == 0) "${value / 2} dp" else "${value / 2}.5 dp"
    @Composable fun adjust(label: String, value: Int, max: Int, min: Int = 0, change: (Int) -> UnderlineStyle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp)
            Slider(value.toFloat(), { update(change(it.roundToInt()), sliding = true) },
                Modifier.weight(1f).padding(horizontal = 10.dp),
                valueRange = min.toFloat()..max.toFloat(), steps = max - min - 1,
                onValueChangeFinished = finish)
            Text(if (max == 100) "$value%" else dpLabel(value), color = accent,
                fontSize = 13.sp, modifier = Modifier.widthIn(min = 45.dp))
        }
    }
    adjust("粗细", style.width, 6, 1) { style.copy(width = it) }
    adjust("不透明度", style.opacity, 100) { style.copy(opacity = it) }
    adjust("向上偏移", style.inset, 8) { style.copy(inset = it) }
    Text("线条颜色", fontSize = 14.sp)
    ReaderTabs(LineColor.entries.map { if (matched && it == LineColor.TEXT) "随文字" else it.label }, style.color.ordinal, Modifier.fillMaxWidth()) {
        update(style.copy(color = LineColor.entries[it]))
    }
    if (style.color == LineColor.SOLID || style.color == LineColor.GRADIENT) {
        val mode = if (style.color == LineColor.SOLID) 1 else 2
        ColorStopEditor(6, style.tint.copy(mode = mode), palette,
            { update(style.copy(tint = it)) }, solidLabel = "线色")
    }
    TextButton({ update(UnderlineStyle()) }, Modifier.fillMaxWidth()) { Text("恢复水墨渐隐默认值") }
}
