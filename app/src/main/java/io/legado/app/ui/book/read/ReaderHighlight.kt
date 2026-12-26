package io.legado.app.ui.book.read

import androidx.core.graphics.ColorUtils
import io.legado.app.constant.EventBus
import io.legado.app.ui.book.read.page.entities.TextLine
import io.legado.app.ui.book.read.page.entities.column.TextColumn
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefInt
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.postEvent
import io.legado.app.utils.getPrefString
import io.legado.app.utils.putPrefString
import splitties.init.appCtx

internal object ReaderHighlight {
    data class Protection(
        val adaptive: Boolean = appCtx.getPrefBoolean("inkAdaptive", true),
        val level: Int = appCtx.getPrefInt("inkContrast", 2).coerceIn(0, 3),
        val shadow: Boolean = appCtx.getPrefBoolean("inkShadow", true)
    ) {
        val target get() = when (level) { 1 -> 3.5; 2 -> 4.5; 3 -> 6.0; else -> 1.0 }
    }

    @Volatile var protection = Protection()
        private set

    fun setOptions(next: Protection) {
        protection = next
        appCtx.putPrefBoolean("inkAdaptive", next.adaptive)
        appCtx.putPrefInt("inkContrast", next.level)
        appCtx.putPrefBoolean("inkShadow", next.shadow)
        postEvent(EventBus.UP_CONFIG, arrayListOf(9, 6, 11))
    }

    val names = listOf("松青", "湖蓝", "藤紫", "胭脂", "赭石", "琥珀")
    private val light = intArrayOf(0xff087368.toInt(), 0xff2363a5.toInt(), 0xff7847ab.toInt(),
        0xffad356d.toInt(), 0xffad4832.toInt(), 0xff896016.toInt())
    private val dark = intArrayOf(0xff73deca.toInt(), 0xff82c9ff.toInt(), 0xffc6a8ff.toInt(),
        0xffff99c7.toInt(), 0xffffae91.toInt(), 0xffefcc78.toInt())
    private val paletteCache = ThreadLocal<Pair<Int, IntArray>>()
    fun palette(textColor: Int): IntArray {
        val cached = paletteCache.get()
        if (cached != null && cached.first == textColor) return cached.second
        val colors = if (ColorUtils.calculateLuminance(textColor) > .45) dark else light
        paletteCache.set(textColor to colors)
        return colors
    }

    private fun read(rule: Int): HighlightStyle {
        val legacy = appCtx.getPrefInt("inkHighlight$rule", if (rule == 0) 2 else 45)
        return HighlightStyle.decode(appCtx.getPrefString("inkHighlightStops$rule"), legacy, light.indices)
    }

    @Volatile var styles = listOf(read(0), read(1))
        private set
    fun update(rule: Int, style: HighlightStyle) {
        if (styles[rule] == style) return
        appCtx.putPrefString("inkHighlightStops$rule", style.encode())
        styles = styles.toMutableList().apply { set(rule, style) }
        postEvent(EventBus.UP_CONFIG, arrayListOf(9, 6, 11))
    }

    fun enabled(mask: Int): Boolean {
        val config = styles
        return (mask and 1 != 0 && config[0].mode != 0) ||
            (mask and 2 != 0 && config[1].mode != 0)
    }

    fun color(rule: Int, fraction: Float, normal: Int): Int {
        val style = styles[rule]
        if (style.mode == 0) return normal
        val colors = palette(normal)
        return if (style.mode == 1) colors.resolveInk(style.solid)
        else style.gradient.sample(colors, fraction, style.custom)
    }
}

internal fun TextLine.markHighlights(ranges: List<HighlightRange>, lineStart: Int, lineEnd: Int) {
    if (ranges.isEmpty()) return
    var index = ranges.binarySearch { it.last.compareTo(lineStart) }.let { if (it < 0) -it - 1 else it }
    if (index >= ranges.size || ranges[index].first >= lineEnd) return
    var offset = lineStart
    for (column in columns) {
        while (index < ranges.size && ranges[index].last < offset) index++
        if (index == ranges.size || ranges[index].first >= lineEnd) break
        val span = ranges[index]
        if (column is TextColumn && offset >= span.first) {
            column.highlightRule = span.rule
            column.highlightFraction = span.fraction(offset)
            highlightMask = highlightMask or (1 shl span.rule)
        }
        offset += if (column is TextColumn) column.charData.length else 1
    }
}
