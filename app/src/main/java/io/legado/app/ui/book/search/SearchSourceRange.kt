package io.legado.app.ui.book.search

import io.legado.app.constant.AppPattern
import io.legado.app.data.entities.BookSourcePart

/** A search-session-only range, separate from AppConfig.searchScope and source enablement. */
internal object SearchSourceRange {
    const val ALL = ""
    private const val GROUP = "group:"
    private const val SOURCE = "source:"

    fun group(name: String) = GROUP + name
    fun source(url: String) = SOURCE + url

    private fun groups(source: BookSourcePart): List<String> =
        source.bookSourceGroup.orEmpty().split(AppPattern.splitGroupRegex)
            .map { it.trim() }.filter { it.isNotEmpty() }

    fun groupNames(sources: List<BookSourcePart>): List<String> =
        sources.flatMap(::groups).distinct().sorted()

    fun resolve(key: String, sources: List<BookSourcePart>): List<BookSourcePart> =
        when {
            key == ALL -> sources
            key.startsWith(SOURCE) ->
                sources.filter { it.bookSourceUrl == key.removePrefix(SOURCE) }
            key.startsWith(GROUP) ->
                sources.filter { key.removePrefix(GROUP) in groups(it) }
            else -> emptyList()
        }

    fun labelWithCount(key: String, sources: List<BookSourcePart>): String {
        val name = label(key, sources)
        return if (key == ALL || key.startsWith(GROUP)) "$name · ${resolve(key, sources).size}" else name
    }

    fun label(key: String, sources: List<BookSourcePart>): String =
        when {
            key == ALL -> "全部书源"
            key.startsWith(GROUP) -> key.removePrefix(GROUP)
            key.startsWith(SOURCE) -> resolve(key, sources).firstOrNull()?.bookSourceName
                ?: "指定书源（不可用）"
            else -> "书源不可用"
        }
}
