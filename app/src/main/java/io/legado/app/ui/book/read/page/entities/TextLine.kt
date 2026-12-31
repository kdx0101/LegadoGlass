package io.legado.app.ui.book.read.page.entities

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint.FontMetrics
import android.os.Build
import androidx.annotation.Keep
import io.legado.app.help.PaintPool
import io.legado.app.ui.book.read.LetteringPaint
import io.legado.app.ui.book.read.TitleDecorationPainter
import io.legado.app.ui.book.read.TitleDecorationStyle
import io.legado.app.ui.book.read.UnderlinePainter
import io.legado.app.ui.book.read.columnStart
import io.legado.app.ui.book.read.highlightRuns
import io.legado.app.help.book.isImage
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.lib.theme.ThemeStore
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.read.page.ContentTextView
import io.legado.app.ui.book.read.page.entities.TextPage.Companion.emptyTextPage
import io.legado.app.ui.book.read.page.entities.column.BaseColumn
import io.legado.app.ui.book.read.page.entities.column.TextColumn
import io.legado.app.ui.book.read.page.provider.ChapterProvider
import io.legado.app.utils.canvasrecorder.CanvasRecorderFactory
import io.legado.app.utils.canvasrecorder.recordIfNeededThenDraw
import io.legado.app.utils.dpToPx

/**
 * 行信息
 */
