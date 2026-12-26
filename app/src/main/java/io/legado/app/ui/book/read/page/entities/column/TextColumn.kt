package io.legado.app.ui.book.read.page.entities.column

import android.graphics.Canvas
import io.legado.app.ui.book.read.HighlightPaper
import io.legado.app.ui.book.read.ReaderHighlight
import android.os.Build
import androidx.annotation.Keep
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.lib.theme.ThemeStore
import io.legado.app.ui.book.read.page.ContentTextView
import io.legado.app.ui.book.read.page.entities.TextLine
import io.legado.app.ui.book.read.page.entities.TextLine.Companion.emptyTextLine
import io.legado.app.ui.book.read.page.provider.ChapterProvider

/**
 * 文字列
 */
@Keep
data class TextColumn(
    override var start: Float,
    override var end: Float,
    val charData: String,
) : BaseColumn {

    override var textLine: TextLine = emptyTextLine

    internal var highlightRule = -1
    internal var highlightFraction = 0f

    var selected: Boolean = false
        set(value) {
            if (field != value) {
                textLine.invalidate()
            }
            field = value
        }
    var isSearchResult: Boolean = false
        set(value) {
            if (field != value) {
                textLine.invalidate()
                if (value) {
                    textLine.searchResultColumnCount++
                } else {
                    textLine.searchResultColumnCount--
                }
            }
            field = value
        }

    override fun draw(view: ContentTextView, canvas: Canvas) {
        val original = if (textLine.isTitle) {
            ChapterProvider.titlePaint
        } else {
            ChapterProvider.contentPaint
        }
        val accent = textLine.isReadAloud || isSearchResult
        val textPaint = if (!accent && highlightRule >= 0 && ReaderHighlight.styles[highlightRule].mode != 0) {
            val root = view.parent as? android.view.View
            val width = (root?.width ?: view.width).coerceAtLeast(1)
            val height = (root?.height ?: view.height).coerceAtLeast(1)
            val bg = HighlightPaper.at((view.left + (start + end) / 2) / width,
                (view.top + textLine.textPage.highlightOffset + (textLine.lineTop + textLine.lineBottom) / 2) / height)
            HighlightPaper.paint(original, highlightRule, highlightFraction, bg)
        } else {
            original.color = if (accent) ThemeStore.accentColor else ReadBookConfig.textColor
            original
        }
        val y = textLine.lineBase - textLine.lineTop
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val letterSpacing = textPaint.letterSpacing * textPaint.textSize
            val letterSpacingHalf = letterSpacing * 0.5f
            canvas.drawText(charData, start + letterSpacingHalf, y, textPaint)
        } else {
            canvas.drawText(charData, start, y, textPaint)
        }
        if (accent && highlightRule >= 0) original.color = ReadBookConfig.textColor
        if (selected) {
            canvas.drawRect(start, 0f, end, textLine.height, view.selectedPaint)
        }
    }

}
