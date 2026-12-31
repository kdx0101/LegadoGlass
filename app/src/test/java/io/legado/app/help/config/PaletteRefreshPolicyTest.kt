package io.legado.app.help.config

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteRefreshPolicyTest {
    private val day = ReadingColorPeriod.DAY
    private val night = ReadingColorPeriod.NIGHT

    @Test fun onlyCurrentColorsRefreshReader() {
        assertTrue(paletteRefreshRequired(day, day))
        assertFalse(paletteRefreshRequired(night, day))
        assertFalse(paletteRefreshRequired(day, night))
        assertTrue(paletteRefreshRequired(ReadingColorPeriod.E_INK, ReadingColorPeriod.E_INK))
    }

    @Test fun sharedLayoutChangesRefreshEvenWhenEditedPeriodIsInactive() {
        val shared = Any()
        assertTrue(paletteRefreshRequired(night, day, shared, shared))
    }

    @Test fun valueEqualIndependentLayoutsDoNotRefreshCurrentReader() {
        data class Layout(val size: Int)
        val live = Layout(20)
        val edited = live.copy()
        assertFalse(paletteRefreshRequired(night, day, edited, live))
    }
}
