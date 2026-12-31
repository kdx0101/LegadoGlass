package io.legado.app.ui.book.read

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadingColorPeriod
import kotlin.math.roundToInt

@Composable
internal fun HighlightDecorationEditor(rule: Int, style: HighlightStyle, palette: IntArray,
                                       period: ReadingColorPeriod,
                                       update: (HighlightEffects, Boolean) -> Unit) {
    val e = style.effects ?: HighlightEffects.defaults(rule)
    val accent = MaterialTheme.colorScheme.primary
    var open by remember { mutableIntStateOf(0) }
    var dirty by remember { mutableStateOf(false) }
    fun change(next: HighlightEffects, sliding: Boolean = false) {
        dirty = sliding
        update(next, !sliding)
    }
    fun finish() {
        if (dirty) ReaderHighlight.persist(rule, period)
        dirty = false
    }
    DisposableEffect(rule, period) { onDispose { finish() } }
    @Composable fun header(id: Int, title: String, detail: String) {
        Row(Modifier.fillMaxWidth().background(accent.copy(.065f), RoundedCornerShape(16.dp))
            .clickable { open = if (open == id) 0 else id }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 15.sp)
            Text(detail, color = accent, fontSize = 12.sp)
            Icon(painterResource(R.drawable.ic_arrow_right), if (open == id) "收起" else "展开",
                Modifier.padding(start = 6.dp).size(16.dp).rotate(if (open == id) 90f else 0f), tint = accent)
        }
    }
    header(1, "下划线", if (!e.lineOn) "关闭" else
        "${e.line.pattern.label} · ${e.line.width / 2f} dp · ${e.line.opacity}%")
    if (open == 1) {
        UnderlineControls(e.lineOn, e.line, true, ::finish, palette = LetteringPaint.palette(period)) { line, enabled, sliding ->
            change(e.copy(lineOn = enabled, line = line.copy(full = false)), sliding)
        }
    }
    val modes = listOf("关闭", "单色", "渐变")
    header(2, "背景颜色", if (e.fill.mode == 0) "关闭" else
        "${modes[e.fill.mode]} · ${e.opacity}% · 圆角 ${e.radius} dp")
    if (open == 2) {
        ReaderTabs(modes, e.fill.mode, Modifier.fillMaxWidth()) { change(e.copy(fill = e.fill.copy(mode = it))) }
        if (e.fill.mode != 0) {
            @Composable fun level(title: String, value: Int, max: Int, apply: (Int) -> HighlightEffects) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 13.sp)
                    Slider(value.toFloat(), { change(apply(it.roundToInt()), true) },
                        Modifier.weight(1f).padding(horizontal = 10.dp), valueRange = 0f..max.toFloat(),
                        steps = max - 1, onValueChangeFinished = ::finish)
                    Text(if (max == 100) "$value%" else "$value dp", color = accent,
                        fontSize = 13.sp, modifier = Modifier.widthIn(min = 44.dp))
                }
            }
            level("不透明度", e.opacity, 100) { e.copy(opacity = it) }
            level("圆角", e.radius, 16) { e.copy(radius = it) }
            ColorStopEditor(10 + rule, e.fill, palette, { change(e.copy(fill = it)) }, solidLabel = "底色")
        }
    }
}

@Composable
internal fun HighlightExample(rule: Int, sample: String, style: HighlightStyle, normal: Int, palette: IntArray,
                              paper: Int, protection: ReaderHighlight.Protection,
                              config: ReadBookConfig.Config, period: ReadingColorPeriod) {
    val prefix = when (rule) { 0 -> "她轻声说：" ; 1 -> "眼前浮现一行字：" ; else -> "示例：" }
    val text = sample.take(120)
    val effects = style.effects
    val stops = effects?.takeIf { it.hasFill }?.fill?.stops(palette)
    val target = protection.target
    val linePalette = LetteringPaint.palette(period)
    val lineColors = effects?.line?.let { line -> when (line.color) {
        LineColor.TEXT -> if (style.mode != 0) style.stops(palette) else
            LetteringScheme.decode(config.lettering(period), normal, linePalette).colors(0, linePalette)
        LineColor.THEME -> intArrayOf(config.commentTint.takeIf { it ushr 24 == 255 } ?: palette.first())
        LineColor.SOLID -> intArrayOf(linePalette.resolveInk(line.tint.solid))
        LineColor.GRADIENT -> line.tint.gradient.resolve(line.tint.custom).map { linePalette.resolveInk(it) }.toIntArray()
    } }
    var layout by remember(rule, text) { mutableStateOf<TextLayoutResult?>(null) }
    val label = buildAnnotatedString {
        append(prefix)
        text.forEachIndexed { i, ch ->
            val f = i.toFloat() / text.lastIndex.coerceAtLeast(1)
            val bg = if (stops != null && effects != null) mixRgb(paper, sampleStops(stops, f), effects.opacity / 100f) else paper
            val luminance = HighlightContrast.luminance(bg)
            val adaptiveNormal = if (protection.adaptive) (if (luminance < .1791287847) -1 else 0xff000000.toInt()) else normal
            val raw = highlightStyleColor(style, f, adaptiveNormal, palette)
            val color = if (style.mode != 0 || stops != null) HighlightContrast.protect(raw, luminance, target) else normal
            withStyle(SpanStyle(color = Color(color))) { append(ch) }
        }
    }
    Text(label, Modifier.fillMaxWidth().padding(14.dp).drawBehind {
        val result = layout ?: return@drawBehind
        if (effects == null || result.layoutInput.text.text != label.text) return@drawBehind
        for (row in 0 until result.lineCount) {
            val start = maxOf(prefix.length, result.getLineStart(row))
            val end = result.getLineEnd(row, visibleEnd = true)
            if (end <= start) continue
            val left = result.getBoundingBox(start).left
            val right = result.getBoundingBox(end - 1).right
            if (right <= left) continue
            val run = HighlightRun(start, end - 1, left, right, effects, style, palette)
            val bottom = result.getLineBottom(row)
            run.drawFill(drawContext.canvas.nativeCanvas, result.getLineTop(row), bottom, density)
            run.drawLine(drawContext.canvas.nativeCanvas, bottom, density, lineColors)
        }
    }, color = Color(normal), fontSize = 17.sp, lineHeight = 26.sp, onTextLayout = { layout = it })
}
