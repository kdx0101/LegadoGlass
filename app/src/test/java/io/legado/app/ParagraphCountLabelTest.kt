package io.legado.app

import io.legado.app.help.book.ParagraphCountLabel
import org.junit.Assert.*
import org.junit.Test

class ParagraphCountLabelTest {
    @Test fun literalCountsArePreservedButInvalidValuesRejected() {
        assertEquals("36", ParagraphCountLabel.fromValue(36.0))
        assertEquals("99+", ParagraphCountLabel.fromValue("99+"))
        assertEquals("1.2万", ParagraphCountLabel.fromValue("1.2万"))
        assertNull(ParagraphCountLabel.fromValue(-1))
        assertNull(ParagraphCountLabel.fromValue(3.5))
        assertNull(ParagraphCountLabel.fromValue("http://example.invalid/33"))
    }

    @Test fun svgReadsOnlySingleLiteralCount() {
        assertEquals("36", ParagraphCountLabel.fromSvg("""<svg xmlns="http://www.w3.org/2000/svg"><text x="0">36</text></svg>"""))
        assertEquals("99+", ParagraphCountLabel.fromSvg("""<svg><text><tspan>99+</tspan></text></svg>"""))
        assertNull(ParagraphCountLabel.fromSvg("""<svg><text>36</text><text>99</text></svg>"""))
        assertNull(ParagraphCountLabel.fromSvg("""<svg><path d="M36 99"/></svg>"""))
        assertNull(ParagraphCountLabel.fromSvg("PNG binary 36"))
        assertNull(ParagraphCountLabel.fromSvg("""<svg><script>36</script></svg>"""))
    }
}
