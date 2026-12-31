package io.legado.app.ui.book.read.page.entities.column

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import io.legado.app.ui.book.read.ParagraphBubbleStyle

/** Shared by the real reader and the settings preview. All styles fit the same inline slot. */
internal class ParagraphBubblePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    fun draw(canvas: Canvas, start: Float, end: Float, center: Float, textSize: Float,
             count: String, style: ParagraphBubbleStyle, ink: Int, dark: Boolean, eink: Boolean) {
        if (textSize <= 0f || end - start < 2f || count.isEmpty()) return
        val h = textSize * .70f
        val inset = minOf(textSize * .075f, (end - start) * .045f)
        val left = start + inset
        val right = end - inset
        val width = right - left
        if (width <= 0f) return
        val top = center - h / 2
        val bottom = center + h / 2
        val stroke = (textSize * .048f).coerceAtLeast(.7f)
        val surface = if (eink) (if (dark) Color.BLACK else Color.WHITE) else if (dark) 0xff203e40.toInt() else 0xffe0efeb.toInt()
        paint.reset()
        paint.isAntiAlias = true
        paint.strokeWidth = stroke
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
        paint.typeface = Typeface.DEFAULT
        val iconWidth = when (style) {
            ParagraphBubbleStyle.JADE -> minOf(h * .72f, width * .34f)
            ParagraphBubbleStyle.DOT -> minOf(h * .32f, width * .19f)
            ParagraphBubbleStyle.DOUBLE -> minOf(h * .88f, width * .39f)
            else -> 0f
        }
        val pad = minOf(h * .16f, width * .08f)
        val gap = if (iconWidth > 0f) minOf(h * .10f, width * .045f) else 0f
        paint.textSize = textSize * if (style == ParagraphBubbleStyle.CORNER) .49f else .52f
        val available = (width - 2 * pad - iconWidth - gap).coerceAtLeast(1f)
        val measured = paint.measureText(count)
        if (measured > available) paint.textSize *= available / measured
        val digitsWidth = paint.measureText(count)
        val x = left + (width - iconWidth - gap - digitsWidth) / 2
        val baseline = center - (paint.ascent() + paint.descent()) / 2
        canvas.save()
        canvas.clipRect(start, top - stroke, end, bottom + stroke)
        when (style) {
            ParagraphBubbleStyle.OUTLINE -> outline(canvas, left + stroke / 2, top + stroke,
                right - stroke / 2, bottom - h * .15f, h * .22f, ink, stroke)
            ParagraphBubbleStyle.JADE -> {
                paint.color = surface
                paint.style = Paint.Style.FILL
                canvas.drawRoundRect(left, top, right, bottom, h / 2, h / 2, paint)
                if (eink) {
                    paint.style = Paint.Style.STROKE
                    paint.color = ink
                    canvas.drawRoundRect(left + stroke / 2, top + stroke / 2, right - stroke / 2, bottom - stroke / 2, h / 2, h / 2, paint)
                }
                outline(canvas, x, center - h * .28f, x + iconWidth, center + h * .19f, h * .16f, ink, stroke)
            }
            ParagraphBubbleStyle.DOT -> {
                paint.style = Paint.Style.FILL
                paint.color = ink
                canvas.drawCircle(x + iconWidth / 2, center, iconWidth / 2, paint)
            }
            ParagraphBubbleStyle.DOUBLE -> {
                val shift = iconWidth * .27f
                outline(canvas, x + shift, center - h * .32f, x + iconWidth, center + h * .12f, h * .14f, ink, stroke)
                outline(canvas, x, center - h * .13f, x + iconWidth - shift, center + h * .30f, h * .14f, ink, stroke, surface)
            }
            ParagraphBubbleStyle.CLOUD -> {
                cloud(left + stroke, top + stroke, right - stroke, bottom - h * .14f)
                paint.style = Paint.Style.FILL
                paint.color = surface
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.STROKE
                paint.color = if (eink) ink else ColorUtils.blendARGB(ink, surface, .40f)
                canvas.drawPath(path, paint)
                val offset = stroke * 1.6f
                if (width > offset * 4 && h > offset * 4) {
                    cloud(left + offset, top + stroke + offset, right - offset, bottom - h * .14f - offset)
                    paint.strokeWidth = stroke * .55f
                    paint.color = if (eink) ink else ColorUtils.blendARGB(ink, surface, .60f)
                    canvas.drawPath(path, paint)
                }
            }
            ParagraphBubbleStyle.CORNER -> {
                paint.style = Paint.Style.STROKE
                paint.color = ink
                val under = bottom - stroke
                path.reset()
                path.moveTo(x - pad * .5f, under)
                path.lineTo(x + digitsWidth + pad * .5f, under)
                path.lineTo(x + digitsWidth + pad * .5f, under - h * .22f)
                canvas.drawPath(path, paint)
            }
        }
        paint.style = Paint.Style.FILL
        paint.color = ink
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(count, x + iconWidth + gap, baseline - if (style == ParagraphBubbleStyle.CORNER) h * .11f else 0f, paint)
        canvas.restore()
    }

    private fun outline(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float,
                        color: Int, stroke: Float, background: Int? = null) {
        if (r <= l || b <= t) return
        val rad = minOf(radius, (r - l) / 3, (b - t) / 2)
        val w = r - l
        val h = b - t
        path.reset()
        path.moveTo(l + rad, t)
        path.lineTo(r - rad, t)
        path.quadTo(r, t, r, t + rad)
        path.lineTo(r, b - rad)
        path.quadTo(r, b, r - rad, b)
        path.lineTo(l + w * .32f, b)
        path.lineTo(l + w * .12f, b + h * .19f)
        path.lineTo(l + w * .16f, b)
        path.quadTo(l, b, l, b - rad)
        path.lineTo(l, t + rad)
        path.quadTo(l, t, l + rad, t)
        path.close()
        if (background != null) {
            paint.style = Paint.Style.FILL
            paint.color = background
            canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.strokeWidth = stroke
        canvas.drawPath(path, paint)
    }

    private fun cloud(l: Float, t: Float, r: Float, b: Float) {
        val w = r - l
        val h = b - t
        path.reset()
        path.moveTo(l + w * .16f, t + h * .13f)
        path.cubicTo(l + w * .23f, t - h * .07f, l + w * .37f, t, l + w * .47f, t + h * .08f)
        path.cubicTo(l + w * .62f, t - h * .10f, l + w * .80f, t, l + w * .83f, t + h * .22f)
        path.cubicTo(r + w * .03f, t + h * .20f, r, b - h * .1f, l + w * .79f, b)
        path.lineTo(l + w * .33f, b)
        path.lineTo(l + w * .15f, b + h * .15f)
        path.lineTo(l + w * .18f, b - h * .03f)
        path.cubicTo(l - w * .02f, b - h * .04f, l - w * .02f, t + h * .32f, l + w * .16f, t + h * .13f)
        path.close()
    }
}
