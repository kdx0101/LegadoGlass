package io.legado.app

import io.legado.app.ui.browser.ReaderCommentSheetSize
import io.legado.app.ui.browser.ReaderCommentSheetSize.DragAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderCommentSheetSizeTest {
    @Test fun portraitReservesReadingContext() {
        assertEquals(520, ReaderCommentSheetSize.heightDp(800, false))
        assertEquals(656, ReaderCommentSheetSize.heightDp(800, false, expanded = true))
    }

    @Test fun landscapeRemainsFloating() {
        val compact = ReaderCommentSheetSize.heightDp(360, true)
        val expanded = ReaderCommentSheetSize.heightDp(360, true, expanded = true)
        assertTrue(compact in 250..300)
        assertTrue(expanded > compact && expanded <= 320)
    }

    @Test fun unavailableMetricsHaveSafeFallback() {
        assertEquals(312, ReaderCommentSheetSize.heightDp(0, false))
    }

    @Test fun twoDetentsNeverFillAnAvailableWindow() {
        for (height in 2..1200) {
            for (landscape in listOf(false, true)) {
                val compact = ReaderCommentSheetSize.heightDp(height, landscape)
                val expanded = ReaderCommentSheetSize.heightDp(height, landscape, expanded = true)
                assertTrue(compact in 1 until height)
                assertTrue(expanded in compact until height)
            }
        }
    }

    @Test fun verticalGesturesStepThroughBothDetentsBeforeClosing() {
        assertEquals(DragAction.EXPAND, ReaderCommentSheetSize.dragAction(false, -56f))
        assertEquals(DragAction.NONE, ReaderCommentSheetSize.dragAction(true, -56f))
        assertEquals(DragAction.COLLAPSE, ReaderCommentSheetSize.dragAction(true, 56f))
        assertEquals(DragAction.CLOSE, ReaderCommentSheetSize.dragAction(false, 56f))
        assertEquals(DragAction.NONE, ReaderCommentSheetSize.dragAction(false, 20f))
        assertEquals(DragAction.NONE, ReaderCommentSheetSize.dragAction(true, -20f))
    }
}
