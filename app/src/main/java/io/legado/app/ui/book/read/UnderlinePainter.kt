package io.legado.app.ui.book.read

import android.graphics.*
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.main.InkPalette
import kotlin.math.*

/** The reader and the style cards share geometry. Paths and paints stay on the drawing thread. */
internal class UnderlinePainter {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastRaw: String? = null
    private var lastStyle = UnderlineStyle.read(null, true)
    private var lastColors = intArrayOf()
    private var lastTint: UnderlineStyle? = null
    private var lastLettering: String? = null
    private var lastBase = 0
    private var lastAccent = 0
    private var lastPalette: IntArray? = null

    fun style(raw: String?): UnderlineStyle {
        if (raw != lastRaw) {
            lastRaw = raw
            lastStyle = UnderlineStyle.read(raw, true)
        }
        return lastStyle
    }

    fun colors(style: UnderlineStyle): IntArray {
        val config = ReadBookConfig.durConfig
        val palette = LetteringPaint.palette()
        val lettering = config.currentLettering
        val base = config.curTextColor()
        val accent = config.commentTint.takeIf { it ushr 24 == 255 } ?: InkPalette.accent
        if (style == lastTint && lastLettering == lettering && lastPalette === palette &&
            lastBase == base && lastAccent == accent) return lastColors
        lastColors = when (style.color) {
            LineColor.TEXT -> LetteringScheme.decode(lettering, base, palette).colors(0, palette)
            LineColor.THEME -> intArrayOf(accent)
            LineColor.SOLID -> intArrayOf(palette.resolveInk(style.tint.solid))
            LineColor.GRADIENT -> style.tint.gradient.resolve(style.tint.custom).map { palette.resolveInk(it) }.toIntArray()
        }
        lastTint = style
        lastLettering = lettering
        lastPalette = palette
        lastBase = base
        lastAccent = accent
        return lastColors
    }

    fun draw(canvas: Canvas, s: UnderlineStyle, colors: IntArray, x: Float, end: Float,
             bottom: Float, density: Float) {
        val length = end - x
        if (length <= 0f || s.pattern == LinePattern.NONE || s.opacity == 0) return
        val width = s.width * density * .5f
        val y = bottom - max(width / 2f, s.inset * density * .5f)
        paint.reset()
        paint.isAntiAlias = true
        paint.strokeWidth = width
        paint.style = Paint.Style.STROKE
        paint.color = colors.first()
        val fade = s.pattern == LinePattern.FADE
        if (fade || colors.size > 1) {
            val stops = if (!fade) colors else IntArray(colors.size + 2) { i ->
                when (i) {
                    0 -> colors.first() and 0xffffff
                    colors.size + 1 -> colors.last() and 0xffffff
                    else -> colors[i - 1]
                }
            }
            paint.shader = LinearGradient(x, 0f, end, 0f, stops, null, Shader.TileMode.CLAMP)
        }
        paint.alpha = (s.opacity * 255 + 50) / 100
        when (s.pattern) {
            LinePattern.SHORT, LinePattern.LONG, LinePattern.DOT -> {
                val dot = s.pattern == LinePattern.DOT
                val span = when (s.pattern) {
                    LinePattern.SHORT -> 4f * density
                    LinePattern.LONG -> 10f * density
                    else -> 0f
                }
                val step = span + max(3f * density, width * 2f)
                if (dot) paint.style = Paint.Style.FILL
                var pos = x
                while (pos < end) {
                    if (dot) {
                        if (pos + width <= end) canvas.drawCircle(pos + width / 2f, y, width / 2f, paint)
                    } else canvas.drawLine(pos, y, min(end, pos + span), y, paint)
                    pos += step
                }
            }
            LinePattern.DOUBLE -> {
                canvas.drawLine(x, y, end, y, paint)
                canvas.drawLine(x, y - width - density, end, y - width - density, paint)
            }
            LinePattern.WAVE -> {
                path.rewind()
                val mid = y - density
                path.moveTo(x, mid)
                val count = ceil(length / (5f * density)).toInt().coerceAtLeast(1)
                val span = length / count
                for (i in 0 until count) {
                    path.quadTo(x + span * (i + .5f), mid + (if (i % 2 == 0) 2f else -2f) * density,
                        x + span * (i + 1), mid)
                }
                canvas.drawPath(path, paint)
            }
            LinePattern.BRUSH -> {
                path.rewind()
                paint.style = Paint.Style.FILL
                val count = ceil(length / (7f * density)).toInt().coerceIn(8, 160)
                for (i in 0..count * 2) {
                    val t = (if (i <= count) i else 2 * count - i).toFloat() / count
                    val drift = density * (.42f * sin(t * 17f) + .19f * sin(t * 49f))
                    val edge = width * (.43f + .12f * sin(t * 29f)) * min(1f, 14f * min(t, 1f - t))
                    val py = y - density * .65f + drift + if (i <= count) edge else -edge
                    if (i == 0) path.moveTo(x, py) else path.lineTo(x + length * t, py)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
            else -> canvas.drawLine(x, y, end, y, paint)
        }
    }

    companion object {
        private val local = ThreadLocal<UnderlinePainter>()
        fun current() = local.get() ?: UnderlinePainter().also { local.set(it) }
    }
}
