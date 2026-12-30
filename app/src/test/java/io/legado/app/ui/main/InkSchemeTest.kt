package io.legado.app.ui.main

import org.junit.Assert.*
import org.junit.Test

class InkSchemeTest {
    @Test fun glassSliderUsesFullRangeWithoutLosingContrast() {
        for (live in listOf(false, true)) for (nav in listOf(false, true)) {
            val values = (0..40).map { glassTintAlpha(it, live, nav) }
            assertTrue(values.zipWithNext().all { (a, b) -> a > b })
            assertEquals(if (live && !nav) .76f else .94f, values[10], .0001f)
            assertEquals(if (nav) .93f else .66f, values.last(), .0001f)
        }
    }

    @Test fun contrastSurvivesExtremeCustomColors() {
        for (scene in Scene.values()) for (dark in listOf(true, false)) {
            for (tint in listOf(null, 0, 0xffffff, 0xffff00, 0x0000ff, 0xff00ff, 0x777777)) {
                val colors = InkStyle(scene, color = tint).scheme(dark)
                for (surface in listOf(colors.paper, colors.glass)) {
                    assertTrue(contrast(colors.accent, surface) >= 4.5)
                    assertTrue(contrast(colors.ink, surface) >= 7)
                }
            }
        }
    }

    @Test fun clockSwitchesAtExactMinute() {
        assertTrue(scheduledNight(419, 420, 1140))
        assertFalse(scheduledNight(420, 420, 1140))
        assertFalse(scheduledNight(1139, 420, 1140))
        assertTrue(scheduledNight(1140, 420, 1140))
        assertTrue(scheduledNight(0, 420, 1140))
    }

    @Test fun reversedScheduleHandlesNightShift() {
        assertFalse(scheduledNight(0, 1140, 420))
        assertTrue(scheduledNight(420, 1140, 420))
        assertFalse(scheduledNight(1140, 1140, 420))
    }
}
