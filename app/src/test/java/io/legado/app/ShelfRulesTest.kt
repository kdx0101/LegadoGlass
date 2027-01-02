package io.legado.app

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.ui.main.*
import org.junit.Assert.*
import org.junit.Test

class ShelfRulesTest {
    @Test fun serializationLabelComesFromSourceRatherThanReadingProgress() {
        val ongoing = ShelfEntry(Book(kind = "都市,连载", totalChapterNum = 1), true)
        assertEquals("都市", ongoing.category)
        assertEquals("连载中", ongoing.serialLabel)
        assertEquals("已完结", ShelfEntry(Book(intro = "作品状态：已完本"), false).serialLabel)
        assertNull(ShelfEntry(Book(totalChapterNum = 1, latestChapterTitle = "大结局"), true).serialLabel)
    }

    @Test fun layoutAnchorKeepsTheSelectedColumnOnlyInTheVisibleRow() {
        assertEquals(7, shelfAnchor(5, 7, 5, 9))
        assertEquals(5, shelfAnchor(5, 3, 5, 9))
        assertEquals(5, shelfAnchor(5, 7, 1, 9))
        assertEquals(-1, shelfAnchor(0, 0, 3, 0))
        assertEquals(8, shelfAnchor(10, 12, 3, 9))
    }

    @Test fun explicitSelectionSurvivesLayoutSwitchAndFilteredOutSelectionFallsBack() {
        assertEquals(7, switchShelfAnchor(15, 7, 4, 2, 0, 3, false, false))
        assertEquals(4, switchShelfAnchor(15, -1, 4, 2, 3, 3, false, false))
        assertEquals(2, switchShelfAnchor(15, -1, -1, 2, null, 3, false, false))
        assertEquals(5, switchShelfAnchor(15, 7, 5, 2, 0, 3, true, false))
        assertEquals(-1, switchShelfAnchor(0, 7, 5, 2, 0, 3, false, false))
        assertEquals(3, switchShelfAnchor(5, 12, -1, 12, 3, 1, false, false))
    }

    @Test fun shelfActionsMatchBookTypeAndCompactBadgesRetainLimits() {
        assertTrue(entry().supportsDirectory)
        assertTrue(entry().supportsSourceChange)
        assertFalse(entry(type = BookType.audio).supportsDirectory)
        assertFalse(entry(type = BookType.audio).supportsSourceChange)
        assertFalse(entry(type = BookType.webFile).supportsSourceChange)
        assertTrue(entry(type = BookType.local).supportsDirectory)
        assertFalse(entry(type = BookType.local).supportsSourceChange)
        assertEquals("999+", shelfBadgeNumber(1000, true))
        assertEquals("999", shelfBadgeNumber(999, true))
        assertEquals("12345", shelfBadgeNumber(12345, false))
    }

    @Test fun recentBooksUseReadingTimeAndIgnoreUnopenedBooks() {
        fun recent(id: String, time: Long, read: Boolean = true) = ShelfEntry(
            Book(bookUrl = id, durChapterTime = time, totalChapterNum = 5), read)
        val books = listOf(recent("old",1), recent("first",3), recent("new",3), recent("unread",4,false))
        assertEquals(listOf("first","new","old"), books.recentReading("old").map { it.book.bookUrl })
        assertEquals("new", books.recentReading("new").first().book.bookUrl)
    }

    @Test fun lastChapterDoesNotImplyCompletedSerialization() {
        fun last(status: String) = ShelfEntry(Book(origin = "source", kind = status,
            durChapterIndex = 9, totalChapterNum = 10), true)
        assertEquals("已追至最新", last("连载中").endLabel)
        assertEquals("已读完", last("已完结").endLabel)
        assertNull(entry(marked = 10, recorded = true).endLabel)
    }

    @Test fun collapsedFilterDescribesSelectedCriteria() {
        assertEquals("全部", shelfFilterLabel(0))
        assertEquals("有更新", shelfFilterLabel(16))
        assertEquals("在读 +2", shelfFilterLabel(1 or 4 or 16))
    }

    private fun entry(group: Long = 0, added: Int = 0, marked: Int = 0,
                      type: Int = BookType.text, recorded: Boolean = false) = ShelfEntry(
        Book(name = "样书",origin = "source",bookUrl = "book",group = group,type = type,
            latestChapterTime = 20,durChapterTime = 10,lastCheckCount = added,
            totalChapterNum = 10,kind = "连载中"),recorded,marked
    )

