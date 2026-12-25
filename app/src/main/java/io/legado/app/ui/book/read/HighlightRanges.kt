package io.legado.app.ui.book.read

/** UTF-16 offsets match Android Layout, even when a paragraph spans pages. */
internal data class HighlightRange(val first: Int, val last: Int, val rule: Int) {
    fun fraction(offset: Int) = (offset - first).toFloat() / (last - first)
}

internal object HighlightRanges {
    private const val OPEN = "“「『‘\"【"
    private const val CLOSE = "”」』’\"】"

    fun find(text: String): List<HighlightRange> {
        var ranges: ArrayList<HighlightRange>? = null
        var exhausted = 0
        var cursor = 0
        while (cursor < text.length) {
            val kind = OPEN.indexOf(text[cursor])
            if (kind == -1 || exhausted and (1 shl kind) != 0) {
                cursor++
                continue
            }
            val end = text.indexOf(CLOSE[kind], cursor + 1)
            if (end < 0) {
                exhausted = exhausted or (1 shl kind)
                cursor++
                continue
            }
            if (end > cursor + 1) {
                if (ranges == null) ranges = ArrayList()
                ranges.add(HighlightRange(cursor, end, if (OPEN[kind] == '【') 1 else 0))
            }
            cursor = end + 1
        }
        return ranges ?: emptyList()
    }
}
