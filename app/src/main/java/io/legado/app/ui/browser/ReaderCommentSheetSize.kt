package io.legado.app.ui.browser

internal object ReaderCommentSheetSize {
    enum class DragAction { EXPAND, COLLAPSE, CLOSE, NONE }

    /** Both detents retain visible reader context in portrait and landscape. */
    fun heightDp(availableDp: Int, landscape: Boolean, expanded: Boolean = false): Int {
        val available = availableDp.takeIf { it > 0 } ?: 480
        val fraction = when {
            landscape && expanded -> .88f
            landscape -> .78f
            expanded -> .82f
            else -> .65f
        }
        return (available * fraction).toInt().coerceIn(1, (available - 1).coerceAtLeast(1))
    }

    /** Only a vertical swipe on the grip changes detents; WebView gestures remain independent. */
    fun dragAction(expanded: Boolean, deltaDp: Float): DragAction = when {
        deltaDp <= -48f && !expanded -> DragAction.EXPAND
        deltaDp >= 48f && expanded -> DragAction.COLLAPSE
        deltaDp >= 48f -> DragAction.CLOSE
        else -> DragAction.NONE
    }
}
