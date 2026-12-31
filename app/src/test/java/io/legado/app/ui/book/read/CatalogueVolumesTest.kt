package io.legado.app.ui.book.read

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogueVolumesTest {
    private data class Row(val key: String, val header: Boolean = false)
    private val source = listOf(Row("序"), Row("第一卷", true), Row("甲"), Row("乙"),
        Row("第二卷", true), Row("丙"), Row("丁"))
    private val groups = groupCatalogue(source) { it.header }

    private fun rows(expanded: Set<String>, reverse: Boolean = false, query: String = "") =
        catalogueRows(groups, expanded, reverse, query.isNotEmpty(), { it.key }) { query in it.key }.map { it.key }

    @Test fun collapsePreservesHeadersAndUngroupedChapters() {
        assertEquals(listOf("序", "第一卷", "第二卷", "丙", "丁"), rows(setOf("第二卷")))
        assertEquals(listOf("序", "第一卷", "第二卷"), rows(emptySet()))
    }

    @Test fun reverseKeepsVolumeHeaderBeforeItsChildren() {
        assertEquals(listOf("第二卷", "丁", "丙", "第一卷", "乙", "甲", "序"),
            rows(setOf("第一卷", "第二卷"), reverse = true))
    }

    @Test fun searchingFindsHiddenChapterWithoutExpandingTheVolume() {
        assertEquals(listOf("甲"), rows(emptySet(), query = "甲"))
        assertEquals(listOf("第二卷"), rows(emptySet(), query = "第二卷"))
        assertEquals(source.map { it.key }, rows(setOf("第一卷", "第二卷")))
    }

    @Test fun ungroupedAndAdjacentVolumeHeadersAreSupported() {
        val adjacent = listOf(Row("A", true), Row("B", true), Row("C"))
        assertEquals(listOf("A", "B", "C"), catalogueRows(
            groupCatalogue(adjacent) { it.header }, setOf("B"), false, false, { it.key }) { true }.map { it.key })
        val flat = listOf(Row("A"), Row("B"))
        assertEquals(listOf("A", "B"), catalogueRows(
            groupCatalogue(flat) { it.header }, emptySet(), false, false, { it.key }) { true }.map { it.key })
    }
}
