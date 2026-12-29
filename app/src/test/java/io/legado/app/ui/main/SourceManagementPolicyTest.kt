package io.legado.app.ui.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceManagementPolicyTest {
    @Test fun groupTokensAreExactAndNormalized() {
        assertEquals(listOf("小说", "小说2", "发现"), sourceGroupNames(" 小说，小说2;发现；小说 "))
        assertEquals(listOf("小说2", "发现"), replaceSourceGroup("小说2;发现", "小说", "新名称"))
        assertEquals(listOf("新名称", "小说2"), replaceSourceGroup("小说,小说2", "小说", "新名称"))
    }

    @Test fun removingGroupNeverDeletesOtherLabels() {
        assertEquals(listOf("小说2", "发现"), replaceSourceGroup("小说,小说2,发现", "小说", null))
        assertEquals(emptyList<String>(), replaceSourceGroup("小说", "小说", null))
        assertEquals(listOf("小说", "发现"), replaceSourceGroup("小说", null, "发现"))
        assertEquals(listOf("小说"), replaceSourceGroup("小说", null, "小说"))
        assertFalse(validSourceGroupName("A，B"))
        assertFalse(validSourceGroupName("  "))
        assertTrue(validSourceGroupName("我的小说"))
    }

    @Test fun selectionIntervalOnlyUsesVisibleRows() {
        val rows = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("b", "c", "d"), selectedSourceInterval(rows, setOf("b", "d", "hidden")))
        assertEquals(emptyList<String>(), selectedSourceInterval(rows, setOf("c", "hidden")))
    }

    @Test fun batchReorderPreservesRelativeOrderAndIgnoresMissingKeys() {
        val rows = listOf("a", "b", "c", "d")
        val selected = setOf("d", "b", "missing")
        assertEquals(listOf("b", "d", "a", "c"), moveSelectedSources(rows, selected, true))
        assertEquals(listOf("a", "c", "b", "d"), moveSelectedSources(rows, selected, false))
    }
    private fun row(id: String, enabled: Boolean = true, login: Boolean = false,
        group: String? = null, rule: Boolean = false, explore: Boolean = false,
        latency: Long = 10, updated: Long = 0, weight: Int = 0) =
        SourceRow(id, id, enabled, latency, group, login, rule, explore, updated, weight)

    @Test fun sourceFiltersOnlyMatchTheirOwnCondition() {
        val rows = listOf(row("a", login = true, group = "小说", rule = true, explore = true),
            row("b", rule = true, explore = false), row("c", explore = true))
        assertEquals(listOf("b", "c"), rows.filter(SourceListFilter.Ungrouped::matches).map { it.url })
        assertEquals(listOf("a"), rows.filter(SourceListFilter.Login::matches).map { it.url })
        assertEquals(listOf("a"), rows.filter(SourceListFilter.ExploreOn::matches).map { it.url })
        assertEquals(listOf("b"), rows.filter(SourceListFilter.ExploreOff::matches).map { it.url })
    }

    @Test fun displaySortingDoesNotMutateOriginalOrder() {
        val rows = listOf(row("b", latency = 20, updated = 100, weight = 3),
            row("a", latency = 4, updated = 200, weight = 2), row("c", latency = 10, weight = 1))
        fun sorted(mode: SourceListSort, reverse: Boolean = false) =
            sortSourceRows(rows, mode, reverse).map { it.url }
        assertEquals(listOf("b", "a", "c"), sorted(SourceListSort.Manual))
        assertEquals(listOf("a", "b", "c"), sorted(SourceListSort.Url))
        assertEquals(listOf("a", "c", "b"), sorted(SourceListSort.Respond))
        assertEquals(listOf("b", "c", "a"), sorted(SourceListSort.Respond, true))
        assertEquals(listOf("a", "b", "c"), sorted(SourceListSort.Update, true))
        assertEquals(listOf("c", "a", "b"), sorted(SourceListSort.Weight))
        assertEquals(listOf("b", "a", "c"), rows.map { it.url })
    }
}