    @Test fun unreadIsNotAnUpdate() {
        val old = entry()
        val fresh = entry(added = 2,recorded = true)
        val books = listOf(old,fresh)
        assertEquals(listOf(fresh),books.shelfFilter(16))
        assertEquals(books,books.shelfFilter(32))
        assertEquals(listOf(old),books.shelfFilter(2))
        assertEquals(listOf(fresh),books.shelfFilter(1 or 4 or 16 or 64))
        assertTrue(books.shelfFilter(2 or 16).isEmpty())
    }

    @Test fun markingDoesNotMoveReadingPosition() {
        val marked = entry(added = 3,marked = 10,recorded = true)
        assertEquals(1,marked.read)
        assertEquals(0,marked.unread)
        assertFalse(marked.hasUpdates)
        assertEquals(1,entry(added = 3,marked = 9).updateCount)
    }

    @Test fun groupsUseTheirOwnBitsAndIgnoreDeletedGroups() {
        val shared = entry(group = 3)
        val orphan = entry(group = 8)
        val books = listOf(shared,orphan)
        assertEquals(listOf(shared),books.inGroup(1,3))
        assertEquals(listOf(shared),books.inGroup(2,3))
        assertEquals(listOf(orphan),books.inGroup(0,3))
        assertEquals(books,books.inGroup(BookGroup.IdAll,3))
    }

    @Test fun smartGroupsSeparateErrorsAndUpdates() {
        val failed = entry(type = BookType.updateError)
        val fresh = entry(added = 2)
        val books = listOf(fresh,failed)
        assertEquals(listOf(failed),books.inGroup(BookGroup.IdError,0))
        assertEquals(listOf(fresh),books.inGroup(UPDATED_GROUP,0))
        assertEquals(listOf(failed),books.shelfFilter(48))
    }

    @Test fun shelfToolbarCollapsesOnlyAfterHeroScrolls() {
        assertFalse(shelfToolbarCompact(88, 88, 24, false))
        assertFalse(shelfToolbarCompact(64, 88, 24, true))
        assertTrue(shelfToolbarCompact(63, 88, 24, true))
        assertFalse(shelfToolbarCompact(null, 88, 24, false))
        assertTrue(shelfToolbarCompact(null, 88, 24, true))
    }

    @Test fun groupedShelfUsesThreeBookPagesAndRealMembership() {
        fun book(id: String, bits: Long) = ShelfEntry(Book(bookUrl = id, group = bits), false)
        val first = book("shared", 3L)
        val second = book("second", 2L)
        val orphan = book("orphan", 8L)
        val books = listOf(first, second, orphan)
        val groups = listOf(BookGroup(groupId = 1L, groupName = "甲"),
            BookGroup(groupId = 2L, groupName = "乙"), BookGroup(groupId = 4L, groupName = "空"))
        val result = groupedShelfSections(books, groups, 7L)
        assertEquals(listOf(1L, 2L, 0L), result.map { it.id })
        assertEquals(listOf(first), result[0].books)
        assertEquals(listOf(first, second), result[1].books)
        assertEquals(listOf(orphan), result[2].books)
        assertEquals(3, shelfLayoutColumns("grouped", 2, 1))
        assertEquals(0, groupedShelfPageCount(0))
        assertEquals(1, groupedShelfPageCount(3))
        assertEquals(2, groupedShelfPageCount(4))
        assertEquals(3, groupedShelfPageCount(7))
        assertEquals(2, groupedShelfPageIndex(6))
        assertEquals(6, groupedShelfPageStart(2))
    }

    @Test fun groupedSpinesAdaptDensityWithoutLosingBookAnchor() {
        assertEquals(3, groupedShelfColumns(false, 720))
        assertEquals(6, groupedShelfColumns(true, 320))
        assertEquals(7, groupedShelfColumns(true, 392))
        assertEquals(10, groupedShelfColumns(true, 720))
        assertEquals(2, groupedShelfPageCount(9, 7))
        assertEquals(1, groupedShelfPageIndex(8, 7))
        assertEquals(7, groupedShelfPageStart(1, 7))
        assertEquals(4, groupedPageAnchorIndex(4, 0, 7, 16))
        assertEquals(4, groupedPageAnchorIndex(4, 1, 3, 16))
        assertEquals(7, groupedPageAnchorIndex(4, 1, 7, 16))
        assertEquals(-1, groupedPageAnchorIndex(0, 0, 7, 0))
        assertEquals("墨\n舟\n𠮷", verticalSpineTitle("墨 舟𠮷"))
    }

