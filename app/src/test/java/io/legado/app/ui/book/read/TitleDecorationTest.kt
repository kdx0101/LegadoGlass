package io.legado.app.ui.book.read

import com.google.gson.Gson
import io.legado.app.help.config.ReadBookConfig.Config
import org.junit.Assert.*
import org.junit.Test

class TitleDecorationTest {
    @Test fun oldThemesDefaultToInkWithoutEnablingDecorations() {
        val gson = Gson()
        val old = gson.fromJson("""{"inkTitle":true,"titleMode":1,"titleCustomFont":"Title.otf"}""",
            Config::class.java)
        assertTrue(old.inkTitle)
        assertEquals(TitleDecorationStyle.INK, TitleDecorationStyle.fromId(old.inkTitleStyle))
        assertEquals("Title.otf", old.titleCustomFont)
        assertFalse(Config().inkTitle)
        assertEquals(TitleDecorationStyle.INK, TitleDecorationStyle.fromId(99))
        assertFalse(TitleDecorationStyle.isValid(99))
    }

    @Test fun templateSelectionSurvivesCopyAndSerialization() {
        val gson = Gson()
        TitleDecorationStyle.entries.forEach { style ->
            val config = Config(inkTitle = true, inkTitleStyle = style.id,
                letteringDay = "day", letteringNight = "night", titleCustomFont = "Title.otf")
            val restored = gson.fromJson(gson.toJson(config), Config::class.java).copy()
            assertEquals(style, TitleDecorationStyle.fromId(restored.inkTitleStyle))
            assertEquals("day", restored.letteringDay)
            assertEquals("night", restored.letteringNight)
            assertEquals("Title.otf", restored.titleCustomFont)
            restored.inkTitle = false
            assertEquals(style.id, restored.inkTitleStyle)
            assertTrue(config.inkTitle)
        }
    }

    @Test fun layoutReservesDecorationWithoutChangingOrdinaryLineAdvance() {
        val normal = TitleDecorationStyle.reserveHeight(false, 40f, 600f, 2f)
        assertEquals(0f, normal, 0f)
        assertEquals(32f, TitleDecorationStyle.advance(40f, .8f, normal), 0f)
        val title = TitleDecorationStyle.reserveHeight(true, 40f, 600f, 2f)
        assertEquals(24f, title, 0f)
        assertEquals(64f, TitleDecorationStyle.advance(40f, .8f, title), 0f)
        assertEquals(84f, TitleDecorationStyle.advance(40f, 1.5f, title), 0f)
        assertEquals(0f, TitleDecorationStyle.reserveHeight(true, 40f, 47f, 2f), 0f)
    }

    @Test fun titleFrameEnclosesMultilineBlockInsideEitherColumn() {
        val left = TitleDecorationStyle.bounds(16f, 166f, 10f, 96f, 1f)!!
        val right = TitleDecorationStyle.bounds(216f, 366f, 10f, 96f, 1f)!!
        assertTrue(left.left >= 16f && left.right <= 166f)
        assertTrue(right.left >= 216f && right.right <= 366f)
        assertTrue(left.top < 16f && left.bottom > 90f)
        assertTrue(left.scale > 0f && left.scale <= 1f)
        val narrow = TitleDecorationStyle.bounds(0f, 12f, 0f, 8f, 3f)!!
        assertTrue(narrow.left >= 0f && narrow.right <= 12f)
        assertTrue(narrow.top < narrow.bottom)
        assertNull(TitleDecorationStyle.bounds(0f, 0f, 0f, 8f, 1f))
    }

    @Test fun frameInsetLeavesRoomForLongTitlesAndDisabledStyleIsNeutral() {
        assertEquals(28, TitleDecorationStyle.horizontalInset(true, 360, 2f))
        assertEquals(0, TitleDecorationStyle.horizontalInset(false, 360, 2f))
        assertEquals(4, TitleDecorationStyle.horizontalInset(true, 32, 3f))
    }
}
