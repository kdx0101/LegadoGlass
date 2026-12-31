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

    @Test fun enteringLinkedModeKeepsVisibleIndependentThemeAndOtherSavedSlot() {
        val initial = ReadingThemeChoice(0, "custom", "JADE", "MOON")
        assertEquals(ReadingThemeChoice(2, "custom", "custom", "MOON"),
            switchReadingThemeMode(initial, 2, ReadingColorPeriod.DAY, "BAMBOO", "RAIN"))
        assertEquals(ReadingThemeChoice(2, "custom", "JADE", "custom"),
            switchReadingThemeMode(initial, 2, ReadingColorPeriod.NIGHT, "BAMBOO", "RAIN"))
    }

    @Test fun enteringLinkedModeAdoptsBothFollowAppSelections() {
        val initial = ReadingThemeChoice(1, "custom", "JADE", "MOON")
        assertEquals(ReadingThemeChoice(2, "custom", "BAMBOO", "RAIN"),
            switchReadingThemeMode(initial, 2, ReadingColorPeriod.DAY, "BAMBOO", "RAIN"))
        assertEquals(ReadingThemeChoice(2, "custom", "BAMBOO", "RAIN"),
            switchReadingThemeMode(initial, 2, ReadingColorPeriod.NIGHT, "BAMBOO", "RAIN"))
    }

    @Test fun enteringIndependentModeKeepsVisibleLinkedOrAppTheme() {
        val linked = ReadingThemeChoice(2, "custom", "JADE", "MOON")
        assertEquals(ReadingThemeChoice(0, "MOON", "JADE", "MOON"),
            switchReadingThemeMode(linked, 0, ReadingColorPeriod.NIGHT, "BAMBOO", "RAIN"))
        val following = linked.copy(mode = 1)
        assertEquals(ReadingThemeChoice(0, "BAMBOO", "JADE", "MOON"),
            switchReadingThemeMode(following, 0, ReadingColorPeriod.DAY, "BAMBOO", "RAIN"))
    }

    @Test fun originalLayoutRemainsSelectedWhenSwitchingModes() {
        val original = ReadingThemeChoice(0, "", "JADE", "MOON")
        val linked = switchReadingThemeMode(original, 2, ReadingColorPeriod.DAY, "BAMBOO", "RAIN")
        assertEquals(ReadingThemeChoice(2, "", "", "MOON"), linked)
        assertEquals(ReadingThemeChoice(0, "", "", "MOON"),
            switchReadingThemeMode(linked, 0, ReadingColorPeriod.DAY, "BAMBOO", "RAIN"))
    }

    @Test fun followingTheAppRetainsStoredChoicesAndSameModeIsNoOp() {
        val linked = ReadingThemeChoice(2, "custom", "JADE", "MOON")
        assertEquals(linked.copy(mode = 1),
            switchReadingThemeMode(linked, 1, ReadingColorPeriod.DAY, "BAMBOO", "RAIN"))
        assertEquals(linked,
            switchReadingThemeMode(linked, 2, ReadingColorPeriod.DAY, "BAMBOO", "RAIN"))
    }
}
