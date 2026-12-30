package io.legado.app.ui.main

import org.junit.Assert.*
import org.junit.Test

class InkSchemeTest {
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
