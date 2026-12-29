package io.legado.app.ui.book.searchContent

import android.text.Spanned
import androidx.core.text.HtmlCompat
import io.legado.app.help.config.AppConfig

data class SearchResult(
    val resultCount: Int = 0,
    val resultCountWithinChapter: Int = 0,
    val resultText: String = "",
    val chapterTitle: String = "",
    val query: String = "",
    val pageSize: Int = 0,
    val chapterIndex: Int = 0,
    val pageIndex: Int = 0,
    val queryIndexInResult: Int = 0,
    val queryIndexInChapter: Int = 0
) {

    internal fun matchOffset(): Int =
        if (queryIndexInResult in 0..resultText.length && resultText.startsWith(query, queryIndexInResult))
            queryIndexInResult else resultText.indexOf(query)

    fun getHtmlCompat(textColor: String, accentColor: String, showChapter: Boolean = true): Spanned {
        return if (query.isNotBlank()) {
            val queryIndexInSurrounding = matchOffset()
            if (queryIndexInSurrounding < 0) return android.text.SpannedString(resultText)
            val leftString = android.text.TextUtils.htmlEncode(resultText.substring(0, queryIndexInSurrounding))
            val rightString =
                android.text.TextUtils.htmlEncode(resultText.substring(queryIndexInSurrounding + query.length))
            val heading = android.text.TextUtils.htmlEncode(chapterTitle)
            val match = android.text.TextUtils.htmlEncode(query)
            
            // 检查是否为墨水屏模式
            val html = if (AppConfig.isEInkMode) {
                // 墨水屏模式：使用下划线
                buildString {
                    if (showChapter) append("<u>$heading</u><br>")
                    append(leftString)
                    append("<u>$match</u>")
                    append(rightString)
                }
            } else {
                // 普通模式：使用颜色
                buildString {
                    if (showChapter) append(heading.colorTextForHtml(accentColor) + "<br>")
                    append(leftString.colorTextForHtml(textColor))
                    append(match.colorTextForHtml(accentColor))
                    append(rightString.colorTextForHtml(textColor))
                }
            }
            HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
        } else {
            val html = if (AppConfig.isEInkMode) {
                resultText
            } else {
                resultText.colorTextForHtml(textColor)
            }
            HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
        }
    }

    private fun String.colorTextForHtml(textColor: String) =
        "<font color=#${textColor}>$this</font>"

}
