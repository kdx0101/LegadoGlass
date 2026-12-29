package io.legado.app

import io.legado.app.ui.browser.ReaderCommentSheetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderCommentSheetSizeTest {
    @Test fun portraitReservesReadingContext() {
        assertEquals(520, ReaderCommentSheetSize.heightDp(800, false))
    }

    @Test fun landscapeRemainsFloating() {
        val height = ReaderCommentSheetSize.heightDp(360, true)
        assertTrue(height in 250..300)
    }

    @Test fun unavailableMetricsHaveSafeFallback() {
        assertEquals(312, ReaderCommentSheetSize.heightDp(0, false))
    }
}