@Keep
@Suppress("unused", "MemberVisibilityCanBePrivate")
data class TextLine(
    var text: String = "",
    private val textColumns: ArrayList<BaseColumn> = arrayListOf(),
    var lineTop: Float = 0f,
    var lineBase: Float = 0f,
    var lineBottom: Float = 0f,
    var indentWidth: Float = 0f,
    var paragraphNum: Int = 0,
    var chapterPosition: Int = 0,
    var pagePosition: Int = 0,
    val isTitle: Boolean = false,
    var isParagraphEnd: Boolean = false,
    var isImage: Boolean = false,
    var startX: Float = 0f,
    var indentSize: Int = 0,
    var extraLetterSpacing: Float = 0f,
    var extraLetterSpacingOffsetX: Float = 0f,
    var wordSpacing: Float = 0f,
    var exceed: Boolean = false,
    var onlyTextColumn: Boolean = true,
    // Extra height reserved only on the final title line, not a new text/character span.
    val titleDecorationHeight: Float = 0f,
) {

    val columns: List<BaseColumn> get() = textColumns
    val charSize: Int get() = text.length
    val lineStart: Float get() = textColumns.firstOrNull()?.start ?: 0f
    val lineEnd: Float get() = textColumns.lastOrNull()?.end ?: 0f
    val chapterIndices: IntRange get() = chapterPosition..chapterPosition + charSize
    val height: Float inline get() = lineBottom - lineTop
    val canvasRecorder = CanvasRecorderFactory.create()
    internal var highlightMask = 0
    var searchResultColumnCount = 0
    var isReadAloud: Boolean = false
        set(value) {
            if (field != value) {
                invalidate()
            }
            if (value) {
                textPage.hasReadAloudSpan = true
            }
            field = value
        }
    var textPage: TextPage = emptyTextPage
    var isLeftLine = true

    fun addColumn(column: BaseColumn) {
        if (column !is TextColumn) {
            onlyTextColumn = false
        }
        column.textLine = this
        textColumns.add(column)
    }

    fun getColumn(index: Int): BaseColumn {
        return textColumns.getOrElse(index) {
            textColumns.last()
        }
    }

    fun getColumnReverseAt(index: Int, offset: Int = 0): BaseColumn {
        return textColumns[textColumns.lastIndex - offset - index]
    }

    fun getColumnsCount(): Int {
        return textColumns.size
    }

    fun upTopBottom(durY: Float, textHeight: Float, fontMetrics: FontMetrics) {
        lineTop = ChapterProvider.paddingTop + durY
        lineBottom = lineTop + textHeight
        lineBase = lineBottom - fontMetrics.descent
    }

    fun isTouch(x: Float, y: Float, relativeOffset: Float): Boolean {
        return y > lineTop + relativeOffset
                && y < lineBottom + relativeOffset
                && x >= lineStart
                && x <= lineEnd
    }

    fun isTouchY(y: Float, relativeOffset: Float): Boolean {
        return y > lineTop + relativeOffset
                && y < lineBottom + relativeOffset
    }

    fun isVisible(relativeOffset: Float): Boolean {
        val top = lineTop + relativeOffset
        val bottom = lineBottom + relativeOffset
        val width = bottom - top
        val visibleTop = ChapterProvider.paddingTop
        val visibleBottom = ChapterProvider.visibleBottom
        val visible = when {
            // 完全可视
            top >= visibleTop && bottom <= visibleBottom -> true
            top <= visibleTop && bottom >= visibleBottom -> true
            // 上方第一行部分可视
            top < visibleTop && bottom > visibleTop && bottom < visibleBottom -> {
                if (isImage) {
                    true
                } else {
                    val visibleRate = (bottom - visibleTop) / width
                    visibleRate > 0.6
                }
            }
            // 下方第一行部分可视
            top > visibleTop && top < visibleBottom && bottom > visibleBottom -> {
                if (isImage) {
                    true
                } else {
                    val visibleRate = (visibleBottom - top) / width
                    visibleRate > 0.6
                }
            }
            // 不可视
            else -> false
        }
        return visible
    }

    fun draw(view: ContentTextView, canvas: Canvas) {
        if (AppConfig.optimizeRender) {
            canvasRecorder.recordIfNeededThenDraw(canvas, view.width, height.toInt()) {
                drawTextLine(view, this)
            }
        } else {
            drawTextLine(view, canvas)
        }
    }

    private fun drawTextLine(view: ContentTextView, canvas: Canvas) {
        val runs = highlightRuns()
        val density = view.resources.displayMetrics.density
        for (run in runs) run.drawFill(canvas, 0f, height, density)
        if (checkFastDraw()) {
            fastDrawTextLine(view, canvas)
        } else {
            val paint = PaintPool.obtain()
            paint.set(if (isTitle) ChapterProvider.titlePaint else ChapterProvider.contentPaint)
            LetteringPaint.apply(paint, if (isTitle) 1 else 0, view, this, lineStart + indentWidth, lineEnd)
            var next = 0
            for (i in columns.indices) {
                val column = columns[i]
                if (next < runs.size && i > runs[next].last) next++
                val run = runs.getOrNull(next)?.takeIf { i >= it.first }
                if (column is TextColumn) column.draw(view, canvas, paint, run) else column.draw(view, canvas)
            }
            PaintPool.recycle(paint)
        }

        if (isTitle && titleDecorationHeight > 0f && ReadBookConfig.config.inkTitle) {
            val style = TitleDecorationStyle.fromId(ReadBookConfig.config.inkTitleStyle)
            val start = columnStart(!ChapterProvider.doublePage || isLeftLine,
                ChapterProvider.viewWidth, ChapterProvider.paddingLeft)
            TitleDecorationStyle.bounds(style, start, start + ChapterProvider.visibleWidth,
                (lineStart + lineEnd) / 2f, height - titleDecorationHeight, titleDecorationHeight, density)
                ?.let { bounds ->
                    val paint = PaintPool.obtain()
                    paint.set(ChapterProvider.titlePaint)
                    LetteringPaint.apply(paint, 2, view, this, bounds.left, bounds.right)
                    paint.alpha = if (ReadBookConfig.durConfig.currentLettering == null) 110 else 255
                    TitleDecorationPainter.draw(canvas, paint, style, bounds)
                    PaintPool.recycle(paint)
                }
        }

        // 墨水屏模式下的朗读和搜索下划线
        if (AppConfig.isEInkMode && (isReadAloud || searchResultColumnCount > 0)) {
            val underlinePaint = PaintPool.obtain()
            underlinePaint.set(ChapterProvider.contentPaint)
            underlinePaint.strokeWidth = 1.dpToPx().toFloat()
            val lineY = height - 1.dpToPx()
            canvas.drawLine(lineStart + indentWidth, lineY, lineEnd, lineY, underlinePaint)
            PaintPool.recycle(underlinePaint)
        } else if (!isTitle && !isImage && ReadBookConfig.underline && ReadBook.book?.isImage != true) {
            if (runs.any { it.effects.hasLine }) {
                val checkpoint = canvas.save()
                for (run in runs) run.excludeLine(canvas, height)
                drawUnderline(canvas, density)
                canvas.restoreToCount(checkpoint)
            } else drawUnderline(canvas, density)
        }
        if (!(AppConfig.isEInkMode && searchResultColumnCount > 0)) {
            for (run in runs) run.drawLine(canvas, height, density)
        }
    }

    @SuppressLint("NewApi")
    private fun fastDrawTextLine(view: ContentTextView, canvas: Canvas) {
        val textPaint = if (isTitle) {
            ChapterProvider.titlePaint
        } else {
            ChapterProvider.contentPaint
        }
        val paint = PaintPool.obtain()
        paint.set(textPaint)
        if (isReadAloud) paint.color = ThemeStore.accentColor
        else LetteringPaint.apply(paint, if (isTitle) 1 else 0, view, this, lineStart + indentWidth, lineEnd)
        val letterSpacing = paint.letterSpacing * paint.textSize
        val letterSpacingHalf = letterSpacing * 0.5f
        if (extraLetterSpacing != 0f) {
            paint.letterSpacing += extraLetterSpacing
        }
        if (wordSpacing != 0f) {
            paint.wordSpacing = wordSpacing
        }
        val offsetX = if (atLeastApi35) letterSpacingHalf else extraLetterSpacingOffsetX
        canvas.drawText(text, indentSize, text.length, startX + offsetX, lineBase - lineTop, paint)
        PaintPool.recycle(paint)
        for (i in columns.indices) {
            val column = columns[i] as TextColumn
            if (column.selected) {
                canvas.drawRect(column.start, 0f, column.end, height, view.selectedPaint)
            }
        }
    }

    /**
     * 绘制下划线
     */
    private fun drawUnderline(canvas: Canvas, density: Float) {
        if (lineEnd <= lineStart + indentWidth) return
        val painter = UnderlinePainter.current()
        val style = painter.style(ReadBookConfig.config.underlineStyle)
        val column = columnStart(!ChapterProvider.doublePage || isLeftLine,
            ChapterProvider.viewWidth, ChapterProvider.paddingLeft)
        val start = if (style.full) column else lineStart + indentWidth
        val end = if (style.full) column + ChapterProvider.visibleWidth else lineEnd
        painter.draw(canvas, style, painter.colors(style), start, end, height, density)
    }

    fun checkFastDraw(): Boolean {
        if (!AppConfig.optimizeRender || exceed || !onlyTextColumn || textPage.isMsgPage) {
            return false
        }
        if (wordSpacing != 0f && (!atLeastApi26 || !wordSpacingWorking)) {
            return false
        }
        return searchResultColumnCount == 0 && (highlightMask == 0 || isReadAloud ||
            !io.legado.app.ui.book.read.ReaderHighlight.enabled(highlightMask))
    }

    fun invalidate() {
        invalidateSelf()
        textPage.invalidate()
    }

    fun invalidateSelf() {
        canvasRecorder.invalidate()
    }

    fun recycleRecorder() {
        canvasRecorder.recycle()
    }

    @SuppressLint("NewApi")
    companion object {
        val emptyTextLine = TextLine()
        private val atLeastApi26 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        private val atLeastApi35 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
        private val wordSpacingWorking by lazy {
            // issue 3785 3846
            val paint = PaintPool.obtain()
            val text = "一二 三"
            val width1 = paint.measureText(text)
            try {
                paint.wordSpacing = 10f
                val width2 = paint.measureText(text)
                width2 - width1 == 10f
            } catch (e: NoSuchMethodError) {
                false
            } finally {
                PaintPool.recycle(paint)
            }
        }
    }

}
