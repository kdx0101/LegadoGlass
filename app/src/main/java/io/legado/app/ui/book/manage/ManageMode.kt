package io.legado.app.ui.book.manage

import io.legado.app.data.entities.Book

internal enum class ManageMode { Browse, Select, Sort }

// Retain refreshed metadata and the slots of books added while the user was dragging.
internal fun mergeShelfOrder(latest: List<Book>, draft: List<Book>): List<Book> {
    val byUrl = latest.associateBy { it.bookUrl }
    val surviving = draft.mapNotNull { byUrl[it.bookUrl] }
    val moved = surviving.mapTo(hashSetOf()) { it.bookUrl }
    val order = surviving.iterator()
    return latest.map { if (it.bookUrl in moved) order.next() else it }
}
