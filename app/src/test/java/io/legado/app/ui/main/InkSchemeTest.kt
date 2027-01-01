package io.legado.app.ui.main

import org.junit.Assert.*
import org.junit.Test

class InkSchemeTest {
    @Test fun resetAppearanceRespectsSelectedPeriod() {
        val day = InkStyle(Scene.BAMBOO, color = 0xff004466.toInt(), photo = "day-photo", strength = 20)
        val night = InkStyle(Scene.RAIN, color = 0xffcc8899.toInt(), photo = "night-photo", material = GlassMaterial.CLEAR)
        val dayOnly = resetAppearanceStyles(AppearanceResetScope.DAY, day, night)
        assertEquals(InkStyle(Scene.JADE), dayOnly.first)
        assertSame(night, dayOnly.second)
        val nightOnly = resetAppearanceStyles(AppearanceResetScope.NIGHT, day, night)
        assertSame(day, nightOnly.first)
        assertEquals(InkStyle(Scene.MOON), nightOnly.second)
        assertEquals(InkStyle(Scene.JADE) to InkStyle(Scene.MOON),
            resetAppearanceStyles(AppearanceResetScope.BOTH, day, night))
    }

    @Test fun resetGlassKeepsSelectedThemeBackgroundAndColor() {
        for (scene in Scene.entries) {
            val custom = InkStyle(scene, color = 0xff687a9b.toInt(), photo = "user-photo",
                strength = 37, transparency = 35, blur = 160, radius = 52,
                shadow = 20, material = GlassMaterial.CLEAR)
            val expected = InkStyle(scene, color = custom.color, photo = custom.photo, strength = custom.strength)
            assertEquals(expected, custom.resetGlass())
            assertEquals(expected, expected.resetGlass())
        }
    }

    @Test fun appearanceEditorIsIndependentOfAutomaticRuntimePeriod() {
        for (mode in listOf(null, "0", "1", "2", "4")) {
            assertTrue(appearanceAllowsPeriodSelection(mode))
            assertTrue(appearanceEditingNight(mode, false, true))
            assertFalse(appearanceEditingNight(mode, true, false))
        }
        for (mode in listOf("3")) {
            assertFalse(appearanceAllowsPeriodSelection(mode))
            assertFalse(appearanceEditingNight(mode, false, true))
            assertTrue(appearanceEditingNight(mode, true, false))
        }
    }

    @Test fun pairedAppearanceKeepsSeparatePeriodStylesAndPhotoReferences() {
        val light = InkStyle(Scene.JADE, photo = "day", strength = 45)
        val dark = InkStyle(Scene.MOON, photo = "night", material = GlassMaterial.CLEAR)
        val pair = AppearanceThemePair(light, dark)
        assertSame(light, pair.style(false))
        assertSame(dark, pair.style(true))
        assertEquals(listOf("day", "night"), pair.photos)
        assertEquals(light, pair.copy(night = dark.resetGlass()).day)
    }

    @Test fun glassSliderUsesFullRangeWithoutLosingHierarchy() {
        for (live in listOf(false, true)) for (surface in GlassSurface.entries) for (material in GlassMaterial.entries) {
            val values = (0..40).map { glassTintAlpha(it, live, surface, material) }
            assertTrue(values.zipWithNext().all { (a, b) -> a > b })
            assertEquals(1f, values.first(), .0001f)
            assertTrue(values.last() >= .72f)
        }
        for (level in 1..40) {
            assertTrue(glassTintAlpha(level, true, GlassSurface.DOCK, GlassMaterial.CLEAR) <
                glassTintAlpha(level, true, GlassSurface.DOCK, GlassMaterial.SOFT))
            assertEquals(glassTintAlpha(level, true, GlassSurface.CARD, GlassMaterial.CLEAR),
                glassTintAlpha(level, true, GlassSurface.CARD, GlassMaterial.SOFT), .0001f)
        }
    }

    @Test fun glassMaterialDefaultsAndFallbackAreStable() {
        assertEquals(GlassMaterial.SOFT, GlassMaterial.fromName(""))
        assertEquals(GlassMaterial.SOFT, GlassMaterial.fromName("future"))
        assertEquals(GlassMaterial.CLEAR, GlassMaterial.fromName("CLEAR"))
        assertEquals(GlassMaterial.CLEAR, InkStyle(Scene.JADE, material = GlassMaterial.CLEAR).copy(radius = 120).material)
        assertEquals(0f, glassBlurDp(GlassMaterial.CLEAR, GlassSurface.CARD), .0001f)
    }

    @Test fun selectedDockAccentStaysReadableOverExtremeCovers() {
        for (scene in Scene.entries) for (dark in listOf(false, true)) {
            for (material in GlassMaterial.entries) for (custom in listOf(null, 0xffffff, 0, 0xff00ff)) {
                val style = InkStyle(scene, color = custom, transparency = 40, material = material)
                val scheme = style.scheme(dark)
                val tint = glassSurfaceTint(scheme, dark, GlassSurface.DOCK)
                val alpha = glassTintAlpha(style.transparency, true, GlassSurface.DOCK, material) - .025f
                val accent = glassAccent(style, dark, true, GlassSurface.DOCK)
                for (underlay in listOf(-1, -0x1000000)) {
                    assertTrue(contrast(accent, mixInk(underlay, tint, alpha)) >= 4.5)
                }
            }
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
