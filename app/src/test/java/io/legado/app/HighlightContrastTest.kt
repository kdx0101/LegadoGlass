package io.legado.app

import io.legado.app.ui.book.read.HighlightContrast
import io.legado.app.ui.book.read.HighlightGradient
import org.junit.Assert.*
import org.junit.Test

class HighlightContrastTest {
    @Test fun protectCustomGradientAcrossBackgrounds() {
        val stops = listOf(0xff087368.toInt(), 0xff324096.toInt(), 0xff952271.toInt(), 0xffff99c7.toInt())
        val saved = stops.toList()
        for (i in 0..100) {
            val raw = HighlightGradient.CUSTOM.sample(intArrayOf(), i / 100f, stops)
            for (j in 0..100) {
                val bg = j / 100.0
                for (target in listOf(1.0, 3.5, 4.5, 6.0)) {
                    val result = HighlightContrast.protect(raw, bg, target)
                    val best = maxOf((bg + .05) / .05, 1.05 / (bg + .05))
                    assertTrue(HighlightContrast.ratio(HighlightContrast.luminance(result), bg) >= minOf(best, target))
                    if (HighlightContrast.ratio(HighlightContrast.luminance(raw), bg) >= target)
                        assertEquals(raw, result)
                }
            }
        }
        assertEquals(saved, stops)
    }
}
