package io.legado.app.ui.book.read

import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp

/**
 * Layout templates are native vector motifs. Their persisted ids are independent of
 * enum order; old configurations (with just inkTitle=true) retain water ink.
 */
internal enum class TitleDecorationStyle(val id: Int, val label: String, val widthDp: Float) {
    INK(0, "水墨", 48f),
    ANCIENT(1, "古籍", 66f),
    MINIMAL(2, "极简", 28f),
    SCROLL(3, "卷轴", 64f);

    companion object {
        const val HEIGHT_DP = 12f

        fun isValid(id: Int): Boolean = entries.any { it.id == id }
        fun fromId(id: Int): TitleDecorationStyle = entries.firstOrNull { it.id == id } ?: INK

        // Do not overflow very short reading areas or add blank decoration-only pages.
        fun reserveHeight(enabled: Boolean, textHeight: Float, availableHeight: Float, density: Float): Float {
            if (!enabled || density <= 0f) return 0f
            val room = (availableHeight - textHeight).coerceIn(0f, HEIGHT_DP * density)
            return if (room >= 4f * density) room else 0f
        }

        fun advance(textHeight: Float, lineFactor: Float, decorationHeight: Float): Float =
            if (decorationHeight > 0f) maxOf(textHeight, textHeight * lineFactor) + decorationHeight
            else textHeight * lineFactor

        /** Same bounds calculation used by the real page and all preview surfaces. */
        fun bounds(style: TitleDecorationStyle, columnLeft: Float, columnRight: Float,
                   preferredCenter: Float, top: Float, height: Float, density: Float): TitleDecorationBounds? {
            val width = columnRight - columnLeft
            if (width <= 0f || height <= 0f || density <= 0f) return null
            val half = minOf(style.widthDp * density, width * .92f) / 2
            if (half < density) return null
            val center = preferredCenter.coerceIn(columnLeft + half, columnRight - half)
            return TitleDecorationBounds(center - half, center + half,
                top + height / 2, minOf(density, height / HEIGHT_DP, half / 5f))
        }
    }
}

internal data class TitleDecorationBounds(val left: Float, val right: Float, val y: Float, val scale: Float)

/** The previews and reader share the exact same decorative drawing, including color gradients. */
internal object TitleDecorationPainter {
    fun draw(canvas: AndroidCanvas, paint: Paint, style: TitleDecorationStyle, b: TitleDecorationBounds) {
        val half = (b.right - b.left) / 2f
        val center = (b.left + b.right) / 2f
        fun x(f: Float) = center + f * half
        fun y(dp: Float) = b.y + dp * b.scale
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            canvas.drawLine(x(x1), y(y1), x(x2), y(y2), paint)
        }
        fun diamond(radius: Float) {
            val size = radius * b.scale
            val path = Path().apply {
                moveTo(center, b.y - size)
                lineTo(center + size, b.y)
                lineTo(center, b.y + size)
                lineTo(center - size, b.y)
                close()
            }
            canvas.drawPath(path, paint)
        }
        paint.isAntiAlias = true
        paint.strokeCap = Paint.Cap.ROUND
        paint.style = Paint.Style.FILL
        paint.strokeWidth = b.scale
        when (style) {
            TitleDecorationStyle.INK -> {
                // Familiar broken fine rule and ink dot.
                line(-1f, 0f, -.25f, 0f)
                line(.25f, 0f, 1f, 0f)
                canvas.drawCircle(center, b.y, 2f * b.scale, paint)
            }
            TitleDecorationStyle.ANCIENT -> {
                // Double ruled flourish and hollow seal in the middle.
                paint.strokeWidth = .85f * b.scale
                for (dy in listOf(-2f, 2f)) {
                    line(-1f, dy, -.2f, dy)
                    line(.2f, dy, 1f, dy)
                }
                paint.style = Paint.Style.STROKE
                diamond(2.8f)
            }
            TitleDecorationStyle.MINIMAL -> {
                // One short calm line, without a badge or frame.
                paint.strokeWidth = 1.3f * b.scale
                line(-1f, 0f, 1f, 0f)
            }
            TitleDecorationStyle.SCROLL -> {
                // Two small rounded spool ends joined by a paper-like double rule.
                paint.strokeWidth = .9f * b.scale
                paint.style = Paint.Style.STROKE
                val radius = 1.5f * b.scale
                canvas.drawRoundRect(x(-1f), y(-3.5f), x(-.8f), y(3.5f), radius, radius, paint)
                canvas.drawRoundRect(x(.8f), y(-3.5f), x(1f), y(3.5f), radius, radius, paint)
                line(-.8f, -2f, .8f, -2f)
                line(-.8f, 2f, .8f, 2f)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(center, b.y, 1.25f * b.scale, paint)
            }
        }
    }
}

@Composable
internal fun TitleDecorationPreview(style: TitleDecorationStyle, colors: IntArray, custom: Boolean,
                                    modifier: Modifier = Modifier, centerFraction: Float = .5f,
                                    compact: Boolean = false) {
    Canvas(modifier.height(if (compact) 9.dp else TitleDecorationStyle.HEIGHT_DP.dp)) {
        val scale = if (compact) density * .75f else density
        val b = TitleDecorationStyle.bounds(style, 0f, size.width,
            size.width * centerFraction.coerceIn(0f, 1f), 0f, size.height, scale)
            ?: return@Canvas
        val first = colors.firstOrNull() ?: return@Canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = first
            if (colors.size > 1) {
                shader = LinearGradient(b.left, 0f, b.right, 0f, colors, null, Shader.TileMode.CLAMP)
            }
            alpha = if (custom) 255 else 110
        }
        drawIntoCanvas { TitleDecorationPainter.draw(it.nativeCanvas, paint, style, b) }
    }
}
