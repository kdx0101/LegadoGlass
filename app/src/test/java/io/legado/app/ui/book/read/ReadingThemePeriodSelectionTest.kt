package io.legado.app.ui.book.read

import io.legado.app.help.config.ReadingColorPeriod
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingThemePeriodSelectionTest {
    @Test fun inactiveNightSlotCanBeEditedWithoutChangingDayOrIndependentSelection() {
        val picked = chooseReadingTheme(2, ReadingColorPeriod.NIGHT, "RAIN", "custom", "JADE", "MOON")
        assertEquals(ReadingThemeChoice(2, "custom", "JADE", "RAIN"), picked)
        assertEquals("JADE", readingSelection(picked.mode, false, picked.single, picked.day, picked.night, ""))
        assertEquals("RAIN", readingSelection(picked.mode, true, picked.single, picked.day, picked.night, ""))
    }

    @Test fun inactiveDaySlotCanChooseOriginalWithoutChangingNight() {
        val picked = chooseReadingTheme(2, ReadingColorPeriod.DAY, "", "custom", "JADE", "MOON")
        assertEquals(ReadingThemeChoice(2, "custom", "", "MOON"), picked)
        assertEquals("", readingSelection(picked.mode, false, picked.single, picked.day, picked.night, ""))
        assertEquals("MOON", readingSelection(picked.mode, true, picked.single, picked.day, picked.night, ""))
    }

    @Test fun explicitChoiceInFollowAppAndIndependentModesKeepsSavedLinkedSlots() {
        listOf(0, 1).forEach { mode ->
            val picked = chooseReadingTheme(mode, ReadingColorPeriod.NIGHT, "RAIN", "custom", "JADE", "MOON")
            assertEquals(ReadingThemeChoice(0, "RAIN", "JADE", "MOON"), picked)
        }
    }
}
