package io.legado.app.ui.book.read

/** UTF-16 offsets match Android Layout, even when a paragraph spans pages. */
internal data class HighlightRange(val first: Int, val last: Int, val rule: Int) {
    fun fraction(offset: Int) = (offset - first).toFloat() / (last - first).coerceAtLeast(1)
}

internal object HighlightRanges {
    private const val OPEN = "“「『‘\"【"
    private const val CLOSE = "”」』’\"】"

    fun find(text: String, rules: List<MatchRule> = emptyList()): List<HighlightRange> {
        val original = builtIns(text)
        if (rules.isEmpty()) return original
        val custom = ArrayList<HighlightRange>()
        for ((start, close) in rules) {
            var cursor = 0
            while (cursor < text.length) {
                val first = text.indexOf(start, cursor)
                if (first < 0) break
                cursor = first + start.length
                if (close != null) {
                    val end = text.indexOf(close, cursor)
                    if (end < 0) break
                    cursor = end + close.length
                }
                custom.add(HighlightRange(first, cursor - 1, 2))
            }
        }
        if (custom.isEmpty()) return original
        // Earlier custom lines win ties. Split built-ins around a matching keyword.
        custom.sortBy { it.first }
        val result = ArrayList<HighlightRange>()
        var index = 0
        var offset = 0
        fun appendUntil(limit: Int) {
            while (index < original.size && original[index].first < limit) {
                val span = original[index]
                val start = maxOf(offset, span.first)
                val last = minOf(limit - 1, span.last)
                if (start <= last) result.add(HighlightRange(start, last, span.rule))
                if (span.last >= limit) break
                index++
            }
        }
        for (span in custom) {
            if (span.first < offset) continue
            appendUntil(span.first)
            result.add(span)
            offset = span.last + 1
        }
        appendUntil(text.length)
        return result
    }

    data class MatchRule(val start: String, val close: String? = null) {
        fun example() = if (close == null) start else start + "墨舟" + close
    }

    fun parse(input: String) = input.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        .distinct().map { line ->
            val split = line.indexOf('…')
            if (split in 1 until line.lastIndex) MatchRule(line.take(split), line.drop(split + 1))
            else MatchRule(line)
        }.toList()

    private fun builtIns(text: String): List<HighlightRange> {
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

/** Bounded by input and result size; matching runs outside the lock used by layout workers. */
internal class HighlightCache {
    private data class Key(val text: String, val rules: List<HighlightRanges.MatchRule>)
    private val recent = LinkedHashMap<Key, List<HighlightRange>>(8, .75f, true)

    fun find(text: String, rules: List<HighlightRanges.MatchRule>): List<HighlightRange> {
        if (text.length > 32000) return HighlightRanges.find(text, rules)
        val key = Key(text, rules)
        synchronized(recent) { recent[key]?.let { return it } }
        val result = HighlightRanges.find(text, rules)
        if (result.size <= 2048) synchronized(recent) {
            recent[key] = result
            if (recent.size > 6) recent.remove(recent.keys.first())
        }
        return result
    }
}
