package io.legado.app.ui.book.read

import com.google.gson.Gson
import io.legado.app.help.config.ReadBookConfig.Config
import io.legado.app.help.config.legacyTextBold
import io.legado.app.help.config.resolveReaderTextWeight
import org.junit.Assert.*
import org.junit.Test

class ReaderFontWeightTest {
    @Test fun oldJsonRetainsThreeOriginalWeights() {
        val gson = Gson()
        listOf(0 to 400, 1 to 700, 2 to 300).forEach { (legacy, weight) ->
            val restored = gson.fromJson("""{"textBold":$legacy}""", Config::class.java)
            assertEquals(0, restored.textWeight)
            assertEquals(weight, restored.effectiveTextWeight)
            assertEquals(legacy, restored.legacyTitleBold)
        }
        assertEquals(400, resolveReaderTextWeight(-1, 0))
        assertEquals(700, resolveReaderTextWeight(901, 1))
    }

    @Test fun preciseWeightRoundTripsAndCopiesWithoutChangingOtherTheme() {
        val gson = Gson()
        val original = Config(textBold = 2)
        val dark = original.withTextWeight(580)
        val restored = gson.fromJson(gson.toJson(dark), Config::class.java)
        assertEquals(580, restored.effectiveTextWeight)
        assertEquals(1, restored.textBold)
        assertEquals(300, original.effectiveTextWeight)
        assertEquals(100, original.withTextWeight(0).effectiveTextWeight)
        assertEquals(900, original.withTextWeight(1000).effectiveTextWeight)
        assertEquals(580, restored.copy(name = "副本").textWeight)
    }

    @Test fun oldStyleMappingStillMatchesAnchors() {
        assertEquals(2, legacyTextBold(300))
        assertEquals(0, legacyTextBold(400))
        assertEquals(1, legacyTextBold(700))
    }
}
