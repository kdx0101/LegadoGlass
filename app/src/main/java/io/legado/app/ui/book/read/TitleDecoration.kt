package io.legado.app.ui.book.read

import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp

/** Stable ids preserve existing layout themes and their day/night decoration colors. */
internal enum class TitleDecorationStyle(val id: Int, val label: String) {
    INK(0, "水墨"),
    ANCIENT(1, "古籍"),
    MINIMAL(2, "极简"),
    SCROLL(3, "卷轴");

    companion object {
        const val HEIGHT_DP = 12f
        const val INSET_DP = 14f

        fun isValid(id: Int): Boolean = entries.any { it.id == id }
        fun fromId(id: Int): TitleDecorationStyle = entries.firstOrNull { it.id == id } ?: INK

        // Split this extra height above and below the title glyphs, not below the whole title.
        fun reserveHeight(enabled: Boolean, textHeight: Float, availableHeight: Float, density: Float): Float {
            if (!enabled || density <= 0f) return 0f
            val room = (availableHeight - textHeight).coerceIn(0f, HEIGHT_DP * density)
            return if (room >= 4f * density) room else 0f
        }

        fun horizontalInset(enabled: Boolean, width: Int, density: Float): Int =
            if (!enabled || width <= 0 || density <= 0f) 0
            else minOf((INSET_DP * density).toInt(), width / 8)

        fun advance(textHeight: Float, lineFactor: Float, decorationHeight: Float): Float =
            if (decorationHeight > 0f) maxOf(textHeight, textHeight * lineFactor) + decorationHeight
            else textHeight * lineFactor

        /** One frame per contiguous title block in each page column, never crossing a page or gutter. */
        fun bounds(columnLeft: Float, columnRight: Float, top: Float, bottom: Float, density: Float): TitleDecorationBounds? {
            val width = columnRight - columnLeft
            val height = bottom - top
            if (width <= 0f || height <= 0f || density <= 0f) return null
            val scale = minOf(density, width / 30f, height / 18f)
            if (scale <= 0f) return null
            return TitleDecorationBounds(columnLeft + 1.5f * scale, columnRight - 1.5f * scale,
                top + scale, bottom - scale, scale)
        }
    }
}

internal data class TitleDecorationBounds(val left: Float, val right: Float,
                                          val top: Float, val bottom: Float, val scale: Float)

/** The reader and all previews use these same four enclosing vector frames. */
internal object TitleDecorationPainter {
    fun draw(canvas: AndroidCanvas, paint: Paint, style: TitleDecorationStyle, b: TitleDecorationBounds) {
        val l = b.left
        val r = b.right
        val t = b.top
        val d = b.bottom
        val s = b.scale
        val alpha = paint.alpha
        val radius = minOf(9f * s, (d - t) / 3f)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x1, y1, x2, y2, paint)
        fun rounded(inset: Float = 0f, corner: Float = radius) {
            canvas.drawRoundRect(l + inset, t + inset, r - inset, d - inset, corner, corner, paint)
        }
        fun cutFrame(inset: Float, cut: Float) {
            val x0 = l + inset
            val x1 = r - inset
            val y0 = t + inset
            val y1 = d - inset
            val c = minOf(cut, (x1 - x0) / 4, (y1 - y0) / 4)
            canvas.drawPath(Path().apply {
                moveTo(x0 + c, y0); lineTo(x1 - c, y0)
                lineTo(x1, y0 + c); lineTo(x1, y1 - c)
                lineTo(x1 - c, y1); lineTo(x0 + c, y1)
                lineTo(x0, y1 - c); lineTo(x0, y0 + c); close()
            }, paint)
        }
        paint.isAntiAlias = true
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.style = Paint.Style.FILL
        when (style) {
            TitleDecorationStyle.INK -> {
                paint.alpha = (alpha * .08f).toInt()
                rounded()
                paint.alpha = alpha
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.35f * s
                rounded()
                // A pair of softly weighted corner strokes evokes an ink wash seal.
                paint.strokeWidth = 2.3f * s
                val span = minOf(15f * s, (r - l) / 4f)
                line(l + radius, t, l + radius + span, t)
                line(r - radius - span, d, r - radius, d)
            }
            TitleDecorationStyle.ANCIENT -> {
                paint.alpha = (alpha * .05f).toInt()
                cutFrame(0f, 6f * s)
                paint.alpha = alpha
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.15f * s
                cutFrame(0f, 6f * s)
                paint.strokeWidth = .8f * s
                cutFrame(3f * s, 3f * s)
            }
            TitleDecorationStyle.MINIMAL -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.25f * s
                rounded(corner = 4f * s)
            }
            TitleDecorationStyle.SCROLL -> {
                val roll = 4f * s
                paint.alpha = (alpha * .09f).toInt()
                canvas.drawRoundRect(l + roll, t + s, r - roll, d - s, 3f * s, 3f * s, paint)
                paint.alpha = alpha
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.15f * s
                canvas.drawRoundRect(l + roll, t + s, r - roll, d - s, 3f * s, 3f * s, paint)
                for (x in listOf(l, r - roll)) {
                    canvas.drawRoundRect(x, t, x + roll, d, 2f * s, 2f * s, paint)
                }
            }
        }
        paint.alpha = alpha
    }
}

/** Wrap the actual preview title, rather than displaying a separate ornament below it. */
@Composable
internal fun TitleDecorationPreview(style: TitleDecorationStyle, colors: IntArray, custom: Boolean,
                                    modifier: Modifier = Modifier, compact: Boolean = false,
                                    content: @Composable () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val scale = if (compact) density * .65f else density
            val b = TitleDecorationStyle.bounds(0f, size.width, 0f, size.height, scale) ?: return@Canvas
            val first = colors.firstOrNull() ?: return@Canvas
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = first
                if (colors.size > 1) {
                    shader = LinearGradient(b.left, 0f, b.right, 0f, colors, null, Shader.TileMode.CLAMP)
                }
                alpha = if (custom) 255 else 205
            }
            drawIntoCanvas { TitleDecorationPainter.draw(it.nativeCanvas, paint, style, b) }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = if (compact) 9.dp else TitleDecorationStyle.INSET_DP.dp,
            vertical = if (compact) 4.dp else (TitleDecorationStyle.HEIGHT_DP / 2f).dp),
            contentAlignment = Alignment.Center) { content() }
    }
}
