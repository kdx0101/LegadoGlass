package io.legado.app.ui.book.read.page.entities.column

import android.graphics.Canvas
import android.graphics.RectF
import androidx.annotation.Keep
import io.legado.app.model.ImageProvider
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.read.page.ContentTextView
import io.legado.app.ui.book.read.page.entities.TextLine
import io.legado.app.ui.book.read.page.entities.TextLine.Companion.emptyTextLine
import io.legado.app.utils.toastOnUi
import splitties.init.appCtx

/**
 * 图片列
 */
@Keep
data class ImageColumn(
    override var start: Float,
    override var end: Float,
    var src: String,
    val paragraphCountLabel: String? = null
) : BaseColumn {

    private val comment by lazy { io.legado.app.help.book.CommentImage.parse(src) }
    val paragraphComment get() = comment?.title == "段评"
    private val godCard by lazy { GodCommentCard() }
    private val paragraphPainter by lazy { ParagraphBubblePainter() }
    private val bubble by lazy { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    private companion object {
        private val cached = ThreadLocal<Pair<Int, android.graphics.ColorMatrixColorFilter>>()
        fun tint(night: Boolean): android.graphics.ColorMatrixColorFilter {
            val color = commentInk(night)
            cached.get()?.takeIf { it.first == color }?.let { return it.second }
            fun channel(shift: Int) = (color ushr shift and 255).toFloat()
            return android.graphics.ColorMatrixColorFilter(floatArrayOf(
                0f, 0f, 0f, 0f, channel(16),
                0f, 0f, 0f, 0f, channel(8),
                0f, 0f, 0f, 0f, channel(0),
                0f, 0f, 0f, 2.2f, 0f
            )).also { cached.set(color to it) }
        }
    }
    override var textLine: TextLine = emptyTextLine
    override fun draw(view: ContentTextView, canvas: Canvas) {
        val book = ReadBook.book ?: return

        val height = textLine.height
        comment?.cardText?.let { text ->
            godCard.draw(canvas, RectF(start, 0f, end, height), text)
            return
        }

        val label = paragraphCountLabel ?: comment?.countLabel
        if (paragraphComment && !textLine.isImage && label != null) {
            val readerSize = if (textLine.isTitle)
                io.legado.app.ui.book.read.page.provider.ChapterProvider.titlePaint.textSize
            else io.legado.app.ui.book.read.page.provider.ChapterProvider.contentPaint.textSize
            val dark = commentBackgroundDark()
            val baseline = textLine.lineBase - textLine.lineTop
            paragraphPainter.draw(canvas, start, end, (baseline - readerSize * .32f).coerceIn(readerSize * .35f,
                maxOf(readerSize * .35f, height - readerSize * .35f)), readerSize,
                label, io.legado.app.ui.book.read.ParagraphBubbleSetting.style,
                paragraphBubbleInk(dark), dark, io.legado.app.help.config.AppConfig.isEInkMode)
            return
        }

        val bitmap = ImageProvider.getImage(
            book,
            src,
            (end - start).toInt(),
            height.toInt()
        )

        val rectF = if (textLine.isImage) {
            RectF(start, 0f, end, height)
        } else {
            /*以宽度为基准保持图片的原始比例叠加，当div为负数时，允许高度比字符更高*/
            val h = (end - start) / bitmap.width * bitmap.height
            if (paragraphComment) {
                // Keep the original image/count for sources providing only a raster/path badge.
                val targetHeight = minOf(h, height * .78f)
                val targetWidth = minOf(end - start, targetHeight * bitmap.width / bitmap.height)
                val x = start + (end - start - targetWidth) / 2
                val div = (height - targetHeight) / 2
                RectF(x, div, x + targetWidth, div + targetHeight)
            } else {
                val div = (height - h) / 2
                RectF(start, div, end, height - div)
            }
        }
        kotlin.runCatching {
            if (paragraphComment && bitmap.hasAlpha() && bitmap.getPixel(0, 0) ushr 24 < 128) {
                val night = androidx.core.graphics.ColorUtils.calculateLuminance(
                    io.legado.app.help.config.ReadBookConfig.bgMeanColor) < .32
                bubble.colorFilter = tint(night)
                canvas.drawBitmap(bitmap, null, rectF, bubble)
            } else canvas.drawBitmap(bitmap, null, rectF, view.imagePaint)
        }.onFailure { e ->
            appCtx.toastOnUi(e.localizedMessage)
        }
    }

}
