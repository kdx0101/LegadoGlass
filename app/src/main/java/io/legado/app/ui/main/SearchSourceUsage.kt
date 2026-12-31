package io.legado.app.ui.main

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.ui.book.search.SearchSourceRange
import io.legado.app.utils.GSON

/** Search shortcuts only; never changes source enablement, grouping or order. */
internal class SearchSourceUsageStore(context: Context) {
    private val prefs = context.getSharedPreferences("lake_search_sources", Context.MODE_PRIVATE)

    var favorites by mutableStateOf(prefs.getStringSet("favorites", emptySet()).orEmpty().toSet())
        private set
    var recents by mutableStateOf(
        runCatching { GSON.fromJson(prefs.getString("recent", "[]"), Array<String>::class.java)?.toList() }
            .getOrNull().orEmpty().distinct().take(SearchSourceUsage.RECENT_LIMIT)
    )
        private set

    fun toggleFavorite(url: String) {
        favorites = if (url in favorites) favorites - url else favorites + url
        prefs.edit().putStringSet("favorites", favorites.toSet()).apply()
    }

    fun record(range: String, available: List<BookSourcePart>) {
        val updated = SearchSourceUsage.record(recents, range, available)
        if (updated == recents) return
        recents = updated
        prefs.edit().putString("recent", GSON.toJson(updated)).apply()
    }
}

internal object SearchSourceUsage {
    const val RECENT_LIMIT = 8

    fun record(previous: List<String>, range: String, available: List<BookSourcePart>): List<String> {
        val chosen = available.firstOrNull { SearchSourceRange.source(it.bookSourceUrl) == range }
            ?: return previous
        return (listOf(chosen.bookSourceUrl) + previous).distinct().take(RECENT_LIMIT)
    }

    data class Sections(
        val favorites: List<BookSourcePart>,
        val recents: List<BookSourcePart>,
        val others: List<BookSourcePart>
    )

    /** Use the eligible list from the current search, even when a remembered source is disabled. */
    fun sections(sources: List<BookSourcePart>, favoriteUrls: Set<String>, recentUrls: List<String>): Sections {
        val byUrl = sources.associateBy { it.bookSourceUrl }
        val pinned = sources.filter { it.bookSourceUrl in favoriteUrls }
        val recent = recentUrls.distinct().mapNotNull { byUrl[it] }.filterNot { it.bookSourceUrl in favoriteUrls }
        val shown = (pinned + recent).map { it.bookSourceUrl }.toSet()
        return Sections(pinned, recent, sources.filterNot { it.bookSourceUrl in shown })
    }
}
