package io.legado.app.ui.book.read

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
