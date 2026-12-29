package io.legado.app.ui.main

private val sourceGroupSeparator = Regex("[,;，；]")

/** Group names are exact tokens, never substring matches. */
internal fun sourceGroupNames(raw: String?): List<String> =
    raw.orEmpty().split(sourceGroupSeparator).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

internal fun validSourceGroupName(name: String): Boolean =
    name.isNotBlank() && !sourceGroupSeparator.containsMatchIn(name)

/** Null old = add, null new = remove. Renaming only affects actual members. */
internal fun replaceSourceGroup(raw: String?, old: String?, new: String?): List<String> {
    val groups = sourceGroupNames(raw)
    if (old != null && old !in groups) return groups
    return if (old == null) (groups + listOfNotNull(new)).distinct()
    else groups.flatMap { if (it == old) listOfNotNull(new) else listOf(it) }.distinct()
}

internal fun selectedSourceInterval(visible: List<String>, selected: Set<String>): List<String> {
    val first = visible.indexOfFirst { it in selected }
    val last = visible.indexOfLast { it in selected }
    return if (first >= 0 && last > first) visible.subList(first, last + 1) else emptyList()
}

internal fun moveSelectedSources(all: List<String>, selected: Set<String>, toTop: Boolean): List<String> {
    val chosen = all.filter { it in selected }
    val other = all.filterNot { it in selected }
    return if (toTop) chosen + other else other + chosen
}
