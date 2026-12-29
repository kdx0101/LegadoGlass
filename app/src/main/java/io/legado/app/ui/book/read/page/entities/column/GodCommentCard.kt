package io.legado.app.ui.book.read.page.entities.column

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.ColorUtils
import io.legado.app.help.book.CommentImage
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig

/** A source-provided comment, drawn inside the page so pagination and reading progress stay intact. */
internal class GodCommentCard {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val typography = TextPaint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, bounds: RectF, text: String) {
        val height = bounds.height()
        if (height <= 0f || bounds.width() <= 0f) return
        val eink = AppConfig.isEInkMode
        val dark = ColorUtils.calculateLuminance(ReadBookConfig.bgMeanColor) < .32
        val inset = height * .08f
        val card = RectF(bounds.left + inset, bounds.top + inset,
            bounds.right - inset, bounds.bottom - inset)
        if (card.width() <= 0f || card.height() <= 0f) return
        val radius = card.height() * .20f
        fill.style = Paint.Style.FILL
        fill.color = when {
            eink -> 0xffeeeeee.toInt()
            dark -> 0xf02b3d3e.toInt()
            else -> 0xeef8fbfa.toInt()
        }
        canvas.drawRoundRect(card, radius, radius, fill)
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = (height * .018f).coerceAtLeast(1f)
        fill.color = when {
            eink -> Color.GRAY
            dark -> 0x664d6964
            else -> 0x447fa6a0
        }
        canvas.drawRoundRect(card, radius, radius, fill)
        fill.style = Paint.Style.FILL

        val label = CommentImage.GOD_TITLE
        val pad = height * .16f
        typography.typeface = Typeface.DEFAULT_BOLD
        typography.textSize = (card.height() * .43f).coerceAtMost(card.width() / 5f)
        if (typography.textSize <= 0f) return
        val tagWidth = typography.measureText(label) + pad * 1.3f
        val tagHeight = card.height() * .70f
        val tag = RectF(card.left + pad, card.centerY() - tagHeight / 2f,
            (card.left + pad + tagWidth).coerceAtMost(card.right), card.centerY() + tagHeight / 2f)
        if (tag.width() <= 0f) return
        fill.color = when {
            eink -> Color.BLACK
            dark -> 0xff9b413e.toInt()
            else -> 0xffdc514e.toInt()
        }
        canvas.drawRoundRect(tag, radius * .65f, radius * .65f, fill)
        typography.color = Color.WHITE
        val tagBaseline = tag.centerY() - (typography.ascent() + typography.descent()) / 2f
        canvas.save()
        canvas.clipRect(card)
        canvas.drawText(label, tag.centerX() - typography.measureText(label) / 2f,
            tagBaseline, typography)
        typography.typeface = Typeface.DEFAULT
        typography.textSize = card.height() * .46f
        typography.color = when {
            eink -> Color.BLACK
            dark -> 0xffe1ece9.toInt()
            else -> 0xff263d3a.toInt()
        }
        val start = tag.right + pad
        val available = card.right - pad - start
        if (available > 0f) {
            val preview = text.replace('\n', ' ').replace('\r', ' ')
            val clipped = TextUtils.ellipsize(preview, typography, available, TextUtils.TruncateAt.END)
            val baseline = card.centerY() - (typography.ascent() + typography.descent()) / 2f
            canvas.drawText(clipped.toString(), start, baseline, typography)
        }
        canvas.restore()
    }
}
