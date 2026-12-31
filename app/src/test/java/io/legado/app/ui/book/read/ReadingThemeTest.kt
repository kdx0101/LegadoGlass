package io.legado.app.ui.book.read

import com.google.gson.Gson
import io.legado.app.help.config.ReadBookConfig.Config
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.ui.main.Scene
import io.legado.app.ui.main.contrast
import org.junit.Assert.*
import org.junit.Test

class ReadingThemeTest {
    @Test fun selectionModesKeepOriginalAndDayNightIndependent() {
        fun selected(mode: Int, dark: Boolean, original: String = "custom") =
            readingSelection(mode, dark, original, "JADE", "MOON", "RAIN")
        assertEquals("", selected(0, false, ""))
        assertEquals("custom", selected(0, true))
        assertEquals("RAIN", selected(1, true))
        assertEquals("JADE", selected(2, false))
        assertEquals("MOON", selected(2, true))
    }

    @Test fun everyPresetHasReadableInkAndDialogue() {
        assertEquals(6, Scene.entries.size)
        Scene.entries.forEach { scene ->
            val preset = ReadingPreset.builtIn(scene)
            val theme = sceneColor(scene)
            val scheme = LetteringScheme.decode(preset.config.letteringDay, theme.ink, IntArray(6))
            assertEquals(theme.ink, scheme.colors(0, IntArray(6)).single())
            assertEquals(preset.config.letteringDay, preset.config.letteringNight)
            assertTrue(contrast(theme.ink, theme.paper) >= 7)
            val dialogue = preset.highlights.first()
            assertTrue(dialogue.mode != 0)
            dialogue.custom.forEach { color ->
                assertTrue(scene.name, contrast(color, theme.paper) >= 4.5)
            }
        }
    }

    @Test fun legacySharedBackgroundEffectsBecomeIndependentWithoutChangingColors() {
        val gson = Gson()
        val old = gson.fromJson(
            """{"inkBlur":4,"inkBrightness":110,"inkMask":12,"bgAlpha":80,"bgType":2,"bgStr":"day.jpg","bgTypeNight":2,"bgStrNight":"night.jpg"}""",
            Config::class.java
        )
        val original = old.backgroundEffects(false)
        assertEquals(original, old.backgroundEffects(true))
        old.initializeNightBackgroundEffects()
        old.setBackgroundEffects(false, Config.BackgroundEffects(0, 120, 0, 95))
        assertEquals(original, old.backgroundEffects(true))
        assertEquals("day.jpg", old.bgStr)
        assertEquals("night.jpg", old.bgStrNight)
        old.setBackgroundEffects(true, Config.BackgroundEffects(12, 65, 35, 55))
        old.initializeNightBackgroundEffects()
        val restored = gson.fromJson(gson.toJson(old), Config::class.java)
        assertEquals(Config.BackgroundEffects(0, 120, 0, 95), restored.backgroundEffects(false))
        assertEquals(Config.BackgroundEffects(12, 65, 35, 55), restored.backgroundEffects(true))
        assertEquals("day.jpg", restored.bgStr)
        assertEquals("night.jpg", restored.bgStrNight)
    }

    @Test fun samePresetKeepsBothBackgroundsAndLetteringWhenCopied() {
        val preset = ReadingPreset.builtIn(Scene.JADE)
        preset.config.bgType = 2
        preset.config.bgStr = "sun.jpg"
        preset.config.bgTypeNight = 2
        preset.config.bgStrNight = "moon.jpg"
        preset.config.letteringDay = "day lettering"
        preset.config.letteringNight = "night lettering"
        val copy = preset.duplicate("副本").config
        assertEquals("sun.jpg", copy.bgStr)
        assertEquals("moon.jpg", copy.bgStrNight)
        assertEquals("day lettering", copy.letteringDay)
        assertEquals("night lettering", copy.letteringNight)
        copy.bgStrNight = "new-night.jpg"
        assertEquals("moon.jpg", preset.config.bgStrNight)
    }

    @Test fun explicitPaletteEditsKeepOtherPeriodsAndLayoutUnchanged() {
        val day = ReadingColorPeriod.DAY
        val night = ReadingColorPeriod.NIGHT
        val eink = ReadingColorPeriod.E_INK
        val config = Config(textSize = 26, bgStr = "#EEEEEE", bgStrNight = "#101010",
            bgStrEInk = "#FFFFFF", letteringDay = "day", letteringNight = "night",
            letteringEInk = "eink")
        config.initializeNightBackgroundEffects()
        val dayEffects = config.paletteEffects(day)
        config.setCurBg(2, "moon.jpg", night)
        config.setLettering(night, "night changed")
        config.setCurStatusIconDark(true, night)
        config.setPaletteEffects(night, Config.BackgroundEffects(12, 80, 30, 70))
        val updated = Gson().fromJson(Gson().toJson(config), Config::class.java)
        assertEquals("#EEEEEE", updated.curBgStr(day))
        assertEquals(0, updated.curBgType(day))
        assertEquals("moon.jpg", updated.curBgStr(night))
        assertEquals(2, updated.curBgType(night))
        assertEquals("#FFFFFF", updated.curBgStr(eink))
        assertEquals("day", updated.lettering(day))
        assertEquals("night changed", updated.lettering(night))
        assertEquals("eink", updated.lettering(eink))
        assertTrue(updated.curStatusIconDark(night))
        assertEquals(dayEffects, updated.paletteEffects(day))
        assertEquals(Config.BackgroundEffects(12, 80, 30, 70), updated.paletteEffects(night))
        assertEquals(26, updated.textSize)
    }

    @Test fun copiedLayoutAndCustomRulesDoNotModifyOriginal() {
        val initial = ReadingPreset.builtIn(Scene.PAPER)
        val copy = initial.duplicate("副本")
        copy.config.textSize = 33
        copy.config.paddingLeft = 32
        copy.matches = "墨舟"
        copy.highlights = copy.highlights.map { it.copy(mode = 0) }
        assertNotEquals(copy.id, initial.id)
        assertEquals(21, initial.config.textSize)
        assertEquals(18, initial.config.paddingLeft)
        assertTrue(initial.rules.isEmpty())
        assertTrue(copy.rules.isNotEmpty())
        assertEquals(1, initial.highlights.first().mode)
    }
}
