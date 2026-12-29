package io.legado.app.ui.browser

internal object ReaderCommentSheetSize {
    /** Reserve visible reader context in portrait and short landscape windows alike. */
    fun heightDp(availableDp: Int, landscape: Boolean): Int {
        val available = availableDp.takeIf { it > 0 } ?: 480
        return (available * if (landscape) .78f else .65f).toInt().coerceAtLeast(1)
    }
}
