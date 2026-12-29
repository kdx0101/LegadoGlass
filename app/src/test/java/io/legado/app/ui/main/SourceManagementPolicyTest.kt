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
}
