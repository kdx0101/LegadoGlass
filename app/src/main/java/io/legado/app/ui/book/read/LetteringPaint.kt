package io.legado.app.ui.book.read

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.page.ContentTextView
import io.legado.app.ui.book.read.page.entities.TextLine

internal object LetteringPaint {
    fun palette(period: ReadingColorPeriod = ReadingColorPeriod.current()) = ReaderHighlight.palette(if (period == ReadingColorPeriod.NIGHT) -1 else 0xff000000.toInt())

    private class Cache(val raw: String, val palette: IntArray, val base: Int) {
        val scheme = LetteringScheme.decode(raw, base, palette)
        val stops = Array(3) { scheme.colors(it, palette) }
    }

    private val cache = ThreadLocal<Cache>()

    fun sample(paint: Paint, line: TextLine, x: Float): Int {
        if (paint.shader == null) return paint.color
        val stops = cache.get()?.stops?.get(if (line.isTitle) 1 else 0) ?: return paint.color
        val left = line.lineStart + line.indentWidth
        return sampleStops(stops, (x - left) / (line.lineEnd - left).coerceAtLeast(1f))
    }

    fun apply(paint: Paint, slot: Int, view: ContentTextView, line: TextLine, left: Float, right: Float) {
        val config = ReadBookConfig.durConfig
        val base = config.curTextColor()
        paint.color = base
        paint.shader = null
        val raw = config.currentLettering ?: return
        val palette = palette()
        val entry = cache.get()?.takeIf { it.raw == raw && it.palette === palette && it.base == base }
            ?: Cache(raw, palette, base).also { cache.set(it) }
        val stops = entry.stops[slot]
        val root = view.parent as? android.view.View
        val width = (root?.width ?: view.width).coerceAtLeast(1)
        val height = (root?.height ?: view.height).coerceAtLeast(1)
        val y = (view.top + line.textPage.highlightOffset + (line.lineTop + line.lineBottom) / 2) / height
        fun color(index: Int): Int {
            if (!entry.scheme.protect) return stops[index]
            val t = if (stops.size == 1) .5f else index.toFloat() / stops.lastIndex
            val bg = HighlightPaper.at((view.left + left + (right - left) * t) / width, y)
            return HighlightContrast.protect(stops[index], bg, 4.5)
        }
        if (stops.size == 1 || right <= left) {
            paint.color = color(0)
        } else {
            paint.shader = LinearGradient(left, 0f, right, 0f, IntArray(stops.size) { color(it) },
                null, Shader.TileMode.CLAMP)
        }
    }
}
