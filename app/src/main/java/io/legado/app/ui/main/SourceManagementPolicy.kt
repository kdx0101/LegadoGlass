package io.legado.app.ui.main

import io.legado.app.utils.cnCompare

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

internal enum class SourceListSort(val label: String) {
    Manual("手动顺序"), Name("名称"), Url("网址"), Update("更新时间"),
    Respond("响应速度"), Weight("权重"), Enabled("启用状态")
}

internal enum class SourceListFilter(val label: String) {
    All("全部书源"), Ungrouped("未分组"), Login("需要登录"),
    ExploreOn("发现已开启"), ExploreOff("发现已关闭");

    fun matches(row: SourceRow): Boolean = when (this) {
        All -> true
        Ungrouped -> sourceGroupNames(row.group).let { it.isEmpty() || it == listOf("未分组") }
        Login -> row.login
        ExploreOn -> row.hasRules && row.explore
        ExploreOff -> row.hasRules && !row.explore
    }
}

/** Display ordering never rewrites the stored source priority. Drag mode is explicit. */
internal fun sortSourceRows(rows: List<SourceRow>, sort: SourceListSort, reverse: Boolean): List<SourceRow> {
    val ordered = when (sort) {
        SourceListSort.Manual -> rows
        SourceListSort.Name -> rows.sortedWith { a, b -> a.title.cnCompare(b.title) }
        SourceListSort.Url -> rows.sortedBy { it.url }
        SourceListSort.Update -> rows.sortedBy { it.updated }
        SourceListSort.Respond -> rows.sortedBy { it.latency }
        SourceListSort.Weight -> rows.sortedBy { it.weight }
        SourceListSort.Enabled -> rows.sortedWith { a, b ->
            a.enabled.compareTo(b.enabled).takeIf { it != 0 } ?: a.title.cnCompare(b.title)
        }
    }
    return if (reverse) ordered.reversed() else ordered
}
