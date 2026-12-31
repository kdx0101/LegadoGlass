package io.legado.app.ui.book.read.page.provider

import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan
import io.legado.app.help.book.CommentImage
import kotlin.math.roundToInt

/** Reserve a consistent slot for inline comment badges, independent of the selected visual style. */
internal fun paragraphBadgeWidths(text: String, sources: List<String>?, textSize: Float, visibleWidth: Int): Map<Int, Float> {
    if (sources.isNullOrEmpty() || textSize <= 0f || visibleWidth <= 0) return emptyMap()
    val iterator = sources.iterator()
    val width = (textSize * 1.85f).roundToInt().coerceIn(1, visibleWidth).toFloat()
    val result = HashMap<Int, Float>()
    text.forEachIndexed { index, char ->
        if (char == ChapterProvider.srcReplaceChar[0] && iterator.hasNext() &&
            CommentImage.parse(iterator.next())?.title == "段评") result[index] = width
    }
    return result
}

internal fun badgeLayoutText(text: String, widths: Map<Int, Float>): CharSequence {
    if (widths.isEmpty()) return text
    return SpannableString(text).apply {
        for ((index, width) in widths) {
            setSpan(object : ReplacementSpan() {
                override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int,
                                     fm: Paint.FontMetricsInt?): Int = width.roundToInt()
                override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int,
                                  x: Float, top: Int, y: Int, bottom: Int, paint: Paint) = Unit
            }, index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

internal fun applyBadgeWidths(words: List<String>, widths: MutableList<Float>, badgeWidths: Map<Int, Float>, start: Int = 0) {
    if (badgeWidths.isEmpty()) return
    var offset = start
    words.forEachIndexed { index, word ->
        badgeWidths[offset]?.let { widths[index] = it }
        offset += word.length
    }
}
