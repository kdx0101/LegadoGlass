package io.legado.app.ui.main

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class SourcePickerPositionTest {
    private val position = SourcePickerPosition(2)
    private val window = IntSize(360, 700)

    @Test fun anchorsToMeasuredBottom() {
        assertEquals(IntOffset(14, 122), position.calculatePosition(
            IntRect(14, 72, 190, 120), window, LayoutDirection.Ltr, IntSize(310, 360)
        ))
    }

    @Test fun opensAboveWhenSpaceBelowIsInsufficient() {
        assertEquals(IntOffset(14, 258), position.calculatePosition(
            IntRect(14, 620, 190, 668), window, LayoutDirection.Ltr, IntSize(310, 360)
        ))
    }

    @Test fun clampsToSmallWindow() {
        assertEquals(IntOffset(10, 20), position.calculatePosition(
            IntRect(30, 30, 160, 78), IntSize(320, 200), LayoutDirection.Ltr, IntSize(310, 180)
        ))
    }

    @Test fun alignsToTrailingEdgeInRtl() {
        assertEquals(IntOffset(40, 122), position.calculatePosition(
            IntRect(170, 72, 350, 120), window, LayoutDirection.Rtl, IntSize(310, 360)
        ))
    }
}
