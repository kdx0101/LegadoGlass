package io.legado.app.ui.main

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.SearchBook
import java.io.Serializable

internal enum class SerialState(val label: String) { ALL("全部"), ONGOING("连载中"), DONE("已完结"), UNKNOWN("未知") }
internal enum class WordRange(val label: String) {
    ALL("不限"), SHORT("30万以下"), MEDIUM("30–100万"), LONG("100–300万"), EPIC("300万以上"), UNKNOWN("未知")
}
internal enum class OnShelf(val label: String) { ALL("全部"), YES("已加入"), NO("未加入") }
internal enum class ResultOrder(val label: String) { DEFAULT("默认"), WORDS("字数最多"), SOURCES("书源最多") }

private val wordPattern = Regex("""(?:总?字数\s*[:：]?\s*)?(\d+(?:\.\d+)?)\s*([万萬亿億]?)\s*字?""")

internal fun searchWords(value: String?): Long? {
    val match = wordPattern.matchEntire(value?.trim()?.replace(",", "")?.replace("，", "") ?: return null)
        ?: return null
    val multiplier = when (match.groupValues[2]) {
        "万", "萬" -> 10_000
        "亿", "億" -> 100_000_000
        else -> 1
    }
    return match.groupValues[1].toDoubleOrNull()?.times(multiplier)?.let { Math.round(it) }?.takeIf { it > 0 }
}

internal data class SearchFilters(
    val serial: SerialState = SerialState.ALL,
    val length: WordRange = WordRange.ALL,
    val shelf: OnShelf = OnShelf.ALL,
    val order: ResultOrder = ResultOrder.DEFAULT,
    val coverOnly: Boolean = false,
    val merge: Boolean = true
) : Serializable {
    val count get() = listOf(serial != SerialState.ALL, length != WordRange.ALL,
        shelf != OnShelf.ALL, order != ResultOrder.DEFAULT, coverOnly, !merge).count { it }

    private fun accepts(onShelf: Boolean, cover: String?, words: String?, kind: String?, intro: String?): Boolean {
        if (coverOnly && cover.isNullOrBlank()) return false
        if (shelf != OnShelf.ALL && (shelf == OnShelf.YES) != onShelf) return false
        if (serial != SerialState.ALL && (BookFacts(kind, intro).status ?: "未知") != serial.label) return false
        if (length == WordRange.ALL) return true
        return length == when (searchWords(words)) {
            null -> WordRange.UNKNOWN
            in 1L until 300_000L -> WordRange.SHORT
            in 300_000L until 1_000_000L -> WordRange.MEDIUM
            in 1_000_000L until 3_000_000L -> WordRange.LONG
            else -> WordRange.EPIC
        }
    }

    fun local(matches: List<Book>): List<Book> {
        val books = matches.filter { accepts(true, it.getDisplayCover(), it.wordCount, it.kind, it.intro) }
        return if (order == ResultOrder.WORDS) books.byWordCount { it.wordCount } else books
    }

    fun online(matches: List<SearchBook>, keys: Set<Pair<String, String>>): List<SearchBook> {
        val groups = matches.asSequence()
            .filter { accepts((it.name to it.author) in keys, it.coverUrl, it.wordCount, it.kind, it.intro) }
            .distinctBy { it.origin to it.bookUrl }
            .groupBy { it.name to it.author }
        val ranked = groups.values.flatMap { books ->
            val sources = books.mapTo(linkedSetOf()) { it.origin }
            if (!merge) books.map { it to sources.size }
            else {
                val representative = if (order == ResultOrder.WORDS)
                    books.maxBy { searchWords(it.wordCount) ?: 0L } else books.first()
                val book = if (sources.size == 1) representative
                    else representative.copy().also { it.origins.addAll(sources) }
                listOf(book to sources.size)
            }
        }
        return when (order) {
            ResultOrder.DEFAULT -> ranked
            ResultOrder.SOURCES -> ranked.sortedByDescending { it.second }
            ResultOrder.WORDS -> ranked.byWordCount { it.first.wordCount }
        }.map { it.first }
    }

    private fun <T> List<T>.byWordCount(value: (T) -> String?) =
        map { it to searchWords(value(it)) }.sortedByDescending { it.second }.map { it.first }
}
