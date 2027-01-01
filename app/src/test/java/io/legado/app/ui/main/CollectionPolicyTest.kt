package io.legado.app.ui.main

import io.legado.app.data.entities.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionPolicyTest {
    private val marks = listOf(
        Bookmark(time = 1, bookName = "同名", bookAuthor = "甲", chapterName = "第一章"),
        Bookmark(time = 3, bookName = "另一本", bookAuthor = "甲", bookText = "摘录", content = "书摘"),
        Bookmark(time = 2, bookName = "同名", bookAuthor = "乙", content = "笔记")
    )

    @Test fun filtersAndOrdersBySavedTime() {
        assertEquals(listOf(3L, 2L, 1L), collectionRows(marks, false, "", null).map { it.time })
        assertEquals(listOf(3L, 2L), collectionRows(marks, true, "", null).map { it.time })
        assertEquals(listOf(2L), collectionRows(marks, false, "", "同名" to "乙").map { it.time })
        assertEquals(listOf(3L), collectionRows(marks, true, "摘录", null).map { it.time })
        assertEquals(emptyList<Bookmark>(), collectionRows(marks, true, "", "同名" to "甲"))
    }

    @Test fun clearingNoteKeepsSavedExcerpt() {
        assertEquals("", collectionEditedNote(marks[0], ""))
        assertEquals("书摘", collectionEditedNote(marks[1], ""))
        assertEquals("书摘", collectionEditedNote(marks[2], ""))
        assertEquals("新笔记", collectionEditedNote(marks[1], "新笔记"))
    }
}
