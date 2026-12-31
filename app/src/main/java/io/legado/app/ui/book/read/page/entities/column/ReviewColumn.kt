package io.legado.app.ui.book.read.page.entities.column

import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.annotation.Keep
import io.legado.app.ui.book.read.page.ContentTextView
import io.legado.app.ui.book.read.page.entities.TextLine
import io.legado.app.ui.book.read.page.entities.TextLine.Companion.emptyTextLine
import io.legado.app.ui.book.read.page.provider.ChapterProvider

internal fun commentBackgroundDark(): Boolean {
    val color = io.legado.app.help.config.ReadBookConfig.bgMeanColor
    return if (color ushr 24 == 0) io.legado.app.help.config.AppConfig.isNightTheme
    else ColorUtils.calculateLuminance(color) < .32
}

internal fun paragraphBubbleInk(dark: Boolean): Int {
    val background = io.legado.app.help.config.ReadBookConfig.bgMeanColor
    val paper = if (background ushr 24 == 255) background else if (dark) Color.BLACK else Color.WHITE
    if (io.legado.app.help.config.AppConfig.isEInkMode) return if (dark) Color.WHITE else Color.BLACK
    val color = commentInk(dark)
    if (ColorUtils.calculateContrast(color, paper) >= 3.0) return color
    return if (ColorUtils.calculateContrast(Color.BLACK, paper) >= ColorUtils.calculateContrast(Color.WHITE, paper))
        Color.BLACK else Color.WHITE
}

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

    private val bubble by lazy { ParagraphBubblePainter() }

    fun drawToCanvas(canvas: Canvas, baseLine: Float, height: Float) {
        if (count <= 0) return
        val night = commentBackgroundDark()
        val center = baseLine - height * .35f
        bubble.draw(canvas, start, end, center, height, countText,
            io.legado.app.ui.book.read.ParagraphBubbleSetting.style,
            paragraphBubbleInk(night), night, io.legado.app.help.config.AppConfig.isEInkMode)
    }
}
