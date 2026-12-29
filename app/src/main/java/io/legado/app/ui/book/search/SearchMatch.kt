package io.legado.app.ui.book.search

internal enum class SearchMatch(val label: String, val hint: String) {
    SMART("智能匹配", "书架按关键词匹配，在线保留书源返回的相关结果"),
    CONTAINS("模糊匹配", "书名或作者包含关键词"),
    EXACT("精确匹配", "完整书名或作者全名与关键词相同"),
    TITLE("仅书名", "只在书名中查找关键词"),
    AUTHOR("仅作者", "只在作者名中查找关键词");

    fun matches(keyword: String, title: String, author: String, online: Boolean = false): Boolean {
        val term = keyword.trim()
        if (term.isEmpty()) return false
        return when (this) {
            SMART -> online || title.contains(term, true) || author.contains(term, true)
            CONTAINS -> title.contains(term, true) || author.contains(term, true)
            EXACT -> title.trim().equals(term, true) || author.trim().equals(term, true)
            TITLE -> title.contains(term, true)
            AUTHOR -> author.contains(term, true)
        }
    }

    companion object {
        const val PREF = "mozhou_search_match"
        fun restore(saved: String?, precision: Boolean) =
            entries.firstOrNull { it.name == saved } ?: if (precision) CONTAINS else SMART
    }
}
