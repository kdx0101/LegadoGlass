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
    var src: String
) : BaseColumn {

    private val comment by lazy { io.legado.app.help.book.CommentImage.parse(src) }
    val paragraphComment get() = comment?.title == "段评"
    private val godCard by lazy { GodCommentCard() }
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
            val div = (height - h) / 2
            RectF(start, div, end, height - div)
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
