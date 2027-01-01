package io.legado.app.ui.book.read

import com.google.gson.Gson
import io.legado.app.help.config.ReadBookConfig.Config
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.help.config.TipAppearance
import io.legado.app.ui.main.Scene
import io.legado.app.ui.main.contrast
import org.junit.Assert.*
import org.junit.Test

class ReadingThemeTest {
    @Test fun portableThemeWeightValidationAcceptsAllSupportedWeights() {
        assertTrue(validPortableTextWeight(0))
        for (weight in 100..900) assertTrue(validPortableTextWeight(weight))
        for (weight in listOf(-1, 1, 99, 901, 1000)) assertFalse(validPortableTextWeight(weight))
        assertFalse(validPortableTextWeight(700.5))
    }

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

    @Test fun oldTipStylesMigrateWithoutChangingTheirAppearance() {
        val gson = Gson()
        val config = gson.fromJson("""{"inkTipsSize":14,"inkTipsOpacity":72,"inkTipsRadius":5,"tipColor":-16711936,"tipDividerColor":-1}""", Config::class.java)
        val legacy = config.tipAppearance()
        assertEquals(14, legacy.size)
        assertEquals(72, legacy.opacity)
        assertEquals(5, legacy.radius)
        assertEquals(-16711936, legacy.textColor(ReadingColorPeriod.DAY))
        assertEquals(legacy, config.tipAppearance(true))
        assertEquals(legacy, config.tipAppearance(false))
        config.switchTipStyles(true)
        config.writeTipAppearance(true, config.tipAppearance(true).copy(size = 18, face = 2, weight = 2))
        assertEquals(18, config.tipAppearance(true).size)
        assertEquals(legacy, config.tipAppearance(false))
        config.switchTipStyles(false)
        assertEquals(legacy, config.tipAppearance(true))
        config.switchTipStyles(true)
        assertEquals(18, config.tipAppearance(true).size)
        val restored = gson.fromJson(gson.toJson(config), Config::class.java)
        assertTrue(restored.separateTipStyles)
        assertEquals(config.tipAppearance(true), restored.tipAppearance(true))
        assertEquals(config.tipAppearance(false), restored.tipAppearance(false))
        val copy = restored.copy()
        copy.writeTipAppearance(false, copy.tipAppearance(false).copy(size = 9))
        assertEquals(14, restored.tipAppearance(false).size)
        assertEquals(9, copy.tipAppearance(false).size)
    }

    @Test fun independentCustomFontsSurviveLocalThemeCopyAndSerialization() {
        val config = Config(textFont = "/private/body.ttf", titleCustomFont = "Title.otf")
        config.switchTipStyles(true)
        config.writeTipAppearance(true, config.tipAppearance(true).copy(customFont = "Header.ttf"))
        config.writeTipAppearance(false, config.tipAppearance(false).copy(customFont = "Footer.ttf"))
        val restored = Gson().fromJson(Gson().toJson(config), Config::class.java)
        assertEquals("/private/body.ttf", restored.textFont)
        assertEquals("Title.otf", restored.titleCustomFont)
        assertEquals("Header.ttf", restored.tipAppearance(true).customFont)
        assertEquals("Footer.ttf", restored.tipAppearance(false).customFont)
        val copy = restored.copy()
        copy.writeTipAppearance(true, copy.tipAppearance(true).copy(customFont = ""))
        assertEquals("Header.ttf", restored.tipAppearance(true).customFont)
        assertEquals("", copy.tipAppearance(true).customFont)
        assertEquals("Footer.ttf", copy.tipAppearance(false).customFont)
        val legacy = Gson().fromJson("""{"titleFace":1}""", Config::class.java)
        assertEquals("", legacy.titleCustomFont)
        assertEquals("", legacy.tipAppearance(true).customFont)
    }

    @Test fun tipColorsAreIndependentAcrossPeriodsAndBars() {
        val day = ReadingColorPeriod.DAY
        val night = ReadingColorPeriod.NIGHT
        val eink = ReadingColorPeriod.E_INK
        val config = Config(tipColor = -12345, tipDividerColor = -54321)
        config.switchTipStyles(true)
        config.writeTipAppearance(true, config.tipAppearance(true)
            .withTextColor(day, -10).withDividerColor(night, -20))
        val header = config.tipAppearance(true)
        assertEquals(-10, header.textColor(day))
        assertEquals(-12345, header.textColor(night))
        assertEquals(-12345, header.textColor(eink))
        assertEquals(-54321, header.dividerColor(day))
        assertEquals(-20, header.dividerColor(night))
        assertEquals(-54321, header.dividerColor(eink))
        assertEquals(-12345, config.tipAppearance(false).textColor(day))
        assertEquals(-54321, config.tipAppearance(false).dividerColor(night))
        assertTrue(header.isValid())
        assertFalse(TipAppearance(size = 100).isValid())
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

    @Test fun legacyHighlightThemeKeepsInactivePeriodWhenFirstEdited() {
        val preset = ReadingPreset.builtIn(Scene.JADE)
        val original = preset.highlights.toList()
        val day = original.map { it.copy(mode = 0) }
        val night = original.map { it.copy(mode = 1, solid = 4) }
        assertNull(preset.nightHighlights)
        assertEquals(original, preset.highlightsForPeriod(ReadingColorPeriod.NIGHT))
        preset.setHighlights(ReadingColorPeriod.DAY, day)
        assertEquals(day, preset.highlightsForPeriod(ReadingColorPeriod.DAY))
        assertEquals(original, preset.highlightsForPeriod(ReadingColorPeriod.NIGHT))
        preset.setHighlights(ReadingColorPeriod.NIGHT, night)
        assertEquals(day, preset.highlightsForPeriod(ReadingColorPeriod.DAY))
        assertEquals(night, preset.highlightsForPeriod(ReadingColorPeriod.NIGHT))
        val copied = preset.duplicate("夜读")
        copied.setHighlights(ReadingColorPeriod.NIGHT, original)
        assertEquals(night, preset.highlightsForPeriod(ReadingColorPeriod.NIGHT))
        assertEquals(day, copied.highlightsForPeriod(ReadingColorPeriod.DAY))
        assertEquals(preset.matches, copied.matches)
    }

    @Test fun firstNightEditDoesNotChangeLegacyDayStyle() {
        val preset = ReadingPreset.builtIn(Scene.MOON)
        val old = preset.highlights.toList()
        val next = old.map { it.copy(mode = 0) }
        preset.setHighlights(ReadingColorPeriod.NIGHT, next)
        assertEquals(old, preset.highlightsForPeriod(ReadingColorPeriod.DAY))
        assertEquals(next, preset.highlightsForPeriod(ReadingColorPeriod.NIGHT))
    }
}
