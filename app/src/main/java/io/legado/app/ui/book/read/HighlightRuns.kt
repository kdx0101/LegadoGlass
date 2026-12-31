package io.legado.app.ui.book.read

import android.graphics.*
import android.os.Build
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.page.entities.TextLine
import io.legado.app.ui.book.read.page.entities.column.TextColumn

/** A run ends at a line break, another match, an inline object or a higher-priority marker. */
internal inline fun visitMatches(size: Int, group: (Int) -> Int, visit: (Int, Int) -> Unit) {
    var from = 0
    while (from < size) {
        val id = group(from)
        var to = from
        if (id >= 0) {
            while (to + 1 < size && group(to + 1) == id) to++
            visit(from, to)
        }
        from = to + 1
    }
}

internal class HighlightRun(
    val first: Int, val last: Int, val left: Float, val right: Float,
    val effects: HighlightEffects, val style: HighlightStyle, palette: IntArray
) {
    private val fill = if (effects.hasFill) effects.fill.stops(palette) else null

    fun backgroundAt(x: Float, paper: Int): Int {
        val stops = fill ?: return paper
        return mixRgb(paper, sampleStops(stops, (x - left) / (right - left)), effects.opacity / 100f)
    }

    fun drawFill(canvas: Canvas, top: Float, bottom: Float, density: Float) {
        val stops = fill ?: return
        val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        brush.color = stops.first()
        if (stops.size > 1) brush.shader = LinearGradient(left, 0f, right, 0f, stops, null, Shader.TileMode.CLAMP)
        brush.alpha = (effects.opacity * 255 + 50) / 100
        val r = minOf(effects.radius * density, (bottom - top) / 2, (right - left) / 2)
        canvas.drawRoundRect(left, top, right, bottom, r, r, brush)
    }

    @Suppress("DEPRECATION")
    fun excludeLine(canvas: Canvas, height: Float) {
        if (!effects.hasLine) return
        if (Build.VERSION.SDK_INT >= 26) canvas.clipOutRect(left, 0f, right, height)
        else canvas.clipRect(left, 0f, right, height, Region.Op.DIFFERENCE)
    }

    fun drawLine(canvas: Canvas, bottom: Float, density: Float, previewColors: IntArray? = null) {
        if (!effects.hasLine) return
        val painter = UnderlinePainter.current()
        val line = effects.line
        val colors = previewColors ?: if (line.color == LineColor.TEXT && style.mode != 0)
            style.stops(ReaderHighlight.palette(ReadBookConfig.textColor)) else painter.colors(line)
        painter.draw(canvas, line, colors, left, right, bottom, density)
    }
}

internal fun TextLine.highlightRuns(): List<HighlightRun> {
    if (highlightMask == 0 || isReadAloud || isImage) return emptyList()
    val styles = ReaderHighlight.styles
    if (styles.none { it.effects?.hasLine == true || it.effects?.hasFill == true }) return emptyList()
    val result = ArrayList<HighlightRun>()
    visitMatches(columns.size, { i ->
        val c = columns[i] as? TextColumn
        if (c == null || c.selected || c.isSearchResult) -1 else c.highlightGroup
    }) { first, last ->
        val start = columns[first] as TextColumn
        val style = styles[start.highlightRule]
        val effects = style.effects
        val right = columns[last].end
        if (effects != null && (effects.hasLine || effects.hasFill) && right > start.start) {
            result.add(HighlightRun(first, last, start.start, right, effects, style,
                ReaderHighlight.palette(ReadBookConfig.textColor)))
        }
    }
    return result
}