    @Test fun groupedFolderOverviewHasTwoColumnsAndFourRealCovers() {
        assertEquals(2, groupedShelfGridColumns(2, true, 392))
        assertEquals(3, groupedShelfGridColumns(2, false, 392))
        assertEquals(3, groupedShelfGridColumns(0, true, 392))
        assertEquals(7, groupedShelfGridColumns(1, true, 392))
        val books = (0..5).map { ShelfEntry(Book(bookUrl = "book$it"), false) }
        assertEquals(books.take(4), groupedShelfFolderPreview(books))
        assertEquals(books.take(1), groupedShelfFolderPreview(books.take(1)))
        assertTrue(groupedShelfFolderPreview(emptyList()).isEmpty())
    }

    @Test fun listSwipePresetsKeepTwoDistinctActions() {
        assertEquals(listOf(ShelfSwipeAction.Pin, ShelfSwipeAction.Move), listSwipeActions(0))
        assertEquals(listOf(ShelfSwipeAction.Pin, ShelfSwipeAction.More), listSwipeActions(1))
        assertEquals(listOf(ShelfSwipeAction.Move, ShelfSwipeAction.More), listSwipeActions(2))
        assertEquals(listSwipeActions(0), listSwipeActions(99))
    }

    @Test fun physicalBindingStylesHaveDifferentDepthAndStableDefault() {
        assertEquals(PhysicalBookBinding.Hardcover, physicalBookBinding(0))
        assertEquals(PhysicalBookBinding.Paperback, physicalBookBinding(1))
        assertEquals(PhysicalBookBinding.InkClassic, physicalBookBinding(2))
        assertEquals(PhysicalBookBinding.Hardcover, physicalBookBinding(-1))
        assertEquals(PhysicalBookBinding.Hardcover, physicalBookBinding(3))
        assertTrue(physicalBookBinding(0).spine > physicalBookBinding(1).spine)
        assertTrue(physicalBookBinding(2).rise > physicalBookBinding(1).rise)
    }

    @Test fun physicalShelfMaterialPreferencePreservesDefault() {
        assertEquals(PhysicalShelfMaterial.Glass, physicalShelfMaterial(0))
        assertEquals(PhysicalShelfMaterial.Wood, physicalShelfMaterial(1))
        assertEquals(PhysicalShelfMaterial.Minimal, physicalShelfMaterial(2))
        assertEquals(PhysicalShelfMaterial.Glass, physicalShelfMaterial(-1))
        assertEquals(PhysicalShelfMaterial.Glass, physicalShelfMaterial(3))
    }

    @Test fun physicalShelfColumnsAndIncompleteRowsStayIndependent() {
        assertEquals(3, shelfLayoutColumns("physical", 2, 0))
        assertEquals(4, shelfLayoutColumns("physical", 0, 1))
        assertEquals(5, shelfLayoutColumns("grid", 2, 0))
        assertEquals(1, shelfLayoutColumns("list", 2, 1))
        assertEquals(2, physicalShelfFillers(4, 3))
        assertEquals(0, physicalShelfFillers(6, 3))
        assertEquals(0, physicalShelfFillers(0, 3))
        assertEquals(3, physicalShelfFillers(5, 4))
        for (size in 1..5) for (selected in 0 until size) {
            val offsets = (0 until size).map { recentVolumeOffset(it, selected, size) }
            assertEquals(size, offsets.distinct().size)
            assertEquals(0, offsets[selected])
            assertTrue(offsets.all { it in -2..2 })
        }
    }

    @Test fun carouselCoverFitsMeasuredRemainingHeight() {
        assertEquals(195.84f, carouselCoverWidth(384f, 400f, 1), .01f)
        assertEquals(100f, carouselCoverWidth(384f, 140f, 2), .01f)
        assertEquals(0f, carouselCoverWidth(384f, 0f, 2), .01f)
        assertTrue(carouselCoverWidth(320f, 180f, 2) * 7f / 5f <= 180.01f)
        assertTrue(carouselCoverWidth(384f, 400f, 0) < carouselCoverWidth(384f, 400f, 2))
    }

    @Test fun shelfSummaryAvoidsDuplicateCountsWithoutLosingHiddenSummaryCount() {
        assertEquals("全部", shelfAllFilterLabel(8, true))
        assertEquals("全部 8", shelfAllFilterLabel(8, false))
        assertEquals("全部 0", shelfAllFilterLabel(0, false))
        assertEquals(86, PRIMARY_DOCK_OCCUPIED)
    }

    @Test fun primaryDockRoutesExcludeSecondarySettings() {
        assertEquals(listOf("shelf", "discover", "settings"), primaryShelfRoutes(true))
        assertEquals(listOf("shelf", "settings"), primaryShelfRoutes(false))
        assertFalse("advancedSettings" in primaryShelfRoutes(true))
        assertFalse("networkTools" in primaryShelfRoutes(true))
    }
}
