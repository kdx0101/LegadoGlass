package io.legado.app.ui.book.read

/** Keep a volume header before its children even in descending catalogue order. */
internal data class CatalogueVolume<T>(val header: T?, val chapters: List<T>)

internal fun <T> groupCatalogue(rows: List<T>, isVolume: (T) -> Boolean): List<CatalogueVolume<T>> {
    val groups = mutableListOf<CatalogueVolume<T>>()
    var header: T? = null
    var children = mutableListOf<T>()
    fun finish() {
        if (header != null || children.isNotEmpty()) groups += CatalogueVolume(header, children)
    }
    for (row in rows) {
        if (isVolume(row)) {
            finish()
            header = row
            children = mutableListOf()
        } else children += row
    }
    finish()
    return groups
}

internal fun <T> catalogueRows(
    groups: List<CatalogueVolume<T>>,
    expanded: Set<String>,
    reverse: Boolean,
    searching: Boolean,
    key: (T) -> String,
    matches: (T) -> Boolean
): List<T> = buildList {
    val ordered = if (reverse) groups.asReversed() else groups
    for (group in ordered) {
        val header = group.header
        if (header != null && (!searching || matches(header))) add(header)
        if (header == null || searching || key(header) in expanded) {
            val chapters = if (reverse) group.chapters.asReversed() else group.chapters
            addAll(if (searching) chapters.filter(matches) else chapters)
        }
    }
}
