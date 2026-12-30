package io.legado.app.ui.book.read.page.entities.column

import android.graphics.Canvas
import android.graphics.Paint
import androidx.annotation.Keep
import io.legado.app.ui.book.read.page.ContentTextView
import io.legado.app.ui.book.read.page.entities.TextLine
import io.legado.app.ui.book.read.page.entities.TextLine.Companion.emptyTextLine
import io.legado.app.ui.book.read.page.provider.ChapterProvider

internal fun commentInk(night: Boolean): Int {
    val tint = io.legado.app.help.config.ReadBookConfig.durConfig.commentTint
    val surface = if (night) 0xff203e40.toInt() else 0xffe0efeb.toInt()
    if (tint ushr 24 == 255 && androidx.core.graphics.ColorUtils.calculateContrast(tint, surface) >= 3.0) {
        return tint
    }
    return if (night) 0xffb8e6d9.toInt() else 0xff265e59.toInt()
}

/**
 * 评论按钮列
 */
@Keep
data class ReviewColumn(
    override var start: Float,
    override var end: Float,
    val count: Int = 0
) : BaseColumn {

    override var textLine: TextLine = emptyTextLine
    override fun draw(view: ContentTextView, canvas: Canvas) {
        val textPaint = if (textLine.isTitle) {
            ChapterProvider.titlePaint
        } else {
            ChapterProvider.contentPaint
        }
        drawToCanvas(canvas, textLine.lineBase, textPaint.textSize)
    }

    val countText by lazy {
        if (count > 999) {
            return@lazy "999"
        }
        return@lazy count.toString()
    }

    private val bubble by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    fun drawToCanvas(canvas: Canvas, baseLine: Float, height: Float) {
        if (count <= 0) return
        val night = androidx.core.graphics.ColorUtils.calculateLuminance(
            io.legado.app.help.config.ReadBookConfig.bgMeanColor) < .32
        val radius = height * .35f
        val center = baseLine - radius
        bubble.color = if (night) 0xff203e40.toInt() else 0xffe0efeb.toInt()
        canvas.drawRoundRect(start, center - radius, end, center + radius, radius, radius, bubble)
        bubble.color = commentInk(night)
        bubble.textAlign = Paint.Align.CENTER
        bubble.textSize = minOf(height * .52f, (end - start) / (countText.length * .65f))
        canvas.drawText(countText, (start + end) / 2, center - (bubble.ascent() + bubble.descent()) / 2, bubble)
    }
}
